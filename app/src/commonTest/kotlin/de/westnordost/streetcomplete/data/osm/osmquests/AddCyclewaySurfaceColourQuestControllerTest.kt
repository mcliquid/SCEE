package de.westnordost.streetcomplete.data.osm.osmquests

import com.russhwolf.settings.ObservableSettings
import de.westnordost.streetcomplete.ApplicationConstants
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.Database
import de.westnordost.streetcomplete.data.StreetCompleteDatabaseTestCase
import de.westnordost.streetcomplete.data.download.tiles.DownloadedTilesSource
import de.westnordost.streetcomplete.data.download.tiles.enclosingTilePos
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometryCreator
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometryEntry
import de.westnordost.streetcomplete.data.osm.geometry.ElementPointGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.*
import de.westnordost.streetcomplete.data.osmnotes.edits.NotesWithEditsSource
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.data.quest.OsmQuestKey
import de.westnordost.streetcomplete.data.quest.QuestTypeRegistry
import de.westnordost.streetcomplete.data.quest.TestQuestTypeA
import de.westnordost.streetcomplete.quests.surface_colour.AddCyclewaySurfaceColour
import de.westnordost.streetcomplete.testutils.*
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.util.countryboundaries.Countries
import de.westnordost.streetcomplete.util.countryboundaries.CountryBoundaries
import dev.mokkery.answering.calls
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.matcher.any
import dev.mokkery.mock
import kotlin.test.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

class AddCyclewaySurfaceColourQuestControllerTest : StreetCompleteDatabaseTestCase() {
    private val type = AddCyclewaySurfaceColour()
    private val otherType = OtherQuest
    private lateinit var data: MutableMapDataWithGeometry
    private lateinit var dao: OsmQuestDao
    private lateinit var ctrl: OsmQuestController
    private lateinit var listener: OsmQuestSource.Listener
    private val deletedPins = mutableListOf<OsmQuestKey>()
    private val prefsWrapper = inMemoryPrefs()
    private val settings: ObservableSettings = prefsWrapper.prefs as ObservableSettings
    private val pos = p(0.0003, 0.0003)

    private val source = mock<MapDataWithEditsSource> {
        every { addListener(any()) } returns Unit
        every { getMapDataWithGeometry(any()) } calls { data }
        every { getGeometry(any(), any()) } calls { (t: ElementType, id: Long) -> data.getGeometry(t, id) }
        every { getGeometries(any()) } calls { (keys: Collection<ElementKey>) ->
            keys.mapNotNull { key ->
                data.getGeometry(key.type, key.id)?.let { ElementGeometryEntry(key.type, key.id, it) }
            }
        }
        every { get(any(), any()) } calls { (t: ElementType, id: Long) ->
            when (t) {
                ElementType.NODE -> data.getNode(id)
                ElementType.WAY -> data.getWay(id)
                ElementType.RELATION -> data.getRelation(id)
            }
        }
    }
    private val boundaries = object : CountryBoundaries {
        override fun getIds(position: LatLon) = emptyList<String>()
        override fun isInAny(position: LatLon, countries: Countries) = true
        override fun intersects(bbox: BoundingBox, countries: Countries) = true
        override fun getContainingIds(bbox: BoundingBox) = emptySet<String>()
    }
    private val notes = mock<NotesWithEditsSource> {
        every { getAllPositions(any()) } returns emptyList<LatLon>()
    }
    private val tile = pos.enclosingTilePos(ApplicationConstants.DOWNLOAD_TILE_ZOOM)
    private val bbox = tile.asBoundingBox(ApplicationConstants.DOWNLOAD_TILE_ZOOM)
    private val downloadedTiles = mock<DownloadedTilesSource> {
        every { getAll(any()) } returns listOf(tile)
    }

    override fun onDatabaseInitialized(database: Database) {
        dao = OsmQuestDao(database)
        data = MutableMapDataWithGeometry(emptyList(), emptyList())
        ctrl = OsmQuestController(
            dao, source, notes,
            QuestTypeRegistry({ listOf(202 to type, 203 to otherType) }),
            lazyOf(boundaries), settings, downloadedTiles,
        )
        ctrl.addListener(object : OsmQuestSource.Listener {
            override fun onUpdated(added: Collection<OsmQuest>, deleted: Collection<OsmQuestKey>) {
                deletedPins += deleted
            }
            override fun onInvalidated() {}
        })
    }

    private lateinit var plainCycleway: Way
    private lateinit var crossingWay: Way
    private lateinit var crossingNode: Node
    private lateinit var dedupNode: Node

    private fun reloadMap(
        includePlainCycleway: Boolean = true,
        includeCrossingWay: Boolean = true,
        includeCrossingNode: Boolean = true,
        includeDedupNode: Boolean = false,
    ) {
        val n1 = node(1, pos)
        val n2 = node(2, p(pos.latitude + 0.00005, pos.longitude))
        val n3 = node(3, p(pos.latitude, pos.longitude + 0.00005))
        val n4 = node(4, p(pos.latitude + 0.00005, pos.longitude + 0.00005))
        val n5 = node(5, p(pos.latitude - 0.00002, pos.longitude - 0.00002), mapOf("highway" to "crossing"))
        plainCycleway = way(10, listOf(1, 2), mapOf("highway" to "cycleway"))
        crossingWay = way(20, listOf(3, 4), mapOf("highway" to "cycleway", "cycleway" to "crossing"))
        crossingNode = n5
        dedupNode = node(3, p(pos.latitude, pos.longitude + 0.00005), mapOf("highway" to "crossing"))
        val elements = buildList {
            add(n1); add(n2); add(n3); add(n4)
            if (includePlainCycleway) add(plainCycleway)
            if (includeCrossingWay) add(crossingWay)
            if (includeCrossingNode) add(crossingNode)
            if (includeDedupNode) add(dedupNode) else if (includeCrossingWay) add(n3)
        }
        data = MutableMapDataWithGeometry(emptyList(), emptyList())
        val creator = ElementGeometryCreator()
        for (element in elements.filterIsInstance<Node>()) {
            data.put(element, ElementPointGeometry(element.position))
        }
        for (element in elements.filterIsInstance<Way>()) {
            data.put(element, creator.create(element, data)!!)
        }
    }

    private fun stalePlainCyclewayQuest() =
        OsmQuest(type, ElementType.WAY, plainCycleway.id, data.getWayGeometry(plainCycleway.id)!!)

    private fun validCrossingWayQuest() =
        OsmQuest(type, ElementType.WAY, crossingWay.id, data.getWayGeometry(crossingWay.id)!!)

    private fun validCrossingNodeQuest() =
        OsmQuest(type, ElementType.NODE, crossingNode.id, ElementPointGeometry(crossingNode.position))

    @Test fun `stale plain cycleway quest is removed by getValidated`() {
        reloadMap(includeCrossingWay = false, includeCrossingNode = false)
        val quest = stalePlainCyclewayQuest()
        dao.put(quest)
        assertNull(ctrl.getValidated(quest))
        assertNull(dao.get(quest.key))
        assertTrue(quest.key in deletedPins)
    }

    @Test fun `valid crossing way survives getValidated`() {
        reloadMap(includePlainCycleway = false, includeCrossingNode = false)
        val quest = validCrossingWayQuest()
        dao.put(quest)
        assertEquals(quest, ctrl.getValidated(quest))
        assertNotNull(dao.get(quest.key))
    }

    @Test fun `valid standalone crossing node survives getValidated`() {
        reloadMap(includePlainCycleway = false, includeCrossingWay = false)
        val quest = validCrossingNodeQuest()
        dao.put(quest)
        assertEquals(quest, ctrl.getValidated(quest))
    }

    @Test fun `crossing node on a crossing way is retired`() {
        reloadMap(includePlainCycleway = false, includeCrossingNode = false, includeDedupNode = true)
        val quest = OsmQuest(type, ElementType.NODE, dedupNode.id, ElementPointGeometry(dedupNode.position))
        dao.put(quest)
        assertNull(ctrl.getValidated(quest))
        assertNull(dao.get(quest.key))
    }

    @Test fun `migration removes stale cycleway quests and creates crossing quests`() {
        reloadMap()
        dao.put(stalePlainCyclewayQuest())
        val other = osmQuest(otherType, ElementType.NODE, 99, ElementPointGeometry(p(0.0001, 0.0001)))
        dao.put(other)
        assertEquals(0, prefsWrapper.getInt(Prefs.ADD_CYCLEWAY_SURFACE_COLOUR_QUEST_LOGIC_REVISION, 0))

        ctrl.migrateAddCyclewaySurfaceColourQuestLogic()

        val remaining = dao.getAllInBBox(bbox, listOf(type.name)).map { it.elementId to it.elementType }.toSet()
        assertFalse(plainCycleway.id to ElementType.WAY in remaining)
        assertTrue(crossingWay.id to ElementType.WAY in remaining)
        assertTrue(crossingNode.id to ElementType.NODE in remaining)
        assertNotNull(dao.get(other.key))
    }

    @Test fun `migration is idempotent`() {
        reloadMap(includePlainCycleway = false, includeCrossingNode = false)
        ctrl.migrateAddCyclewaySurfaceColourQuestLogic()
        val afterFirst = dao.getAllInBBox(bbox, listOf(type.name)).map { it.key }.toSet()
        ctrl.migrateAddCyclewaySurfaceColourQuestLogic()
        assertEquals(afterFirst, dao.getAllInBBox(bbox, listOf(type.name)).map { it.key }.toSet())
    }

    @Test fun `migration with dynamic quest creation only clears persisted rows`() {
        settings.putBoolean(Prefs.DYNAMIC_QUEST_CREATION, true)
        reloadMap(includeCrossingNode = false)
        dao.put(stalePlainCyclewayQuest())
        ctrl.migrateAddCyclewaySurfaceColourQuestLogic()
        assertTrue(dao.getAllInBBox(bbox, listOf(type.name)).isEmpty())
        assertTrue(ctrl.getAllInBBox(bbox, listOf(type)).any { it.elementId == crossingWay.id })
    }

    @Test fun `companion migration stores revision only after success`() = runBlocking {
        reloadMap(includePlainCycleway = false, includeCrossingNode = false)
        prefsWrapper.putInt(Prefs.ADD_CYCLEWAY_SURFACE_COLOUR_QUEST_LOGIC_REVISION, 0)
        OsmQuestController.migrateAddCyclewaySurfaceColourQuestLogicIfNeeded(prefsWrapper)
        repeat(50) {
            if (prefsWrapper.getInt(Prefs.ADD_CYCLEWAY_SURFACE_COLOUR_QUEST_LOGIC_REVISION, 0) > 0) return@repeat
            delay(20)
        }
        assertEquals(
            OsmQuestController.ADD_CYCLEWAY_SURFACE_COLOUR_QUEST_LOGIC_REVISION,
            prefsWrapper.getInt(Prefs.ADD_CYCLEWAY_SURFACE_COLOUR_QUEST_LOGIC_REVISION, 0),
        )
        val before = prefsWrapper.getInt(Prefs.ADD_CYCLEWAY_SURFACE_COLOUR_QUEST_LOGIC_REVISION, 0)
        OsmQuestController.migrateAddCyclewaySurfaceColourQuestLogicIfNeeded(prefsWrapper)
        delay(100)
        assertEquals(before, prefsWrapper.getInt(Prefs.ADD_CYCLEWAY_SURFACE_COLOUR_QUEST_LOGIC_REVISION, 0))
    }

    private object OtherQuest : TestQuestTypeA() {
        override fun isApplicableTo(element: Element) = element.tags.containsKey("a")
    }
}