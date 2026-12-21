package de.westnordost.streetcomplete.data.poi_photo_ai

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class OpenRouterPhotoTagClientTest {
    private val model = OpenRouterPhotoTagModels.defaultModel
    private val schema = Json.parseToJsonElement(
        java.io.File("src/commonMain/composeResources/files/poi_photo_ai/schema.json").readText(),
    )

  private val okAnswer = """
        {"transcript":["Bäckerei Müller"],"pois":[{"business":"Müller","location":"","tags":[
        {"evidence":"Bäckerei Müller","key":"shop","value":"bakery","basis":"inferred","legibility":"clear","note":""}
        ]}],"unreadable":[],"conflicts":[]}
    """.trimIndent()

    @Test fun `payload uses model provider and max_price`() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        val payload = buildPayload(model, "prompt", schema, jpeg, "DE")
        val provider = payload["provider"]!!.jsonObject
        assertEquals(JsonPrimitive(model.modelId), payload["model"])
        assertTrue(provider["only"].toString().contains(model.providerOnly))
        assertEquals(false, provider["allow_fallbacks"]!!.jsonPrimitive.booleanOrNull)
        assertEquals(
            model.maxPricePrompt,
            provider["max_price"]!!.jsonObject["prompt"]!!.jsonPrimitive.content.toDouble(),
        )
        assertEquals(
            model.maxPriceCompletion,
            provider["max_price"]!!.jsonObject["completion"]!!.jsonPrimitive.content.toDouble(),
        )
        val userContent = payload["messages"]!!.jsonArray.last().jsonObject["content"].toString()
        assertTrue(userContent.contains("Country: DE"))
        assertTrue(!userContent.contains("Existing OSM"))
    }

    @Test fun `parse accepts stop finish_reason`() {
        val body = """{"id":"req-1","choices":[{"finish_reason":"stop","message":{"content":${Json.encodeToString(okAnswer)}}}]}"""
        val parsed = parsePhotoTagApiBody(body, schema)
        assertEquals("bakery", parsed.response.pois.single().tags.single().value)
        assertEquals("req-1", parsed.requestId)
    }

    @Test fun `unexpected nested property is rejected`() {
        val answer = okAnswer.replace(""""business":""", """"extra":true,"business":""")
        val body = """{"choices":[{"finish_reason":"stop","message":{"content":${Json.encodeToString(answer)}}}]}"""
        assertFailsWith<PhotoTagAnalyzeException> { parsePhotoTagApiBody(body, schema) }
    }

    @Test fun `parse rejects empty content object`() {
        val body = """{"choices":[{"finish_reason":"stop","message":{"content":"{}"}}]}"""
        assertFailsWith<PhotoTagAnalyzeException> { parsePhotoTagApiBody(body, schema) }
    }

    @Test fun `parse rejects non stop finish_reason`() {
        val body = """{"choices":[{"finish_reason":"length","message":{"content":${Json.encodeToString(okAnswer)}}}]}"""
        assertFailsWith<PhotoTagAnalyzeException> { parsePhotoTagApiBody(body, schema) }
    }

    @Test fun `client maps 401`() = runBlocking {
        val http = HttpClient(MockEngine { respond("{}", HttpStatusCode.Unauthorized) })
        try {
            val client = OpenRouterPhotoTagClient(http).apply {
                bundledPromptOverride = "prompt"
                bundledSchemaOverride = schema.toString()
            }
            val err = assertFailsWith<PhotoTagAnalyzeException> {
                client.analyze("key", model, byteArrayOf(1), "DE")
            }
            assertEquals(PhotoTagAnalyzeError.Unauthorized, err.error)
        } finally {
            http.close()
        }
    }

    @Test fun `mock engine does not follow redirects`() = runBlocking {
        var calls = 0
        val http = HttpClient(
            MockEngine {
                calls++
                if (calls == 1) {
                    respond("", HttpStatusCode.Found, headers = headersOf(HttpHeaders.Location, "https://evil.example/"))
                } else {
                    respond("""{"choices":[{"finish_reason":"stop","message":{"content":${Json.encodeToString(okAnswer)}}}]}""")
                }
            },
        ) { configureOpenRouterClient() }
        try {
            val client = OpenRouterPhotoTagClient(http).apply {
                bundledPromptOverride = "prompt"
                bundledSchemaOverride = schema.toString()
            }
            assertFailsWith<PhotoTagAnalyzeException> {
                client.analyze("key", model, byteArrayOf(1, 2), "DE")
            }
            assertEquals(1, calls)
        } finally {
            http.close()
        }
    }
}

private fun headersOf(name: String, value: String) = io.ktor.http.headersOf(name, value)