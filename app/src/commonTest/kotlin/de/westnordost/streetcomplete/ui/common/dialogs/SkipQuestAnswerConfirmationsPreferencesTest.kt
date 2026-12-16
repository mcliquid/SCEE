package de.westnordost.streetcomplete.ui.common.dialogs

import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.testutils.SnapshotMapSettings
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SkipQuestAnswerConfirmationsPreferencesTest {

    @Test fun `default is false when preference absent`() {
        val prefs = Preferences(SnapshotMapSettings())
        assertFalse(prefs.skipQuestAnswerConfirmations)
        assertFalse(prefs.shouldSkipQuestAnswerConfirmations())
    }

    @Test fun `persists across new Preferences instance on same store`() {
        val store = SnapshotMapSettings()
        Preferences(store).skipQuestAnswerConfirmations = true
        assertTrue(Preferences(store).skipQuestAnswerConfirmations)
        assertTrue(Preferences(store).getBoolean(Prefs.SKIP_QUEST_ANSWER_CONFIRMATIONS, false))
    }
}