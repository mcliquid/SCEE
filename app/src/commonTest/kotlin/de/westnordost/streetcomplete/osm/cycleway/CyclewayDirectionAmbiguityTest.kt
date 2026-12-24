package de.westnordost.streetcomplete.osm.cycleway

import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.osm.Sides
import de.westnordost.streetcomplete.osm.cycleway.Cycleway.TRACK
import de.westnordost.streetcomplete.osm.oneway.Direction
import de.westnordost.streetcomplete.osm.oneway.Direction.BACKWARD
import de.westnordost.streetcomplete.osm.oneway.Direction.BOTH
import de.westnordost.streetcomplete.osm.oneway.Direction.FORWARD
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CyclewayDirectionAmbiguityTest {

    @Test fun `parse cycleway oneway tag values`() {
        assertEquals(FORWARD, parseCyclewayOnewayTag("yes"))
        assertEquals(FORWARD, parseCyclewayOnewayTag("1"))
        assertEquals(FORWARD, parseCyclewayOnewayTag("true"))
        assertEquals(BACKWARD, parseCyclewayOnewayTag("-1"))
        assertEquals(BOTH, parseCyclewayOnewayTag("no"))
        assertNull(parseCyclewayOnewayTag("yes/no [5]"))
    }

    @Test fun `ambiguous direction on two-way road with bare oneway yes`() {
        val tags = mapOf("cycleway" to "track", "cycleway:oneway" to "yes")
        val sides = parseCyclewaySides(tags, false)!!
        assertTrue(isCyclewayDirectionAmbiguous(tags, false, sides.left, false))
        assertFalse(isCyclewayDirectionAmbiguous(tags, true, sides.right, false))
        val form = sides.withoutAmbiguousDirections(tags, false)
        assertNull(form.left)
        assertEquals(sides.right, form.right)
    }

    @Test fun `side-specific oneway overrides ambiguous bare tag`() {
        val tags = mapOf(
            "cycleway:left" to "track",
            "cycleway:left:oneway" to "-1",
            "cycleway:oneway" to "yes",
        )
        val sides = parseCyclewaySides(tags, false)!!
        assertFalse(isCyclewayDirectionAmbiguous(tags, false, sides.left, false))
    }

    @Test fun `confirming two-way track with bare oneway yes writes separate directions`() {
        val original = mapOf("highway" to "residential", "cycleway" to "track", "cycleway:oneway" to "yes")
        val tags = StringMapChangesBuilder(original)
        cycleway(TRACK to BACKWARD, TRACK to FORWARD).applyTo(tags, false)
        assertEquals("track", tags["cycleway:both"])
        assertEquals("-1", tags["cycleway:left:oneway"])
        assertEquals("yes", tags["cycleway:right:oneway"])
        assertNull(tags["cycleway:both:oneway"])
        assertNull(tags["cycleway"])
    }

    @Test fun `overlay one-sided answer keeps ambiguous oneway on other side`() {
        val original = mapOf(
            "highway" to "residential",
            "cycleway" to "track",
            "cycleway:oneway" to "yes",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(null, TRACK to FORWARD).applyTo(tags, false)
        assertEquals("yes", tags["cycleway:oneway"])
        assertEquals("yes", tags["cycleway:right:oneway"])
        assertNull(tags["cycleway:left:oneway"])
    }

    @Test fun `overlay one-sided answer with both oneway yes keeps shared oneway`() {
        val original = mapOf(
            "highway" to "residential",
            "cycleway:both" to "track",
            "cycleway:both:oneway" to "yes",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(null, TRACK to FORWARD).applyTo(tags, false)
        assertEquals("yes", tags["cycleway:both:oneway"])
        assertNull(tags["cycleway:left:oneway"])
    }

    @Test fun `oneway road with bare oneway no does not add oneway bicycle no`() {
        val original = mapOf("highway" to "residential", "oneway" to "yes", "cycleway" to "track", "cycleway:oneway" to "no")
        val tags = StringMapChangesBuilder(original)
        cycleway(TRACK to FORWARD, null).applyTo(tags, false)
        assertNull(tags["oneway:bicycle"])
    }

    private fun cycleway(left: Pair<Cycleway, Direction>?, right: Pair<Cycleway, Direction>?) =
        Sides(
            left?.let { CyclewayAndDirection(it.first, it.second) },
            right?.let { CyclewayAndDirection(it.first, it.second) },
        )
}