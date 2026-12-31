package de.westnordost.streetcomplete.data.poi_photo_ai

import android.app.Application
import android.os.Bundle
import android.os.Parcel
import androidx.compose.runtime.saveable.SaverScope
import de.westnordost.streetcomplete.data.ConflictException
import de.westnordost.streetcomplete.data.osm.edits.ElementIdProvider
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChanges
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryModify
import de.westnordost.streetcomplete.data.osm.edits.update_tags.UpdateElementTagsAction
import de.westnordost.streetcomplete.data.osm.mapdata.MapDataRepository
import de.westnordost.streetcomplete.osm.surface.SurfaceTracktypeResolution
import de.westnordost.streetcomplete.quests.tracktype.AddTracktype
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.util.ktx.nowAsEpochMilliseconds
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.matcher.any
import dev.mokkery.mock
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.Serializable
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** The saved state must survive being written to a parcel, as when Android ends the process */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TagEditorDraftParcelTest {
    private val base = mapOf("name" to "A", "phone" to "1", "shop" to "tea")

    private fun parcel(value: Any): Any {
        val out = Parcel.obtain()
        out.writeBundle(Bundle().apply { putSerializable("draft", value as Serializable) })
        val bytes = out.marshall()
        out.recycle()
        val parcel = Parcel.obtain()
        parcel.unmarshall(bytes, 0, bytes.size)
        parcel.setDataPosition(0)
        return parcel.readBundle(javaClass.classLoader)!!.getSerializable("draft", Serializable::class.java)!!
            .also { parcel.recycle() }
    }

    private fun TagEditorDraft.parceled(): TagEditorDraft {
        val saved = with(TagEditorDraft.saver) { SaverScope { it is Serializable }.save(this@parceled) }!!
        return TagEditorDraft.saver.restore(parcel(saved))!!
    }

    private fun TagEditorDraft.add(key: String, value: String) {
        addRow()
        val id = rows.last().id
        setKey(id, key)
        setValue(id, value)
    }

    @Test fun `duplicate, incomplete and blank rows keep their ids`() {
        val draft = TagEditorDraft(base)
        draft.add("name", "B")
        draft.add("name ", "C")
        draft.add("", "value")
        draft.add("incomplete", "")
        draft.addRow()
        draft.remove(draft.rows.first { it.key == "shop" }.id)

        val restored = draft.parceled()
        assertEquals(draft.rows.toSet(), restored.rows.toSet())
        assertEquals(draft.conflictingIds, restored.conflictingIds)
        assertEquals<Map<String, String>?>(base, restored.base)
        // new rows do not reuse an id
        restored.add("new", "x")
        assertEquals(restored.rows.size, restored.rows.distinctBy { it.id }.size)
    }

    @Test fun `empty draft`() {
        val draft = TagEditorDraft(base)
        draft.rows.forEach { draft.remove(it.id) }
        val restored = draft.parceled()
        assertEquals(emptyList(), restored.rows)
        assertEquals<Map<String, String>?>(base, restored.base)
    }

    @Test fun `conflicts, including with deleted tags`() {
        val draft = TagEditorDraft(base)
        draft.rows.forEach { draft.setValue(it.id, "mine") }
        draft.rebase(mapOf("name" to "B", "shop" to "tea"))
        val restored = draft.parceled()
        assertEquals(mapOf("name" to "B", "phone" to null), restored.osConflicts)
        assertNull(restored.confirm(restored.base!!))
    }

    @Test fun `formats of previous versions`() {
        val rows = arrayListOf<Any>(7, 2, "name", "A", 5, "name", "B")
        val fromRows = TagEditorDraft.saver.restore(parcel(rows))!!
        assertEquals(listOf(TagEditorRow(2, "name", "A"), TagEditorRow(5, "name", "B")), fromRows.rows)
        assertNull(fromRows.base)
        fromRows.addRow()
        assertEquals(7, fromRows.rows.last().id)

        val fromMap = TagEditorDraft.saver.restore(parcel(arrayListOf<Any>(LinkedHashMap(base))))!!
        assertEquals<Map<String, String>?>(base, fromMap.tags)
        assertNull(fromMap.base)

        val empty = TagEditorDraft.saver.restore(parcel(arrayListOf<Any>(3)))!!
        assertEquals(emptyList(), empty.rows)
        assertNull(empty.base)
    }

    private val track = mapOf("highway" to "track", "tracktype" to "grade2", "check_date:tracktype" to "2005-01-01", "ref " to " 1 ")
    private fun TagEditorDraft.confirmTrack() {
        val shown = tags!!
        val changes = StringMapChangesBuilder(shown)
        AddTracktype().applyAnswerTo(SurfaceTracktypeResolution.TracktypeOnly("grade2"), changes, pGeom(), nowAsEpochMilliseconds())
        acceptQuestAnswer(shown, changes.create())
    }
    private fun upload(changes: StringMapChanges, remoteTags: Map<String, String>): Map<String, String> {
        val repo = mock<MapDataRepository> { every { get(any(), any()) } returns way(1, listOf(1, 2), remoteTags) }
        return UpdateElementTagsAction(way(1, listOf(1, 2), track), changes)
            .createUpdates(repo, ElementIdProvider(listOf())).modifications.single().tags
    }

    @Test fun `confirmed value is protected until upload`() {
        val draft = TagEditorDraft(track)
        draft.confirmTrack()
        draft.add("name", "N")
        val changes = draft.parceled().parceled().confirm(track)!!
        assertEquals(setOf("tracktype", "check_date:tracktype", "name"), changes.changes.map { it.key }.toSet())
        assertFailsWith<ConflictException> { upload(changes, track + ("tracktype" to "grade5")) }
        assertFailsWith<ConflictException> { upload(changes, track - "tracktype") }
        assertEquals(" 1 ", upload(changes, track)["ref "])
    }

    @Test fun `rejected and undone answers stay so, further changes in OSM are conflicts`() {
        var draft = TagEditorDraft(track)
        draft.confirmTrack()
        draft.add("name", "N")
        draft = draft.parceled()
        val grade5 = track + ("tracktype" to "grade5")
        draft.rebase(grade5)
        draft = draft.parceled()
        assertEquals(mapOf<String, String?>("tracktype" to "grade5"), draft.osConflicts)
        draft.useCurrent("tracktype")
        draft = draft.parceled()
        assertEquals(true, draft.isRebased)
        val fresh = grade5 + ("tracktype" to "grade4") + ("name" to "Theirs")
        draft.rebase(fresh)
        assertEquals(mapOf<String, String?>("name" to "Theirs"), draft.osConflicts)
        draft.keepOwn("name")
        val changes = draft.parceled().confirm(fresh)!!
        assertEquals(setOf<Any>(StringMapEntryModify("name", "Theirs", "N")), changes.changes.toSet())
        assertEquals(fresh + mapOf("name" to "N", "tracktype" to "grade1"), upload(changes, fresh + ("tracktype" to "grade1")))
    }
}
