package de.westnordost.streetcomplete.data.upload

import de.westnordost.streetcomplete.data.ConflictException
import de.westnordost.streetcomplete.data.download.tiles.DownloadedTilesController
import de.westnordost.streetcomplete.data.externalsource.ExternalSourceQuestController
import de.westnordost.streetcomplete.data.osm.edits.ElementEditAction
import de.westnordost.streetcomplete.data.osm.edits.ElementEditsController
import de.westnordost.streetcomplete.data.osm.edits.upload.ElementEditUploader
import de.westnordost.streetcomplete.data.osm.edits.upload.ElementEditsUploader
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.osmnotes.edits.NoteEditsController
import de.westnordost.streetcomplete.data.osmnotes.edits.NoteEditsUploader
import de.westnordost.streetcomplete.data.user.UserLoginController
import de.westnordost.streetcomplete.data.user.UserLoginSource
import de.westnordost.streetcomplete.testutils.edit
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import dev.mokkery.answering.repeat
import dev.mokkery.answering.returns
import dev.mokkery.answering.sequentially
import dev.mokkery.answering.throws
import dev.mokkery.every
import dev.mokkery.everySuspend
import dev.mokkery.matcher.any
import dev.mokkery.mock
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondOk
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlin.test.Test
import kotlin.test.assertEquals

class DiscardedEditsTest {
    private val edits = DiscardedEdits()
    private fun discard() = edits.onDiscarded("AddFuelTypes", LatLon(0.0, 0.0))

    @Test fun `edits are reported together when the upload is finished`() {
        repeat(3) { discard() }
        assertEquals(0, edits.count.value)
        edits.onFinished()
        assertEquals(3, edits.count.value)
        edits.onFinished() // nothing discarded in next upload
        assertEquals(3, edits.count.value)
    }

    @Test fun `edits discarded while the message is shown are not lost`() {
        discard()
        edits.onFinished()
        discard()
        edits.onFinished()
        assertEquals(2, edits.count.value) // one total, not one count per upload
        edits.onShown(1)
        assertEquals(1, edits.count.value)
        edits.onShown(1)
        assertEquals(0, edits.count.value)
    }

    @Test fun `edits are counted once if another upload attempt finishes in between`() {
        discard()
        edits.onFinished()
        discard()
        edits.onShown(1)
        edits.onFinished()
        edits.onFinished()
        assertEquals(1, edits.count.value)
    }

    @Test fun `successful upload reports nothing`() {
        edits.onStarted()
        edits.onUploaded("AddFuelTypes", LatLon(0.0, 0.0))
        edits.onFinished()
        assertEquals(0, edits.count.value)
    }

    @Test fun `conflicts during a real upload are counted once each`() = runBlocking {
        val action: ElementEditAction = mock { every { elementKeys } returns emptyList() }
        val editsController = mock<ElementEditsController> {
            every { claimOldestUnsynced(any()) } sequentially {
                returns(edit(id = 1, action = action))
                returns(edit(id = 2, action = action))
                repeat { returns(null) }
            }
            every { getAllUnsynced() } returns emptyList()
            every { unsyncedEditIdsNeedingUserAttention() } returns emptyList()
        }
        val noteEdits = mock<NoteEditsController> { every { getOldestUnsynced() } returns null }
        val external = mock<ExternalSourceQuestController>()
        val single = mock<ElementEditUploader> { everySuspend { upload(any(), any()) } throws ConflictException() }
        val client = HttpClient(MockEngine { respondOk("") })
        val uploader = Uploader(
            NoteEditsUploader(noteEdits, mock(), mock(), mock(), mock(), mock()),
            ElementEditsUploader(editsController, noteEdits, mock(), single, mock(), mock(), external, mock()),
            DownloadedTilesController(mock()), mock<UserLoginSource> { every { isLoggedIn } returns true },
            VersionIsBannedChecker(client, "https://example.invalid/ban", "test"),
            UserLoginController(inMemoryPrefs()), Mutex(), external, mock(),
        )
        uploader.addListener(edits)
        uploader.upload()
        assertEquals(2, edits.count.value)
        uploader.upload()
        assertEquals(2, edits.count.value)
        client.close()
    }
}
