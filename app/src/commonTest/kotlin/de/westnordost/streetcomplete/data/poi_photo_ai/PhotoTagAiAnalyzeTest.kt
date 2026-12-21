package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoAnalysisSession
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CompletableDeferred
import de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoTagFingerprint
import de.westnordost.streetcomplete.ui.util.photo.PhotoCropRect
import kotlinx.coroutines.yield
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoTagAiAnalyzeTest {
    private val schema = Json.parseToJsonElement(
        java.io.File("src/commonMain/composeResources/files/poi_photo_ai/schema.json").readText(),
    )
    private val okAnswer = """{"transcript":[],"pois":[],"unreadable":[],"conflicts":[]}"""

    @Test fun `invalid stored model performs zero http requests`() = runBlocking {
        var calls = 0
        val http = HttpClient(MockEngine {
            calls++
            respond("{}", HttpStatusCode.OK)
        })
        try {
            val client = OpenRouterPhotoTagClient(http).apply {
                bundledPromptOverride = "p"
                bundledSchemaOverride = schema.toString()
            }
            for (id in listOf("openai/no-such-model", "", " ")) {
                val result = runPhotoTagAnalyzeIfModelKnown(id, "key", byteArrayOf(1), "DE", client)
                assertNull(result)
            }
            assertEquals(0, calls)
        } finally {
            http.close()
        }
    }

    @Test fun `replacement and rotation invalidate in-flight previews and send exactly the displayed bytes`() = runBlocking {
        val state = PhotoAnalysisSession()
        val wait = CompletableDeferred<Unit>()
        state.select(PlatformFile("A.jpg"))
        val input = PhotoTagFingerprint("B.jpg", 0, PhotoCropRect())
        state.start(this, input.copy(path = "A.jpg"), { error("stale upload") }, {}, { error("stale") }) { _, _, _ ->
            wait.await()
            byteArrayOf(1)
        }
        yield()
        assertTrue(state.busy)
        state.select(PlatformFile("B.jpg"))
        assertNull(state.jpeg)
        state.start(this, input, { PhotoTagResponse() }, {}, { error("failed") }) { _, _, _ -> byteArrayOf(2) }
        wait.complete(Unit)
        yield()
        assertEquals(2, state.jpeg!!.single().toInt())
        state.invalidate()
        assertNull(state.jpeg)
        val rotated = input.copy(rotation = 1)
        val preview = byteArrayOf(1)
        var calls = 0
        repeat(2) {
            state.start(this, rotated, { bytes ->
                assertTrue(bytes === preview)
                assertTrue(bytes === state.jpeg)
                calls++
                PhotoTagResponse()
            }, {}, { error("analysis failed") }) { _, rotation, _ ->
                assertEquals(1, rotation)
                preview
            }
        }
        yield()
        assertEquals(1, calls)
        assertFalse(state.busy)
        state.start(this, rotated, { PhotoTagResponse() }, {}, { error("failed") }) { _, _, _ ->
            error("preview must be reused")
        }
        yield()
        assertTrue(state.jpeg === preview)
    }

    @Test fun `cancelled request cannot replace a later result`() = runBlocking {
        val state = PhotoAnalysisSession()
        state.select(PlatformFile("A.jpg"))
        val input = PhotoTagFingerprint("A.jpg", 0, PhotoCropRect())
        val gate = CompletableDeferred<Unit>()
        state.start(this, input, {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { gate.await() }
            PhotoTagResponse()
        }, { error("stale") }, { error("cancelled") }) { _, _, _ -> byteArrayOf(1) }
        yield()
        state.cancel()
        val latest = PhotoTagResponse(listOf("latest"))
        state.start(this, input, { latest }, {}, { error("failed") })
        gate.complete(Unit)
        yield()
        assertEquals(latest, state.response)
    }

    @Test fun `analyze fails when mock response exceeds request timeout`() = runBlocking {
        val http = HttpClient(
            MockEngine {
                delay(500)
                respond(
                    """{"choices":[{"finish_reason":"stop","message":{"content":${Json.encodeToString(okAnswer)}}}]}""",
                    HttpStatusCode.OK,
                )
            },
        ) {
            configureOpenRouterClient()
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 100
            }
        }
        try {
            val client = OpenRouterPhotoTagClient(http).apply {
                bundledPromptOverride = "p"
                bundledSchemaOverride = schema.toString()
            }
            val err = assertFailsWith<PhotoTagAnalyzeException> {
                client.analyze(
                    "key",
                    OpenRouterPhotoTagModels.defaultModel,
                    byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()),
                    "DE",
                )
            }
            assertEquals(PhotoTagAnalyzeError.Timeout, err.error)
        } finally {
            http.close()
        }
    }
}