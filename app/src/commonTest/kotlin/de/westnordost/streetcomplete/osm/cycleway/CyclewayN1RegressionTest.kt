package de.westnordost.streetcomplete.osm.cycleway

import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.osm.Sides
import de.westnordost.streetcomplete.osm.cycleway.Cycleway.TRACK
import de.westnordost.streetcomplete.osm.oneway.Direction.FORWARD
import kotlin.test.Test
import kotlin.test.assertEquals

/** N1: unanswered separate/no sides keep cycleway oneway tags. */
class CyclewayN1RegressionTest {

    @Test fun unansweredSeparateOnewayNoPreservedWhenOnlyRightAnsweredRv() {
        val original = mapOf(
            "highway" to "residential",
            "cycleway:left" to "separate",
            "cycleway:left:oneway" to "no",
            "cycleway:right" to "track",
        )
        val tags = StringMapChangesBuilder(original)
        Sides(null, CyclewayAndDirection(TRACK, FORWARD)).applyTo(tags, false)
        assertEquals("no", tags["cycleway:left:oneway"])
        assertEquals("separate", tags["cycleway:left"])
    }

    @Test fun unansweredSeparateOnewayNoPreservedWhenOnlyRightAnsweredLv() {
        val original = mapOf(
            "highway" to "residential",
            "cycleway:left" to "separate",
            "cycleway:left:oneway" to "no",
            "cycleway:right" to "track",
        )
        val tags = StringMapChangesBuilder(original)
        Sides(null, CyclewayAndDirection(TRACK, FORWARD)).applyTo(tags, isLeftHandTraffic = true)
        assertEquals("no", tags["cycleway:left:oneway"])
    }

    @Test fun answeredNoneStillRemovesOnewayM1() {
        val original = mapOf(
            "highway" to "residential",
            "cycleway:both" to "track",
            "cycleway:both:oneway" to "yes",
        )
        val tags = StringMapChangesBuilder(original)
        Sides(null, CyclewayAndDirection(Cycleway.NONE, FORWARD)).applyTo(tags, false)
        assertEquals("no", tags["cycleway:right"])
        kotlin.test.assertNull(tags["cycleway:right:oneway"])
    }

    @Test fun partialOverlaySecondIdenticalAnswerIsIdempotent() {
        val original = mapOf(
            "highway" to "residential",
            "cycleway:both" to "track",
            "cycleway:both:oneway" to "yes",
        )
        val first = StringMapChangesBuilder(original)
        val answer = Sides(null, CyclewayAndDirection(TRACK, FORWARD))
        answer.applyTo(first, false)
        val second = StringMapChangesBuilder(first.toMap())
        answer.applyTo(second, false)
        assertEquals(first.toMap().filterKeys { !it.startsWith("check_date") }, second.toMap().filterKeys { !it.startsWith("check_date") })
    }
}