package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.data.download.DownloadController
import de.westnordost.streetcomplete.data.download.DownloadProgressSource
import de.westnordost.streetcomplete.data.download.tiles.DownloadedTilesSource
import de.westnordost.streetcomplete.data.download.tiles.TilesRect
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometryEntry
import de.westnordost.streetcomplete.data.osm.geometry.ElementPointGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.osm.mapdata.MutableMapDataWithGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Node
import de.westnordost.streetcomplete.data.search.PhotonSearchClient
import dev.mokkery.answering.calls
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.matcher.any
import dev.mokkery.mock
import io.ktor.client.HttpClient
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoTagTargetResolverTest {
    private val markdorf = LatLon(47.7, 9.07)
    private val photon = PhotonSearchClient(HttpClient())

    @Test fun localAutoTargetSkipsDownload() = runTest {
        val node = Node(1, markdorf, mapOf("shop" to "bicycle", "name" to "Idealrad", "addr:street" to "Markt", "addr:housenumber" to "4"))
        val data = MutableMapDataWithGeometry(
            listOf(node),
            listOf(ElementGeometryEntry(node.type, node.id, ElementPointGeometry(markdorf))),
        )
        val mapData = mock<MapDataWithEditsSource>()
        every { mapData.getMapDataWithGeometry(any()) } returns data
        every { mapData.getGeometry(node.type, node.id) } calls { error("use the geometry in the loaded data") }
        val tiles = mock<DownloadedTilesSource>()
        every { tiles.contains(any<TilesRect>(), any()) } returns true
        val resolver = PhotoTagTargetResolver(mapData, photon, mock<DownloadController>(), tiles, mock<DownloadProgressSource>())
        val tags = mapOf("name" to "Idealrad", "shop" to "bicycle", "addr:street" to "Markt", "addr:housenumber" to "4", "addr:city" to "Markdorf")
        val result = resolver.resolveTargetForEntry(tags, gps = markdorf, mapCenter = markdorf)
        assertEquals(PhotoTagTargetLoadState.Ready, result.loadState)
        assertNotNull(result.autoTarget)
        assertEquals(node.key, result.autoTarget!!.key)
    }

    @Test fun localCandidatesWhenStreetWithoutCity() = runTest {
        val node = Node(2, markdorf, mapOf(
            "shop" to "bicycle", "name" to "Idealrad",
            "addr:street" to "Marktstraße", "addr:housenumber" to "4",
        ))
        val data = MutableMapDataWithGeometry(
            listOf(node),
            listOf(ElementGeometryEntry(node.type, node.id, ElementPointGeometry(markdorf))),
        )
        val mapData = mock<MapDataWithEditsSource>()
        every { mapData.getMapDataWithGeometry(any()) } returns data
        every { mapData.getGeometry(node.type, node.id) } calls { error("use the geometry in the loaded data") }
        val tiles = mock<DownloadedTilesSource>()
        every { tiles.contains(any<TilesRect>(), any()) } returns true
        val resolver = PhotoTagTargetResolver(mapData, photon, mock(), tiles, mock())
        val tags = mapOf(
            "name" to "Idealrad", "shop" to "bicycle",
            "addr:street" to "Marktstraße", "addr:housenumber" to "4",
        )
        val result = resolver.resolveTargetForEntry(tags, gps = markdorf, mapCenter = markdorf)
        assertEquals(PhotoTagTargetLoadState.Ready, result.loadState)
        assertTrue(result.candidates.isNotEmpty())
        assertEquals(node.key, result.candidates.first().key)
    }

    @Test fun downloadFailureSurfacesError() = runTest {
        val mapData = mock<MapDataWithEditsSource>()
        every { mapData.getMapDataWithGeometry(any()) } returns MutableMapDataWithGeometry()
        val tiles = mock<DownloadedTilesSource>()
        every { tiles.contains(any<TilesRect>(), any()) } returns false
        every { tiles.addListener(any()) } returns Unit
        every { tiles.removeListener(any()) } returns Unit
        val downloadController = mock<DownloadController>()
        every { downloadController.download(any(), isUserInitiated = true, enqueue = true) } returns Unit
        val progress = mock<DownloadProgressSource>()
        every { progress.addListener(any()) } calls { (listener: DownloadProgressSource.Listener) ->
            listener.onError(IllegalStateException("offline"))
        }
        every { progress.removeListener(any()) } returns Unit
        val resolver = PhotoTagTargetResolver(mapData, photon, downloadController, tiles, progress)
        val tags = mapOf("shop" to "tea", "name" to "Teehaus")
        val result = resolver.resolveTargetForEntry(tags, gps = null, mapCenter = markdorf)
        assertEquals(PhotoTagTargetLoadState.Error, result.loadState)
        assertTrue(result.candidates.isEmpty())
    }

    @Test fun needsPhotonWhenStreetWithoutCity() = runTest {
        val mapData = mock<MapDataWithEditsSource>()
        every { mapData.getMapDataWithGeometry(any()) } returns MutableMapDataWithGeometry()
        val tiles = mock<DownloadedTilesSource>()
        every { tiles.contains(any<TilesRect>(), any()) } returns true
        val resolver = PhotoTagTargetResolver(mapData, photon, mock(), tiles, mock())
        val tags = mapOf("addr:street" to "Hauptstraße", "addr:housenumber" to "3")
        val result = resolver.resolveTargetForEntry(tags, null, markdorf)
        assertEquals(PhotoTagTargetLoadState.NeedsPhoton, result.loadState)
        assertNull(result.autoTarget)
    }
}