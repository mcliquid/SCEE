package de.westnordost.streetcomplete.osm.cycleway

import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.osm.Sides
import de.westnordost.streetcomplete.osm.cycleway.Cycleway.TRACK
import de.westnordost.streetcomplete.osm.oneway.Direction.BACKWARD
import de.westnordost.streetcomplete.osm.oneway.Direction.FORWARD
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CyclewayBareSubtagMigrationTest {

    @Test fun `bare surface moves to both sides when both tracks confirmed`() {
        val original = mapOf(
            "cycleway" to "track",
            "cycleway:surface" to "asphalt",
            "check_date:cycleway:surface" to "2020-01-01",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(TRACK, TRACK).applyTo(tags, false)
        assertNull(tags["cycleway:surface"])
        assertEquals("asphalt", tags["cycleway:both:surface"])
        assertEquals("2020-01-01", tags["check_date:cycleway:both:surface"])
    }

    @Test fun `bare surface stays when one side is separate`() {
        val original = mapOf("cycleway" to "track", "cycleway:surface" to "asphalt")
        val tags = StringMapChangesBuilder(original)
        cycleway(TRACK, Cycleway.SEPARATE).applyTo(tags, false)
        assertEquals("asphalt", tags["cycleway:surface"])
    }

    @Test fun `bare surface removed only when both sides are no`() {
        val original = mapOf("cycleway" to "track", "cycleway:surface" to "asphalt")
        val tags = StringMapChangesBuilder(original)
        cycleway(Cycleway.NONE, Cycleway.NONE).applyTo(tags, false)
        assertNull(tags["cycleway:surface"])
    }

    @Test fun `existing side surface is not overwritten`() {
        val original = mapOf(
            "cycleway" to "track",
            "cycleway:surface" to "asphalt",
            "cycleway:right:surface" to "sett",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(TRACK, TRACK).applyTo(tags, false)
        assertEquals("sett", tags["cycleway:right:surface"])
        assertEquals("asphalt", tags["cycleway:left:surface"])
    }

    @Test fun `both width migrates to single side when other side is no`() {
        val original = mapOf(
            "cycleway" to "track",
            "cycleway:width" to "1.5",
            "cycleway:both:width" to "2",
            "source:cycleway:both:width" to "estimate",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(Cycleway.NONE to FORWARD, TRACK to FORWARD).applyTo(tags, false)
        assertNull(tags["cycleway:both:width"])
        assertNull(tags["cycleway:left:width"])
        assertEquals("2", tags["cycleway:right:width"])
    }

    @Test fun `width source on side is not overwritten by bare migration`() {
        val original = mapOf(
            "cycleway" to "track",
            "cycleway:width" to "1.5",
            "source:cycleway:width" to "laser",
            "source:cycleway:right:width" to "band",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(Cycleway.NONE to FORWARD, TRACK to FORWARD).applyTo(tags, false)
        assertEquals("band", tags["source:cycleway:right:width"])
    }

    @Test fun `both width migration copies source to target side`() {
        val original = mapOf(
            "cycleway" to "track",
            "cycleway:width" to "1.5",
            "cycleway:both:width" to "2",
            "source:cycleway:both:width" to "estimate",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(Cycleway.NONE to FORWARD, TRACK to FORWARD).applyTo(tags, false)
        assertEquals("estimate", tags["source:cycleway:right:width"])
        assertNull(tags["source:cycleway:both:width"])
    }

    @Test fun `bare check date copied when side already has same subtag value`() {
        val original = mapOf(
            "cycleway" to "track",
            "cycleway:smoothness" to "good",
            "check_date:cycleway:smoothness" to "2020-01-01",
            "cycleway:right:smoothness" to "good",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(Cycleway.NONE to FORWARD, TRACK to FORWARD).applyTo(tags, false)
        assertNull(tags["cycleway:smoothness"])
        assertEquals("2020-01-01", tags["check_date:cycleway:right:smoothness"])
    }

    @Test fun `both width kept on lane side when only track side answered N2`() {
        val original = mapOf(
            "cycleway" to "track",
            "cycleway:width" to "1.5",
            "cycleway:both:width" to "2",
            "cycleway:left" to "lane",
            "cycleway:left:lane" to "exclusive",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(Cycleway.NONE to FORWARD, TRACK to FORWARD).applyTo(tags, false)
        assertEquals("2", tags["cycleway:left:width"])
        assertEquals("2", tags["cycleway:right:width"])
        assertNull(tags["cycleway:both:width"])
    }

    @Test fun `bare subtag removed when side already has same value`() {
        val original = mapOf(
            "cycleway" to "track",
            "cycleway:smoothness" to "good",
            "cycleway:right:smoothness" to "good",
        )
        val tags = StringMapChangesBuilder(original)
        cycleway(Cycleway.NONE to FORWARD, TRACK to FORWARD).applyTo(tags, false)
        assertNull(tags["cycleway:smoothness"])
        assertEquals("good", tags["cycleway:right:smoothness"])
    }

    @Test fun `second identical answer leaves non-check_date tags unchanged`() {
        val original = mapOf("cycleway" to "track", "cycleway:surface" to "asphalt")
        val tags = StringMapChangesBuilder(original)
        cycleway(TRACK, TRACK).applyTo(tags, false)
        val withoutDates = tags.toMap().filterKeys { !it.startsWith("check_date") }
        val tags2 = StringMapChangesBuilder(tags.toMap())
        cycleway(TRACK, TRACK).applyTo(tags2, false)
        assertEquals(withoutDates, tags2.toMap().filterKeys { !it.startsWith("check_date") })
    }

    private fun cycleway(left: Cycleway?, right: Cycleway?) =
        Sides(
            left?.let { CyclewayAndDirection(it, BACKWARD) },
            right?.let { CyclewayAndDirection(it, FORWARD) },
        )

    private fun cycleway(left: Pair<Cycleway, de.westnordost.streetcomplete.osm.oneway.Direction>?, right: Pair<Cycleway, de.westnordost.streetcomplete.osm.oneway.Direction>?) =
        Sides(
            left?.let { CyclewayAndDirection(it.first, it.second) },
            right?.let { CyclewayAndDirection(it.first, it.second) },
        )
}