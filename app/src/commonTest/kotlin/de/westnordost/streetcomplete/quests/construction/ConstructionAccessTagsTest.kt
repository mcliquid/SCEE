package de.westnordost.streetcomplete.quests.construction

import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.osm.accessKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConstructionAccessTagsTest {

    @Test fun `general access is reviewed`() {
        assertTrue(isConstructionAccessReviewKey("access"))
    }

    @Test fun `all transport mode keys of the access manager are reviewed`() {
        for (key in accessKeys) assertTrue(isConstructionAccessReviewKey(key), key)
    }

    @Test fun `transport mode specific keys are reviewed`() {
        for (key in listOf(
            "vehicle", "motor_vehicle", "motorcar", "motorcycle", "bicycle", "foot", "horse", "hgv",
            "goods", "bus", "psv", "taxi", "emergency", "agricultural", "forestry"
        )) {
            assertTrue(isConstructionAccessReviewKey(key), key)
        }
    }

    @Test fun `conditional keys are reviewed`() {
        for (key in listOf("access:conditional", "motor_vehicle:conditional", "bicycle:conditional")) {
            assertTrue(isConstructionAccessReviewKey(key), key)
        }
    }

    @Test fun `directional keys are reviewed`() {
        for (key in listOf(
            "access:forward", "access:backward", "motor_vehicle:forward", "motor_vehicle:backward",
            "bus:both_ways"
        )) {
            assertTrue(isConstructionAccessReviewKey(key), key)
        }
    }

    @Test fun `combined directional, lane and conditional keys are reviewed`() {
        for (key in listOf(
            "motor_vehicle:forward:conditional", "access:backward:conditional",
            "access:lanes", "bus:lanes:forward", "psv:lanes:backward:conditional",
        )) {
            assertTrue(isConstructionAccessReviewKey(key), key)
        }
    }

    @Test fun `temporary access keys are reviewed with the same suffix rules`() {
        for (key in listOf(
            "temporary:access",
            "temporary:vehicle",
            "temporary:motor_vehicle",
            "temporary:bicycle",
            "temporary:foot",
            "temporary:psv",
            "temporary:access:conditional",
            "temporary:motor_vehicle:forward:conditional",
            "temporary:bus:lanes:backward:conditional",
        )) {
            assertTrue(isConstructionAccessReviewKey(key), key)
        }
    }

    @Test fun `non-access temporary tags and namespaced temporary access are not reviewed`() {
        for (key in listOf(
            "temporary:maxspeed",
            "temporary:oneway",
            "temporary:surface",
            "temporary:highway",
            "source:temporary:access",
            "note:temporary:access",
            "check_date:temporary:access",
            "temporary:temporary:access",
            "temporary:",
        )) {
            assertFalse(isConstructionAccessReviewKey(key), key)
        }
    }

    @Test fun `unrelated tags are not reviewed`() {
        for (key in listOf(
            "highway", "construction", "oneway", "oneway:bicycle", "oneway:conditional", "maxspeed",
            "maxspeed:hgv", "maxweight", "maxheight", "maxwidth", "maxlength", "surface", "smoothness",
            "width", "lanes", "lanes:forward", "barrier", "motorroad", "toll", "name", "turn:lanes",
            "cycleway:both", "sidewalk", "source:access", "note:access", "check_date:access",
            "access:note", "hazmat:water", "bicycle:class", "foot:left", "construction:access",
            "disused:access", "proposed:access", "accessible", "access_", "foot_path", "busway", "",
        )) {
            assertFalse(isConstructionAccessReviewKey(key), key)
        }
    }

    @Test fun `malformed suffix combinations are not reviewed`() {
        for (key in listOf(
            "access:", "access::conditional", "access:conditional:conditional",
            "access:forward:backward", "motor_vehicle:forward:both_ways", "access:lanes:lanes",
            "temporary:access:forward:backward", "temporary:motor_vehicle:lanes:lanes",
        )) {
            assertFalse(isConstructionAccessReviewKey(key), key)
        }
    }

    @Test fun `review lists access, conditional and temporary access together`() {
        val tags = mapOf(
            "highway" to "construction",
            "access" to "no",
            "access:conditional" to "destination @ (Mo-Fr 08:00-17:00)",
            "temporary:access" to "no @ (2026 Apr 01 - 2027 Apr 01)",
            "surface" to "asphalt",
        )
        assertEquals(
            listOf(
                "access" to "no",
                "access:conditional" to "destination @ (Mo-Fr 08:00-17:00)",
                "temporary:access" to "no @ (2026 Apr 01 - 2027 Apr 01)",
            ),
            getConstructionAccessTagsToReview(tags)
        )
    }

    @Test fun `review lists osm way 851787155 access tags`() {
        val tags = mapOf(
            "access" to "no",
            "bicycle" to "yes",
            "construction" to "residential",
            "foot" to "yes",
            "highway" to "construction",
            "motor_vehicle" to "no",
            "name" to "Kaiserstraße",
            "old_ref" to "B 32",
            "smoothness" to "intermediate",
            "surface" to "asphalt",
            "temporary:access" to "no @ (2026 Apr 01 - 2027 Apr 01)",
        )
        assertEquals(
            listOf(
                "access" to "no",
                "bicycle" to "yes",
                "foot" to "yes",
                "motor_vehicle" to "no",
                "temporary:access" to "no @ (2026 Apr 01 - 2027 Apr 01)",
            ),
            getConstructionAccessTagsToReview(tags)
        )
    }

    @Test fun `removes only deselected temporary access tags with unchanged value`() {
        val tags = StringMapChangesBuilder(mapOf(
            "access" to "no",
            "temporary:access" to "no @ (2026 Apr 01 - 2027 Apr 01)",
        ))
        removeDeselectedAccessTags(tags, mapOf(
            "temporary:access" to "no @ (2026 Apr 01 - 2027 Apr 01)",
            "access" to "no",
        ))
        assertTrue(tags.toMap().isEmpty())
    }

    @Test fun `stale temporary access selection does not remove changed tag`() {
        val tags = StringMapChangesBuilder(mapOf(
            "access" to "no",
            "temporary:access" to "no @ (2027 Apr 01 - 2028 Apr 01)",
        ))
        removeDeselectedAccessTags(tags, mapOf(
            "temporary:access" to "no @ (2026 Apr 01 - 2027 Apr 01)",
        ))
        assertEquals(mapOf(
            "access" to "no",
            "temporary:access" to "no @ (2027 Apr 01 - 2028 Apr 01)",
        ), tags.toMap())
    }

    @Test fun `review lists all access tags incl explicit permissions sorted by key`() {
        val tags = mapOf(
            "highway" to "construction",
            "construction" to "residential",
            "foot" to "yes",
            "access" to "no",
            "motor_vehicle" to "destination",
            "bicycle" to "yes",
            "psv" to "designated",
            "oneway" to "yes",
            "maxspeed" to "30",
        )
        assertEquals(
            listOf(
                "access" to "no",
                "bicycle" to "yes",
                "foot" to "yes",
                "motor_vehicle" to "destination",
                "psv" to "designated",
            ),
            getConstructionAccessTagsToReview(tags)
        )
    }

    @Test fun `review lists conditional and directional tags`() {
        val tags = mapOf(
            "highway" to "construction",
            "access:conditional" to "no @ (Mo-Fr 08:00-17:00)",
            "motor_vehicle:backward" to "no",
            "motor_vehicle:forward:conditional" to "destination @ (22:00-06:00)",
        )
        assertEquals(
            listOf(
                "access:conditional" to "no @ (Mo-Fr 08:00-17:00)",
                "motor_vehicle:backward" to "no",
                "motor_vehicle:forward:conditional" to "destination @ (22:00-06:00)",
            ),
            getConstructionAccessTagsToReview(tags)
        )
    }

    @Test fun `review lists every key only once`() {
        val result = getConstructionAccessTagsToReview(mapOf("access" to "no", "foot" to "yes"))
        assertEquals(result.map { it.first }.distinct(), result.map { it.first })
    }

    @Test fun `review is empty without access tags`() {
        assertEquals(
            emptyList(),
            getConstructionAccessTagsToReview(mapOf("highway" to "construction", "oneway" to "yes"))
        )
    }

    @Test fun `removes only deselected access tags with unchanged value`() {
        val tags = StringMapChangesBuilder(mapOf(
            "access" to "no",
            "foot" to "yes",
            "bicycle" to "designated",
        ))
        removeDeselectedAccessTags(tags, mapOf(
            "access" to "no",
            // value changed since the selection was made -> keep
            "bicycle" to "yes",
            // not present anymore -> nothing to do
            "horse" to "no",
        ))
        assertEquals(mapOf("foot" to "yes", "bicycle" to "designated"), tags.toMap())
    }

    @Test fun `never removes tags that are not part of the access review`() {
        val tags = StringMapChangesBuilder(mapOf("oneway" to "yes", "maxspeed" to "30", "access" to "no"))
        removeDeselectedAccessTags(tags, mapOf("oneway" to "yes", "maxspeed" to "30"))
        assertEquals(mapOf("oneway" to "yes", "maxspeed" to "30", "access" to "no"), tags.toMap())
    }

    @Test fun `removes nothing when nothing was deselected`() {
        val tags = StringMapChangesBuilder(mapOf("access" to "no", "psv" to "designated"))
        removeDeselectedAccessTags(tags, emptyMap())
        assertTrue(tags.create().isEmpty())
    }
}
