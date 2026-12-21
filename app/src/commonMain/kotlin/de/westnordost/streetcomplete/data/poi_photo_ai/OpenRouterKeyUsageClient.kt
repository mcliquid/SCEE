package de.westnordost.streetcomplete.data.poi_photo_ai

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val KEY_URL = "https://openrouter.ai/api/v1/key"
private const val TIMEOUT_MS = 30_000L

/** OpenRouter-reported USD usage for the authenticated key (see API `usage_*` fields). */
data class OpenRouterKeyUsageCosts(
    val todayUsd: Double?,
    val weekUsd: Double?,
    val monthUsd: Double?,
    val totalUsd: Double?,
) {
    val hasAny: Boolean = listOf(todayUsd, weekUsd, monthUsd, totalUsd).any { it != null }
}

class OpenRouterKeyUsageClient(private val http: HttpClient) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetch(apiKey: String): OpenRouterKeyUsageCosts? {
        if (apiKey.isBlank()) return null
        return try {
            withTimeout(TIMEOUT_MS) {
                val response = http.get(KEY_URL) {
                    header(HttpHeaders.Authorization, "Bearer $apiKey")
                }
                if (response.status.value != 200) return@withTimeout null
                val data = json.parseToJsonElement(response.bodyAsText()).jsonObject["data"]?.jsonObject
                    ?: return@withTimeout null
                parse(data)
            }
        } catch (_: TimeoutCancellationException) {
            null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    internal fun parse(data: JsonObject): OpenRouterKeyUsageCosts {
        fun usd(vararg keys: String): Double? =
            keys.firstNotNullOfOrNull { key -> data[key]?.jsonPrimitive?.content?.toDoubleOrNull() }
        return OpenRouterKeyUsageCosts(
            todayUsd = usd("usage_daily", "byok_usage_daily"),
            weekUsd = usd("usage_weekly", "byok_usage_weekly"),
            monthUsd = usd("usage_monthly", "byok_usage_monthly"),
            totalUsd = usd("usage", "byok_usage"),
        )
    }
}