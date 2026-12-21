package de.westnordost.streetcomplete.data.poi_photo_ai

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val KEY_INFO_URL = "https://openrouter.ai/api/v1/auth/key"
private const val KEY_CHECK_TIMEOUT_MS = 30_000L

enum class OpenRouterKeyCheckResult {
    Valid,
    Unauthorized,
    NetworkError,
}

class OpenRouterKeyCheck(private val http: HttpClient) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun check(apiKey: String): OpenRouterKeyCheckResult {
        if (apiKey.isBlank()) return OpenRouterKeyCheckResult.Unauthorized
        return try {
            withTimeout(KEY_CHECK_TIMEOUT_MS) {
                val response = http.get(KEY_INFO_URL) {
                    header(HttpHeaders.Authorization, "Bearer $apiKey")
                }
                when {
                    response.status.value == 401 -> OpenRouterKeyCheckResult.Unauthorized
                    !response.status.isSuccess() -> OpenRouterKeyCheckResult.NetworkError
                    else -> {
                        val data = json.parseToJsonElement(response.bodyAsText()).jsonObject["data"]?.jsonObject
                        val label = data?.get("label")?.jsonPrimitive
                        if (label?.isString == true && label.content.isNotBlank()) OpenRouterKeyCheckResult.Valid
                        else OpenRouterKeyCheckResult.NetworkError
                    }
                }
            }
        } catch (_: TimeoutCancellationException) {
            OpenRouterKeyCheckResult.NetworkError
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            OpenRouterKeyCheckResult.NetworkError
        }
    }
}