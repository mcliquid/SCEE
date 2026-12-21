package de.westnordost.streetcomplete.data.poi_photo_ai

import kotlin.test.Test
import kotlin.test.assertEquals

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
}