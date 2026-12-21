package de.westnordost.streetcomplete.data.poi_photo_ai

import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout

internal const val OPEN_ROUTER_HTTP_REQUEST_TIMEOUT_MS = 60_000L

internal fun HttpClientConfig<*>.configureOpenRouterClient() {
    followRedirects = false
    install(HttpTimeout) {
        requestTimeoutMillis = OPEN_ROUTER_HTTP_REQUEST_TIMEOUT_MS
        connectTimeoutMillis = 30_000
        socketTimeoutMillis = OPEN_ROUTER_HTTP_REQUEST_TIMEOUT_MS
    }
}