package de.westnordost.streetcomplete.ui.poi_photo_ai

import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagPoi
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagResponse
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagSuggestion
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.osm.mapdata.Node
import de.westnordost.streetcomplete.data.osm.edits.create.CreateNodeAction
import de.westnordost.streetcomplete.data.poi_photo_ai.TagEditorDraft
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetResolveResult
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetLoadState
import kotlin.test.Test
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.path
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoTagSessionTest {
  private fun responseWithShop() = PhotoTagResponse(
    pois = listOf(
      PhotoTagPoi(
        business = "Tea",
        location = "",
        tags = listOf(PhotoTagSuggestion("shop", "tea", "", "observed", "clear", "")),
      ),
    ),
  )

  @Test fun fingerprintRequiresMatchingPathRotationAndCrop() {
    val session = PhotoTagSession()
    session.bindResponse(responseWithShop(), session.fingerprint("/a.jpg"))
    assertTrue(session.responseMatchesCurrent("/a.jpg"))
    session.changeRotation(1)
    assertFalse(session.responseMatchesCurrent("/a.jpg"))
    session.changeRotation(0)
    session.changeCrop(session.crop.copy(right = 0.5f))
    assertFalse(session.responseMatchesCurrent("/a.jpg"))
  }

  @Test fun resetPhotoClearsResponseAndTargets() {
    val session = PhotoTagSession()
    session.bindResponse(responseWithShop(), session.fingerprint("/a.jpg"))
    session.entries[0] = PhotoTagEntryPersist(saved = true)
    session.targetResults[0] = de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetResolveResult(
      candidates = emptyList(),
      loadState = de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetLoadState.Ready,
      anchor = null,
      autoTarget = null,
      newPoiPin = de.westnordost.streetcomplete.data.osm.mapdata.LatLon(0.0, 0.0),
    )
    session.resetPhoto()
    assertNull(session.response)
    assertTrue(session.entries.isEmpty())
    assertTrue(session.targetResults.isEmpty())
  }

  @Test fun threeBranchesKeepSingleAnalysisResult() {
    val response = PhotoTagResponse(
      pois = listOf(
        PhotoTagPoi("Tea Markdorf", "Markt 1", listOf(PhotoTagSuggestion("shop", "tea", "", "observed", "clear", ""))),
        PhotoTagPoi("Tea Überlingen", "Münsterstr. 1", listOf(PhotoTagSuggestion("shop", "tea", "", "observed", "clear", ""))),
        PhotoTagPoi("Tea Konstanz", "Bodanstr. 1", listOf(PhotoTagSuggestion("shop", "tea", "", "observed", "clear", ""))),
      ),
    )
    val session = PhotoTagSession()
    session.bindResponse(response, session.fingerprint("/single.jpg"))
    session.entries[0] = PhotoTagEntryPersist(saved = true)
    session.poiIndex = 1
    session.entries[1] = session.entry(1).copy(choices = mapOf("shop|tea" to true))
    session.poiIndex = 2
    assertEquals(response, session.response)
    assertEquals(3, session.response!!.pois.size)
    assertTrue(session.entry(0).saved)
    assertEquals(mapOf("shop|tea" to true), session.entry(1).choices)
  }

  @Test fun differentOwnersDoNotShareEntries() {
    val sessionA = PhotoTagSession()
    sessionA.bindResponse(responseWithShop(), sessionA.fingerprint("a"))
    sessionA.entries[0] = PhotoTagEntryPersist(choices = mapOf("x" to true))
    val sessionB = PhotoTagSession()
    assertTrue(sessionB.entries.isEmpty())
    assertNull(sessionB.response)
  }

  @Test fun newAnalysisDropsPreviousBranchesButCachedResultKeepsThem() {
    val session = PhotoTagSession()
    val pin = LatLon(47.7, 9.1)
    session.bindResponse(responseWithShop(), session.fingerprint("a"))
    session.entries[0] = PhotoTagEntryPersist(saved = true, targetResolved = true, targetKeyId = 42,
        choices = mapOf("name||A" to true), newPinLat = pin.latitude, newPinLon = pin.longitude)
    session.targetResults[0] = PhotoTagTargetResolveResult(emptyList(), PhotoTagTargetLoadState.Ready, null, null, pin)
    session.pendingNewPlacement[1] = pin
    session.targetSearchAnchor[0] = pin
    assertTrue(session.responseMatchesCurrent("a"))
    assertTrue(session.entry(0).saved)
    session.changeCrop(session.crop.copy(right = 0.5f))
    assertFalse(session.responseMatchesCurrent("a"))
    applyPhotoTagAnalyzeSuccess(session, responseWithShop(), session.fingerprint("a")) {}
    assertTrue(session.responseMatchesCurrent("a"))
    assertEquals(PhotoTagEntryPersist(), session.entry(0))
    assertTrue(session.pendingNewPlacement.isEmpty())
    assertTrue(session.targetResults.isEmpty())
    assertTrue(session.targetSearchAnchor.isEmpty())
  }

  @Test fun savedBranchCannotCreateAnotherNode() {
    val session = PhotoTagSession()
    val pin = LatLon(47.7, 9.1)
    val tags = mapOf("shop" to "tea", "name" to "Tea")
    val edits = mutableListOf<CreateNodeAction>()
    session.entries[0] = PhotoTagEntryPersist(targetResolved = true, newPinLat = pin.latitude, newPinLon = pin.longitude)
    session.targetSearchAnchor[0] = pin
    fun save() = session.submitNewBranch(0, tags, {
        assertEquals(pin, it)
        photoTagActivateBranchForTarget(session, 1)
    }) { action, done ->
        edits += action
        done()
    }
    save()
    photoTagSelectBranch(session, 0, true)
    assertEquals(1, session.poiIndex)
    save()
    assertEquals(listOf(CreateNodeAction(pin, tags)), edits)
  }

  @Test fun temporaryNodeAcceptsIntoEditorWithoutSaving() {
    val initial = mapOf("amenity" to "cafe")
    val draft = TagEditorDraft(initial)
    val editor = PhotoTagHost.Editor(Node(0, LatLon(47.7, 9.1), initial), { draft.tags!! }, draft::accept)
    val result = initial + ("name" to "Test")
    var edits = 0
    editor.applyReviewedTags(result) { edits++ }
    assertEquals(0, edits)
    assertEquals(result, draft.tags)
  }

  @Test fun placementIgnoresClicksFromPreviousPlacementAndOtherBranches() {
    val session = PhotoTagSession()
    val pin = LatLon(47.7, 9.1)
    val moved = LatLon(47.7001, 9.1)
    session.startPlacement(0, pin, 100)
    session.movePlacement(0, 100, moved)
    assertEquals(pin, session.pendingNewPlacement[0])
    session.movePlacement(0, 101, moved)
    assertEquals(moved, session.pendingNewPlacement[0])
    session.startPlacement(0, pin, null)
    session.movePlacement(0, 101, moved)
    session.poiIndex = 1
    session.movePlacement(0, 102, moved)
    assertEquals(pin, session.pendingNewPlacement[0])
  }

  @Test fun preparationLocksTheSnapshotAndRejectsDuplicateRequests() = runBlocking {
    val session = PhotoTagSession()
    val file = PlatformFile("photo.jpg")
    session.selectPhoto(file, false)
    session.changeCrop(session.crop.copy(right = 0.5f))
    session.changeRotation(1)
    val input = session.fingerprint(file.path)
    val wait = CompletableDeferred<Unit>()
    var calls = 0
    var advanced = 0
    fun analyze() = session.startAnalysis(this, { calls++; responseWithShop() }, { advanced++ }, { error("failed") }) { f, turns, crop ->
        assertEquals(file, f)
        assertEquals(input.rotation, turns)
        assertEquals(input.crop, crop)
        wait.await()
        byteArrayOf(1)
    }
    analyze()
    yield()
    assertTrue(session.analysis.busy)
    session.changeRotation(2)
    session.changeCrop(session.crop.copy(left = 0.1f))
    analyze()
    assertEquals(input, session.fingerprint(file.path))
    wait.complete(Unit)
    yield()
    assertEquals(1, calls)
    assertEquals(1, advanced)
    assertEquals(input, session.analyzedFingerprint)
    assertFalse(session.analysis.busy)
  }
}
