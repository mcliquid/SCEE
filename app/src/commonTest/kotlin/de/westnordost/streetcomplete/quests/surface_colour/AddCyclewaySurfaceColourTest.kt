package de.westnordost.streetcomplete.quests.surface_colour

import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.osm.surface.Surface
import de.westnordost.streetcomplete.osm.surface.applyTo
import de.westnordost.streetcomplete.osm.surface_colour.CyclewaySurfaceColourKind
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColour
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.resolveCyclewaySurfaceColourTargetForWay
import de.westnordost.streetcomplete.quests.contract.answeredTags
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.testutils.TestMapDataWithGeometry
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.way
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AddCyclewaySurfaceColourTest {

    private val quest = AddCyclewaySurfaceColour()

    private fun applicableWay(tags: Map<String, String>): Boolean {
        val w = way(1, listOf(1, 2), tags)
        val viaMapData = quest.getApplicableElements(TestMapDataWithGeometry(listOf(w, node(1), node(2)))).any { it.id == w.id }
        val single = quest.isApplicableTo(w)
        assertEquals(viaMapData, single, "isApplicableTo and getApplicableElements must agree")
        return single == true
    }

    private fun applicableNode(tags: Map<String, String>, others: List<Element> = emptyList()): Boolean {
        val n = node(1, tags = tags)
        return quest.getApplicableElements(TestMapDataWithGeometry(listOf(n) + others))
            .any { it is de.westnordost.streetcomplete.data.osm.mapdata.Node && it.id == n.id }
    }

    private fun answer(colour: SurfaceColour) = SurfaceColourAnswer.of(colour)

    private val cycleway = mapOf("highway" to "cycleway", "surface" to "asphalt")
    private val cyclewayCrossing = mapOf("highway" to "cycleway", "cycleway" to "crossing")
    private val segregatedPath = mapOf(
        "highway" to "path", "bicycle" to "designated", "foot" to "designated",
        "segregated" to "yes", "surface" to "paving_stones",
    )
    private val sharedPath = mapOf(
        "highway" to "path", "bicycle" to "designated", "foot" to "designated",
        "segregated" to "no", "surface" to "asphalt",
    )

    //region quest metadata

    @Test fun `is disabled by default`() {
        assertEquals(Res.string.default_disabled_msg_ee, quest.defaultDisabledMessage)
    }

    @Test fun `uses own surface colour icon, not the crossing markings colour icon`() {
        assertEquals(Res.drawable.quest_surface_colour, quest.icon)
    }

    //endregion

    //region applicability: separate cycleways

    @Test fun `applicable to cycleway without colour`() {
        assertTrue(applicableWay(cycleway))
    }

    @Test fun `applicable to cycleway with other paved surfaces`() {
        for (surface in listOf("concrete", "paving_stones", "sett", "paved", "chipseal")) {
            assertTrue(applicableWay(cycleway + ("surface" to surface)), surface)
        }
    }

    @Test fun `not applicable to cycleway with unpaved or unknown surface`() {
        assertFalse(applicableWay(cycleway + ("surface" to "gravel")))
        assertFalse(applicableWay(cycleway + ("surface" to "ground")))
        assertFalse(applicableWay(cycleway - "surface"))
    }

    @Test fun `applicable to path designated for cyclists`() {
        assertTrue(applicableWay(mapOf("highway" to "path", "bicycle" to "designated", "surface" to "asphalt")))
    }

    @Test fun `not applicable to paths and footways not designated for cyclists`() {
        assertFalse(applicableWay(mapOf("highway" to "path", "bicycle" to "yes", "surface" to "asphalt")))
        assertFalse(applicableWay(mapOf("highway" to "footway", "bicycle" to "yes", "surface" to "asphalt")))
        assertFalse(applicableWay(mapOf("highway" to "footway", "surface" to "asphalt")))
    }

    @Test fun `not applicable to roads`() {
        assertFalse(applicableWay(mapOf("highway" to "residential", "surface" to "asphalt")))
        assertFalse(applicableWay(mapOf("highway" to "residential", "surface" to "asphalt", "cycleway:right" to "lane")))
    }

    @Test fun `not applicable to inaccessible cycleways`() {
        assertFalse(applicableWay(cycleway + ("bicycle" to "no")))
        assertFalse(applicableWay(cycleway + ("access" to "private")))
        assertFalse(applicableWay(cycleway + ("bicycle" to "dismount")))
        assertTrue(applicableWay(cycleway + ("access" to "no") + ("bicycle" to "designated")))
    }

    @Test fun `not applicable to areas, indoor, links and ways with sidewalks`() {
        assertFalse(applicableWay(cycleway + ("area" to "yes")))
        assertFalse(applicableWay(cycleway + ("indoor" to "yes")))
        assertFalse(applicableWay(cycleway + ("cycleway" to "link")))
        assertFalse(applicableWay(cycleway + ("sidewalk" to "right")))
        assertTrue(applicableWay(cycleway + ("sidewalk" to "no")))
    }

    @Test fun `not applicable if surface colour already tagged`() {
        assertFalse(applicableWay(cycleway + ("surface:colour" to "none")))
        assertFalse(applicableWay(cycleway + ("surface:colour" to "red")))
        // unusual / custom values are never overwritten
        assertFalse(applicableWay(cycleway + ("surface:colour" to "#988170")))
        assertFalse(applicableWay(cycleway + ("surface:colour" to "red;green")))
    }

    @Test fun `not applicable if a competing colour tag exists`() {
        assertFalse(applicableWay(cycleway + ("colour" to "red")))
        assertFalse(applicableWay(cycleway + ("surface:color" to "red")))
        assertFalse(applicableWay(cycleway + ("cycleway:surface:colour" to "red")))
        assertFalse(applicableWay(cycleway + ("cycleway:colour" to "red")))
    }

    //endregion

    //region applicability: crossings

    @Test fun `applicable to cycleway crossing way without surface`() {
        assertTrue(applicableWay(cyclewayCrossing))
    }

    @Test fun `applicable to cycleway crossing with white markings colour`() {
        assertTrue(applicableWay(cyclewayCrossing + mapOf(
            "crossing:markings" to "lines", "crossing:markings:colour" to "white"
        )))
    }

    @Test fun `applicable to path crossing designated for cyclists`() {
        assertTrue(applicableWay(mapOf("highway" to "path", "path" to "crossing", "bicycle" to "designated")))
    }

    @Test fun `not applicable to unmarked crossings or crossings with unpaved surface`() {
        assertFalse(applicableWay(cyclewayCrossing + ("crossing" to "unmarked")))
        assertFalse(applicableWay(cyclewayCrossing + ("crossing:markings" to "no")))
        assertFalse(applicableWay(cyclewayCrossing + ("surface" to "gravel")))
    }

    @Test fun `not applicable to crossing with colour`() {
        assertFalse(applicableWay(cyclewayCrossing + ("surface:colour" to "none")))
    }

    @Test fun `applicable to crossing node for cyclists not part of a crossing way`() {
        val crossing = mapOf("highway" to "crossing", "bicycle" to "designated", "crossing" to "traffic_signals")
        assertTrue(applicableNode(crossing))
        assertTrue(applicableNode(mapOf("highway" to "traffic_signals", "crossing" to "traffic_signals", "bicycle" to "yes")))
        // without map data, it is not known whether the node is part of a crossing way
        assertNull(quest.isApplicableTo(node(1, tags = crossing)))
    }

    @Test fun `crossing node is not asked if the crossing is mapped as way`() {
        val crossing = mapOf("highway" to "crossing", "bicycle" to "designated")
        val crossingWay = way(2, listOf(1, 3), cyclewayCrossing)
        assertFalse(applicableNode(crossing, listOf(crossingWay, node(3))))
        // but the road it is part of does not prevent it
        val road = way(3, listOf(1, 4), mapOf("highway" to "residential"))
        assertTrue(applicableNode(crossing, listOf(road, node(4))))
    }

    @Test fun `not applicable to crossing nodes not for cyclists, unmarked or with colour`() {
        assertFalse(applicableNode(mapOf("highway" to "crossing")))
        assertFalse(applicableNode(mapOf("highway" to "crossing", "bicycle" to "no")))
        assertFalse(applicableNode(mapOf("highway" to "crossing", "bicycle" to "yes", "crossing" to "unmarked")))
        assertFalse(applicableNode(mapOf("highway" to "crossing", "bicycle" to "yes", "surface:colour" to "red")))
        assertEquals(false, quest.isApplicableTo(node(1, tags = mapOf("highway" to "crossing"))))
    }

    //endregion

    //region applicability: shared and segregated paths

    @Test fun `applicable to shared not segregated foot and cycleway`() {
        assertTrue(applicableWay(sharedPath))
        assertTrue(applicableWay(mapOf("highway" to "footway", "bicycle" to "designated", "segregated" to "no", "surface" to "asphalt")))
    }

    @Test fun `applicable to segregated foot and cycleway`() {
        assertTrue(applicableWay(segregatedPath))
    }

    @Test fun `not applicable to shared foot and cycleway with unknown segregation`() {
        assertFalse(applicableWay(sharedPath - "segregated"))
        assertFalse(applicableWay(cyclewayCrossing + ("foot" to "designated")))
    }

    @Test fun `segregated path uses the surface of the cycle part`() {
        assertTrue(applicableWay(segregatedPath - "surface" + ("cycleway:surface" to "asphalt")))
        assertFalse(applicableWay(segregatedPath + ("cycleway:surface" to "gravel")))
    }

    @Test fun `segregated path not applicable if cycle part or whole surface colour is known`() {
        assertFalse(applicableWay(segregatedPath + ("cycleway:surface:colour" to "red")))
        assertFalse(applicableWay(segregatedPath + ("surface:colour" to "none")))
        // the colour of the footway part alone does not answer the question
        assertTrue(applicableWay(segregatedPath + ("footway:surface:colour" to "grey")))
    }

    @Test fun `target kinds`() {
        assertEquals(CyclewaySurfaceColourKind.CYCLEWAY, resolveCyclewaySurfaceColourTargetForWay(cycleway)?.kind)
        assertEquals(CyclewaySurfaceColourKind.SHARED_PATH, resolveCyclewaySurfaceColourTargetForWay(sharedPath)?.kind)
        assertEquals(CyclewaySurfaceColourKind.SEGREGATED_CYCLE_PART, resolveCyclewaySurfaceColourTargetForWay(segregatedPath)?.kind)
        assertEquals(true, resolveCyclewaySurfaceColourTargetForWay(cyclewayCrossing)?.isCrossing)
    }

    //endregion

    //region tagging

    @Test fun `none writes explicit none`() {
        assertEquals(cycleway + ("surface:colour" to "none"), quest.answeredTags(answer(SurfaceColour.NONE), cycleway))
    }

    @Test fun `red writes red`() {
        assertEquals(cycleway + ("surface:colour" to "red"), quest.answeredTags(answer(SurfaceColour.RED), cycleway))
    }

    @Test fun `all standard colours write their value`() {
        for (colour in SurfaceColour.entries) {
            assertEquals(colour.osmValue, quest.answeredTags(answer(colour), cycleway)["surface:colour"])
        }
    }

    @Test fun `custom colour is written normalized`() {
        val custom = de.westnordost.streetcomplete.osm.surface_colour.normalizeOtherSurfaceColourInput("Dark Red")!!
        assertEquals("darkred", quest.answeredTags(custom, cycleway)["surface:colour"])
    }

    @Test fun `crossing keeps markings colour and gets surface colour none`() {
        val tags = cyclewayCrossing + mapOf(
            "crossing" to "traffic_signals",
            "crossing:markings" to "lines",
            "crossing:markings:colour" to "white",
        )
        assertEquals(tags + ("surface:colour" to "none"), quest.answeredTags(answer(SurfaceColour.NONE), tags))
        assertEquals(tags + ("surface:colour" to "red"), quest.answeredTags(answer(SurfaceColour.RED), tags))
    }

    @Test fun `crossing node gets surface colour on the node only`() {
        val tags = mapOf("highway" to "crossing", "bicycle" to "designated", "crossing:markings:colour" to "white")
        assertEquals(tags + ("surface:colour" to "red"), quest.answeredTags(answer(SurfaceColour.RED), tags))
    }

    @Test fun `segregated path writes colour of cycle part only`() {
        assertEquals(
            segregatedPath + ("cycleway:surface:colour" to "red"),
            quest.answeredTags(answer(SurfaceColour.RED), segregatedPath),
        )
    }

    @Test fun `shared path writes colour of whole way`() {
        assertEquals(
            sharedPath + ("surface:colour" to "green"),
            quest.answeredTags(answer(SurfaceColour.GREEN), sharedPath),
        )
    }

    @Test fun `other tags are left unchanged`() {
        val tags = cycleway + mapOf(
            "smoothness" to "good", "bicycle" to "designated", "foot" to "no", "oneway" to "yes",
            "oneway:bicycle" to "yes", "access" to "no", "segregated" to "no", "width" to "2",
        )
        assertEquals(tags + ("surface:colour" to "blue"), quest.answeredTags(answer(SurfaceColour.BLUE), tags))
    }

    @Test fun `fails to apply to element that is not eligible`() {
        assertFailsWith<IllegalArgumentException> {
            quest.answeredTags(answer(SurfaceColour.RED), cycleway + ("surface:colour" to "green"))
        }
    }

    @Test fun `answering closes the quest`() {
        for (tags in listOf(cycleway, cyclewayCrossing, segregatedPath, sharedPath)) {
            assertFalse(applicableWay(quest.answeredTags(answer(SurfaceColour.NONE), tags)))
        }
    }

    @Test fun `changing the surface material removes the colour and makes the quest applicable again`() {
        val answered = quest.answeredTags(answer(SurfaceColour.RED), cycleway)
        val builder = StringMapChangesBuilder(answered)
        Surface.PAVING_STONES.applyTo(builder)
        val changed = answered.toMutableMap().also { builder.create().applyTo(it) }
        assertNull(changed["surface:colour"])
        assertTrue(applicableWay(changed))
    }

    @Test fun `refining a generic surface keeps the colour`() {
        val answered = quest.answeredTags(answer(SurfaceColour.RED), cycleway + ("surface" to "paved"))
        val builder = StringMapChangesBuilder(answered)
        Surface.ASPHALT.applyTo(builder)
        val changed = answered.toMutableMap().also { builder.create().applyTo(it) }
        assertEquals("red", changed["surface:colour"])
    }

    //endregion

    @Test fun `titles depend on the kind of way`() {
        assertEquals(Res.string.quest_surfaceColour_title, surfaceColourTitle(resolveCyclewaySurfaceColourTargetForWay(cycleway)!!))
        assertEquals(Res.string.quest_surfaceColour_crossing_title, surfaceColourTitle(resolveCyclewaySurfaceColourTargetForWay(cyclewayCrossing)!!))
        assertEquals(Res.string.quest_surfaceColour_shared_title, surfaceColourTitle(resolveCyclewaySurfaceColourTargetForWay(sharedPath)!!))
        assertEquals(Res.string.quest_surfaceColour_segregated_title, surfaceColourTitle(resolveCyclewaySurfaceColourTargetForWay(segregatedPath)!!))
    }
}
