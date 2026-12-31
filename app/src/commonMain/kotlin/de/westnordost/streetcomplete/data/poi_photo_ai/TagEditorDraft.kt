package de.westnordost.streetcomplete.data.poi_photo_ai

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChanges
import de.westnordost.streetcomplete.screens.main.bottom_sheet.editedTagsToChanges

/** Mutable tag state for [EditTagsForm], survives configuration changes.
 *
 *  Sorted by key when created, restored or replaced as a whole, but not when setting [tags]: rows
 *  must not move while the user is typing. */
internal class TagEditorDraft(initial: Map<String, String>) {
    // maps are equal regardless of their order, so by default, a change of only the order would be ignored
    private var current by mutableStateOf(initial.sortedForEditor(), referentialEqualityPolicy())
    var tags: Map<String, String>
        get() = current
        set(value) { current = LinkedHashMap(value) }

    /** [result] is merged from [reviewBase] unless [reviewBase] is empty (full tag map from tag editor or quest answer). */
    fun accept(reviewBase: Map<String, String>, result: Map<String, String>) {
        val merged = if (reviewBase.isEmpty()) result else mergePhotoTagReviewOnto(tags, reviewBase, result)
        tags = merged.sortedForEditor()
    }

    fun discard(initial: Map<String, String>) {
        tags = initial.sortedForEditor()
    }

    fun confirm(original: Map<String, String>): StringMapChanges =
        editedTagsToChanges(tags, original)

    companion object {
        val saver = listSaver<TagEditorDraft, Map<String, String>>(
            save = { listOf(it.tags.toMap()) },
            restore = { TagEditorDraft(it[0]) },
        )
    }
}

/** Alphabetical by key, the blank input row last */
private fun Map<String, String>.sortedForEditor(): LinkedHashMap<String, String> =
    entries.sortedWith(compareBy({ it.key.isEmpty() }, { it.key })).associateTo(LinkedHashMap()) { it.toPair() }
