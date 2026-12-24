package de.westnordost.streetcomplete.osm.cycleway

import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.osm.Sides
import de.westnordost.streetcomplete.osm.cycleway.Cycleway.NONE
import de.westnordost.streetcomplete.osm.cycleway.Cycleway.TRACK
import de.westnordost.streetcomplete.osm.oneway.Direction.BACKWARD
import de.westnordost.streetcomplete.osm.oneway.Direction.FORWARD
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Regression tests for independent PR #87 review findings H1 and M1–M4. */
class CyclewayPr87RegressionTest {

    @Test fun `H1 overlay with both oneway yes only right answered`() {
        val original = mapOf(
            "highway" to "residential",
            "cycleway:both" to "track",
            "cycleway:both:oneway" to "yes",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(null, TRACK to FORWARD).applyTo(tags, false)
        assertEquals("yes", tags["cycleway:both:oneway"])
        assertEquals("yes", tags["cycleway:right:oneway"])
        assertNull(tags["cycleway:left:oneway"])
    }

    @Test fun `H1 LV overlay both oneway yes only left answered`() {
        val original = mapOf(
            "highway" to "residential",
            "cycleway:both" to "track",
            "cycleway:both:oneway" to "yes",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(TRACK to FORWARD, null).applyTo(tags, isLeftHandTraffic = true)
        assertEquals("yes", tags["cycleway:both:oneway"])
        assertEquals("yes", tags["cycleway:left:oneway"])
        assertNull(tags["cycleway:right:oneway"])
    }

    @Test fun `M1 none on answered side removes orphaned oneway`() {
        val original = mapOf(
            "highway" to "residential",
            "cycleway:both" to "track",
            "cycleway:both:oneway" to "yes",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(null, NONE to FORWARD).applyTo(tags, false)
        assertEquals("no", tags["cycleway:right"])
        assertNull(tags["cycleway:right:oneway"])
    }

    @Test fun `M2 unanswered side keeps unknown oneway value`() {
        val original = mapOf(
            "highway" to "residential",
            "cycleway:both" to "track",
            "cycleway:left:oneway" to "reversible",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(null, TRACK to FORWARD).applyTo(tags, false)
        assertEquals("reversible", tags["cycleway:left:oneway"])
        assertEquals("yes", tags["cycleway:right:oneway"])
    }

    @Test fun `M3 two tracks with bare oneway no are ambiguous on both sides`() {
        val tags = mapOf(
            "cycleway:left" to "track",
            "cycleway:right" to "track",
            "cycleway:oneway" to "no",
        )
        val sides = parseCyclewaySides(tags, false)!!
        assertTrue(isCyclewayDirectionAmbiguous(tags, false, sides.left, false))
        assertTrue(isCyclewayDirectionAmbiguous(tags, true, sides.right, false))
    }

    @Test fun `M4 unequal check dates prevent merge to both`() {
        val original = mapOf(
            "highway" to "residential",
            "cycleway" to "track",
            "cycleway:surface" to "asphalt",
            "cycleway:left:surface" to "asphalt",
            "check_date:cycleway:left:surface" to "2020-01-01",
            "cycleway:right:surface" to "asphalt",
            "check_date:cycleway:right:surface" to "2024-01-01",
        )
        val tags = StringMapChangesBuilder(original)
        sides(TRACK, TRACK).applyTo(tags, false)
        assertNull(tags["cycleway:both:surface"])
        assertEquals("2020-01-01", tags["check_date:cycleway:left:surface"])
        assertEquals("2024-01-01", tags["check_date:cycleway:right:surface"])
    }

    @Test fun `M4 both surface check date merged when values confirmed unchanged`() {
        val original = mapOf(
            "highway" to "residential",
            "cycleway:both" to "track",
            "cycleway:both:surface" to "asphalt",
            "check_date:cycleway:both:surface" to "2020-01-01",
        )
        val tags = StringMapChangesBuilder(original)
        sides(TRACK, TRACK).applyTo(tags, false)
        assertEquals("asphalt", tags["cycleway:both:surface"])
        assertEquals("2020-01-01", tags["check_date:cycleway:both:surface"])
    }

    @Test fun `L1 opposite track on oneway still adds oneway bicycle no`() {
        val original = mapOf(
            "highway" to "residential",
            "oneway" to "yes",
            "cycleway" to "opposite_track",
            "cycleway:oneway" to "no",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(TRACK to FORWARD, null).applyTo(tags, false)
        assertEquals("no", tags["oneway:bicycle"])
    }

    private fun cycleway(left: Pair<Cycleway, de.westnordost.streetcomplete.osm.oneway.Direction>?, right: Pair<Cycleway, de.westnordost.streetcomplete.osm.oneway.Direction>?) =
        Sides(
            left?.let { CyclewayAndDirection(it.first, it.second) },
            right?.let { CyclewayAndDirection(it.first, it.second) },
        )

    private fun sides(left: Cycleway, right: Cycleway) =
        Sides(
            CyclewayAndDirection(left, BACKWARD),
            CyclewayAndDirection(right, FORWARD),
        )
}