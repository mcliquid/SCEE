package de.westnordost.streetcomplete.screens.settings

import de.westnordost.streetcomplete.data.preferences.Preferences

actual fun putImportedStringSet(prefs: Preferences, key: String, value: Set<String>) {
    // Desktop prefs are string-only; parsing accepts SCEE v63 sections without applying sets.
    require(value.isEmpty()) { "Non-empty string set import is not supported on desktop: $key" }
}