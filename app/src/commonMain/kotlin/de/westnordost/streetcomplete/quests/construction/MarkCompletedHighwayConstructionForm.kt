package de.westnordost.streetcomplete.quests.construction

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.ContentAlpha
import androidx.compose.material.LocalContentAlpha
import androidx.compose.material.LocalTextStyle
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.data.osm.osmquests.Answer
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.ui.common.CheckboxGroup
import de.westnordost.streetcomplete.ui.common.NonPredictiveBackHandler
import de.westnordost.streetcomplete.ui.common.quest.LocalIsTagEditor
import de.westnordost.streetcomplete.ui.common.quest.QuestForm
import de.westnordost.streetcomplete.ui.util.rememberSerializable
import org.jetbrains.compose.resources.stringResource

/** [MarkCompletedConstructionForm] that, when the construction is answered to be completed and
 *  the element has access tags, first asks which of these access tags still apply. Only the final
 *  confirmation of that second step produces an answer. */
@Composable
fun MarkCompletedHighwayConstructionForm(
    on: (QuestAction<CompletedConstructionAnswer>) -> Unit,
    title: String,
    tags: Map<String, String>,
) {
    val accessTags = remember(tags) { getConstructionAccessTagsToReview(tags) }
    var isReviewingAccess by rememberSerializable(accessTags) { mutableStateOf(false) }

    if (isReviewingAccess && accessTags.isNotEmpty()) {
        ConstructionAccessReviewForm(
            on = on,
            accessTags = accessTags,
            onBack = { isReviewingAccess = false },
        )
    } else {
        MarkCompletedConstructionForm(
            title = title,
            on = { action ->
                if (action is Answer && action.value == ConstructionState(true) && accessTags.isNotEmpty()) {
                    isReviewingAccess = true
                } else {
                    on(action)
                }
            },
        )
    }
}

/** Lists all given [accessTags] with a checkbox each, all checked initially. A checked tag is
 *  kept, an unchecked one is removed when the construction is marked as completed. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ConstructionAccessReviewForm(
    on: (QuestAction<CompletedConstructionAnswer>) -> Unit,
    accessTags: List<Pair<String, String>>,
    onBack: () -> Unit,
) {
    var deselectedKeys by rememberSerializable(accessTags) { mutableStateOf(emptySet<String>()) }
    var isSubmitted by remember { mutableStateOf(false) }

    CompositionLocalProvider(LocalIsTagEditor provides true) {
        QuestForm(
            on = on,
            // keeping all or removing all access tags are both valid answers
            isComplete = true,
            hasChanges = deselectedKeys.isNotEmpty(),
            onClickOk = {
                if (!isSubmitted) {
                    isSubmitted = true
                    val removedAccessTags = accessTags.filter { it.first in deselectedKeys }.toMap()
                    on(Answer(ConstructionState(true, removedAccessTags)))
                }
            },
            title = stringResource(Res.string.quest_construction_access_review_title),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CompositionLocalProvider(
                    LocalContentAlpha provides ContentAlpha.medium,
                    LocalTextStyle provides MaterialTheme.typography.body2
                ) {
                    Text(stringResource(Res.string.quest_construction_access_review_hint))
                }
                CheckboxGroup(
                    options = accessTags,
                    onSelectionChange = { (key, _), selected ->
                        deselectedKeys = if (selected) deselectedKeys - key else deselectedKeys + key
                    },
                    selectedOptions = accessTags.filterTo(HashSet()) { it.first !in deselectedKeys },
                    itemContent = { (key, value) ->
                        Column {
                            Text(
                                text = key,
                                style = MaterialTheme.typography.body1,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = value,
                                style = MaterialTheme.typography.body2,
                            )
                        }
                    },
                )
            }
        }
    }

    NonPredictiveBackHandler(onBackCompleted = onBack)
}
