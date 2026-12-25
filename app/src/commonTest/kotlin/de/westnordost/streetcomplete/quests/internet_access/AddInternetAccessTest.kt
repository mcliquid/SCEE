package de.westnordost.streetcomplete.quests.internet_access

import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryAdd
import de.westnordost.streetcomplete.osm.nowAsCheckDateString
import de.westnordost.streetcomplete.quests.answerAppliedTo
import de.westnordost.streetcomplete.quests.contract.answeredTags
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AddInternetAccessTest {
    private lateinit var questType: AddInternetAccess
    private val visitorCentre = mapOf("tourism" to "information", "information" to "visitor_centre", "name" to "X")

    @BeforeTest fun setUp() {
        Prefs.preferences = inMemoryPrefs()
        questType = AddInternetAccess()
    }

    @Test fun `applicable to visitor centre`() {
        assertTrue(questType.isApplicableTo(node(tags = visitorCentre)))
        assertTrue(questType.isApplicableTo(node(tags = visitorCentre + ("internet_access" to "yes"))))
    }

    @Test fun `not applicable to answered or private visitor centre`() {
        assertFalse(questType.isApplicableTo(node(tags = visitorCentre + ("internet_access" to "wlan"))))
        assertFalse(questType.isApplicableTo(node(tags = visitorCentre + ("access" to "private"))))
    }

    @Test fun `not applicable to other information`() {
        for (value in listOf("board", "map", "guidepost", "terminal")) {
            assertFalse(questType.isApplicableTo(node(tags = mapOf("tourism" to "information", "information" to value))), value)
        }
        assertFalse(questType.isApplicableTo(node(tags = mapOf("information" to "visitor_centre"))))
    }

    @Test fun `previously supported places stay applicable`() {
        for (tags in listOf(
            mapOf("tourism" to "information", "information" to "office"),
            mapOf("tourism" to "guest_house"), mapOf("amenity" to "library"), mapOf("leisure" to "marina"),
        )) {
            assertTrue(questType.isApplicableTo(node(tags = tags)), "$tags")
        }
    }

    @Test fun `answering for a visitor centre only adds internet access and silences the quest`() {
        assertTrue(questType.isApplicableTo(node(tags = visitorCentre)))
        assertEquals(
            setOf(
                StringMapEntryAdd("internet_access", "wlan"),
                StringMapEntryAdd("check_date:internet_access", nowAsCheckDateString())
            ),
            questType.answerAppliedTo(setOf(InternetAccess.WIFI), visitorCentre)
        )
        for (answer in InternetAccess.entries) {
            val after = questType.answeredTags(setOf(answer), visitorCentre)
            assertFalse(questType.isApplicableTo(node(tags = after)), "$answer")
        }
    }
}
