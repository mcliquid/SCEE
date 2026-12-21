package de.westnordost.streetcomplete.data.poi_photo_ai

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class OpenRouterKeyCheckTest {
    @Test fun `only key metadata with a nonblank string label is valid`() = runBlocking {
        for (data in listOf("null", "true", "[]", "{}", """{"label":1}""", """{"label":" "}""", """{"label":"test"}""")) {
            HttpClient(MockEngine { respond("""{"data":$data}""", HttpStatusCode.OK) }).use {
                val expected = if (data.contains("test")) OpenRouterKeyCheckResult.Valid else OpenRouterKeyCheckResult.NetworkError
                assertEquals(expected, OpenRouterKeyCheck(it).check("synthetic"))
            }
        }
    }

    @Test fun `malformed success body is not valid`() = runBlocking {
        val http = HttpClient(MockEngine { respond("not json", HttpStatusCode.OK) })
        try {
            assertEquals(OpenRouterKeyCheckResult.NetworkError, OpenRouterKeyCheck(http).check("sk-test"))
        } finally {
            http.close()
        }
    }
}