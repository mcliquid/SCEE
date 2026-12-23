package de.westnordost.streetcomplete.quests.surface_colour

import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.Relation
import de.westnordost.streetcomplete.osm.surface.Surface
import de.westnordost.streetcomplete.osm.surface.applyTo
import de.westnordost.streetcomplete.osm.surface_colour.CYCLEWAY_PART_SURFACE_COLOUR_KEY
import de.westnordost.streetcomplete.osm.surface_colour.SURFACE_COLOUR_KEY
import de.westnordost.streetcomplete.osm.surface_colour.CyclewaySurfaceColourKind
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColour
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.resolveCyclewaySurfaceColourTargetForNode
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
        assertEquals(viaMapData, single, "isApplicableTo and getApplicableElements must agree for way ${tags["highway"]}")
        return single == true
    }

    private fun applicableNode(tags: Map<String, String>, others: List<Element> = emptyList()): Boolean {
        val n = node(1, tags = tags)
        return quest.getApplicableElements(TestMapDataWithGeometry(listOf(n) + others))
            .any { it is de.westnordost.streetcomplete.data.osm.mapdata.Node && it.id == n.id }
    }

    private fun answer(colour: SurfaceColour) = SurfaceColourAnswer.of(colour)

    private val cyclewayCrossing = mapOf("highway" to "cycleway", "cycleway" to "crossing")
    private val footCrossingNode = mapOf("highway" to "crossing")
    private val crossingWay = mapOf("highway" to "crossing")

    //region metadata

    @Test fun `is disabled by default`() {
        assertEquals(Res.string.default_disabled_msg_ee, quest.defaultDisabledMessage)
    }

    //endregion

    //region positive applicability

    @Test fun `positive crossing nodes`() {
        val bases = listOf(
            footCrossingNode,
            footCrossingNode + ("bicycle" to "no"),
            footCrossingNode + ("bicycle" to "yes"),
            footCrossingNode + ("bicycle" to "designated"),
            footCrossingNode + ("bicycle" to "official"),
            mapOf("highway" to "traffic_signals", "crossing" to "traffic_signals"),
        )
        for (base in bases) assertTrue(applicableNode(base), base.toString())
    }

    @Test fun `positive crossing ways`() {
        assertTrue(applicableWay(crossingWay))
        assertTrue(applicableWay(cyclewayCrossing))
        assertTrue(applicableWay(mapOf("highway" to "path", "path" to "crossing")))
        assertTrue(applicableWay(mapOf("highway" to "footway", "footway" to "crossing")))
        assertTrue(applicableWay(mapOf("highway" to "footway", "footway" to "crossing", "bicycle" to "no")))
        assertTrue(applicableWay(mapOf("highway" to "footway", "footway" to "crossing", "bicycle" to "designated")))
    }

    @Test fun `positive optional tags on crossings`() {
        val extras = listOf(
            mapOf<String, String>(),
            mapOf("surface" to "asphalt"),
            mapOf("surface" to "paving_stones"),
            mapOf("crossing:markings" to "no"),
            mapOf("crossing:markings:colour" to "white"),
            mapOf("bicycle" to "no"),
            mapOf("access" to "private"),
        )
        for (extra in extras) {
            assertTrue(applicableWay(cyclewayCrossing + extra), extra.toString())
            assertTrue(applicableNode(footCrossingNode + extra), extra.toString())
        }
        assertTrue(applicableNode(footCrossingNode + mapOf("access" to "private", "foot" to "designated")))
    }

    //endregion

    //region negative applicability

    @Test fun `not applicable outside crossings`() {
        val notCrossings = listOf(
            mapOf("highway" to "cycleway", "surface" to "asphalt"),
            mapOf("highway" to "footway", "surface" to "asphalt"),
            mapOf("highway" to "path", "bicycle" to "designated", "surface" to "asphalt"),
            mapOf("highway" to "path", "bicycle" to "designated", "foot" to "designated", "segregated" to "no"),
            mapOf("highway" to "path", "bicycle" to "designated", "foot" to "designated", "segregated" to "yes"),
            mapOf("highway" to "residential", "cycleway:right" to "lane"),
            mapOf("highway" to "traffic_signals"),
        )
        for (tags in notCrossings) assertFalse(applicableWay(tags))
    }

    @Test fun `not applicable excluded crossing states`() {
        for (crossing in listOf("no", "unmarked", "informal")) {
            assertFalse(applicableWay(cyclewayCrossing + ("crossing" to crossing)))
            assertFalse(applicableWay(cyclewayCrossing + ("crossing" to crossing) + ("crossing:markings" to "no")))
            assertFalse(applicableNode(footCrossingNode + ("crossing" to crossing)))
        }
    }

    @Test fun `not applicable area indoor conveying and unpaved surface`() {
        assertFalse(applicableWay(cyclewayCrossing + ("area" to "yes")))
        assertFalse(applicableWay(cyclewayCrossing + ("indoor" to "yes")))
        assertFalse(applicableWay(cyclewayCrossing + ("conveying" to "forward")))
        assertFalse(applicableWay(cyclewayCrossing + ("surface" to "gravel")))
        assertFalse(applicableWay(cyclewayCrossing + ("surface" to "ground")))
    }

    @Test fun `not applicable to relations`() {
        val r = Relation(1, emptyList(), cyclewayCrossing)
        assertEquals(false, quest.isApplicableTo(r))
    }

  //endregion

    //region existing colour tags

    @Test fun `not applicable when surface colour already tagged`() {
        for (key in listOf("surface:colour", "surface:color", "colour", "color")) {
            assertFalse(applicableWay(cyclewayCrossing + (key to "red")))
            assertFalse(applicableWay(cyclewayCrossing + (key to "none")))
        }
    }

    @Test fun `not applicable when cycleway part colour already tagged on segregated crossing`() {
        val segregated = mapOf(
            "highway" to "path", "path" to "crossing", "bicycle" to "designated",
            "foot" to "designated", "segregated" to "yes", "surface" to "asphalt",
        )
        for (key in listOf("cycleway:surface:colour", "cycleway:surface:color", "cycleway:colour", "cycleway:color")) {
            assertFalse(applicableWay(segregated + (key to "red")))
        }
    }

    @Test fun `footway surface colour does not block segregated cycle part`() {
        val segregated = mapOf(
            "highway" to "path", "path" to "crossing", "bicycle" to "designated",
            "foot" to "designated", "segregated" to "yes", "surface" to "asphalt",
        )
        assertTrue(applicableWay(segregated + ("footway:surface:colour" to "grey")))
    }

    @Test fun `general surface colour blocks segregated cycle part survey`() {
        val segregated = mapOf(
            "highway" to "path", "path" to "crossing", "bicycle" to "designated",
            "foot" to "designated", "segregated" to "yes",
        )
        assertFalse(applicableWay(segregated + ("surface:colour" to "red")))
    }

    @Test fun `cycleway part colour blocks non segregated crossing`() {
        assertFalse(applicableWay(cyclewayCrossing + ("cycleway:surface:colour" to "red")))
        assertFalse(applicableWay(cyclewayCrossing + ("cycleway:colour" to "red")))
    }

    @Test fun `footway part colour blocks general surface target`() {
        assertFalse(applicableWay(cyclewayCrossing + ("footway:surface:colour" to "grey")))
        assertFalse(applicableWay(cyclewayCrossing + ("footway:colour" to "grey")))
    }

    @Test fun `markings colour without surface colour remains applicable`() {
        assertTrue(applicableWay(cyclewayCrossing + mapOf(
            "crossing:markings" to "lines", "crossing:markings:colour" to "white",
        )))
    }

    //endregion

    //region target keys and tagging

    @Test fun `target tag selection for shared path crossing`() {
        assertEquals("surface:colour",
            resolveCyclewaySurfaceColourTargetForWay(mapOf(
                "highway" to "path", "path" to "crossing", "foot" to "designated", "segregated" to "no",
            ))!!.key)
        assertEquals(CyclewaySurfaceColourKind.SHARED_PATH,
            resolveCyclewaySurfaceColourTargetForWay(mapOf(
                "highway" to "path", "path" to "crossing", "foot" to "designated", "segregated" to "no",
            ))!!.kind)
        assertEquals("surface:colour",
            resolveCyclewaySurfaceColourTargetForNode(footCrossingNode + ("segregated" to "yes"))!!.key)
    }

    @Test fun `segregated cycle part target requires designated foot and bicycle access`() {
        data class Case(val tags: Map<String, String>, val key: String)
        val cases = listOf(
            Case(cyclewayCrossing + ("segregated" to "yes"), SURFACE_COLOUR_KEY),
            Case(cyclewayCrossing + ("segregated" to "yes") + ("foot" to "yes"), SURFACE_COLOUR_KEY),
            Case(cyclewayCrossing + ("segregated" to "yes") + ("foot" to "designated"), CYCLEWAY_PART_SURFACE_COLOUR_KEY),
            Case(
                mapOf("highway" to "path", "path" to "crossing", "segregated" to "yes", "bicycle" to "yes"),
                SURFACE_COLOUR_KEY,
            ),
            Case(
                mapOf(
                    "highway" to "path", "path" to "crossing", "segregated" to "yes",
                    "foot" to "designated", "bicycle" to "designated",
                ),
                CYCLEWAY_PART_SURFACE_COLOUR_KEY,
            ),
            Case(
                mapOf("highway" to "footway", "footway" to "crossing", "segregated" to "yes", "bicycle" to "yes"),
                SURFACE_COLOUR_KEY,
            ),
            Case(
                mapOf("highway" to "footway", "footway" to "crossing", "segregated" to "yes", "bicycle" to "designated"),
                CYCLEWAY_PART_SURFACE_COLOUR_KEY,
            ),
            Case(
                mapOf(
                    "highway" to "path", "path" to "crossing", "segregated" to "yes",
                    "foot" to "designated", "bicycle" to "no",
                ),
                SURFACE_COLOUR_KEY,
            ),
        )
        for ((tags, expectedKey) in cases) {
            assertEquals(expectedKey, resolveCyclewaySurfaceColourTargetForWay(tags)?.key, tags.toString())
        }
    }

    @Test fun `writes surface colour on crossings`() {
        assertEquals(cyclewayCrossing + ("surface:colour" to "none"), quest.answeredTags(answer(SurfaceColour.NONE), cyclewayCrossing))
        assertEquals(cyclewayCrossing + ("surface:colour" to "red"), quest.answeredTags(answer(SurfaceColour.RED), cyclewayCrossing))
        assertEquals(footCrossingNode + ("surface:colour" to "red"),
            quest.answeredTags(answer(SurfaceColour.RED), footCrossingNode))
    }

    @Test fun `segregated crossing writes cycle part colour only`() {
        val tags = mapOf(
            "highway" to "path", "path" to "crossing", "bicycle" to "designated",
            "foot" to "designated", "segregated" to "yes", "surface" to "paving_stones",
        )
        assertEquals(tags + ("cycleway:surface:colour" to "red"), quest.answeredTags(answer(SurfaceColour.RED), tags))
    }

    @Test fun `crossing keeps markings colour`() {
        val tags = cyclewayCrossing + mapOf("crossing:markings:colour" to "white")
        assertEquals(tags + ("surface:colour" to "red"), quest.answeredTags(answer(SurfaceColour.RED), tags))
    }

    @Test fun `custom colour is written normalized`() {
        val custom = de.westnordost.streetcomplete.osm.surface_colour.normalizeOtherSurfaceColourInput("Dark Red")!!
        assertEquals("darkred", quest.answeredTags(custom, cyclewayCrossing)["surface:colour"])
    }

    @Test fun `fails to apply when not eligible or colour conflicts`() {
        assertFailsWith<IllegalArgumentException> {
            quest.answeredTags(answer(SurfaceColour.RED), cyclewayCrossing + ("surface:colour" to "green"))
        }
        assertFailsWith<IllegalArgumentException> {
            quest.answeredTags(answer(SurfaceColour.RED), mapOf("highway" to "cycleway", "surface" to "asphalt"))
        }
    }

    //endregion

    //region map context deduplication

    @Test fun `standalone crossing node is asked`() {
        assertTrue(applicableNode(footCrossingNode))
        assertNull(quest.isApplicableTo(node(1, tags = footCrossingNode)))
    }

    @Test fun `crossing node on non crossing parent way stays asked`() {
        val crossing = footCrossingNode
        val road = way(3, listOf(1, 4), mapOf("highway" to "residential"))
        assertTrue(applicableNode(crossing, listOf(road, node(4))))
    }

    @Test fun `crossing node suppressed when part of crossing way`() {
        val cases = listOf(
            cyclewayCrossing,
            mapOf("highway" to "footway", "footway" to "crossing"),
            mapOf("highway" to "path", "path" to "crossing"),
            crossingWay,
        )
        val crossingNode = footCrossingNode + ("bicycle" to "designated")
        for (wayTags in cases) {
            val crossingWayEl = way(2, listOf(1, 3), wayTags)
            assertFalse(applicableNode(crossingNode, listOf(crossingWayEl, node(3))), wayTags.toString())
            assertTrue(applicableWay(wayTags))
        }
    }

    @Test fun `independent crossings do not suppress each other`() {
        val node1 = footCrossingNode
        val node2Tags = footCrossingNode
        val way1 = way(10, listOf(20, 21), cyclewayCrossing)
        val way2 = way(11, listOf(30, 31), mapOf("highway" to "footway", "footway" to "crossing"))
        assertTrue(applicableNode(node1, listOf(way2, node(30), node(31))))
        assertTrue(applicableNode(node2Tags, listOf(way1, node(20), node(21))))
    }

    @Test fun `coloured crossing way suppresses its node`() {
        val coloured = cyclewayCrossing + ("surface:colour" to "red")
        val crossingWayEl = way(2, listOf(1, 3), coloured)
        assertFalse(applicableWay(coloured))
        assertFalse(applicableNode(footCrossingNode, listOf(crossingWayEl, node(3))))
    }

    //endregion

    @Test fun `titles depend on crossing kind`() {
        assertEquals(Res.string.quest_surfaceColour_title,
            surfaceColourTitle(resolveCyclewaySurfaceColourTargetForWay(cyclewayCrossing)!!))
        assertEquals(Res.string.quest_surfaceColour_shared_title,
            surfaceColourTitle(resolveCyclewaySurfaceColourTargetForWay(mapOf(
                "highway" to "path", "path" to "crossing", "foot" to "designated", "segregated" to "no",
            ))!!))
        assertEquals(Res.string.quest_surfaceColour_segregated_crossing_title,
            surfaceColourTitle(resolveCyclewaySurfaceColourTargetForWay(mapOf(
                "highway" to "cycleway", "cycleway" to "crossing", "foot" to "designated", "segregated" to "yes",
            ))!!))
    }

    @Test fun `answering closes the quest`() {
        val tags = cyclewayCrossing
        assertFalse(applicableWay(quest.answeredTags(answer(SurfaceColour.NONE), tags)))
    }

    @Test fun `changing unpaved surface on answered crossing reopens quest`() {
        val answered = quest.answeredTags(answer(SurfaceColour.RED), cyclewayCrossing + ("surface" to "asphalt"))
        val builder = StringMapChangesBuilder(answered)
        Surface.GRAVEL.applyTo(builder)
        val changed = answered.toMutableMap().also { builder.create().applyTo(it) }
        assertNull(changed["surface:colour"])
        assertFalse(applicableWay(changed))
    }
}