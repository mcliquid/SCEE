package de.westnordost.streetcomplete.data.poi_photo_ai

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TaginfoTagUsageClientTest {
    @Test fun sumsCountAllFromBatchResponse() = runBlocking {
        var calls = 0
        val http = HttpClient(MockEngine { request ->
            calls++
            assertTrue(request.url.encodedPath.endsWith("/tags/list"))
            assertEquals("shop=bakery,amenity=cafe", request.url.parameters["tags"])
            respond(
                """{"data":[
                    {"key":"shop","value":"bakery","count_all":1284},
                    {"key":"amenity","value":"cafe","count_all":42}
                ]}""",
                HttpStatusCode.OK,
            )
        })
        val client = TaginfoTagUsageClient(http)
        val result = client.usageCounts(listOf("shop" to "bakery", "amenity" to "cafe"))
        assertEquals(TaginfoUsageCount.Known(1284), result["shop=bakery"])
        assertEquals(TaginfoUsageCount.Known(42), result["amenity=cafe"])
        assertEquals(1, calls)
        http.close()
    }

    @Test fun queriesOpenTaggingKeyValuePairs() = runBlocking {
        var tagsParam: String? = null
        val http = HttpClient(MockEngine { request ->
            tagsParam = request.url.parameters["tags"]
            respond("""{"data":[]}""", HttpStatusCode.OK)
        })
        val client = TaginfoTagUsageClient(http)
        client.usageCounts(
            listOf(
                "service:vehicle:abc" to "yes",
                "payment:bitcoin" to "yes",
                "diet:vegan" to "yes",
                "x_custom_key_9" to "unknown_value_1",
                "name" to "Acme Store",
            ),
        )
        assertEquals(
            "service:vehicle:abc=yes,payment:bitcoin=yes,diet:vegan=yes,x_custom_key_9=unknown_value_1,name=Acme Store",
            tagsParam,
        )
        http.close()
    }

    @Test fun urlEncodesSpecialCharactersInTagsParameter() = runBlocking {
        val http = HttpClient(MockEngine { request ->
            assertTrue(request.url.encodedQuery!!.contains("tags=shop%3Dtest%26more%3D1"))
            respond("""{"data":[]}""", HttpStatusCode.OK)
        })
        TaginfoTagUsageClient(http).usageCounts(listOf("shop" to "test&more=1"))
        http.close()
    }

    @Test fun skipsEmptyOrCommaSeparatedBatchEntries() = runBlocking {
        var calls = 0
        val http = HttpClient(MockEngine {
            calls++
            respond("""{"data":[]}""", HttpStatusCode.OK)
        })
        val client = TaginfoTagUsageClient(http)
        assertTrue(client.usageCounts(listOf("" to "x", "k" to "  ", "a,b" to "c")).isEmpty())
        assertEquals(0, calls)
        http.close()
    }

    @Test fun missingRowMeansZeroUses() = runBlocking {
        val http = HttpClient(MockEngine {
            respond("""{"data":[{"key":"shop","value":"bakery","count_all":0}]}""", HttpStatusCode.OK)
        })
        val client = TaginfoTagUsageClient(http)
        val result = client.usageCounts(listOf("shop" to "bakery", "shop" to "vacant"))
        assertEquals(TaginfoUsageCount.Known(0), result["shop=vacant"])
        http.close()
    }

    @Test fun networkErrorYieldsUnavailable() = runBlocking {
        val http = HttpClient(MockEngine { throw IllegalStateException("offline") })
        val client = TaginfoTagUsageClient(http)
        val result = client.usageCounts(listOf("shop" to "bakery"))
        assertEquals(TaginfoUsageCount.Unavailable, result["shop=bakery"])
        http.close()
    }

    @Test fun cacheReusesResultFor24h() = runBlocking {
        var clock = 0L
        var calls = 0
        val http = HttpClient(MockEngine {
            calls++
            respond("""{"data":[{"key":"shop","value":"bakery","count_all":9}]}""", HttpStatusCode.OK)
        })
        val client = TaginfoTagUsageClient(http, nowMillis = { clock })
        assertEquals(TaginfoUsageCount.Known(9), client.usageCount("shop", "bakery"))
        clock += TaginfoTagUsageClient.CACHE_TTL_MS - 1
        assertEquals(TaginfoUsageCount.Known(9), client.usageCount("shop", "bakery"))
        assertEquals(1, calls)
        clock += 2
        assertEquals(TaginfoUsageCount.Known(9), client.usageCount("shop", "bakery"))
        assertEquals(2, calls)
        http.close()
    }

    @Test fun cancellationDoesNotCacheUnavailable() = runBlocking {
        var calls = 0
        val http = HttpClient(MockEngine {
            if (calls++ == 0) throw CancellationException("left review")
            respond("""{"data":[{"key":"shop","value":"bakery","count_all":2}]}""", HttpStatusCode.OK)
        })
        val client = TaginfoTagUsageClient(http)
        try {
            client.usageCounts(listOf("shop" to "bakery"))
        } catch (_: CancellationException) {
            // expected
        }
        assertEquals(TaginfoUsageCount.Known(2), client.usageCount("shop", "bakery"))
        assertEquals(2, calls)
        http.close()
    }

    @Test fun httpErrorYieldsUnavailable() = runBlocking {
        val http = HttpClient(MockEngine { respond("error", HttpStatusCode.InternalServerError) })
        val client = TaginfoTagUsageClient(http)
        assertIs<TaginfoUsageCount.Unavailable>(client.usageCount("shop", "bakery"))
        http.close()
    }
}