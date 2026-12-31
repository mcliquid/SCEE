package de.westnordost.streetcomplete.data.osm.osmquests

import com.russhwolf.settings.ObservableSettings
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.Database
import de.westnordost.streetcomplete.data.StreetCompleteDatabaseTestCase
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.edits.waterway_crossing.WaterwayCrossingTestData
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometryEntry
import de.westnordost.streetcomplete.data.osm.mapdata.BoundingBox
import de.westnordost.streetcomplete.data.osm.mapdata.ElementKey
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.osmnotes.edits.NotesWithEditsSource
import de.westnordost.streetcomplete.data.quest.QuestTypeRegistry
import de.westnordost.streetcomplete.quests.tracktype.AddTracktype
import de.westnordost.streetcomplete.quests.traffic_sign.AddTrafficSignType
import de.westnordost.streetcomplete.quests.waterway_crossing.AddWaterwayCrossing
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.util.countryboundaries.Countries
import de.westnordost.streetcomplete.util.countryboundaries.CountryBoundaries
import de.westnordost.streetcomplete.util.ktx.copy
import dev.mokkery.answering.calls
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.matcher.any
import dev.mokkery.mock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

/** Quests whose answer is more than its resulting tags are asked on the map, but must not be
 *  offered within the tag editor, which only takes over the tags */
class TagEditorQuestsTest : StreetCompleteDatabaseTestCase() {
    private val crossingData = WaterwayCrossingTestData()
    private val data = crossingData.data
    private val track = crossingData.road.copy(tags = mapOf("highway" to "track"))
    private lateinit var controller: OsmQuestController

    override fun onDatabaseInitialized(database: Database) {
        Prefs.preferences = inMemoryPrefs()
        data.putElement(track)
        val source = mock<MapDataWithEditsSource> {
            every { addListener(any()) } returns Unit
            every { getMapDataWithGeometry(any()) } returns data
            every { getGeometries(any()) } calls { (keys: Collection<ElementKey>) ->
                keys.mapNotNull { key ->
                    data.getGeometry(key.type, key.id)?.let { ElementGeometryEntry(key.type, key.id, it) }
                }
            }
        }
        val notes = mock<NotesWithEditsSource> {
            every { addListener(any()) } returns Unit
            every { getAllPositions(any()) } returns emptyList()
        }
        val boundaries = object : CountryBoundaries {
            override fun getIds(position: LatLon) = listOf("DE")
            override fun isInAny(position: LatLon, countries: Countries) = true
            override fun intersects(bbox: BoundingBox, countries: Countries) = true
            override fun getContainingIds(bbox: BoundingBox) = setOf("DE")
        }
        val types = listOf(AddTracktype(), AddTrafficSignType({ "DE" }, { setOf("DE") }), AddWaterwayCrossing())
        controller = OsmQuestController(
            OsmQuestDao(database), source, notes, QuestTypeRegistry({ types.mapIndexed { i, it -> i to it } }),
            lazyOf(boundaries), Prefs.preferences.prefs as ObservableSettings
        )
    }

    @Test fun `traffic signs and waterway crossings are asked on the map but not within the tag editor`() = runTest {
        val area = BoundingBox(-0.01, -0.01, 0.01, 0.01)
        val geometry = data.getWayGeometry(track.id)!!
        val crossing = controller.getAllInBBox(area, listOf(AddWaterwayCrossing()), refreshCrossingQuests = true)
        assertEquals(listOf(track.id), crossing.map { it.elementId })

        val types = listOf(AddTracktype(), AddTrafficSignType({ "DE" }, { setOf("DE") }))
        assertEquals(
            setOf("AddTracktype", "AddTrafficSignType"),
            controller.createQuestsForElement(track, geometry, types).map { it.type.name }.toSet()
        )
        assertEquals(
            listOf("AddTracktype"),
            controller.createNonPoiQuestsForElement(track, geometry).map { it.type.name }
        )
    }
}
