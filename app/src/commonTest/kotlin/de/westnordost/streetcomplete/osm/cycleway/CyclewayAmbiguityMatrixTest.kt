package de.westnordost.streetcomplete.osm.cycleway

import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.osm.Sides
import de.westnordost.streetcomplete.osm.cycleway.Cycleway.*
import de.westnordost.streetcomplete.osm.oneway.Direction
import de.westnordost.streetcomplete.osm.oneway.Direction.BACKWARD
import de.westnordost.streetcomplete.osm.oneway.Direction.BOTH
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

    @Test fun matrix_02_bare_oneway_minus_one_rv() = assertOnewayMinusOne(false)

    @Test fun matrix_02_bare_oneway_minus_one_lv() = assertOnewayMinusOne(true)

    private fun assertOnewayMinusOne(lht: Boolean) {
        val tags = mapOf("cycleway" to "track", "cycleway:oneway" to "-1")
        val sides = parseCyclewaySides(tags, lht)!!
        if (lht) {
            assertTrue(isCyclewayDirectionAmbiguous(tags, false, sides.left, lht))
            assertFalse(isCyclewayDirectionAmbiguous(tags, true, sides.right, lht))
        } else {
            assertFalse(isCyclewayDirectionAmbiguous(tags, false, sides.left, lht))
            assertTrue(isCyclewayDirectionAmbiguous(tags, true, sides.right, lht))
        }
    }

    @Test fun matrix_03_bare_oneway_no_rv() = assertBareOnewayNo(false)

    @Test fun matrix_03_bare_oneway_no_lv() = assertBareOnewayNo(true)

    private fun assertBareOnewayNo(lht: Boolean) {
        val tags = mapOf("cycleway" to "track", "cycleway:oneway" to "no")
        val sides = parseCyclewaySides(tags, lht)!!
        assertTrue(isCyclewayDirectionAmbiguous(tags, false, sides.left, lht))
        assertTrue(isCyclewayDirectionAmbiguous(tags, true, sides.right, lht))
    }

    @Test fun matrix_04_both_oneway_yes_rv() = assertBothOneway("yes", false, leftAmbiguous = true, rightAmbiguous = false)

    @Test fun matrix_04_both_oneway_yes_lv() = assertBothOneway("yes", true, leftAmbiguous = false, rightAmbiguous = true)

    @Test fun matrix_04_both_oneway_minus_one_rv() = assertBothOneway("-1", false, leftAmbiguous = false, rightAmbiguous = true)

    @Test fun matrix_04_both_oneway_minus_one_lv() = assertBothOneway("-1", true, leftAmbiguous = true, rightAmbiguous = false)

    @Test fun matrix_04_both_oneway_no_is_explicit_both_directions() {
        for (lht in listOf(false, true)) {
            val tags = mapOf("cycleway:both" to "track", "cycleway:both:oneway" to "no")
            val sides = parseCyclewaySides(tags, lht)!!
            assertFalse(isCyclewayDirectionAmbiguous(tags, false, sides.left, lht))
            assertFalse(isCyclewayDirectionAmbiguous(tags, true, sides.right, lht))
        }
    }

    private fun assertBothOneway(oneway: String, lht: Boolean, leftAmbiguous: Boolean, rightAmbiguous: Boolean) {
        val tags = mapOf("cycleway:both" to "track", "cycleway:both:oneway" to oneway)
        val sides = parseCyclewaySides(tags, lht)!!
        assertEquals(leftAmbiguous, isCyclewayDirectionAmbiguous(tags, false, sides.left, lht))
        assertEquals(rightAmbiguous, isCyclewayDirectionAmbiguous(tags, true, sides.right, lht))
    }

    @Test fun matrix_05_left_track_right_no_rv() {
        val tags = mapOf("cycleway:left" to "track", "cycleway:right" to "no", "cycleway:oneway" to "yes")
        val sides = parseCyclewaySides(tags, false)!!
        assertTrue(isCyclewayDirectionAmbiguous(tags, false, sides.left, false))
    }

    @Test fun matrix_06_right_track_left_no_rv() {
        val tags = mapOf("cycleway:right" to "track", "cycleway:left" to "no", "cycleway:oneway" to "yes")
        val sides = parseCyclewaySides(tags, false)!!
        assertFalse(isCyclewayDirectionAmbiguous(tags, true, sides.right, false))
    }

    @Test fun matrix_07_explicit_side_oneway_not_ambiguous() {
        val tags = mapOf("cycleway:left" to "track", "cycleway:left:oneway" to "-1", "cycleway:oneway" to "yes")
        val sides = parseCyclewaySides(tags, false)!!
        assertFalse(isCyclewayDirectionAmbiguous(tags, false, sides.left, false))
        assertNull(parseCyclewayOnewayTag("yes/no [5]"))
    }

    @Test fun matrix_09_bare_yes_with_left_oneway_minus_one_rv() {
        val tags = mapOf("cycleway:left" to "track", "cycleway:left:oneway" to "-1", "cycleway:oneway" to "yes")
        val sides = parseCyclewaySides(tags, false)!!
        assertFalse(isCyclewayDirectionAmbiguous(tags, false, sides.left, false))
    }

    @Test fun matrix_09_bare_yes_with_left_oneway_minus_one_lv() {
        val tags = mapOf("cycleway:right" to "track", "cycleway:right:oneway" to "yes", "cycleway:oneway" to "yes")
        val sides = parseCyclewaySides(tags, true)!!
        assertFalse(isCyclewayDirectionAmbiguous(tags, true, sides.right, true))
    }

    @Test fun matrix_10_both_separate_direction_not_required() {
        val tags = mapOf("cycleway:both" to "separate", "cycleway:both:oneway" to "yes")
        val sides = parseCyclewaySides(tags, false)!!
        assertFalse(isCyclewayDirectionAmbiguous(tags, false, sides.left, false))
        assertFalse(isCyclewayDirectionAmbiguous(tags, true, sides.right, false))
    }

    @Test fun matrix_11_oneway_road_bare_oneway_yes_rv() {
        val tags = mapOf("oneway" to "yes", "cycleway" to "track", "cycleway:oneway" to "yes")
        val sides = parseCyclewaySides(tags, false)!!
        assertFalse(isCyclewayDirectionAmbiguous(tags, true, sides.right, false))
    }

    @Test fun matrix_12_oneway_minus_one_bare_oneway_minus_one() {
        val tags = mapOf("oneway" to "-1", "cycleway" to "track", "cycleway:oneway" to "-1")
        val sides = parseCyclewaySides(tags, false)!!
        assertFalse(isCyclewayDirectionAmbiguous(tags, false, sides.left, false))
    }

    @Test fun matrix_13_roundabout_bare_oneway_yes_flow_side_not_ambiguous() {
        val tags = mapOf("junction" to "roundabout", "cycleway" to "track", "cycleway:oneway" to "yes")
        val sides = parseCyclewaySides(tags, false)!!
        assertFalse(isCyclewayDirectionAmbiguous(tags, true, sides.right, false))
    }

    @Test fun matrix_14_circular_without_oneway_bare_oneway_yes() {
        val tags = mapOf("junction" to "circular", "cycleway" to "track", "cycleway:oneway" to "yes")
        val sides = parseCyclewaySides(tags, false)!!
        assertTrue(isCyclewayDirectionAmbiguous(tags, false, sides.left, false))
    }

    @Test fun matrix_18_left_track_bare_oneway_yes_left_ambiguous_rv() {
        val tags = mapOf("cycleway:left" to "track", "cycleway:oneway" to "yes")
        val sides = parseCyclewaySides(tags, false)!!
        assertTrue(isCyclewayDirectionAmbiguous(tags, false, sides.left, false))
    }

    @Test fun matrix_19_oneway_road_both_track_confirmed_writes_flow_side_oneway() {
        val tags = StringMapChangesBuilder(
            mapOf("highway" to "residential", "oneway" to "yes", "cycleway:both" to "track", "cycleway:both:oneway" to "yes"),
        )
        Sides(
            CyclewayAndDirection(TRACK, FORWARD),
            CyclewayAndDirection(TRACK, FORWARD),
        ).applyTo(tags, false)
        assertEquals("yes", tags["cycleway:right:oneway"] ?: tags["cycleway:both:oneway"])
    }

    @Test fun matrix_20_oneway_bare_oneway_no_answer_right_no_oneway_bicycle() {
        val tags = StringMapChangesBuilder(
            mapOf("highway" to "residential", "oneway" to "yes", "cycleway" to "track", "cycleway:oneway" to "no"),
        )
        Sides(null, CyclewayAndDirection(TRACK, FORWARD)).applyTo(tags, false)
        assertNull(tags["oneway:bicycle"])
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