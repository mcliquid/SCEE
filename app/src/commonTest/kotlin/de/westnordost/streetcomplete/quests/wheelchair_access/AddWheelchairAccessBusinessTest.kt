package de.westnordost.streetcomplete.quests.wheelchair_access

import de.westnordost.streetcomplete.quests.contract.answeredTags
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.rel
import de.westnordost.streetcomplete.testutils.way
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AddWheelchairAccessBusinessTest {
    private val questType = AddWheelchairAccessBusiness()

    @Test fun `applicable to event venues, baths, dance halls, dojos and social centres`() = assertAsked(
        "amenity" to "events_venue",
        "amenity" to "public_bath",
        "amenity" to "exhibition_centre",
        "amenity" to "dojo",
        "amenity" to "social_centre",
        "leisure" to "dance",
    )

    @Test fun `applicable to union and charity offices and confectioners`() = assertAsked(
        "office" to "union",
        "office" to "charity",
        "craft" to "confectionery",
    )

    private fun assertAsked(vararg places: Pair<String, String>) {
        for (place in places) {
            val tags = mapOf(place, "name" to "X", "opening_hours" to "24/7")
            assertTrue(questType.isApplicableTo(node(tags = tags)), "$place node")
            assertTrue(questType.isApplicableTo(way(tags = tags)), "$place way")
            assertTrue(questType.isApplicableTo(rel(tags = tags)), "$place relation")
            assertTrue(questType.isApplicableTo(node(tags = mapOf(place, "name:signed" to "no"))), "$place unnamed")

            assertFalse(questType.isApplicableTo(node(tags = mapOf(place))), "$place without name")
            assertFalse(questType.isApplicableTo(node(tags = tags + ("access" to "private"))), "$place private")
            assertFalse(questType.isApplicableTo(node(tags = tags + ("access" to "no"))), "$place no access")

            for (answer in WheelchairAccess.entries) {
                val after = questType.answeredTags(answer, tags)
                assertEquals(tags + ("wheelchair" to answer.osmValue), after, "$place $answer")
                assertFalse(questType.isApplicableTo(node(tags = after)), "$place $answer")
            }
        }
    }

    // not answerable on site, ambiguous for this form or deliberately left out
    @Test fun `not applicable to unsuitable places`() {
        for (place in listOf(
            "tourism" to "guest_house", "tourism" to "apartment", "amenity" to "boat_rental",
            "amenity" to "grave_yard", "leisure" to "playground",
            "leisure" to "marina", "office" to "foundation", "office" to "vacant",
            "shop" to "vacant", "craft" to "brewery",
        )) {
            assertFalse(questType.isApplicableTo(node(tags = mapOf(place, "name" to "X"))), "$place")
        }
    }

    @Test fun `previously supported places stay applicable`() {
        for (place in listOf(
            "shop" to "bakery", "amenity" to "arts_centre", "amenity" to "conference_centre", "amenity" to "stripclub",
            "leisure" to "stadium", "leisure" to "sauna", "tourism" to "hotel", "tourism" to "viewpoint",
            "office" to "association", "office" to "ngo", "office" to "adoption_agency", "office" to "therapist",
            "craft" to "boatbuilder", "craft" to "winery", "healthcare" to "birthing_centre",
        )) {
            assertTrue(questType.isApplicableTo(node(tags = mapOf(place, "name" to "X"))), "$place")
        }
    }
}
