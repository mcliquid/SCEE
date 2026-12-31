package de.westnordost.streetcomplete.quests.fuel_type

import com.russhwolf.settings.ObservableSettings
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.Database
import de.westnordost.streetcomplete.data.StreetCompleteDatabaseTestCase
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.geometry.ElementPointGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.BoundingBox
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.osm.mapdata.MutableMapDataWithGeometry
import de.westnordost.streetcomplete.data.osm.osmquests.OsmQuestController
import de.westnordost.streetcomplete.data.osm.osmquests.OsmQuestDao
import de.westnordost.streetcomplete.data.osmnotes.edits.NotesWithEditsSource
import de.westnordost.streetcomplete.data.quest.QuestType
import de.westnordost.streetcomplete.data.quest.QuestTypeRegistry
import de.westnordost.streetcomplete.osm.traffic_sign.TrafficSignTestData
import de.westnordost.streetcomplete.overlays.street_parking.PARKING_LOT_QUEST_TYPE_NAMES
import de.westnordost.streetcomplete.quests.air_pump.AddAirCompressor
import de.westnordost.streetcomplete.quests.contract.answeredTags
import de.westnordost.streetcomplete.quests.getPrefixedFullElementSelectionPref
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.rel
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.util.countryboundaries.CountryBoundariesImpl
import dev.mokkery.answering.calls
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.matcher.any
import dev.mokkery.mock
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

/** Quest creation with the real country boundaries */
class AddFuelTypesQuestControllerTest : StreetCompleteDatabaseTestCase() {

    private val berlin = LatLon(52.52, 13.405)
    private val vienna = LatLon(48.2082, 16.3738)
    private val zurich = LatLon(47.3769, 8.5417)
    private val bolzano = LatLon(46.4983, 11.3548)
    private val atlantic = LatLon(40.0, -35.0)

    private val station = mapOf("amenity" to "fuel")

    private lateinit var dao: OsmQuestDao
    private lateinit var mapDataListener: MapDataWithEditsSource.Listener

    override fun onDatabaseInitialized(database: Database) {
        dao = OsmQuestDao(database)
        Prefs.preferences = inMemoryPrefs()
        createController()
    }

    private fun createController(vararg questTypes: QuestType = arrayOf(AddFuelTypes())): OsmQuestController {
        val bytes = assertNotNull(
            TrafficSignTestData.readBytesOrNull("${TrafficSignTestData.RESOURCES_DIR}/files/boundaries.ser")
        )
        val boundaries = CountryBoundariesImpl(
            de.westnordost.countryboundaries.CountryBoundaries.deserializeFrom(Buffer().also { it.write(bytes) })
        )
        val source = mock<MapDataWithEditsSource> {
            every { addListener(any()) } calls { (listener: MapDataWithEditsSource.Listener) ->
                mapDataListener = listener
            }
        }
        val notes = mock<NotesWithEditsSource> {
            every { addListener(any()) } returns Unit
            every { getAllPositions(any()) } returns emptyList()
        }
        return OsmQuestController(
            dao, source, notes, QuestTypeRegistry({ questTypes.mapIndexed { i, it -> i to it } }), lazyOf(boundaries),
            Prefs.preferences.prefs as ObservableSettings
        )
    }

    private fun mapData(vararg elements: Pair<Element, LatLon>) = MutableMapDataWithGeometry().apply {
        for ((element, position) in elements) put(element, ElementPointGeometry(position))
    }

    private fun update(vararg elements: Pair<Element, LatLon>) =
        mapDataListener.onUpdated(mapData(*elements), emptyList())

    private fun download(vararg elements: Pair<Element, LatLon>) {
        val bbox = BoundingBox(-85.0, -179.0, 85.0, 179.0)
        mapDataListener.onReplacedForBBox(bbox, mapData(*elements).apply { boundingBox = bbox })
    }

    private fun questElementIds(): Set<Long> =
        dao.getAllInBBox(BoundingBox(-85.0, -179.0, 85.0, 179.0), null).map { it.elementId }.toSet()

    private val stationsEverywhere get() = arrayOf(
        node(1, berlin, station) to berlin,
        way(2, tags = station) to vienna,
        rel(3, tags = station) to vienna,
        node(4, zurich, station) to zurich,
        node(5, bolzano, station) to bolzano,
        node(6, atlantic, station) to atlantic,
        node(7, berlin, station + ("access" to "private")) to berlin,
        node(8, berlin, station + ("fuel:others" to "no")) to berlin,
    )

    @Test fun `only created in Germany and Austria`() {
        download(*stationsEverywhere)
        assertEquals(setOf(1L, 2L, 3L), questElementIds())
    }

    @Test fun `only created in Germany and Austria on element updates`() {
        update(*stationsEverywhere)
        assertEquals(setOf(1L, 2L, 3L), questElementIds())
    }

    @Test fun `country override and customized filter do not lift the safeguards`() {
        Prefs.preferences.putBoolean(Prefs.EXPERT_MODE, true)
        Prefs.preferences.putBoolean(Prefs.OVERRIDE_COUNTRY_RESTRICTIONS, true)
        Prefs.preferences.putString(
            AddFuelTypes().getPrefixedFullElementSelectionPref(Prefs.preferences), "nodes, ways, relations"
        )
        createController()
        // the private station is now selected by the filter, the already surveyed one still is not
        download(*stationsEverywhere)
        assertEquals(setOf(1L, 2L, 3L, 7L), questElementIds())
        update(*stationsEverywhere)
        assertEquals(setOf(1L, 2L, 3L, 7L), questElementIds())
    }

    @Test fun `answer removes the quest, undo restores it, other stations are unaffected`() {
        val other = node(2, berlin, station) to berlin
        update(node(1, berlin, station) to berlin, other)
        assertEquals(setOf(1L, 2L), questElementIds())

        val answered = AddFuelTypes().answeredTags(setOf(FuelType.DIESEL), station)
        update(node(1, berlin, answered) to berlin)
        assertEquals(setOf(2L), questElementIds())

        update(node(1, berlin, station) to berlin)
        assertEquals(setOf(1L, 2L), questElementIds())
    }

    @Test fun `asked on the map but not within the tag editor or the parking overlay`() = runTest {
        val controller = createController(AddFuelTypes(), AddAirCompressor())
        val element = node(1, berlin, station)

        update(element to berlin)
        assertEquals(
            setOf("AddFuelTypes", "AddAirCompressor"),
            dao.getAllInBBox(BoundingBox(52.0, 13.0, 53.0, 14.0), null).map { it.questTypeName }.toSet()
        )
        assertEquals(
            listOf("AddAirCompressor"),
            controller.createNonPoiQuestsForElement(element, ElementPointGeometry(berlin)).map { it.type.name }
        )
        assertFalse("AddFuelTypes" in PARKING_LOT_QUEST_TYPE_NAMES)
    }
}
