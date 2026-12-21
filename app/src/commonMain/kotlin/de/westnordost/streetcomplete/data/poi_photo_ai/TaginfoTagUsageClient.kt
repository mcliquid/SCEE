package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.ApplicationConstants
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

sealed class TaginfoUsageCount {
    data class Known(val total: Int) : TaginfoUsageCount()
    data object Unavailable : TaginfoUsageCount()
}

internal fun taginfoTagCacheKey(key: String, value: String): String = "$key=$value"

/** Only key+value are sent; reject empty inputs and commas (Taginfo batch separator). */
internal fun taginfoTagRequestable(key: String, value: String): Boolean {
    val k = key.trim()
    val v = value.trim()
    return k.isNotEmpty() && v.isNotEmpty() && ',' !in k && ',' !in v
}

/** Public Taginfo API (`/api/4/tags/list`) with 24h cache and serialized fetches. */
class TaginfoTagUsageClient(
    private val http: HttpClient,
    private val baseUrl: String = "https://taginfo.openstreetmap.org/api/4",
    private val timeoutMillis: Long = 12_000,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
    private val mutex = Mutex()
    private val cache = LinkedHashMap<String, Cached>()

    private data class Cached(val count: TaginfoUsageCount, val storedAtMillis: Long)

    suspend fun usageCount(key: String, value: String): TaginfoUsageCount =
        usageCounts(listOf(key to value))[taginfoTagCacheKey(key, value)] ?: TaginfoUsageCount.Unavailable

    suspend fun usageCounts(tags: List<Pair<String, String>>): Map<String, TaginfoUsageCount> = mutex.withLock {
        val ids = tags.mapNotNull { (key, value) ->
            if (!taginfoTagRequestable(key, value)) null else taginfoTagCacheKey(key.trim(), value.trim())
        }.distinct()
        if (ids.isEmpty()) return@withLock emptyMap()
        val result = mutableMapOf<String, TaginfoUsageCount>()
        val missing = mutableListOf<String>()
        for (id in ids) {
            val cached = cache[id]?.takeIf { nowMillis() - it.storedAtMillis < CACHE_TTL_MS }
            if (cached != null) result[id] = cached.count else missing.add(id)
        }
        if (missing.isNotEmpty()) {
            val fetched = try {
                queryApi(missing)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                missing.associateWith { TaginfoUsageCount.Unavailable }
            }
            for ((id, count) in fetched) {
                store(id, count)
                result[id] = count
            }
        }
        result
    }

    private suspend fun queryApi(tagIds: List<String>): Map<String, TaginfoUsageCount> = withTimeout(timeoutMillis) {
        val response = http.get("$baseUrl/tags/list") {
            header(HttpHeaders.UserAgent, "${ApplicationConstants.HTTP_USER_AGENT} SCEE-mc-Taginfo")
            parameter("tags", tagIds.joinToString(","))
        }
        if (response.status.value !in 200..299) {
            return@withTimeout tagIds.associateWith { TaginfoUsageCount.Unavailable }
        }
        parseTagsList(response.bodyAsText(), tagIds)
    }

    private fun parseTagsList(body: String, requested: List<String>): Map<String, TaginfoUsageCount> {
        val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return requested.associateWith { TaginfoUsageCount.Unavailable }
        val data = root["data"]?.jsonArray
            ?: return requested.associateWith { TaginfoUsageCount.Unavailable }
        val byId = mutableMapOf<String, TaginfoUsageCount>()
        for (element in data) {
            val obj = element.jsonObject
            val key = obj["key"]?.jsonPrimitive?.content ?: continue
            val value = obj["value"]?.jsonPrimitive?.content ?: continue
            val id = taginfoTagCacheKey(key, value)
            val count = obj["count_all"]?.jsonPrimitive?.intOrNull
            byId[id] = if (count != null) TaginfoUsageCount.Known(count) else TaginfoUsageCount.Unavailable
        }
        return requested.associateWith { id -> byId[id] ?: TaginfoUsageCount.Known(0) }
    }

    private fun store(id: String, count: TaginfoUsageCount) {
        if (cache.size >= 128) cache.remove(cache.keys.first())
        cache[id] = Cached(count, nowMillis())
    }

    internal fun clearForTests() {
        cache.clear()
    }

    companion object {
        const val CACHE_TTL_MS = 24 * 60 * 60 * 1000L
    }
}