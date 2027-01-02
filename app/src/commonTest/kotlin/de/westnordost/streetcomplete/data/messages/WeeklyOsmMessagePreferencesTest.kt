package de.westnordost.streetcomplete.data.messages

import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.data.weeklyosm.WeeklyOsmApiClient
import de.westnordost.streetcomplete.data.weeklyosm.WeeklyOsmUpdater
import de.westnordost.streetcomplete.screens.settings.messages.MessageSelectionViewModelImpl
import de.westnordost.streetcomplete.testutils.SnapshotMapSettings
import de.westnordost.streetcomplete.testutils.toggleDisableMessageType
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WeeklyOsmMessagePreferencesTest {

    private fun sharedPrefs(): Pair<MutableMap<String, Any>, () -> Preferences> {
        val backing = mutableMapOf<String, Any>()
        val factory = { Preferences(SnapshotMapSettings(backing)) }
        return backing to factory
    }

    @Test fun unsubscribePersistsNewWeeklyOsmInDisabledMessageTypes() {
        val prefs = Preferences(SnapshotMapSettings())
        toggleDisableMessageType(prefs, Message.NewWeeklyOsm::class, disable = true)
        assertTrue(Message.NewWeeklyOsm::class in prefs.disabledMessageTypes)
        assertEquals("NewWeeklyOsm", prefs.prefs.getString("disabledMessageTypes", "missing"))
    }

    @Test fun unsubscribeSurvivesNewPreferencesInstanceOnSameStore() {
        val (backing, factory) = sharedPrefs()
        toggleDisableMessageType(factory(), Message.NewWeeklyOsm::class, disable = true)
        val reloaded = factory()
        assertTrue(Message.NewWeeklyOsm::class in reloaded.disabledMessageTypes)
        assertEquals("NewWeeklyOsm", backing["disabledMessageTypes"])
    }

    @Test fun unsubscribeSurvivesNewMessageSelectionViewModel() {
        val prefs = sharedPrefs().second()
        MessageSelectionViewModelImpl(prefs)
        toggleDisableMessageType(prefs, Message.NewWeeklyOsm::class, disable = true)
        val vm2 = MessageSelectionViewModelImpl(prefs)
        assertTrue(Message.NewWeeklyOsm::class in vm2.disabledMessageTypes.value)
    }

    @Test fun inFlightWeeklyOsmUpdaterDoesNotClearUnsubscribeFlag() = runTest {
        val prefs = Preferences(SnapshotMapSettings())
        prefs.weeklyOsmLastPublishDate = LocalDate(2026, 12, 20)
        prefs.weeklyOsmLastNotifiedPublishDate = LocalDate(2026, 12, 20)
        val gate = java.util.concurrent.CountDownLatch(1)
        val api = object : WeeklyOsmApiClient {
            override suspend fun getLastPublishDate(): kotlin.time.Instant? {
                gate.await()
                return LocalDate(2027, 1, 3).atStartOfDayIn(TimeZone.UTC)
            }
        }
        WeeklyOsmUpdater(api, prefs).update()
        toggleDisableMessageType(prefs, Message.NewWeeklyOsm::class, disable = true)
        gate.countDown()
        Thread.sleep(800)
        assertEquals(LocalDate(2027, 1, 3), prefs.weeklyOsmLastPublishDate)
        assertTrue(Message.NewWeeklyOsm::class in prefs.disabledMessageTypes)
    }

    @Test fun disablingAnotherMessageTypeKeepsWeeklyOsmUnsubscribed() {
        val prefs = Preferences(SnapshotMapSettings())
        toggleDisableMessageType(prefs, Message.NewWeeklyOsm::class, disable = true)
        toggleDisableMessageType(prefs, Message.NewAchievement::class, disable = true)
        assertEquals(
            setOf(Message.NewWeeklyOsm::class, Message.NewAchievement::class),
            prefs.disabledMessageTypes
        )
    }

    @Test fun resubscribeViaSettingsRemovesNewWeeklyOsmFromDisabled() {
        val prefs = Preferences(SnapshotMapSettings())
        val vm = MessageSelectionViewModelImpl(prefs)
        toggleDisableMessageType(prefs, Message.NewWeeklyOsm::class, disable = true)
        vm.toggleDisableMessageType(Message.NewWeeklyOsm::class, disable = false)
        assertTrue(Message.NewWeeklyOsm::class !in prefs.disabledMessageTypes)
        assertTrue(Message.NewWeeklyOsm::class !in vm.disabledMessageTypes.value)
    }

    @Test fun disabledMessageTypesRoundTripUsesMessageSimpleNames() {
        val prefs = Preferences(SnapshotMapSettings())
        prefs.disabledMessageTypes = setOf(
            Message.NewWeeklyOsm::class,
            Message.NewCalendarEvent::class,
        )
        assertEquals("NewWeeklyOsm;NewCalendarEvent", prefs.prefs.getString("disabledMessageTypes", ""))
        assertTrue(Message.NewWeeklyOsm::class in prefs.disabledMessageTypes)
    }

    @Test fun classFromSimpleNameRejectsWrongIdentifiers() {
        val prefs = Preferences(SnapshotMapSettings())
        prefs.prefs.putString("disabledMessageTypes", "NewWeeklyOsm;Message.NewWeeklyOsm;DoesNotExist")
        assertEquals(setOf(Message.NewWeeklyOsm::class), prefs.disabledMessageTypes)
    }

    @Test fun newWeeklyOsmSimpleNameMatchesPersistedIdentifier() {
        assertEquals("NewWeeklyOsm", Message.NewWeeklyOsm::class.simpleName)
        assertNotNull(Message.classFromSimpleName("NewWeeklyOsm"))
        assertEquals(Message.NewWeeklyOsm::class, Message.classFromSimpleName("NewWeeklyOsm"))
    }
}