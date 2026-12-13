package de.westnordost.streetcomplete.screens.settings

import de.westnordost.streetcomplete.data.preferences.AndroidPreferenceStore
import de.westnordost.streetcomplete.data.preferences.Preferences

actual fun putImportedStringSet(prefs: Preferences, key: String, value: Set<String>) {
    when (val store = prefs.prefs) {
        is AndroidPreferenceStore -> store.putStringSetNative(key, value)
        else -> error("Unsupported settings store for string set import: ${store::class.simpleName}")
    }
}