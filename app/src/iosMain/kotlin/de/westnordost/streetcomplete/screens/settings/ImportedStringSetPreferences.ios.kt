package de.westnordost.streetcomplete.screens.settings

import de.westnordost.streetcomplete.data.preferences.Preferences

actual fun putImportedStringSet(prefs: Preferences, key: String, value: Set<String>) {
    require(value.isEmpty()) { "Non-empty string set import is not supported on iOS: $key" }
}