package de.westnordost.streetcomplete.data.preferences

actual class OpenRouterApiKeyStore {
    actual fun get(): String? = null
    actual fun set(key: String?) = Unit
    actual fun clear() = Unit
    actual fun has(): Boolean = false
}