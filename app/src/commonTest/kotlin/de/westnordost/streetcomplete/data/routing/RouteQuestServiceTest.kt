package de.westnordost.streetcomplete.data.routing

import de.westnordost.streetcomplete.ApplicationConstants
import de.westnordost.streetcomplete.data.download.tiles.TilePos
import de.westnordost.streetcomplete.data.download.tiles.enclosingTilePos
import de.westnordost.streetcomplete.data.osm.geometry.ElementPointGeometry
import de.westnordost.streetcomplete.data.osm.geometry.ElementPolylinesGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.ElementType
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.quest.QuestKey
import de.westnordost.streetcomplete.data.quest.TestQuestTypeA
import de.westnordost.streetcomplete.testutils.QUEST_TYPE
import de.westnordost.streetcomplete.testutils.osmNoteQuest
import de.westnordost.streetcomplete.testutils.osmQuest
import de.westnordost.streetcomplete.util.math.translate
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.CompletableDeferred
import de.westnordost.streetcomplete.util.math.area
import kotlinx.coroutines.withTimeout
import kotlin.time.TimeSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RouteQuestServiceTest {
    private val start = LatLon(52.5, 13.3)
    private val end = start.translate(1000.0, 90.0)
    private val route = listOf(start, end)

    @Test fun `seventeen kilometer corridor uses bounded unique batches`() = runBlocking {
        val corridor = prepareRouteQuestCorridor(listOf(start, start.translate(17000.0, 45.0)))
        assertTrue(routeTileArea(corridor.tiles) > 12.0)
        val batches = routeDownloadBatches(corridor.tiles)
        val tiles = batches.flatMap { it.asTilePosSequence().toList() }
        assertEquals(corridor.tiles, tiles.toSet())
        assertEquals(tiles.size, tiles.distinct().size)
        assertTrue(batches.all { it.size <= 8 && it.asBoundingBox(16).area() / 1e6 <= 12.0 })
        println("17 km: ${corridor.tiles.size} tiles, ${routeTileArea(corridor.tiles)} km², ${batches.size} batches")
        for (meters in 0..17000 step 100) assertTrue(start.translate(meters.toDouble(), 45.0).enclosingTilePos(16) in corridor.tiles)
    }

    @Test fun `request budget terminates fragmented corridors`() = runBlocking {
        var calls = 0
        assertFailsWith<RouteCorridorTooLargeException> {
            downloadRouteTilesSequentially((0..128).map { TilePos(100, 20000 + it) }, 0, { false }) { calls++ }
        }
        assertEquals(128, calls)
    }

    @Test fun `fresh and overlapping tiles are not downloaded again`() = runBlocking {
        val tiles = (0..20).map { TilePos(it, 20000) }
        val fresh = mutableSetOf(tiles[4], tiles[12])
        val requested = mutableListOf<TilePos>()
        suspend fun load() = downloadRouteTilesSequentially(tiles + tiles, 0, { it in fresh }) { batch ->
            val next = batch.asTilePosSequence().toList()
            assertTrue(next.none { it in fresh })
            requested.addAll(next)
            fresh.addAll(next)
        }
        load(); load()
        assertEquals(19, requested.size)
        assertEquals(requested.size, requested.distinct().size)
    }

    @Test fun `error after first committed batch keeps coverage`() = runBlocking {
        val tiles = (0..20).map { TilePos(it, 20000) }
        val fresh = mutableSetOf<TilePos>()
        var calls = 0
        assertFailsWith<IllegalStateException> {
            downloadRouteTilesSequentially(tiles, 0, { it in fresh }) { batch ->
                if (++calls == 2) error("Offline")
                fresh.addAll(batch.asTilePosSequence().toList())
            }
        }
        assertEquals(8, fresh.size)
        assertEquals(2, calls)
    }

    @Test fun `cancellation stops later batches and preserves completed data`() = runBlocking {
        val fresh = mutableSetOf<TilePos>()
        val blocked = CompletableDeferred<Unit>()
        var calls = 0
        val job = launch {
            downloadRouteTilesSequentially((0..20).map { TilePos(it, 20000) }, 0, { it in fresh }) { batch ->
                if (++calls == 2) { blocked.complete(Unit); CompletableDeferred<Unit>().await() }
                fresh.addAll(batch.asTilePosSequence().toList())
            }
        }
        blocked.await(); job.cancelAndJoin()
        assertEquals(8, fresh.size)
        assertEquals(2, calls)
    }

    @Test fun `dense eight hundred meter route with duplicates ends quickly`() = runBlocking {
        val points = (0..800).flatMap { meters ->
            val position = start.translate(meters.toDouble(), 90.0)
            listOf(position, position)
        }
        val time = TimeSource.Monotonic.markNow()
        val corridor = withTimeout(1000) { prepareRouteQuestCorridor(points) }
        val elapsed = time.elapsedNow().inWholeMilliseconds
        println("800m corridor, ${points.size} input points: $elapsed ms; ${corridor.tiles.size} tiles")
        assertTrue(elapsed < 1000)
        assertTrue(corridor.tiles.size < 30)
        for (point in points) {
            assertTrue(point.enclosingTilePos(ApplicationConstants.DOWNLOAD_TILE_ZOOM) in corridor.tiles)
        }
    }

    @Test fun `expanded corridor covers piece boundaries start and end without tile holes`() = runBlocking {
        val longEnd = start.translate(3000.0, 90.0)
        val corridor = prepareRouteQuestCorridor(listOf(start, longEnd), 250.0)
        for (meters in 0..3000 step 25) {
            val position = start.translate(meters.toDouble(), 90.0)
            for (bearing in listOf(0.0, 180.0)) {
                assertTrue(position.translate(240.0, bearing).enclosingTilePos(ApplicationConstants.DOWNLOAD_TILE_ZOOM) in corridor.tiles,
                    "Missing tile at $meters m, bearing $bearing")
            }
        }
    }

    @Test fun `short corridor retains both endpoints`() = runBlocking {
        val shortEnd = start.translate(40.0, 90.0)
        val corridor = prepareRouteQuestCorridor(listOf(start, shortEnd))
        assertTrue(start.enclosingTilePos(ApplicationConstants.DOWNLOAD_TILE_ZOOM) in corridor.tiles)
        assertTrue(shortEnd.enclosingTilePos(ApplicationConstants.DOWNLOAD_TILE_ZOOM) in corridor.tiles)
    }

    @Test fun `corridor covers intermediate points and both sides without city bounding box`() = runBlocking {
        val corridor = prepareRouteQuestCorridor(route)
        for (meters in 0..1000 step 50) {
            val point = start.translate(meters.toDouble(), 90.0)
            for (bearing in listOf(0.0, 180.0)) {
                assertTrue(point.translate(90.0, bearing).enclosingTilePos(ApplicationConstants.DOWNLOAD_TILE_ZOOM) in corridor.tiles)
            }
        }
        assertFalse(start.translate(5000.0, 0.0).enclosingTilePos(ApplicationConstants.DOWNLOAD_TILE_ZOOM) in corridor.tiles)
    }

    @Test fun `oversized corridor is refused before any download`() = runBlocking {
        assertFailsWith<RouteCorridorTooLargeException> {
            prepareRouteQuestCorridor(listOf(start, start.translate(200000.0, 90.0)))
        }
        Unit
    }

    @Test fun `points use twenty five meter distance`() {
        val matcher = RouteQuestMatcher(route)
        val middle = start.translate(500.0, 90.0)
        assertTrue(matcher.matches(osmQuest(geometry = ElementPointGeometry(middle.translate(24.0, 0.0)))))
        assertFalse(matcher.matches(osmQuest(geometry = ElementPointGeometry(middle.translate(26.0, 0.0)))))
    }

    @Test fun `crossing way counts even when endpoints are far away`() {
        val middle = start.translate(500.0, 90.0)
        val line = listOf(middle.translate(500.0, 0.0), middle.translate(500.0, 180.0))
        assertTrue(RouteQuestMatcher(route).matches(osmQuest(geometry = ElementPolylinesGeometry(listOf(line), middle))))
    }

    @Test fun `large overlapping way bounds alone do not count`() {
        val middle = start.translate(500.0, 90.0)
        val line = listOf(start.translate(200.0, 270.0).translate(200.0, 180.0),
            start.translate(200.0, 270.0).translate(200.0, 0.0),
            end.translate(200.0, 90.0).translate(200.0, 0.0))
        assertFalse(RouteQuestMatcher(route).matches(osmQuest(geometry = ElementPolylinesGeometry(listOf(line), middle))))
    }

    @Test fun `active types only and keys are deduplicated across corridor queries`() {
        val quest = osmQuest(geometry = ElementPointGeometry(start))
        val note = osmNoteQuest(pos = start)
        val counter = RouteQuestCounter(route, setOf(QUEST_TYPE.name))
        listOf(quest, quest, note, quest).forEach(counter::add)
        assertEquals<Set<QuestKey>>(setOf(quest.key), counter.keys)
        val disabled = RouteQuestCounter(route, emptySet())
        listOf(quest, note).forEach(disabled::add)
        assertTrue(disabled.keys.isEmpty())
    }

    @Test fun `notes count only when their type is active and obey proximity and deduplication`() {
        val near = osmNoteQuest(id = 1, pos = start.translate(24.0, 0.0))
        val far = osmNoteQuest(id = 2, pos = start.translate(40.0, 0.0))
        val enabled = RouteQuestCounter(route, setOf(near.type.name))
        listOf(near, near, far).forEach(enabled::add)
        assertEquals<Set<QuestKey>>(setOf(near.key), enabled.keys)
        val disabled = RouteQuestCounter(route, setOf(QUEST_TYPE.name))
        listOf(near, far).forEach(disabled::add)
        assertTrue(disabled.keys.isEmpty())
    }

    @Test fun `shared tile candidates fetched once and counted per route with live filters`() = runBlocking {
        val tile = start.enclosingTilePos(ApplicationConstants.DOWNLOAD_TILE_ZOOM)
        val near = osmNoteQuest(id = 1, pos = start)
        val hidden = osmNoteQuest(id = 2, pos = start)
        val inactive = osmQuest(geometry = ElementPointGeometry(start))
        val shifted = route.map { it.translate(100.0, 0.0) }
        val plans = listOf(RouteQuestCorridor(route, setOf(tile)), RouteQuestCorridor(shifted, setOf(tile)))
        var fetches = 0
        val keys = queryRouteQuestCandidates(plans, setOf(near.type.name),
            fetch = { fetches++; listOf(near, near, hidden, inactive) },
            resolve = { key -> if (key == hidden.key) null else listOf(near, inactive).first { it.key == key } })
        assertEquals(1, fetches)
        assertEquals<Set<QuestKey>>(setOf(near.key), keys[0])
        assertTrue(keys[1].isEmpty())
    }

    @Test fun `download batches contain only missing tiles and stay small`() {
        val missing = (0..18).filter { it != 5 }.map { TilePos(it, 1) } + TilePos(0, 2)
        val batches = routeDownloadBatches(missing)
        assertEquals(missing.toSet(), batches.flatMap { it.asTilePosSequence().toList() }.toSet())
        assertTrue(batches.all { it.size <= 8 })
    }

    private val regular = RouteRegularQuestType()
    private val otherRegular = RouteOtherRegularQuestType()
    private val dot = RouteDotQuestType()
    private val otherDot = RouteOtherDotQuestType()
    private val middle = start.translate(500.0, 90.0)
    private fun near(meters: Double = 0.0) = ElementPointGeometry(middle.translate(meters, 90.0).translate(10.0, 0.0))

    @Test fun `active dot quests along the route count as no open quests`() {
        val counter = RouteQuestCounter(route, setOf(dot.name, otherDot.name))
        listOf(
            osmQuest(dot, elementId = 1, geometry = near()),
            osmQuest(dot, elementId = 2, geometry = near(50.0)),
            osmQuest(otherDot, elementId = 3, geometry = near(100.0)),
        ).forEach(counter::add)
        assertTrue(counter.keys.isEmpty())
    }

    @Test fun `active regular quests along the route are still counted`() {
        val first = osmQuest(regular, elementId = 1, geometry = near())
        val second = osmQuest(regular, elementId = 2, geometry = near(50.0))
        val counter = RouteQuestCounter(route, setOf(regular.name))
        listOf(first, second).forEach(counter::add)
        assertEquals<Set<QuestKey>>(setOf(first.key, second.key), counter.keys)
    }

    @Test fun `mixed active types count only regular quests`() {
        val regularQuest = osmQuest(regular, elementId = 1, geometry = near())
        val otherRegularQuest = osmQuest(otherRegular, elementId = 2, geometry = near(50.0))
        val counter = RouteQuestCounter(route, setOf(regular.name, otherRegular.name, dot.name, otherDot.name))
        listOf(
            regularQuest,
            osmQuest(dot, elementId = 3, geometry = near(100.0)),
            otherRegularQuest,
            osmQuest(otherDot, elementId = 4, geometry = near(150.0)),
        ).forEach(counter::add)
        assertEquals<Set<QuestKey>>(setOf(regularQuest.key, otherRegularQuest.key), counter.keys)
    }

    @Test fun `regular and dot quest on the same element count only the regular quest`() {
        val regularQuest = osmQuest(regular, ElementType.NODE, 7, near())
        val dotQuest = osmQuest(dot, ElementType.NODE, 7, near())
        val counter = RouteQuestCounter(route, setOf(regular.name, dot.name))
        listOf(dotQuest, regularQuest).forEach(counter::add)
        assertEquals<Set<QuestKey>>(setOf(regularQuest.key), counter.keys)
    }

    @Test fun `several regular quests on the same element are counted individually`() {
        val first = osmQuest(regular, ElementType.WAY, 7, near())
        val second = osmQuest(otherRegular, ElementType.WAY, 7, near())
        val counter = RouteQuestCounter(route, setOf(regular.name, otherRegular.name))
        listOf(first, second, first).forEach(counter::add)
        assertEquals<Set<QuestKey>>(setOf(first.key, second.key), counter.keys)
    }

    @Test fun `candidate query returns only regular keys for mixed types and keeps other filters`() = runBlocking {
        val tile = middle.enclosingTilePos(ApplicationConstants.DOWNLOAD_TILE_ZOOM)
        val regularQuest = osmQuest(regular, elementId = 1, geometry = near())
        val sameElementDot = osmQuest(dot, elementId = 1, geometry = near())
        val dotQuest = osmQuest(otherDot, elementId = 2, geometry = near(50.0))
        val far = osmQuest(regular, elementId = 3, geometry = ElementPointGeometry(middle.translate(40.0, 0.0)))
        val hidden = osmQuest(regular, elementId = 4, geometry = near(100.0))
        val inactive = osmQuest(otherRegular, elementId = 5, geometry = near(150.0))
        val candidates = listOf(regularQuest, sameElementDot, dotQuest, far, hidden, inactive, regularQuest)
        val keys = queryRouteQuestCandidates(listOf(RouteQuestCorridor(route, setOf(tile))),
            setOf(regular.name, dot.name, otherDot.name),
            fetch = { candidates },
            resolve = { key -> candidates.firstOrNull { it.key == key && it != hidden } })
        assertEquals<Set<QuestKey>>(setOf(regularQuest.key), keys.single())
    }
}

private class RouteRegularQuestType : TestQuestTypeA()
private class RouteOtherRegularQuestType : TestQuestTypeA()
private class RouteDotQuestType : TestQuestTypeA() { override val dotColor = "sandybrown" }
private class RouteOtherDotQuestType : TestQuestTypeA() { override val dotColor = "red" }
