package de.westnordost.streetcomplete.quests.air_conditioning

import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.quests.contract.answeredTags
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AddAirConditioningTest {
    private lateinit var questType: AddAirConditioning
    private val visitorCentre = mapOf("tourism" to "information", "information" to "visitor_centre", "name" to "X")

    @BeforeTest fun setUp() {
        Prefs.preferences = inMemoryPrefs()
        questType = AddAirConditioning()
    }

    @Test fun `applicable to visitor centre`() {
        assertTrue(questType.isApplicableTo(node(tags = visitorCentre)))
    }

    @Test fun `not applicable to answered or private visitor centre`() {
        assertFalse(questType.isApplicableTo(node(tags = visitorCentre + ("air_conditioning" to "no"))))
        assertFalse(questType.isApplicableTo(node(tags = visitorCentre + ("access" to "private"))))
    }

    @Test fun `not applicable to other information`() {
        for (value in listOf("board", "map", "guidepost", "terminal")) {
            assertFalse(questType.isApplicableTo(node(tags = mapOf("tourism" to "information", "information" to value))), value)
        }
    }

    @Test fun `previously supported places stay applicable`() {
        for (tags in listOf(
            mapOf("tourism" to "information", "information" to "office"),
            mapOf("tourism" to "hotel"), mapOf("amenity" to "restaurant"), mapOf("shop" to "mall"),
        )) {
            assertTrue(questType.isApplicableTo(node(tags = tags)), "$tags")
        }
        assertFalse(questType.isApplicableTo(node(tags = mapOf("amenity" to "fast_food", "takeaway" to "only"))))
    }

    @Test fun `answering for a visitor centre only adds air conditioning and silences the quest`() {
        assertTrue(questType.isApplicableTo(node(tags = visitorCentre)))
        for ((answer, value) in listOf(true to "yes", false to "no")) {
            val after = questType.answeredTags(answer, visitorCentre)
            assertEquals(visitorCentre + ("air_conditioning" to value), after)
            assertFalse(questType.isApplicableTo(node(tags = after)))
        }
    }
}
