package de.westnordost.streetcomplete.data.messages

import android.app.Application
import android.content.Context
import de.westnordost.streetcomplete.data.preferences.AndroidPreferenceStore
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.testutils.toggleDisableMessageType
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WeeklyOsmMessagePreferencesAndroidTest {

    private lateinit var rawName: String

    @Before fun setup() {
        rawName = "weekly_osm_prefs_${System.nanoTime()}"
    }

    @After fun teardown() {
        RuntimeEnvironment.getApplication()
            .getSharedPreferences(rawName, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    private fun preferences(): Preferences {
        val raw = RuntimeEnvironment.getApplication().getSharedPreferences(rawName, Context.MODE_PRIVATE)
        return Preferences(AndroidPreferenceStore(raw))
    }

    @Test fun disabledMessageTypesSurvivesPreferencesRecreationOnSharedPreferences() {
        toggleDisableMessageType(preferences(), Message.NewWeeklyOsm::class, disable = true)
        val reloaded = preferences()
        assertTrue(Message.NewWeeklyOsm::class in reloaded.disabledMessageTypes)
        assertEquals(
            "NewWeeklyOsm",
            RuntimeEnvironment.getApplication()
                .getSharedPreferences(rawName, Context.MODE_PRIVATE)
                .getString("disabledMessageTypes", null),
        )
    }

    @Test fun weeklyOsmPublishDatesSurvivePreferencesRecreation() {
        preferences().prefs.putString("weeklyOsmLastPubDate", "2026-12-27")
        preferences().prefs.putString("weeklyOsmLastNotifiedPubDate", "2026-12-20")
        val reloaded = preferences()
        assertEquals("2026-12-27", reloaded.prefs.getStringOrNull("weeklyOsmLastPubDate"))
        assertEquals("2026-12-20", reloaded.prefs.getStringOrNull("weeklyOsmLastNotifiedPubDate"))
    }

    @Test fun newWeeklyOsmSimpleNameStableOnJvm() {
        assertEquals("NewWeeklyOsm", Message.NewWeeklyOsm::class.simpleName)
        assertTrue(Message::class.java.isAssignableFrom(Message.NewWeeklyOsm::class.java))
        assertEquals(Message.NewWeeklyOsm::class, Message.classFromSimpleName("NewWeeklyOsm"))
    }
}