package de.westnordost.streetcomplete.data.poi_photo_ai

import androidx.compose.runtime.saveable.SaverScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TagEditorDraftTest {
  private val sample = linkedMapOf(
    "bicycle_parking" to "stands",
    "capacity" to "6",
    "covered" to "no",
  )

  @Test fun renamingKeyPrefixKeepsRowOrder() {
    val draft = TagEditorDraft(sample)
    val entries = draft.tags.entries.mapTo(mutableListOf()) { it.key to it.value }
    val i = entries.indexOfFirst { it.first == "capacity" }
    entries[i] = "zabcapacity" to entries[i].second
    draft.tags = mapOf(*entries.toTypedArray())
    assertEquals(listOf("bicycle_parking", "zabcapacity", "covered"), draft.tags.keys.toList())
    assertEquals("stands", draft.tags["bicycle_parking"])
    assertEquals("6", draft.tags["zabcapacity"])
    assertEquals("no", draft.tags["covered"])
  }

  @Test fun editValueAddRowAndDelete() {
    val draft = TagEditorDraft(sample)
    draft.tags = draft.tags.toMutableMap().also { it["capacity"] = "8" }
    draft.tags += "note" to "x"
    draft.tags -= "covered"
    assertEquals(listOf("bicycle_parking", "capacity", "note"), draft.tags.keys.toList())
    assertEquals("8", draft.tags["capacity"])
    assertEquals("x", draft.tags["note"])
  }

  @Test fun aiAcceptPreservesUnrelatedKeysAndRemovals() {
    val draft = TagEditorDraft(mapOf("amenity" to "cafe", "shop" to "tea", "note" to "keep"))
    draft.accept(mapOf("amenity" to "cafe", "shop" to "tea"), mapOf("amenity" to "cafe"))
    assertEquals(listOf("amenity", "note"), draft.tags.keys.toList())
    assertEquals("keep", draft.tags["note"])
  }

  private val unsorted = linkedMapOf(
    "website" to "w", "fuel:e10" to "yes", "addr:street" to "s", "" to "", "fuel:diesel" to "yes", "amenity" to "fuel",
  )
  private val sortedKeys = listOf("addr:street", "amenity", "fuel:diesel", "fuel:e10", "website", "")

  @Test fun sortedInitiallyWithBlankRowLast() {
    val draft = TagEditorDraft(unsorted)
    assertEquals(sortedKeys, draft.tags.keys.toList())
    assertEquals<Map<String, String>>(unsorted, draft.tags)
  }

  @Test fun sortedAfterRestoration() {
    val draft = TagEditorDraft(emptyMap())
    draft.tags = unsorted
    assertEquals(unsorted.keys.toList(), draft.tags.keys.toList())
    val saved = with(TagEditorDraft.saver) { SaverScope { true }.save(draft) }!!
    assertEquals(sortedKeys, TagEditorDraft.saver.restore(saved)!!.tags.keys.toList())
  }

  @Test fun sortedAfterAcceptingReviewOrWholeTagMap() {
    val draft = TagEditorDraft(mapOf("shop" to "tea", "" to ""))
    draft.accept(mapOf("shop" to "tea"), linkedMapOf("shop" to "tea", "website" to "w", "name" to "n"))
    assertEquals(listOf("name", "shop", "website", ""), draft.tags.keys.toList())
    draft.accept(emptyMap(), unsorted)
    assertEquals(sortedKeys, draft.tags.keys.toList())
  }

  @Test fun sortingAloneIsNoChange() {
    val original = unsorted - ""
    assertTrue(TagEditorDraft(original).confirm(original).isEmpty())
  }

  @Test fun acceptingEqualContentSortsManuallyOrderedRows() {
    val draft = TagEditorDraft(mapOf("shop" to "tea"))
    draft.tags += "name" to "n"
    assertEquals(listOf("shop", "name"), draft.tags.keys.toList())
    draft.accept(emptyMap(), draft.tags)
    assertEquals(listOf("name", "shop"), draft.tags.keys.toList())

    draft.tags = linkedMapOf("shop" to "tea", "name" to "n")
    draft.accept(mapOf("shop" to "tea"), draft.tags)
    assertEquals(listOf("name", "shop"), draft.tags.keys.toList())
    assertTrue(draft.confirm(linkedMapOf("shop" to "tea", "name" to "n")).isEmpty())
  }
}
