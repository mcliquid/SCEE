package de.westnordost.streetcomplete.data.poi_photo_ai

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.saveable.listSaver
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChanges
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryAdd
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryDelete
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

  //region changes made in OSM while editing

  private val base = mapOf("name" to "A", "phone" to "1", "shop" to "tea")
  private fun edited(edit: TagEditorDraft.() -> Unit) = TagEditorDraft(base).apply(edit)
  private fun TagEditorDraft.edit(key: String, value: String) = setValue(id(key), value)
  private fun TagEditorDraft.changes() = confirm(base!!)?.changes?.toSet()

  @Test fun rebaseOnSameTagsChangesNothing() {
    val draft = edited { edit("phone", "2") }
    val rows = draft.rows
    draft.rebase(base)
    assertEquals(rows, draft.rows)
    assertEquals(false, draft.isRebased)
  }

  @Test fun rebaseTakesOverWhatWasNotEditedHere() {
    val draft = edited { edit("phone", "2"); add("note", "x") }.saveAndRestore()
    val phoneId = draft.id("phone")
    val fresh = mapOf("name" to "B", "phone" to "1", "wheelchair" to "yes")
    draft.rebase(fresh)
    assertEquals(listOf("name=B", "note=x", "phone=2", "wheelchair=yes"), draft.shown())
    assertEquals(phoneId, draft.id("phone"))
    assertEquals(emptyMap(), draft.osConflicts)
    assertEquals(setOf(StringMapEntryModify("phone", "1", "2"), StringMapEntryAdd("note", "x")), draft.changes())
  }

  @Test fun rebaseWithSameChangeOnBothSidesIsNoConflict() {
    val draft = edited { edit("phone", "2"); remove(id("shop")); add("note", "x") }
    draft.rebase(mapOf("name" to "A", "phone" to "2", "note" to "x"))
    assertEquals(emptyMap(), draft.osConflicts)
    assertEquals(emptySet(), draft.changes())
  }

  @Test fun rebaseConflictsAreDecidedByTheUser() {
    // edit and edit, edit and delete, delete and edit, add and add
    val fresh = mapOf("name" to "B", "shop" to "coffee", "note" to "y")
    fun conflicting() = edited { edit("name", "C"); edit("phone", "2"); remove(id("shop")); add("note", "x") }.also { it.rebase(fresh) }

    val draft = conflicting().saveAndRestore()
    assertEquals(mapOf("name" to "B", "phone" to null, "shop" to "coffee", "note" to "y"), draft.osConflicts)
    assertEquals(listOf("name=C", "note=x", "phone=2"), draft.shown())
    assertNull(draft.confirm(fresh))

    draft.osConflicts.keys.forEach { draft.keepOwn(it) }
    assertEquals(
      setOf(
        StringMapEntryModify("name", "B", "C"), StringMapEntryAdd("phone", "2"),
        StringMapEntryDelete("shop", "coffee"), StringMapEntryModify("note", "y", "x"),
      ),
      draft.changes()
    )

    val other = conflicting()
    other.osConflicts.keys.forEach { other.useCurrent(it) }
    assertEquals<Map<String, String>?>(fresh, other.tags)
    assertEquals(emptySet(), other.changes())
  }

  @Test fun rebaseMergesEveryCombinationOfValues() {
    val values = listOf(null, "", "A", "B", "C")
    fun tags(value: String?) = mapOf("shop" to "tea") + if (value != null) mapOf("name" to value) else emptyMap()
    for (old in values) for (own in values) for (theirs in values) {
      val draft = TagEditorDraft(tags(own), tags(old))
      draft.rebase(tags(theirs))
      val isConflict = own != old && theirs != old && own != theirs
      val message = "$old, own $own, theirs $theirs"
      assertEquals(if (isConflict) mapOf("name" to theirs) else emptyMap(), draft.osConflicts, message)
      assertEquals<Map<String, String>?>(tags(if (own == old) theirs else own), draft.tags, message)
    }
  }

  @Test fun rebaseConflictFollowsFurtherChanges() {
    val draft = edited { edit("name", "C") }
    draft.rebase(base + ("name" to "B"))
    draft.rebase(base + ("name" to "D") + ("wheelchair" to "yes"))
    assertEquals(mapOf<String, String?>("name" to "D"), draft.osConflicts)
    draft.keepOwn("name")
    draft.rebase(base + ("name" to "E") + ("wheelchair" to "yes"))
    assertEquals(mapOf<String, String?>("name" to "E"), draft.osConflicts)
    draft.edit("name", "E") // typing the current value resolves it, too
    assertEquals(emptyMap(), draft.osConflicts)
    assertEquals(emptySet(), draft.changes())
  }

  @Test fun rebaseBackToTheOriginalValueIsNoConflict() {
    val draft = edited { edit("name", "C") }
    draft.rebase(base + ("name" to "B"))
    draft.rebase(base)
    draft.keepOwn("name")
    assertEquals(setOf(StringMapEntryModify("name", "A", "C")), draft.changes())
  }

  @Test fun rebaseKeepsInvalidAndDuplicateRows() {
    val draft = edited { add("name", "Z"); add("shop ", "x"); add("", "value"); add("incomplete", ""); addRow() }
    val own = draft.rows
    draft.rebase(mapOf("name" to "B", "phone" to "3", "shop" to "tea"))
    assertEquals(own.filter { it.key != "phone" }.toSet(), draft.rows.filter { it.key != "phone" }.toSet())
    assertEquals("3", draft.rows.single { it.key == "phone" }.value)
    assertEquals(mapOf<String, String?>("name" to "B"), draft.osConflicts)
    assertEquals(4, draft.conflictingIds.size)
    assertNull(draft.confirm(draft.base!!))
  }

  @Test fun rebaseAfterAllRowsWereDeleted() {
    val draft = edited { rows.forEach { remove(it.id) } }.saveAndRestore()
    draft.rebase(base + ("wheelchair" to "yes"))
    assertEquals(listOf("wheelchair=yes"), draft.shown())
    draft.rebase(base + ("name" to "B") + ("wheelchair" to "yes"))
    assertEquals(mapOf<String, String?>("name" to "B"), draft.osConflicts)
  }

  @Test fun draftsSavedWithoutBaseTreatEveryDifferenceAsConflict() {
    val rowFormat = listOf<Any>(5, 0, "name", "A", 3, "phone", "2", 4, "phone", "3")
    val rowSaver = listSaver<Unit, Any>(save = { rowFormat }, restore = { null })
    val mapSaver = listSaver<Unit, Any>(save = { listOf(mapOf("name" to "A", "phone" to "2")) }, restore = { null })
    for (saver in listOf(rowSaver, mapSaver)) {
      val draft = TagEditorDraft.saver.restore(with(saver) { SaverScope { true }.save(Unit) }!!)!!
      assertNull(draft.base)
      val shown = draft.shown()
      draft.rebase(mapOf("name" to "B", "phone" to "1", "wheelchair" to "yes"))
      assertEquals(shown, draft.shown())
      assertEquals(mapOf<String, String?>("name" to "B", "phone" to "1", "wheelchair" to "yes"), draft.osConflicts)
      assertNull(draft.confirm(draft.base!!))
      draft.osConflicts.keys.forEach { draft.useCurrent(it) }
      // rows with the same key are for the user to resolve
      val phones = draft.rows.filter { it.key == "phone" }
      if (saver == rowSaver) {
        assertEquals(listOf("2", "3"), phones.map { it.value })
        assertEquals(mapOf<String, String?>("phone" to "1"), draft.osConflicts)
        draft.remove(phones[1].id)
        draft.useCurrent("phone")
      }
      assertEquals(emptySet(), draft.changes())
    }
  }

  @Test fun decidingOnOneTagKeepsTheDecisionOnItsManuallyEditedCheckDate() {
    val old = mapOf("name" to "A", "name:lastcheck" to "2010-01-01")
    val fresh = mapOf("name" to "B", "name:lastcheck" to "2020-01-01")
    for (keepFirst in listOf(true, false)) {
      val draft = TagEditorDraft(old)
      draft.edit("name", "mine")
      draft.edit("name:lastcheck", "2026-01-01")
      draft.rebase(fresh)
      if (keepFirst) draft.keepOwn("name:lastcheck")
      draft.useCurrent("name")
      if (!keepFirst) {
        assertEquals(mapOf<String, String?>("name:lastcheck" to "2020-01-01"), draft.osConflicts)
        draft.keepOwn("name:lastcheck")
      }
      assertEquals(listOf("name=B", "name:lastcheck=2026-01-01"), draft.shown())
      // the check date is a statement about the value, so it is protected, too
      assertEquals(setOf(StringMapEntryModify("name:lastcheck", "2020-01-01", "2026-01-01"), StringMapEntryModify("name", "B", "B")), draft.changes())
    }
  }

  @Test fun partialDecisionsSurviveRepeatedRestorationAndFurtherChanges() {
    var draft = edited { edit("name", "C"); edit("phone", "2"); edit("shop", "x") }
    draft.rebase(mapOf("name" to "B", "phone" to "3", "shop" to "y"))
    draft.keepOwn("name")
    draft = draft.saveAndRestore()
    draft.useCurrent("phone")
    draft = draft.saveAndRestore().saveAndRestore()
    assertEquals(mapOf<String, String?>("shop" to "y"), draft.osConflicts)
    assertEquals(listOf("name=C", "phone=3", "shop=x"), draft.shown())
    draft.rebase(mapOf("name" to "B", "phone" to "4", "shop" to "y"))
    draft.keepOwn("shop")
    draft = draft.saveAndRestore()
    assertTrue(draft.isRebased)
    assertEquals(setOf(StringMapEntryModify("name", "B", "C"), StringMapEntryModify("shop", "y", "x")), draft.changes())
    draft.rebase(mapOf("name" to "D", "phone" to "4", "shop" to "y"))
    assertEquals(mapOf<String, String?>("name" to "D"), draft.osConflicts)
  }

  //endregion

  //region changes made in OSM while there are several rows with the same key

  @Test fun currentDataDoesNotReplaceSeveralRows() {
    for ((renamedTo, restore) in listOf("name" to false, "name " to false, "name" to true)) {
      var draft = TagEditorDraft(mapOf("name" to "A", "phone" to "1"))
      draft.edit("name", "mine")
      draft.edit("phone", "2")
      draft.setKey(draft.id("phone"), renamedTo)
      draft.rebase(mapOf("name" to "B", "phone" to "1"))
      if (restore) draft = draft.saveAndRestore()
      val rows = draft.rows

      draft.useCurrent("name")
      draft.keepOwn("name")
      assertEquals(rows, draft.rows)
      assertEquals(mapOf<String, String?>("name" to "B"), draft.osConflicts)
      assertNull(draft.confirm(draft.base!!))

      draft.setKey(draft.rows.single { it.value == "2" }.id, "phone")
      assertEquals(emptySet(), draft.conflictingIds)
      assertEquals(mapOf<String, String?>("name" to "B"), draft.osConflicts)
      draft.useCurrent("name")
      assertEquals(listOf("name=B", "phone=2"), draft.shown())
      assertEquals(setOf(StringMapEntryModify("phone", "1", "2")), draft.changes())
    }
  }

  @Test fun identicalRowsAreNotReplacedIfTheTagWasDeletedInOsm() {
    val draft = edited { edit("name", "mine"); add("name", "mine"); add("shop", "tea"); edit("phone", "2") }
    draft.rebase(emptyMap())
    val rows = draft.rows
    draft.useCurrent("name")
    draft.useCurrent("shop")
    assertEquals(rows, draft.rows)
    // decisions on other tags are still possible
    draft.useCurrent("phone")
    assertEquals(listOf("name=mine", "name=mine", "shop=tea", "shop=tea"), draft.shown())
    assertEquals(4, draft.conflictingIds.size)

    draft.remove(rows.last { it.key == "name" }.id)
    draft.useCurrent("name")
    assertEquals(listOf("shop=tea", "shop=tea"), draft.shown())
    draft.remove(rows.last { it.key == "shop" }.id)
    draft.keepOwn("shop")
    assertEquals(setOf(StringMapEntryAdd("shop", "tea")), draft.changes())
  }

  //endregion

  //region existing tags with surrounding whitespace

  @Test fun tagWithWhitespaceAddedInOsmIsATagOfItsOwn() {
    for (key in listOf("name ", " name")) {
      val fresh = base + (key to "remote") + ("phone " to " 5 ")
      var draft = edited { edit("phone", "mine") }
      draft.rebase(fresh)
      draft.osConflicts.keys.forEach { draft.useCurrent(it) }
      draft = draft.saveAndRestore()
      assertEquals(emptySet(), draft.conflictingIds)
      assertEquals(fresh + ("phone" to "mine"), draft.tags)
      assertEquals(setOf(StringMapEntryModify("phone", "1", "mine")), draft.changes())
      draft.rebase(fresh - key)
      assertEquals(setOf(StringMapEntryModify("phone", "1", "mine")), draft.changes())
    }
  }

  @Test fun untouchedWhitespaceIsNoChange() {
    val osTags = mapOf("name" to " A ", " ref " to "1", " " to " ", "phone" to "1")
    val draft = TagEditorDraft(osTags)
    assertEquals(emptySet(), draft.changes())
    draft.edit("phone", " 2 ")
    assertEquals(setOf(StringMapEntryModify("phone", "1", "2")), draft.changes())
    draft.rebase(osTags + ("name" to "B "))
    assertEquals(setOf(StringMapEntryModify("phone", "1", "2")), draft.changes())
  }

  @Test fun whitespaceIsOnlyCorrectedExplicitly() {
    val osTags = mapOf("name" to " A ", "ref " to "1", "phone" to "1")
    val draft = TagEditorDraft(osTags)
    draft.edit("ref ", "2")
    assertEquals(setOf(StringMapEntryModify("ref ", "1", "2")), draft.changes())
    draft.setKey(draft.id("ref "), "ref")
    draft.edit("name", "A")
    assertEquals(
      setOf(StringMapEntryModify("name", " A ", "A"), StringMapEntryDelete("ref ", "1"), StringMapEntryAdd("ref", "2")),
      draft.changes()
    )
  }

  @Test fun conflictAboutTagWithWhitespaceDoesNotAffectTheOneWithout() {
    val osTags = mapOf("name" to "A", "name " to "1", "phone" to "1")
    fun conflicting(fresh: Map<String, String>) = TagEditorDraft(osTags).apply { edit("name ", "mine"); edit("phone", "2"); rebase(fresh) }
    val phone = StringMapEntryModify("phone", "1", "2")

    val changed = osTags + ("name " to "2")
    conflicting(changed).run {
      assertEquals(mapOf<String, String?>("name " to "2"), osConflicts)
      useCurrent("name ")
      assertEquals(setOf(phone), changes())
    }
    conflicting(changed).run {
      keepOwn("name ")
      assertEquals(setOf(phone, StringMapEntryModify("name ", "2", "mine")), changes())
    }
    val deleted = osTags - "name "
    conflicting(deleted).saveAndRestore().run {
      assertEquals(mapOf<String, String?>("name " to null), osConflicts)
      useCurrent("name ")
      assertEquals(setOf(phone), changes())
    }
    // as there is no such tag anymore, the key is one entered by the user, i.e. the same as "name"
    conflicting(deleted).run {
      keepOwn("name ")
      assertEquals(2, conflictingIds.size)
      assertNull(changes())
      setKey(id("name "), "alt_name")
      assertEquals(setOf(phone, StringMapEntryAdd("alt_name", "mine")), changes())
    }
  }

  @Test fun typedKeyWithWhitespaceDoesNotTurnIntoOneAddedInOsm() {
    val draft = edited { setKey(id("name"), "name "); edit("name ", "mine") }
    val fresh = base + ("name " to "remote")
    draft.rebase(fresh)
    assertEquals(listOf("name=mine", "name =remote", "phone=1", "shop=tea"), draft.shown())
    assertEquals(setOf(StringMapEntryModify("name", "A", "mine")), draft.changes())
  }

  //endregion
}
