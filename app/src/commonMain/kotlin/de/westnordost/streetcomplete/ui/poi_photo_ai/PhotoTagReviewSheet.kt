package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Checkbox
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagReview
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagReviewRow
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagReviewRowKind
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.poi_photo_ai_opening_hours_invalid
import de.westnordost.streetcomplete.resources.poi_photo_ai_proposals_header
import de.westnordost.streetcomplete.resources.poi_photo_ai_replace_different
import de.westnordost.streetcomplete.resources.poi_photo_ai_replace_same
import de.westnordost.streetcomplete.resources.poi_photo_ai_review_apply_editor
import de.westnordost.streetcomplete.resources.poi_photo_ai_review_removed
import de.westnordost.streetcomplete.data.poi_photo_ai.TaginfoUsageCount
import de.westnordost.streetcomplete.resources.poi_photo_ai_review_uncertain
import de.westnordost.streetcomplete.resources.poi_photo_ai_review_uncertain_usage
import de.westnordost.streetcomplete.resources.poi_photo_ai_taginfo_uses
import de.westnordost.streetcomplete.util.locale.NumberFormatter
import de.westnordost.streetcomplete.resources.poi_photo_ai_review_unusable
import de.westnordost.streetcomplete.resources.poi_photo_ai_review_view_tags
import de.westnordost.streetcomplete.resources.poi_photo_ai_review_no_new_tags
import de.westnordost.streetcomplete.resources.poi_photo_ai_review_nothing_selected
import de.westnordost.streetcomplete.resources.confirmation_replace_shop_title
import org.jetbrains.compose.resources.stringResource

@Composable
fun PhotoTagReviewSheet(
    review: PhotoTagReview,
    targetLabel: String?,
    showEditorApply: Boolean,
    showSuccessorChoice: Boolean,
    successorAnswer: Boolean?,
    onReplaceAnswer: (Boolean) -> Unit,
    onToggleRow: (String, Boolean) -> Unit,
    onOpenTagsEditor: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    saveFab: @Composable () -> Unit = {},
    uncertainTaginfoCounts: Map<String, TaginfoUsageCount> = emptyMap(),
) {
    Column(modifier.padding(bottom = 88.dp)) {
        targetLabel?.let {
            Text(it, style = MaterialTheme.typography.subtitle1, modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (showSuccessorChoice) {
            Text(
                stringResource(Res.string.confirmation_replace_shop_title),
                style = MaterialTheme.typography.subtitle2,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            successorAnswer?.let { answered ->
                Text(
                    stringResource(
                        if (answered) Res.string.poi_photo_ai_replace_different
                        else Res.string.poi_photo_ai_replace_same,
                    ),
                    style = MaterialTheme.typography.caption,
                    modifier = Modifier.padding(horizontal = 16.dp).testTag("photo_tag_successor_current"),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(
                    onClick = { onReplaceAnswer(true) },
                    modifier = Modifier.testTag("photo_tag_successor_different"),
                ) {
                    Text(stringResource(Res.string.poi_photo_ai_replace_different))
                }
                TextButton(
                    onClick = { onReplaceAnswer(false) },
                    modifier = Modifier.testTag("photo_tag_successor_same"),
                ) {
                    Text(stringResource(Res.string.poi_photo_ai_replace_same))
                }
            }
        }
        if (review.removedByReplacement.isNotEmpty()) {
            Text(
                stringResource(Res.string.poi_photo_ai_review_removed, review.removedByReplacement.joinToString()),
                style = MaterialTheme.typography.caption,
                color = MaterialTheme.colors.error,
                textDecoration = TextDecoration.LineThrough,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        if (review.rows.isEmpty() && review.uncertainRows.isEmpty()) {
            Text(
                stringResource(Res.string.poi_photo_ai_review_no_new_tags),
                style = MaterialTheme.typography.body2,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("photo_tag_review_empty"),
            )
        } else {
            Text(
                stringResource(Res.string.poi_photo_ai_proposals_header),
                style = MaterialTheme.typography.subtitle2,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        review.rows.forEach { row -> ReviewRow(row, onToggleRow) }
        if (review.uncertainRows.isNotEmpty()) {
            Text(
                stringResource(Res.string.poi_photo_ai_review_uncertain),
                style = MaterialTheme.typography.caption,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            review.uncertainRows.forEach { row ->
                ReviewRow(row, onToggleRow, taginfoUsageForRow(row, uncertainTaginfoCounts))
            }
        }
        if (review.unusableKeys.isNotEmpty()) {
            val keys = review.unusableKeys.sorted().joinToString(", ")
            Text(
                if ("opening_hours" in review.unusableKeys) {
                    stringResource(Res.string.poi_photo_ai_opening_hours_invalid)
                } else {
                    stringResource(Res.string.poi_photo_ai_review_unusable, keys)
                },
                style = MaterialTheme.typography.caption,
                color = MaterialTheme.colors.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        if (!review.canSave && review.rows.isNotEmpty() && review.rows.none { it.ticked } && review.uncertainRows.none { it.ticked }) {
            Text(
                stringResource(Res.string.poi_photo_ai_review_nothing_selected),
                style = MaterialTheme.typography.caption,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (!showEditorApply) {
            TextButton(onClick = onOpenTagsEditor, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(stringResource(Res.string.poi_photo_ai_review_view_tags))
            }
        }
    }
    saveFab()
}

@Composable
private fun ReviewRow(
    row: PhotoTagReviewRow,
    onToggle: (String, Boolean) -> Unit,
    taginfoUsage: TaginfoUsageCount? = null,
) {
    val mono = MaterialTheme.typography.body2.copy(fontFamily = FontFamily.Monospace)
    val desc = buildString {
        append(row.key)
        row.oldValue?.let { append(": ").append(it).append(" → ") }
        append(row.newValue)
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).semantics { contentDescription = desc },
        verticalAlignment = Alignment.Top,
    ) {
        Checkbox(
            checked = row.ticked,
            onCheckedChange = { if (row.enabled) onToggle(row.id, it) },
            enabled = row.enabled,
            modifier = Modifier.testTag("photo_tag_review_cb_${row.id}"),
        )
        Column(Modifier.padding(top = 12.dp).weight(1f)) {
            if (row.uncertain && taginfoUsage is TaginfoUsageCount.Known) {
                val formatted = NumberFormatter(maxFractionDigits = 0, useGrouping = true)
                    .format(taginfoUsage.total)
                val uses = stringResource(Res.string.poi_photo_ai_taginfo_uses, formatted)
                Text(
                    stringResource(Res.string.poi_photo_ai_review_uncertain_usage, uses),
                    style = MaterialTheme.typography.caption,
                    modifier = Modifier.testTag("photo_tag_taginfo_${row.id}"),
                )
            }
            Text(row.key, style = mono)
            when {
                row.oldValue != null -> Column(Modifier.fillMaxWidth()) {
                    Text(
                        row.oldValue!!,
                        style = mono,
                        color = MaterialTheme.colors.error,
                        textDecoration = TextDecoration.LineThrough,
                    )
                    Text(
                        row.newValue,
                        style = mono,
                        color = when (row.kind) {
                            PhotoTagReviewRowKind.New -> PhotoTagReviewColors.newValue()
                            PhotoTagReviewRowKind.Changed, PhotoTagReviewRowKind.ReplacingPrimary ->
                                PhotoTagReviewColors.changedValue()
                        },
                    )
                }
                row.kind == PhotoTagReviewRowKind.New -> Text(
                    row.newValue,
                    style = mono,
                    color = PhotoTagReviewColors.newValue(),
                )
                else -> Text(row.newValue, style = mono, color = PhotoTagReviewColors.changedValue())
            }
        }
    }
}