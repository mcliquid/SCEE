package de.westnordost.streetcomplete.testutils

import de.westnordost.streetcomplete.data.messages.Message
import de.westnordost.streetcomplete.data.preferences.Preferences
import kotlin.reflect.KClass

/** Same read-modify-write as [de.westnordost.streetcomplete.screens.main.MainViewModelImpl.toggleDisableMessageType]. */
fun toggleDisableMessageType(prefs: Preferences, messageType: KClass<out Message>, disable: Boolean) {
    prefs.disabledMessageTypes = if (disable) {
        prefs.disabledMessageTypes + messageType
    } else {
        prefs.disabledMessageTypes - messageType
    }
}