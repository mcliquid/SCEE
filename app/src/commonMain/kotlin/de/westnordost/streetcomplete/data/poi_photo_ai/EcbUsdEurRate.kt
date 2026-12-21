package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.ApplicationConstants
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.preferences.Preferences
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/** ECB daily reference: XML `Cube currency='USD' rate='…'` = USD per 1 EUR. */
private const val ECB_DAILY_XML_URL = "https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml"
private const val TIMEOUT_MS = 15_000L
private val USD_CUBE = Regex("""currency='USD'\s+rate='([0-9.]+)'""")

class EcbUsdEurRateSource(
    private val http: HttpClient,
    private val prefs: Preferences,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
    /** USD per one EUR; multiply USD amount by `1/rate` for EUR. */
    suspend fun usdPerEur(): Double? {
        val cached = readCached()
        if (cached != null && nowMillis() - cached.fetchedAt < CACHE_TTL_MS) return cached.usdPerEur
        val fresh = try {
            withTimeout(TIMEOUT_MS) { fetchFromEcb() }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) null else throw e
        } catch (_: Exception) {
            null
        }
        if (fresh != null) {
            prefs.putString(Prefs.POI_PHOTO_AI_ECB_USD_PER_EUR, fresh.toString())
            prefs.putLong(Prefs.POI_PHOTO_AI_ECB_USD_PER_EUR_AT, nowMillis())
            return fresh
        }
        return cached?.usdPerEur
    }

    private data class Cached(val usdPerEur: Double, val fetchedAt: Long)

    private fun readCached(): Cached? {
        val rate = prefs.getStringOrNull(Prefs.POI_PHOTO_AI_ECB_USD_PER_EUR)?.toDoubleOrNull() ?: return null
        if (!prefs.contains(Prefs.POI_PHOTO_AI_ECB_USD_PER_EUR_AT)) return null
        val at = prefs.getLong(Prefs.POI_PHOTO_AI_ECB_USD_PER_EUR_AT, 0L)
        return Cached(rate, at)
    }

    private suspend fun fetchFromEcb(): Double? {
        val response = http.get(ECB_DAILY_XML_URL) {
            header(HttpHeaders.UserAgent, ApplicationConstants.HTTP_USER_AGENT)
        }
        if (response.status.value !in 200..299) return null
        val body = response.bodyAsText()
        return USD_CUBE.find(body)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it > 0 }
    }

    internal fun usdToEur(usd: Double, usdPerEur: Double): Double = usd / usdPerEur

    companion object {
        const val CACHE_TTL_MS = 24 * 60 * 60 * 1000L
    }
}