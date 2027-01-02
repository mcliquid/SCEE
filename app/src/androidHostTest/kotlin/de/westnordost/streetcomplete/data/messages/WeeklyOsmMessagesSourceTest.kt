package de.westnordost.streetcomplete.data.messages

import android.app.Application
import android.content.Context
import de.westnordost.streetcomplete.BuildConfig
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.androidModule
import de.westnordost.streetcomplete.commonModule
import de.westnordost.streetcomplete.data.messages.Message.NewWeeklyOsm
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.data.preferences.QuestSelectionHintState
import de.westnordost.streetcomplete.data.user.achievements.UserLinksDao
import de.westnordost.streetcomplete.testutils.toggleDisableMessageType
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.mp.KoinPlatformTools
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WeeklyOsmMessagesSourceTest {

    private val preferencesField = Prefs::class.java.getDeclaredField("preferences").apply { isAccessible = true }
    private var previousPreferences: Any? = null

    @Before fun setup() {
        previousPreferences = preferencesField.get(Prefs)
        stopKoin()
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(context.packageName + "_preferences", Context.MODE_PRIVATE).edit().clear().commit()
        startKoin {
            androidContext(context)
            modules(androidModule, commonModule)
        }
        val koin = KoinPlatformTools.defaultContext().get()
        val prefs = koin.get<Preferences>()
        preferencesField.set(Prefs, prefs)
        koin.get<UserLinksDao>().add("weeklyosm")
        prefs.lastChangelogVersion = BuildConfig.VERSION_NAME
        prefs.questSelectionHintState = QuestSelectionHintState.SHOWN
        prefs.weeklyOsmLastPublishDate = LocalDate(2026, 12, 27)
        prefs.weeklyOsmLastNotifiedPublishDate = LocalDate(2026, 12, 20)
    }

    @After fun teardown() {
        preferencesField.set(Prefs, previousPreferences)
        stopKoin()
    }

    @Test fun unsubscribeSuppressesBadgeAndPopForNewEdition() = runBlocking {
        val koin = KoinPlatformTools.defaultContext().get()
        val prefs = koin.get<Preferences>()
        val messagesSource = koin.get<MessagesSource>()
        assertEquals(1, messagesSource.getNumberOfMessages())
        assertTrue(messagesSource.popNextMessage() is NewWeeklyOsm)
        toggleDisableMessageType(prefs, NewWeeklyOsm::class, disable = true)
        prefs.weeklyOsmLastPublishDate = LocalDate(2027, 1, 3)
        assertEquals(0, messagesSource.getNumberOfMessages())
        assertNull(messagesSource.popNextMessage())
    }
}