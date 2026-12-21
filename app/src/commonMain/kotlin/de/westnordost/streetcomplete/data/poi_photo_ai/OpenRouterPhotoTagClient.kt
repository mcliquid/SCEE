package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.util.readBundledText
import io.ktor.client.HttpClient
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

private const val CHAT_COMPLETIONS_URL = "https://openrouter.ai/api/v1/chat/completions"
private const val REQUEST_TIMEOUT_MS = OPEN_ROUTER_HTTP_REQUEST_TIMEOUT_MS
private const val MAX_OUTPUT_TOKENS = 16_000
private const val IMAGE_DETAIL = "original"
private const val DATA_COLLECTION = "deny"

enum class PhotoTagAnalyzeError {
    Unauthorized,
    PaymentRequired,
    RateLimited,
    Timeout,
    Network,
    InvalidResponse,
    ApiError,
}

class PhotoTagAnalyzeException(val error: PhotoTagAnalyzeError, message: String? = null) :
    Exception(message ?: error.name)

data class PhotoTagAnalyzeResult(
    val response: PhotoTagResponse,
    val requestId: String? = null,
)

private fun Throwable.isOpenRouterTimeout(): Boolean = when (this) {
    is HttpRequestTimeoutException, is ConnectTimeoutException, is SocketTimeoutException -> true
    else -> cause?.isOpenRouterTimeout() == true
}

class OpenRouterPhotoTagClient(private val http: HttpClient) {

    private val json = Json { ignoreUnknownKeys = false; encodeDefaults = true }

    /** Tests only: skip compose bundle reads. */
    internal var bundledPromptOverride: String? = null
    internal var bundledSchemaOverride: String? = null

    suspend fun analyze(
        apiKey: String,
        model: OpenRouterPhotoTagModel,
        jpegBytes: ByteArray,
        countryCode: String,
    ): PhotoTagAnalyzeResult {
        require(apiKey.isNotBlank())
        val prompt = bundledPromptOverride ?: readBundledText("poi_photo_ai/prompt.md")
        val schemaText = bundledSchemaOverride ?: readBundledText("poi_photo_ai/schema.json")
        val schemaElement = json.parseToJsonElement(schemaText)
        val payload = buildPayload(model, prompt, schemaElement, jpegBytes, countryCode)
        val bodyText = try {
            withTimeout(REQUEST_TIMEOUT_MS) {
                val response = http.post(CHAT_COMPLETIONS_URL) {
                    contentType(ContentType.Application.Json)
                    header(HttpHeaders.Authorization, "Bearer $apiKey")
                    header("X-OpenRouter-Metadata", "enabled")
                    setBody(payload.toString())
                }
                when (response.status.value) {
                    401 -> throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.Unauthorized)
                    402 -> throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.PaymentRequired)
                    429 -> throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.RateLimited)
                }
                if (!response.status.isSuccess()) {
                    throw PhotoTagAnalyzeException(
                        PhotoTagAnalyzeError.ApiError,
                        "HTTP ${response.status.value}",
                    )
                }
                response.bodyAsText()
            }
        } catch (e: TimeoutCancellationException) {
            throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.Timeout)
        } catch (e: CancellationException) {
            throw e
        } catch (e: PhotoTagAnalyzeException) {
            throw e
        } catch (e: Exception) {
            if (e.isOpenRouterTimeout()) throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.Timeout)
            throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.Network)
        }
        val parsed = parsePhotoTagApiBody(bodyText, schemaElement, json)
        return PhotoTagAnalyzeResult(parsed.response, parsed.requestId)
    }
}

@OptIn(ExperimentalEncodingApi::class)
internal fun buildPayload(
    model: OpenRouterPhotoTagModel,
    systemPrompt: String,
    schema: JsonElement,
    jpegBytes: ByteArray,
    countryCode: String,
): JsonObject {
    val b64 = Base64.encode(jpegBytes)
    val imageUrl = "data:image/jpeg;base64,$b64"
    val userText = buildUserPromptText(countryCode)
    return buildJsonObject {
        put("model", JsonPrimitive(model.modelId))
        put("messages", buildJsonArray {
            add(buildJsonObject {
                put("role", JsonPrimitive("system"))
                put("content", JsonPrimitive(systemPrompt))
            })
            add(buildJsonObject {
                put("role", JsonPrimitive("user"))
                put("content", buildJsonArray {
                    add(buildJsonObject {
                        put("type", JsonPrimitive("text"))
                        put("text", JsonPrimitive(userText))
                    })
                    add(buildJsonObject {
                        put("type", JsonPrimitive("image_url"))
                        put("image_url", buildJsonObject {
                            put("url", JsonPrimitive(imageUrl))
                            put("detail", JsonPrimitive(IMAGE_DETAIL))
                        })
                    })
                })
            })
        })
        put("response_format", buildJsonObject {
            put("type", JsonPrimitive("json_schema"))
            put("json_schema", buildJsonObject {
                put("name", JsonPrimitive("osm_tags"))
                put("strict", JsonPrimitive(true))
                put("schema", schema)
            })
        })
        put("reasoning", buildJsonObject {
            put("effort", JsonPrimitive(model.reasoningEffort))
            put("exclude", JsonPrimitive(true))
        })
        put("max_tokens", JsonPrimitive(MAX_OUTPUT_TOKENS))
        put("provider", buildJsonObject {
            put("only", buildJsonArray { add(JsonPrimitive(model.providerOnly)) })
            put("allow_fallbacks", JsonPrimitive(false))
            put("require_parameters", JsonPrimitive(true))
            put("data_collection", JsonPrimitive(DATA_COLLECTION))
            put("max_price", buildJsonObject {
                put("prompt", JsonPrimitive(model.maxPricePrompt))
                put("completion", JsonPrimitive(model.maxPriceCompletion))
            })
        })
    }
}

internal fun buildUserPromptText(countryCode: String): String {
    val cc = countryCode.ifBlank { "DE" }
    return "Country: $cc. Extract the OSM tags from this image."
}

@Serializable
internal data class ParsedPhotoTagApiBody(
    val response: PhotoTagResponse,
    val requestId: String? = null,
)

internal fun parsePhotoTagApiBody(
    body: String,
    schema: JsonElement,
    json: Json = Json { ignoreUnknownKeys = false },
): ParsedPhotoTagApiBody {
    val root = try {
        json.parseToJsonElement(body).jsonObject
    } catch (_: Exception) {
        throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.InvalidResponse, "not JSON")
    }
    val requestId = (root["id"] as? JsonPrimitive)?.contentOrNull
    val topError = root["error"]
    if (topError != null) {
        throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.ApiError)
    }
    val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
        ?: throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.InvalidResponse)
    choice["error"]?.let { throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.ApiError) }
    if (choice["finish_reason"] != JsonPrimitive("stop")) {
        throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.InvalidResponse)
    }
    val content = (choice["message"] as? JsonObject)?.get("content") as? JsonPrimitive
    if (content == null || !content.isString) throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.InvalidResponse)
    val text = content.content
    val answerJson = try {
        json.parseToJsonElement(text)
    } catch (_: Exception) {
        throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.InvalidResponse, "invalid model JSON")
    }
    val schemaProblems = schemaErrorsJson(answerJson, schema, "$")
    if (schemaProblems.isNotEmpty()) {
        throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.InvalidResponse, schemaProblems.first())
    }
    val answer = try {
        json.decodeFromJsonElement(PhotoTagResponse.serializer(), answerJson)
    } catch (_: Exception) {
        throw PhotoTagAnalyzeException(PhotoTagAnalyzeError.InvalidResponse, "invalid model JSON")
    }
    return ParsedPhotoTagApiBody(answer, requestId)
}

internal fun schemaErrorsJson(value: JsonElement, schema: JsonElement, where: String): List<String> {
    val schemaObj = schema.jsonObject
    val type = schemaObj["type"]?.jsonPrimitive?.contentOrNull ?: return listOf("$where: missing type")
    if (type == "object") {
        if (value !is JsonObject) return listOf("$where: object expected")
        val required = schemaObj["required"]?.jsonArray.orEmpty().map { it.jsonPrimitive.content }
        val props = schemaObj["properties"]?.jsonObject.orEmpty()
        val errs = mutableListOf<String>()
        for (key in required) {
            if (key !in value) errs += "$where.$key: missing"
        }
        for ((key, v) in value) {
            val childSchema = props[key]
            if (childSchema != null) {
                errs += schemaErrorsJson(v, childSchema, "$where.$key")
            } else if (schemaObj["additionalProperties"]?.jsonPrimitive?.booleanOrNull == false) {
                errs += "$where.$key: unexpected"
            }
        }
        return errs
    }
    if (type == "array") {
        if (value !is JsonArray) return listOf("$where: array expected")
        val items = schemaObj["items"] ?: return emptyList()
        return value.flatMapIndexed { i, el -> schemaErrorsJson(el, items, "$where[$i]") }
    }
    if (value !is JsonPrimitive || !value.isString) {
        return listOf("$where: string expected")
    }
    val enum = schemaObj["enum"]?.jsonArray
    if (enum != null && value.content !in enum.map { it.jsonPrimitive.content }) {
        return listOf("$where: invalid enum ${value.content}")
    }
    return emptyList()
}