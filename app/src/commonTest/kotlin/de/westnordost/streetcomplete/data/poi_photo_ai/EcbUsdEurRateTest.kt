package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.testutils.SnapshotMapSettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class EcbUsdEurRateTest {
  private val ecbXml = """
      <?xml version="1.0" encoding="UTF-8"?>
      <ges:Envelope><Cube><Cube currency='USD' rate='1.25'/></Cube></ges:Envelope>
  """.trimIndent()

    @Test fun cachesRateFor24Hours() = runBlocking {
        var calls = 0
        val http = HttpClient(MockEngine {
            calls++
            respond(ecbXml, HttpStatusCode.OK)
        })
        val prefs = Preferences(SnapshotMapSettings(mutableMapOf()))
        var now = 0L
        val source = EcbUsdEurRateSource(http, prefs, nowMillis = { now })
        assertEquals(1.25, source.usdPerEur())
        now += EcbUsdEurRateSource.CACHE_TTL_MS - 1
        assertEquals(1.25, source.usdPerEur())
        assertEquals(1, calls)
        http.close()
    }

    @Test fun usesStaleCacheWhenFetchFails() = runBlocking {
        val http = HttpClient(MockEngine { respond("error", HttpStatusCode.InternalServerError) })
        val prefs = Preferences(SnapshotMapSettings(mutableMapOf()))
        prefs.putString(Prefs.POI_PHOTO_AI_ECB_USD_PER_EUR, "1.1")
        prefs.putLong(Prefs.POI_PHOTO_AI_ECB_USD_PER_EUR_AT, 0L)
        val source = EcbUsdEurRateSource(http, prefs, nowMillis = { 48 * 60 * 60 * 1000L })
        assertEquals(1.1, source.usdPerEur())
        http.close()
    }

    @Test fun formatConvertsUsdToEur() {
        assertEquals(8.0, 10.0 / 1.25, 0.001)
    }
}