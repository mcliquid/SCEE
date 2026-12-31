package de.westnordost.streetcomplete.data.poi_photo_ai

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.saveable.listSaver
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChanges
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryModify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TagEditorDraftTest {
  private val sample = linkedMapOf(
    "bicycle_parking" to "stands",
    "capacity" to "6",
    "covered" to "no",
  )

  @Test fun renamingKeyPrefixKeepsRowOrder() {
    val draft = TagEditorDraft(sample)
    draft.setKey(draft.id("capacity"), "zabcapacity")
    assertEquals(listOf("bicycle_parking", "zabcapacity", "covered"), draft.tags!!.keys.toList())
    assertEquals("stands", draft.tags!!["bicycle_parking"])
    assertEquals("6", draft.tags!!["zabcapacity"])
    assertEquals("no", draft.tags!!["covered"])
  }

  @Test fun editValueAddRowAndDelete() {
    val draft = TagEditorDraft(sample)
    draft.setValue(draft.id("capacity"), "8")
    draft.add("note", "x")
    draft.remove(draft.id("covered"))
    assertEquals(listOf("bicycle_parking", "capacity", "note"), draft.tags!!.keys.toList())
    assertEquals("8", draft.tags!!["capacity"])
    assertEquals("x", draft.tags!!["note"])
  }

  @Test fun aiAcceptPreservesUnrelatedKeysAndRemovals() {
    val draft = TagEditorDraft(mapOf("amenity" to "cafe", "shop" to "tea", "note" to "keep"))
    draft.accept(mapOf("amenity" to "cafe", "shop" to "tea"), mapOf("amenity" to "cafe"))
    assertEquals(listOf("amenity", "note"), draft.tags!!.keys.toList())
    assertEquals("keep", draft.tags!!["note"])
  }

  private val unsorted = linkedMapOf(
    "website" to "w", "fuel:e10" to "yes", "addr:street" to "s", "" to "", "fuel:diesel" to "yes", "amenity" to "fuel",
  )
  private val sortedKeys = listOf("addr:street", "amenity", "fuel:diesel", "fuel:e10", "website", "")

  @Test fun sortedInitiallyWithBlankRowLast() {
    val draft = TagEditorDraft(unsorted)
    assertEquals(sortedKeys, draft.tags!!.keys.toList())
    assertEquals<Map<String, String>?>(unsorted, draft.tags)
  }

  @Test fun sortedAfterRestoration() {
    val draft = TagEditorDraft(unsorted.keys.indices.associate { "$it" to "" })
    draft.rows.zip(unsorted.toList()) { row, (key, value) ->
      draft.setKey(row.id, key)
      draft.setValue(row.id, value)
    }
    assertEquals(unsorted.keys.toList(), draft.rows.map { it.key })
    assertEquals(sortedKeys, draft.saveAndRestore().rows.map { it.key })
  }

  @Test fun sortedAfterAcceptingReviewOrWholeTagMap() {
    val draft = TagEditorDraft(mapOf("shop" to "tea", "" to ""))
    draft.accept(mapOf("shop" to "tea"), linkedMapOf("shop" to "tea", "website" to "w", "name" to "n"))
    assertEquals(listOf("name", "shop", "website", ""), draft.tags!!.keys.toList())
    draft.accept(emptyMap(), unsorted)
    assertEquals(sortedKeys, draft.tags!!.keys.toList())
  }

  @Test fun sortingAloneIsNoChange() {
    val original = unsorted - ""
    assertTrue(TagEditorDraft(original).confirm(original)!!.isEmpty())
  }

  @Test fun acceptingEqualContentSortsManuallyOrderedRows() {
    val draft = TagEditorDraft(mapOf("shop" to "tea"))
    draft.add("name", "n")
    assertEquals(listOf("shop", "name"), draft.tags!!.keys.toList())
    draft.accept(emptyMap(), draft.tags!!)
    assertEquals(listOf("name", "shop"), draft.tags!!.keys.toList())

    draft.remove(draft.id("name"))
    draft.add("name", "n")
    assertEquals(listOf("shop", "name"), draft.tags!!.keys.toList())
    draft.accept(mapOf("shop" to "tea"), draft.tags!!)
    assertEquals(listOf("name", "shop"), draft.tags!!.keys.toList())
    assertTrue(draft.confirm(linkedMapOf("shop" to "tea", "name" to "n"))!!.isEmpty())
  }

  //region rows with the same key

  private fun TagEditorDraft.id(key: String) = rows.single { it.key == key }.id
  private fun TagEditorDraft.shown() = rows.map { "${it.key}=${it.value}" }
  private fun TagEditorDraft.add(key: String, value: String) {
    addRow()
    val id = rows.last().id
    setKey(id, key)
    setValue(id, value)
  }
  private fun TagEditorDraft.saveAndRestore() =
    TagEditorDraft.saver.restore(with(TagEditorDraft.saver) { SaverScope { true }.save(this@saveAndRestore) }!!)!!

  @Test fun rowsWithSameKeyAreKeptAndEditedIndependently() {
    for (value in listOf("B", "A")) {
      val draft = TagEditorDraft(mapOf("name" to "A", "shop" to "tea"))
      draft.add("name", value)
      val (first, _, second) = draft.rows.map { it.id }
      assertEquals(listOf("name=A", "shop=tea", "name=$value"), draft.shown())
      assertEquals(setOf(first, second), draft.conflictingIds)
      assertNull(draft.tags)
      assertNull(draft.confirm(emptyMap()))

      draft.setValue(second, "C")
      assertEquals(listOf("name=A", "shop=tea", "name=C"), draft.shown())
      draft.remove(first)
      assertEquals(listOf("shop=tea", "name=C"), draft.shown())
      assertEquals(emptySet(), draft.conflictingIds)
      assertEquals(
        StringMapChanges(setOf(StringMapEntryModify("name", "A", "C"))),
        draft.confirm(mapOf("name" to "A", "shop" to "tea"))
      )
    }
  }

  @Test fun severalConflictsAreResolvedOneByOne() {
    val draft = TagEditorDraft(mapOf("a" to "1", "b" to "2", "c" to "3", "d" to "4"))
    val (a, b, c, d) = draft.rows.map { it.id }
    draft.setKey(a, "b")
    draft.setKey(c, "d ")
    assertEquals(setOf(a, b, c, d), draft.conflictingIds)
    draft.setKey(a, "x")
    assertEquals(setOf(c, d), draft.conflictingIds)
    assertNull(draft.confirm(emptyMap()))
    draft.setKey(c, "y")
    assertEquals(emptySet(), draft.conflictingIds)
    assertEquals(mapOf("x" to "1", "b" to "2", "y" to "3", "d" to "4"), draft.tags)
  }

  @Test fun rowWithEmptyKeyKeepsItsValueBesidesBlankRows() {
    val draft = TagEditorDraft(mapOf("name" to "A", "" to ""))
    draft.setKey(draft.id("name"), "")
    assertEquals(listOf("=A", "="), draft.shown())
    assertEquals(mapOf("" to "A"), draft.tags)
    assertEquals(listOf("=A", "="), draft.saveAndRestore().shown())

    val other = TagEditorDraft(mapOf("name" to "A"))
    other.setKey(other.id("name"), "")
    other.addRow()
    other.addRow()
    assertEquals(listOf("=A", "="), other.shown())

    // two values without a key cannot both be in a map
    other.setValue(other.rows.last().id, "B")
    assertNull(other.tags)
    assertEquals(2, other.conflictingIds.size)
  }

  @Test fun restorationKeepsRowsWithSameKeyAndTheirIds() {
    val draft = TagEditorDraft(mapOf("shop" to "tea", "name" to "A"))
    draft.add("name", "B")
    draft.add("name", "A")
    val restored = draft.saveAndRestore()
    assertEquals(listOf("name=A", "name=B", "name=A", "shop=tea"), restored.shown())
    assertEquals(draft.rows.toSet(), restored.rows.toSet())
    restored.addRow()
    assertEquals(5, restored.rows.distinctBy { it.id }.size)
  }

  @Test fun restorationKeepsThatAllRowsWereDeleted() {
    val draft = TagEditorDraft(mapOf("shop" to "tea"))
    draft.remove(draft.id("shop"))
    assertEquals(emptyList(), draft.saveAndRestore().rows)
  }

  @Test fun restoresPreviousMapBasedFormat() {
    val old = listSaver<Map<String, String>, Any>(save = { listOf(it) }, restore = { null })
    val saved = with(old) { SaverScope { true }.save(unsorted) }!!
    val restored = TagEditorDraft.saver.restore(saved)!!
    assertEquals<Map<String, String>?>(unsorted, restored.tags)
    assertEquals(sortedKeys, restored.rows.map { it.key })
    assertEquals(unsorted.size, restored.rows.distinctBy { it.id }.size)
  }

  @Test fun rebaseMayLeadToKeysThatAreOnlyTheSameOnceTrimmed() {
    val snapshot = mapOf("shop" to "tea")
    val draft = TagEditorDraft(snapshot)
    draft.add("name ", "mine")
    draft.accept(emptyMap(), rebasePhotoTagDraftAfterOsUpdate(snapshot, snapshot + ("name" to "theirs"), draft.tags!!))
    assertEquals(listOf("name=theirs", "name =mine", "shop=tea"), draft.shown())
    assertEquals(mapOf("name" to "theirs", "name " to "mine", "shop" to "tea"), draft.tags)
    assertEquals(2, draft.conflictingIds.size)
    assertNull(draft.confirm(snapshot))
  }

  //endregion
}
