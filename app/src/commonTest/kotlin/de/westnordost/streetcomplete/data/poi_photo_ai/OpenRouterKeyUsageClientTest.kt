package de.westnordost.streetcomplete.data.poi_photo_ai

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class OpenRouterKeyUsageClientTest {
    @Test fun parsesUsageFields() {
        val client = OpenRouterKeyUsageClient(HttpClient())
        val data = buildJsonObject {
            put("usage_daily", 1.0)
            put("usage_weekly", 2.5)
            put("usage_monthly", 3.0)
            put("usage", 10.0)
        }
        val costs = client.parse(data)
        assertEquals(1.0, costs.todayUsd)
        assertEquals(2.5, costs.weekUsd)
        assertEquals(3.0, costs.monthUsd)
        assertEquals(10.0, costs.totalUsd)
    }

    @Test fun fetchUsesKeyEndpoint() = runBlocking {
        val http = HttpClient(MockEngine {
            respond(
                """{"data":{"usage_daily":0.5,"usage_weekly":1.0,"usage_monthly":2.0,"usage":9.0}}""",
                HttpStatusCode.OK,
            )
        })
        val costs = OpenRouterKeyUsageClient(http).fetch("sk-test")
        assertNotNull(costs)
        assertEquals(0.5, costs!!.todayUsd)
        http.close()
    }

    @Test fun blankKeyReturnsNull() = runBlocking {
        assertNull(OpenRouterKeyUsageClient(HttpClient()).fetch(" "))
    }
}