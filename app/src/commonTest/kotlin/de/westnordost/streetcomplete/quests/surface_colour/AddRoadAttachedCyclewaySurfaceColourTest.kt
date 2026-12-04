package de.westnordost.streetcomplete.quests.surface_colour

import de.westnordost.streetcomplete.osm.surface_colour.RoadCyclewaySurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.RoadSide
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColour
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.resolveRoadCyclewaySurfaceColourParts
import de.westnordost.streetcomplete.quests.contract.answeredTags
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.testutils.TestMapDataWithGeometry
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.way
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AddRoadAttachedCyclewaySurfaceColourTest {

    private val quest = AddRoadAttachedCyclewaySurfaceColour()

    private fun applicable(tags: Map<String, String>): Boolean {
        val w = way(1, listOf(1, 2), tags)
        val viaMapData = quest.getApplicableElements(TestMapDataWithGeometry(listOf(w, node(1), node(2)))).any { it.id == w.id }
        assertEquals(viaMapData, quest.isApplicableTo(w), "isApplicableTo and getApplicableElements must agree")
        return viaMapData
    }

    private fun answer(left: SurfaceColour? = null, right: SurfaceColour? = null) =
        RoadCyclewaySurfaceColourAnswer(left?.let(SurfaceColourAnswer::of), right?.let(SurfaceColourAnswer::of))

    private val road = mapOf("highway" to "residential", "surface" to "asphalt")
    private val rightLane = road + ("cycleway:right" to "lane")
    private val leftLane = road + ("cycleway:left" to "lane")
    private val bothLanes = road + ("cycleway:both" to "lane")

    @Test fun `is disabled by default and uses own icon`() {
        assertEquals(Res.string.default_disabled_msg_ee, quest.defaultDisabledMessage)
        assertEquals(Res.drawable.quest_surface_colour, quest.icon)
    }

    //region applicability

    @Test fun `applicable to roads with cycle lanes or tracks on one or both sides`() {
        assertTrue(applicable(rightLane))
        assertTrue(applicable(leftLane))
        assertTrue(applicable(bothLanes))
        assertTrue(applicable(road + ("cycleway:right" to "track")))
        assertTrue(applicable(road + mapOf("cycleway:left" to "track", "cycleway:right" to "lane")))
        assertTrue(applicable(road + mapOf("cycleway:left" to "lane", "cycleway:right" to "separate")))
    }

    @Test fun `applicable to bare cycleway tag on two-way road`() {
        assertTrue(applicable(road + ("cycleway" to "lane")))
    }

    @Test fun `not applicable to bare cycleway tag on oneway road, side would be ambiguous`() {
        assertFalse(applicable(road + mapOf("cycleway" to "lane", "oneway" to "yes")))
        assertTrue(applicable(road + mapOf("cycleway:right" to "lane", "oneway" to "yes")))
    }

    @Test fun `not applicable to roads without coloured cycle infrastructure`() {
        assertFalse(applicable(road))
        assertFalse(applicable(road + ("cycleway:both" to "no")))
        assertFalse(applicable(road + ("cycleway:right" to "shared_lane")))
        assertFalse(applicable(road + ("cycleway:right" to "separate")))
        assertFalse(applicable(road + ("cycleway:right" to "share_busway")))
        assertFalse(applicable(road + ("cycleway:right" to "shoulder")))
    }

    @Test fun `not applicable to tracks shared with pedestrians`() {
        assertFalse(applicable(road + mapOf("cycleway:right" to "track", "cycleway:right:segregated" to "no")))
    }

    @Test fun `not applicable to unsuitable roads`() {
        assertFalse(applicable(rightLane + ("highway" to "motorway")))
        assertFalse(applicable(rightLane + ("highway" to "cycleway")))
        assertFalse(applicable(rightLane + ("bicycle" to "no")))
        assertFalse(applicable(rightLane + ("area" to "yes")))
        assertFalse(applicable(rightLane + ("cycleway:lanes" to "|lane")))
    }

    @Test fun `not applicable to contradictory cycleway tagging`() {
        assertFalse(applicable(road + mapOf("cycleway:both" to "lane", "cycleway:left" to "track")))
        assertFalse(applicable(road + mapOf("cycleway" to "track", "cycleway:right" to "lane")))
    }

    @Test fun `not applicable if colour of all sides is known`() {
        assertFalse(applicable(rightLane + ("cycleway:right:surface:colour" to "red")))
        assertFalse(applicable(rightLane + ("cycleway:right:surface:colour" to "none")))
        assertFalse(applicable(bothLanes + ("cycleway:both:surface:colour" to "green")))
        assertFalse(applicable(bothLanes + ("cycleway:surface:colour" to "red")))
        assertFalse(applicable(bothLanes + mapOf("cycleway:left:surface:colour" to "red", "cycleway:right:surface:colour" to "none")))
        // unusual values are left alone
        assertFalse(applicable(rightLane + ("cycleway:right:surface:colour" to "ochre")))
        // competing spellings count as answered
        assertFalse(applicable(rightLane + ("cycleway:right:colour" to "red")))
        assertFalse(applicable(rightLane + ("cycleway:colour" to "red")))
    }

    @Test fun `applicable if only one of two sides has a colour`() {
        assertTrue(applicable(bothLanes + ("cycleway:left:surface:colour" to "red")))
    }

    @Test fun `not applicable if colour tags contradict each other`() {
        assertFalse(applicable(bothLanes + mapOf("cycleway:both:surface:colour" to "red", "cycleway:left:surface:colour" to "green")))
    }

    @Test fun `road surface colour does not answer the question for the cycle lane`() {
        assertTrue(applicable(rightLane + ("surface:colour" to "none")))
    }

    @Test fun `parts`() {
        val parts = resolveRoadCyclewaySurfaceColourParts(road + mapOf(
            "cycleway:left" to "track", "cycleway:right" to "lane", "cycleway:left:surface:colour" to "red"
        ))
        assertEquals(listOf(RoadSide.LEFT, RoadSide.RIGHT), parts.map { it.side })
        assertEquals(listOf("track", "lane"), parts.map { it.infrastructure })
        assertEquals(listOf(false, true), parts.map { it.needsSurvey })
    }

    //endregion

    //region tagging

    @Test fun `right lane`() {
        assertEquals(
            rightLane + ("cycleway:right:surface:colour" to "red"),
            quest.answeredTags(answer(right = SurfaceColour.RED), rightLane),
        )
    }

    @Test fun `left lane`() {
        assertEquals(
            leftLane + ("cycleway:left:surface:colour" to "green"),
            quest.answeredTags(answer(left = SurfaceColour.GREEN), leftLane),
        )
    }

    @Test fun `right lane without colour gets none`() {
        assertEquals(
            rightLane + ("cycleway:right:surface:colour" to "none"),
            quest.answeredTags(answer(right = SurfaceColour.NONE), rightLane),
        )
    }

    @Test fun `same colour on both sides is combined`() {
        assertEquals(
            bothLanes + ("cycleway:both:surface:colour" to "red"),
            quest.answeredTags(answer(SurfaceColour.RED, SurfaceColour.RED), bothLanes),
        )
    }

    @Test fun `different colours on both sides are kept separately`() {
        assertEquals(
            bothLanes + mapOf("cycleway:left:surface:colour" to "red", "cycleway:right:surface:colour" to "none"),
            quest.answeredTags(answer(SurfaceColour.RED, SurfaceColour.NONE), bothLanes),
        )
    }

    @Test fun `answering only one of two sides`() {
        val after = quest.answeredTags(answer(left = SurfaceColour.RED), bothLanes)
        assertEquals(bothLanes + ("cycleway:left:surface:colour" to "red"), after)
        assertTrue(applicable(after))
    }

    @Test fun `answering the remaining side with the same colour combines both`() {
        val tags = bothLanes + ("cycleway:left:surface:colour" to "red")
        assertEquals(
            bothLanes + ("cycleway:both:surface:colour" to "red"),
            quest.answeredTags(answer(right = SurfaceColour.RED), tags),
        )
    }

    @Test fun `answering the remaining side with another colour keeps the existing one`() {
        val tags = bothLanes + ("cycleway:left:surface:colour" to "red")
        assertEquals(
            tags + ("cycleway:right:surface:colour" to "none"),
            quest.answeredTags(answer(right = SurfaceColour.NONE), tags),
        )
    }

    @Test fun `same colour is not combined into both if only one side has a lane`() {
        val tags = road + mapOf("cycleway:left" to "no", "cycleway:right" to "lane", "cycleway:left:surface:colour" to "red")
        assertEquals(
            tags + ("cycleway:right:surface:colour" to "red"),
            quest.answeredTags(answer(right = SurfaceColour.RED), tags),
        )
    }

    @Test fun `bare cycleway lane on two-way road`() {
        val tags = road + ("cycleway" to "lane")
        assertEquals(
            tags + ("cycleway:both:surface:colour" to "green"),
            quest.answeredTags(answer(SurfaceColour.GREEN, SurfaceColour.GREEN), tags),
        )
    }

    @Test fun `never colours the whole road and leaves other tags untouched`() {
        val tags = rightLane + mapOf(
            "cycleway:right:lane" to "exclusive", "cycleway:right:surface" to "asphalt", "oneway" to "yes",
            "oneway:bicycle" to "no", "bicycle" to "yes", "smoothness" to "good", "access" to "yes",
        )
        val after = quest.answeredTags(answer(right = SurfaceColour.RED), tags)
        assertEquals(tags + ("cycleway:right:surface:colour" to "red"), after)
        assertFalse("surface:colour" in after)
    }

    @Test fun `custom colour`() {
        assertEquals(
            "#c84747",
            quest.answeredTags(RoadCyclewaySurfaceColourAnswer(right = SurfaceColourAnswer("#c84747")), rightLane)["cycleway:right:surface:colour"],
        )
    }

    @Test fun `fails if answering a side without lane or with known colour`() {
        assertFailsWith<IllegalArgumentException> { quest.answeredTags(answer(left = SurfaceColour.RED), rightLane) }
        assertFailsWith<IllegalArgumentException> {
            quest.answeredTags(answer(left = SurfaceColour.RED), bothLanes + ("cycleway:left:surface:colour" to "green"))
        }
        assertFailsWith<IllegalArgumentException> { quest.answeredTags(answer(), rightLane) }
    }

    @Test fun `answering both sides closes the quest and is idempotent`() {
        val after = quest.answeredTags(answer(SurfaceColour.RED, SurfaceColour.NONE), bothLanes)
        assertFalse(applicable(after))
    }

    //endregion
}
