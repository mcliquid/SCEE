package de.westnordost.streetcomplete.data.preferences

expect class OpenRouterApiKeyStore {
    fun get(): String?
    fun set(key: String?)
    fun clear()
    fun has(): Boolean
}

/** Settings import/export must never touch encrypted OpenRouter key material. */
const val OPENROUTER_API_KEY_SETTINGS_STUB = "openrouter_api_key_blob"