package de.westnordost.streetcomplete.screens.settings

import de.westnordost.streetcomplete.data.preferences.Preferences

/** Platform store for SCEE ≤63.4 `string set settings` (native [SharedPreferences] sets on Android). */
internal expect fun putImportedStringSet(prefs: Preferences, key: String, value: Set<String>)