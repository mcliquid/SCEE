package de.westnordost.streetcomplete.data.poi_photo_ai

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChanges
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryDelete
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryModify
import de.westnordost.streetcomplete.osm.getKeyOfLastCheckDateKey
import de.westnordost.streetcomplete.osm.getLastCheckDateKeys
import de.westnordost.streetcomplete.osm.isCheckDateKey
import de.westnordost.streetcomplete.screens.main.bottom_sheet.editedTagsToChanges

/** One row in the tag editor. While editing, several rows may have the same [key], so only the [id]
 *  identifies a row. */
internal data class TagEditorRow(val id: Int, val key: String, val value: String) {
    val isBlank get() = key.isBlank() && value.isBlank()
}

/** The values of the tags a quest answer changed or confirmed: [before] the answer and as [answered].
 *  Null means that there is no such tag. */
private data class QuestAnswer(val before: Map<String, String?>, val answered: Map<String, String?>)

/** Mutable tag state for [EditTagsForm], survives configuration changes.
 *
 *  Sorted by key when created, restored or replaced as a whole, but not when editing single rows:
 *  rows must not move while the user is typing. */
internal class TagEditorDraft private constructor(initialRows: List<TagEditorRow>, private var nextId: Int) {
    constructor(initial: Map<String, String>, base: Map<String, String>? = initial) : this(emptyList(), 0) {
        replaceAll(initial)
        this.base = base
    }

    var rows by mutableStateOf(initialRows.sortedForEditor())
        private set

    /** The OSM tags the rows are an edit of. Null if restored from a version that did not save them.
     *  Use [rebase] to change it for an element that exists in OSM. */
    var base: Map<String, String>? by mutableStateOf(null)

    /** Quest answers that were not undone since, see [dropUndoneAnswers] */
    private var answers by mutableStateOf(emptyList<QuestAnswer>())

    /** Current OSM values (null = deleted) of tags that were edited here and changed in OSM */
    private var osChanges by mutableStateOf(emptyMap<String, String?>())

    /** Those [osChanges] the user has not decided on yet. They block confirmation. */
    val osConflicts: Map<String, String?>
        get() = osChanges.filterNot { (key, value) -> isShownAs(key, value) }

    /** Whether [rebase] found any changes made in OSM that were not made here, too */
    var isRebased by mutableStateOf(false)
        private set

    /** Rows that stand for the same tag, see [keyOf]: only one of their values could be saved */
    val conflictingIds: Set<Int>
        get() = filledRows.groupBy(::keyOf).values
            .filter { it.size > 1 }.flatten().mapTo(HashSet()) { it.id }

    private val filledRows get() = rows.filter { !it.isBlank || it.key.isNotEmpty() && base?.get(it.key) == it.value }

    /** The key of the tag this row stands for. As typed keys are trimmed on confirmation, only a key
     *  that exists like this in OSM may have surrounding whitespace: it is a different tag there. */
    fun keyOf(row: TagEditorRow): String =
        if (base?.containsKey(row.key) == true || row.key in osChanges) row.key else row.key.trim()

    private fun rowsOf(key: String) = filledRows.filter { keyOf(it) == key }

    /** The value [key] would be saved with, null if there is no such tag or it is ambiguous */
    fun valueOf(key: String): String? = rowsOf(key).singleOrNull()?.value?.let { if (it == base?.get(key)) it else it.trim() }

    private fun isShownAs(key: String, value: String?): Boolean =
        if (value == null) rowsOf(key).isEmpty() else valueOf(key) == value

    /** The rows as (untrimmed) tags in the order of the rows, or null if a value would be lost
     *  because several rows have exactly the same key.
     *
     *  Keys that are only the same once trimmed are no reason for null: Photo AI must be able to
     *  continue with these, see [rebasePhotoTagDraftAfterOsUpdate]. */
    val tags: Map<String, String>?
        get() {
            val filled = filledRows
            val filledKeys = filled.mapTo(HashSet()) { it.key }
            if (filledKeys.size < filled.size) return null
            // a blank row must not replace the value of a row with (still) empty key
            return rows.filter { it in filled || it.key !in filledKeys }.associate { it.key to it.value }
        }

    fun setKey(id: Int, key: String) {
        rows = rows.map { if (it.id == id) it.copy(key = key) else it }
        dropUndoneAnswers()
    }

    fun setValue(id: Int, value: String) {
        rows = rows.map { if (it.id == id) it.copy(value = value) else it }
        dropUndoneAnswers()
    }

    fun remove(id: Int) {
        rows = rows.filterNot { it.id == id }
        dropUndoneAnswers()
    }

    /** Adds an empty row unless there already is one */
    fun addRow() {
        if (rows.none { it.key.isEmpty() && it.value.isEmpty() }) rows += TagEditorRow(nextId++, "", "")
    }

    /** [result] is merged from [reviewBase] unless [reviewBase] is empty (full tag map from tag editor or quest answer). */
    fun accept(reviewBase: Map<String, String>, result: Map<String, String>) {
        setRows(if (reviewBase.isEmpty()) result else mergePhotoTagReviewOnto(tags ?: return, reviewBase, result))
        dropUndoneAnswers()
    }

    /** Starts over with these [tags] */
    fun replaceAll(tags: Map<String, String>) {
        answers = emptyList()
        setRows(tags)
    }

    private fun setRows(tags: Map<String, String>) {
        rows = tags.map { (key, value) -> TagEditorRow(nextId++, key, value) }.sortedForEditor()
    }

    //region quest answers

    /** Applies the [changes] of a quest that was answered for [questTags], i.e. the tags as shown */
    fun acceptQuestAnswer(questTags: Map<String, String>, changes: StringMapChanges) {
        val keys = changes.changes.mapTo(HashSet()) { it.key }
        // a new check date for a tag also is a statement about its value, even if the quest did not set it
        keys += changes.changes.filter { it !is StringMapEntryDelete }.mapNotNull { getKeyOfLastCheckDateKey(it.key) }.filter { it in questTags }
        val before = keys.associateWith(::valueOf)
        setRows(questTags.toMutableMap().also { changes.applyTo(it) })
        answers += QuestAnswer(before, keys.associateWith(::valueOf))
        dropUndoneAnswers()
    }

    /** An answer does not hold anymore as soon as any of its tags was removed or set (back) to
     *  another value the user did not come up with, i.e. the one before the answer or the one in OSM.
     *
     *  Then, its check dates are reset, too, unless edited since or also set by another answer. Its
     *  other changes are kept. */
    private fun dropUndoneAnswers() {
        followRenamedCheckDates()
        while (true) {
            val undone = answers.find { answer ->
                answer.answered.any { (key, value) ->
                    !isShownAs(key, value) && listOf(null, base?.get(key), answer.before[key]).any { isShownAs(key, it) }
                        && !isRenamedCheckDate(key, value)
                }
            } ?: return
            val index = answers.indexOf(undone)
            answers -= undone
            // dates that were edited or deleted since are not replaced by the ones before the answer
            val editedDates = undone.answered
                .filter { (key, value) -> value != null && isCheckDateKey(key) && !isShownAs(key, value) }
                .map { getKeyOfLastCheckDateKey(it.key) }
            for ((key, value) in undone.answered) {
                val before = undone.before[key]
                val isSharedDate = answers.any { key in it.answered && it.answered[key] == value }
                val isReplacedDate = value == null && getKeyOfLastCheckDateKey(key) in editedDates
                if (isCheckDateKey(key) && isShownAs(key, value) && !isSharedDate && !isReplacedDate) show(key, before)
                // as if later answers had been given without this one
                answers = answers.mapIndexed { i, later ->
                    if (i >= index && key in later.before && later.before[key] == value) later.copy(before = later.before + (key to before)) else later
                }
            }
        }
    }

    /** A check date set by an answer still is the one of that answer if only its key was changed to
     *  another one with the same meaning. So, treat it as if the answer had set that one instead. */
    private fun followRenamedCheckDates() {
        for ((key, date) in answers.flatMap { it.answered.entries }) {
            if (date == null || rowsOf(key).isNotEmpty()) continue
            val newKey = getLastCheckDateKeys(getKeyOfLastCheckDateKey(key) ?: continue).find { alias ->
                isShownAs(alias, date) && base?.get(alias) != date && answers.none { it.answered[alias] == date }
            } ?: continue
            answers = answers.map { answer ->
                if (answer.answered[key] != date) return@map answer
                // the date before may be the one of an earlier answer, i.e. also renamed
                val before = if (answer.before[key] == date && base?.get(key) != date) mapOf(key to null, newKey to date)
                    else mapOf(newKey to (answer.before[newKey] ?: base?.get(newKey)))
                QuestAnswer(answer.before + before, answer.answered + mapOf(key to null, newKey to date))
            }
        }
    }

    /** Keys whose value is the same as in [original] but was confirmed, either by a quest answer or
     *  because its check date was changed */
    private fun confirmedKeys(original: Map<String, String>): Set<String> {
        val answered = answers.flatMap { it.answered.entries }.filter { (key, value) -> isShownAs(key, value) }.map { it.key }
        val checked = rows.map(::keyOf).filter { valueOf(it) != null && valueOf(it) != original[it] }.mapNotNull(::getKeyOfLastCheckDateKey)
        return (answered + checked).filterTo(HashSet()) { original[it] != null && valueOf(it) == original[it] }
    }

    /** Whether the user renamed the check date [key] that an answer set to [date], which does not undo
     *  the answer. While typing, the new key is not a check date key yet, so compare the date, too. */
    private fun isRenamedCheckDate(key: String, date: String?): Boolean {
        val checkedKey = getKeyOfLastCheckDateKey(key) ?: return false
        return date != null && filledRows.any { row ->
            val rowKey = keyOf(row)
            rowKey != key && row.value != base?.get(rowKey) && answers.none { it.answered[rowKey] == row.value }
                && (row.value == date || getKeyOfLastCheckDateKey(rowKey) == checkedKey)
        }
    }

    //endregion

    /** The difference to [original], null if there are [conflictingIds] or [osConflicts].
     *
     *  Like in the answer of a normal quest, values that were confirmed to be unchanged are part of
     *  it, so that it is a conflict if someone else changes these until the upload. */
    fun confirm(original: Map<String, String>): StringMapChanges? {
        if (conflictingIds.isNotEmpty() || osConflicts.isNotEmpty()) return null
        val changes = editedTagsToChanges(tags ?: return null, original)
        if (changes.isEmpty()) return changes
        return StringMapChanges(changes.changes + confirmedKeys(original).map { StringMapEntryModify(it, original.getValue(it), original.getValue(it)) })
    }

    //region changes made in OSM while editing

    /** Makes this an edit of the [current] OSM tags: what changed in OSM since [base] is taken over,
     *  except for tags also edited (or confirmed) here. These become [osConflicts].
     *
     *  If [base] is unknown, so is who changed what: then every difference is a conflict. */
    fun rebase(current: Map<String, String>) {
        val old = base
        if (old == current) return
        if (old != null) rows = rows.map {
            // a typed key must not turn into the one with the same whitespace that was added in OSM
            if (it.key in current && keyOf(it) != it.key) it.copy(id = nextId++, key = keyOf(it)) else it
        }
        val changedKeys = if (old != null) (old.keys + current.keys).filter { old[it] != current[it] } else emptyList()
        // which tag a row stands for depends on the base, so look this up before changing it
        val confirmed = old?.let { confirmedKeys(it) }.orEmpty()
        val untouched = changedKeys
            .filter { key -> key !in confirmed && key !in osChanges && isShownAs(key, old?.get(key)) }
            .associateWith { rowsOf(it) }
        osChanges = osChanges + (changedKeys - untouched.keys).associateWith { current[it] }
        base = current
        answers = answers.map { answer ->
            answer.copy(before = answer.before.mapValues { (key, value) -> if (old != null && value == old[key]) current[key] else value })
        }

        if (old == null) osChanges = (current.keys + filledRows.map(::keyOf).filter { it.isNotEmpty() }).associateWith { current[it] }
        for ((key, shown) in untouched) show(key, current[key], shown)
        osChanges = osConflicts
        if (untouched.isNotEmpty() || osChanges.isNotEmpty()) isRebased = true
        dropUndoneAnswers()
        rows = rows.sortedForEditor()
    }

    /** Whether several rows are in conflict with each other about [key]. The user must decide on
     *  these before deciding between the own edit and OSM. */
    fun isAmbiguous(key: String): Boolean = rowsOf(key).size > 1

    /** Resolves an [osConflicts] entry in favor of the own edit */
    fun keepOwn(key: String) {
        if (!isAmbiguous(key)) osChanges -= key
    }

    /** Resolves an [osConflicts] entry in favor of the current OSM value */
    fun useCurrent(key: String) {
        if (key !in osConflicts || isAmbiguous(key)) return
        show(key, base?.get(key))
        osChanges -= key
        dropUndoneAnswers()
        rows = rows.sortedForEditor()
    }

    /** Replaces the rows [shown] for [key]. A changed row gets a new id because its text fields only
     *  read the initial value of a row */
    private fun show(key: String, value: String?, shown: List<TagEditorRow> = rowsOf(key)) {
        val row = value?.let { TagEditorRow(nextId++, key, it) }
        rows = if (row != null && shown.size == 1) rows.map { if (it == shown.single()) row else it }
            else rows - shown.toSet() + listOfNotNull(row)
    }

    //endregion

    companion object {
        /** nextId, base, osChanges, answers, isRebased, then id, key and value of each row */
        val saver = listSaver<TagEditorDraft, Any?>(
            save = { draft ->
                val answers = draft.answers.mapTo(ArrayList()) { arrayListOf(HashMap(it.before), HashMap(it.answered)) }
                listOf(draft.nextId, draft.base?.let { HashMap(it) }, HashMap(draft.osChanges), answers, draft.isRebased) +
                    draft.rows.flatMap { listOf(it.id, it.key, it.value) }
            },
            restore = { saved ->
                val first = saved.first()
                if (first is Map<*, *>) { // saved by a version that only knew unique keys
                    TagEditorDraft(first.toTags(), base = null)
                } else {
                    val hasBase = saved.getOrNull(2) is Map<*, *> // previously, the rows directly followed nextId
                    val rows = saved.drop(if (hasBase) 5 else 1)
                        .chunked(3) { (id, key, value) -> TagEditorRow(id as Int, key as String, value as String) }
                    TagEditorDraft(rows, first as Int).apply {
                        if (hasBase) {
                            base = (saved[1] as Map<*, *>?)?.toTags()
                            osChanges = (saved[2] as Map<*, *>).toNullableTags()
                            answers = (saved[3] as List<*>).map { answer ->
                                val (before, answered) = (answer as List<*>).map { (it as Map<*, *>).toNullableTags() }
                                QuestAnswer(before, answered)
                            }
                            isRebased = saved[4] as Boolean
                        }
                    }
                }
            },
        )

        private fun Map<*, *>.toTags() = entries.associate { it.key as String to it.value as String }
        private fun Map<*, *>.toNullableTags() = entries.associate { it.key as String to it.value as String? }
    }
}

/** Alphabetical by key, empty keys (the blank input row) last */
private fun List<TagEditorRow>.sortedForEditor(): List<TagEditorRow> =
    sortedWith(compareBy({ it.key.isEmpty() }, { it.key }, { it.isBlank }))
