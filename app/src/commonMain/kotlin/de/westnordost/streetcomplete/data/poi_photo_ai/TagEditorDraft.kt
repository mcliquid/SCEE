package de.westnordost.streetcomplete.data.poi_photo_ai

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChanges
import de.westnordost.streetcomplete.screens.main.bottom_sheet.editedTagsToChanges

/** One row in the tag editor. While editing, several rows may have the same [key], so only the [id]
 *  identifies a row. */
internal data class TagEditorRow(val id: Int, val key: String, val value: String) {
    val isBlank get() = key.isBlank() && value.isBlank()
}

/** Mutable tag state for [EditTagsForm], survives configuration changes.
 *
 *  Sorted by key when created, restored or replaced as a whole, but not when editing single rows:
 *  rows must not move while the user is typing. */
internal class TagEditorDraft private constructor(initialRows: List<TagEditorRow>, private var nextId: Int) {
    constructor(initial: Map<String, String>) : this(emptyList(), 0) { replaceAll(initial) }

    var rows by mutableStateOf(initialRows.sortedForEditor())
        private set

    /** Rows whose keys are the same once trimmed: only one of their values could be saved */
    val conflictingIds: Set<Int>
        get() = rows.filterNot { it.isBlank }.groupBy { it.key.trim() }.values
            .filter { it.size > 1 }.flatten().mapTo(HashSet()) { it.id }

    /** The rows as (untrimmed) tags in the order of the rows, or null if a value would be lost
     *  because several rows have exactly the same key.
     *
     *  Keys that are only the same once trimmed are no reason for null: Photo AI must be able to
     *  continue with these, see [rebasePhotoTagDraftAfterOsUpdate]. */
    val tags: Map<String, String>?
        get() {
            val filled = rows.filterNot { it.isBlank }
            val filledKeys = filled.mapTo(HashSet()) { it.key }
            if (filledKeys.size < filled.size) return null
            // a blank row must not replace the value of a row with (still) empty key
            return rows.filter { !it.isBlank || it.key !in filledKeys }.associate { it.key to it.value }
        }

    fun setKey(id: Int, key: String) {
        rows = rows.map { if (it.id == id) it.copy(key = key) else it }
    }

    fun setValue(id: Int, value: String) {
        rows = rows.map { if (it.id == id) it.copy(value = value) else it }
    }

    fun remove(id: Int) {
        rows = rows.filterNot { it.id == id }
    }

    /** Adds an empty row unless there already is one */
    fun addRow() {
        if (rows.none { it.key.isEmpty() && it.value.isEmpty() }) rows += TagEditorRow(nextId++, "", "")
    }

    /** [result] is merged from [reviewBase] unless [reviewBase] is empty (full tag map from tag editor or quest answer). */
    fun accept(reviewBase: Map<String, String>, result: Map<String, String>) {
        replaceAll(if (reviewBase.isEmpty()) result else mergePhotoTagReviewOnto(tags ?: return, reviewBase, result))
    }

    fun replaceAll(tags: Map<String, String>) {
        rows = tags.map { (key, value) -> TagEditorRow(nextId++, key, value) }.sortedForEditor()
    }

    /** null if there are [conflictingIds] */
    fun confirm(original: Map<String, String>): StringMapChanges? =
        if (conflictingIds.isEmpty()) tags?.let { editedTagsToChanges(it, original) } else null

    companion object {
        val saver = listSaver<TagEditorDraft, Any>(
            save = { draft -> listOf(draft.nextId) + draft.rows.flatMap { listOf(it.id, it.key, it.value) } },
            restore = { saved ->
                val first = saved.first()
                if (first is Map<*, *>) { // saved by a version that only knew unique keys
                    TagEditorDraft(first.entries.associate { it.key as String to it.value as String })
                } else {
                    val rows = saved.drop(1).chunked(3) { (id, key, value) -> TagEditorRow(id as Int, key as String, value as String) }
                    TagEditorDraft(rows, first as Int)
                }
            },
        )
    }
}

/** Alphabetical by key, empty keys (the blank input row) last */
private fun List<TagEditorRow>.sortedForEditor(): List<TagEditorRow> =
    sortedWith(compareBy({ it.key.isEmpty() }, { it.key }, { it.isBlank }))
