package de.westnordost.streetcomplete.quests.contract

import de.westnordost.streetcomplete.quests.access_restriction.AgriculturalAccessSign
import de.westnordost.streetcomplete.quests.access_restriction.CheckAgriculturalAccess
import de.westnordost.streetcomplete.quests.seating.AddSeating
import de.westnordost.streetcomplete.quests.seating.Seating
import de.westnordost.streetcomplete.quests.barrier_opening.AddBarrierOpening
import de.westnordost.streetcomplete.quests.bicycle_bypass.AddBicycleBypass
import de.westnordost.streetcomplete.quests.fuel_type.AddFuelTypes
import de.westnordost.streetcomplete.quests.fuel_type.FuelType
import de.westnordost.streetcomplete.quests.surface_colour.AddCyclewaySurfaceColour
import de.westnordost.streetcomplete.quests.surface_colour.AddRoadAttachedCyclewaySurfaceColour
import de.westnordost.streetcomplete.osm.surface_colour.RoadCyclewaySurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColour
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColourAnswer
import de.westnordost.streetcomplete.quests.barrier_opening.BarrierWidth
import de.westnordost.streetcomplete.quests.width.WidthAnswer
import de.westnordost.streetcomplete.osm.length.Length
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.testutils.TestMapDataWithGeometry
import de.westnordost.streetcomplete.ui.util.measure.ArSupportChecker
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

internal fun questContractFixtures(): List<QuestContract<*>> = buildList {
    val access = CheckAgriculturalAccess()
    for (value in listOf("agricultural", "forestry", "agricultural;forestry", "forestry;agricultural")) {
        for (answer in AgriculturalAccessSign.entries) {
            add(QuestContract(access, answer, mapOf("highway" to "track", "access" to value),
                { access.isApplicableTo(way(nodes = listOf(1, 2, 3), tags = it)) }))
        }
    }
    val seating = AddSeating()
    for (value in listOf("garden", "terrace", "sidewalk;street", "separate")) {
        add(QuestContract(seating, Seating.INDOOR_AND_OUTDOOR,
            mapOf("amenity" to "cafe", "outdoor_seating" to value,
                "outdoor_seating:conditional" to "no @ (22:00-06:00)"),
            { seating.isApplicableTo(node(tags = it)) == true },
            setOf("outdoor_seating", "outdoor_seating:conditional")))
    }
    val bicycleBypass = AddBicycleBypass()
    for (answer in listOf(true, false)) {
        add(QuestContract(bicycleBypass, answer, mapOf("traffic_calming" to "choker"),
            { tags ->
                val n = node(1, tags = tags)
                bicycleBypass.getApplicableElements(TestMapDataWithGeometry(listOf(
                    n,
                    way(2, listOf(1, 3), mapOf("highway" to "residential")),
                    node(3),
                ))).any { it.id == n.id }
            },
            setOf("traffic_calming")))
    }
    val fuelTypes = AddFuelTypes()
    for (answer in FuelType.entries.map { setOf(it) } + listOf(FuelType.entries.toSet())) {
        add(QuestContract(fuelTypes, answer,
            mapOf("amenity" to "fuel", "check_date" to "2020-01-01", "survey:date" to "2020-01-02", "lastcheck" to "2020-01-03"),
            { fuelTypes.isApplicableTo(node(tags = it)) },
            setOf("amenity", "check_date", "survey:date", "lastcheck")))
    }
    val barrier = AddBarrierOpening(object : ArSupportChecker { override fun invoke() = false })
    for (ar in listOf(false, true)) {
        add(QuestContract(barrier, BarrierWidth(WidthAnswer(Length.Meters(1.2), ar)),
            mapOf("barrier" to "bollard", "maxwidth:physical" to "1",
                "source:maxwidth_physical" to "estimate", "source:height" to "estimate"),
            { tags ->
                val n = node(1, tags = tags)
                barrier.getApplicableElements(TestMapDataWithGeometry(listOf(
                    n, node(2), way(11, listOf(1, 2), mapOf("highway" to "footway")),
                ))).any { it.id == n.id }
            }, setOf("source:height")))
    }
    val surfaceColour = AddCyclewaySurfaceColour()
    val surfaceColourWays = listOf(
        mapOf("highway" to "cycleway", "cycleway" to "crossing", "crossing:markings" to "lines",
            "crossing:markings:colour" to "white"),
        mapOf("highway" to "path", "path" to "crossing", "bicycle" to "designated", "foot" to "designated",
            "segregated" to "yes", "surface" to "paving_stones"),
        mapOf("highway" to "footway", "footway" to "crossing"),
    )
    for (tags in surfaceColourWays) {
        for (colour in listOf(SurfaceColour.NONE, SurfaceColour.RED)) {
            add(QuestContract(surfaceColour, SurfaceColourAnswer.of(colour), tags,
                { surfaceColour.isApplicableTo(way(nodes = listOf(1, 2), tags = it)) == true },
                setOf("surface", "crossing:markings", "crossing:markings:colour", "bicycle", "foot", "segregated")))
        }
    }
    add(QuestContract(surfaceColour, SurfaceColourAnswer.of(SurfaceColour.NONE),
        mapOf("highway" to "crossing", "crossing:markings:colour" to "white"),
        { tags ->
            val n = node(1, tags = tags)
            surfaceColour.getApplicableElements(TestMapDataWithGeometry(listOf(n))).any { it.id == n.id }
        },
        setOf("crossing:markings:colour")))
    val roadSurfaceColour = AddRoadAttachedCyclewaySurfaceColour()
    val road = mapOf("highway" to "residential", "surface" to "asphalt")
    for ((tags, answer) in listOf(
        road + ("cycleway:right" to "lane") to
            RoadCyclewaySurfaceColourAnswer(right = SurfaceColourAnswer.of(SurfaceColour.RED)),
        road + ("cycleway:both" to "lane") to
            RoadCyclewaySurfaceColourAnswer(SurfaceColourAnswer.of(SurfaceColour.NONE), SurfaceColourAnswer.of(SurfaceColour.NONE)),
        road + ("cycleway:both" to "track") to
            RoadCyclewaySurfaceColourAnswer(SurfaceColourAnswer.of(SurfaceColour.RED), SurfaceColourAnswer.of(SurfaceColour.NONE)),
    )) {
        add(QuestContract(roadSurfaceColour, answer, tags,
            { roadSurfaceColour.isApplicableTo(way(nodes = listOf(1, 2), tags = it)) },
            setOf("surface", "cycleway:right", "cycleway:both")))
    }
}

class QuestContractTest {
    @BeforeTest fun setup() { Prefs.preferences = inMemoryPrefs() }

    @Test fun `seating preserves specific outdoor seating and conditional information`() {
        questContractFixtures().filter { it.quest is AddSeating }.forEach { it.verify() }
    }

    @Test fun `bicycle bypass writes only bicycle_bypass and closes quest`() {
        questContractFixtures().filter { it.quest is AddBicycleBypass }.forEach { it.verify() }
    }

    @Test fun `surface colour quests write only colour keys and close the quest`() {
        val fixtures = questContractFixtures().filter {
            it.quest is AddCyclewaySurfaceColour || it.quest is AddRoadAttachedCyclewaySurfaceColour
        }
        assertEquals(10, fixtures.size) // 7 crossing surface colour + 3 road-attached
        for (fixture in fixtures) {
            val after = fixture.verify()
            assertEquals(null, after["surface:colour"]?.takeIf { fixture.quest is AddRoadAttachedCyclewaySurfaceColour })
        }
    }

    @Test fun `measured barrier width closes legacy estimate quest on a footway`() {
        for (fixture in questContractFixtures().filter { it.quest is AddBarrierOpening }) {
            val after = fixture.verify()
            assertEquals(null, after["source:maxwidth_physical"])
            val answer = fixture.answer as BarrierWidth
            assertEquals(if (answer.widthAnswer.isARMeasurement) "ARCore" else null, after["source:maxwidth:physical"])
        }
    }
}
