package de.westnordost.streetcomplete.osm.cycleway

import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.osm.Sides
import de.westnordost.streetcomplete.osm.cycleway.Cycleway.TRACK
import de.westnordost.streetcomplete.osm.oneway.Direction.BACKWARD
import de.westnordost.streetcomplete.osm.oneway.Direction.FORWARD
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Coverage for review matrix Paket 3 ambiguity recognition and core write paths. */
class CyclewayAmbiguityMatrixTest {

    @Test fun matrix_01_bare_oneway_yes_right_default_left_ambiguous_rv() {
        val tags = mapOf("cycleway" to "track", "cycleway:oneway" to "yes")
        val sides = parseCyclewaySides(tags, false)!!
        assertTrue(isCyclewayDirectionAmbiguous(tags, false, sides.left, false))
        assertFalse(isCyclewayDirectionAmbiguous(tags, true, sides.right, false))
    }

    @Test fun matrix_01_lv_bare_oneway_yes() {
        val tags = mapOf("cycleway" to "track", "cycleway:oneway" to "yes")
        val sides = parseCyclewaySides(tags, isLeftHandTraffic = true)!!
        assertTrue(isCyclewayDirectionAmbiguous(tags, true, sides.right, true))
        assertFalse(isCyclewayDirectionAmbiguous(tags, false, sides.left, true))
    }

    @Test fun matrix_02_bare_oneway_minus_one() {
        val tags = mapOf("cycleway" to "track", "cycleway:oneway" to "-1")
        val sides = parseCyclewaySides(tags, false)!!
        assertFalse(isCyclewayDirectionAmbiguous(tags, false, sides.left, false))
        assertTrue(isCyclewayDirectionAmbiguous(tags, true, sides.right, false))
    }

    @Test fun matrix_03_bare_oneway_no_two_way() {
        val tags = mapOf("cycleway" to "track", "cycleway:oneway" to "no")
        val sides = parseCyclewaySides(tags, false)!!
        assertTrue(isCyclewayDirectionAmbiguous(tags, false, sides.left, false))
        assertTrue(isCyclewayDirectionAmbiguous(tags, true, sides.right, false))
    }

    @Test fun matrix_04_both_oneway_yes() {
        val tags = mapOf("cycleway:both" to "track", "cycleway:both:oneway" to "yes")
        val sides = parseCyclewaySides(tags, false)!!
        assertTrue(isCyclewayDirectionAmbiguous(tags, false, sides.left, false))
        assertFalse(isCyclewayDirectionAmbiguous(tags, true, sides.right, false))
    }

    @Test fun matrix_15_confirm_both_usual_directions_writes_side_oneways() {
        val tags = StringMapChangesBuilder(mapOf("highway" to "residential", "cycleway" to "track", "cycleway:oneway" to "yes"))
        Sides(
            CyclewayAndDirection(TRACK, BACKWARD),
            CyclewayAndDirection(TRACK, FORWARD),
        ).applyTo(tags, false)
        assertEquals("-1", tags["cycleway:left:oneway"])
        assertEquals("yes", tags["cycleway:right:oneway"])
        assertNull(tags["cycleway:both:oneway"])
    }

    @Test fun matrix_21_overlay_both_oneway_yes_only_right() {
        val original = mapOf("highway" to "residential", "cycleway:both" to "track", "cycleway:both:oneway" to "yes")
        val tags = StringMapChangesBuilder(original)
        Sides(null, CyclewayAndDirection(TRACK, FORWARD)).applyTo(tags, false)
        assertEquals("yes", tags["cycleway:both:oneway"])
        assertNull(tags["cycleway:left:oneway"])
        assertEquals("yes", tags["cycleway:right:oneway"])
    }

    @Test fun matrix_34_both_surface_check_date_stays_on_both() {
        val tags = StringMapChangesBuilder(
            mapOf(
                "highway" to "residential",
                "cycleway:both" to "track",
                "cycleway:both:surface" to "asphalt",
                "check_date:cycleway:both:surface" to "2020-01-01",
            ),
        )
        Sides(
            CyclewayAndDirection(TRACK, BACKWARD),
            CyclewayAndDirection(TRACK, FORWARD),
        ).applyTo(tags, false)
        assertEquals("asphalt", tags["cycleway:both:surface"])
        assertEquals("2020-01-01", tags["check_date:cycleway:both:surface"])
    }
}