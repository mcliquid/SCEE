package de.westnordost.streetcomplete.ui.common.dialogs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.resources.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

internal fun Preferences.shouldSkipQuestAnswerConfirmations(): Boolean =
    getBoolean(Prefs.SKIP_QUEST_ANSWER_CONFIRMATIONS, false)

/** Confirms a quest or overlay answer choice. Honors [Prefs.SKIP_QUEST_ANSWER_CONFIRMATIONS]. */
@Composable
fun QuestAnswerConfirmationDialog(
    onDismissRequest: () -> Unit,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    confirmButtonText: String = stringResource(Res.string.ok),
    cancelButtonText: String = stringResource(Res.string.cancel),
) {
    val prefs: Preferences = koinInject()
    if (prefs.shouldSkipQuestAnswerConfirmations()) {
        LaunchedEffect(Unit) {
            onConfirmed()
            onDismissRequest()
        }
        return
    }
    ConfirmationDialog(
        onDismissRequest = onDismissRequest,
        onConfirmed = onConfirmed,
        modifier = modifier,
        title = title,
        text = text,
        confirmButtonText = confirmButtonText,
        cancelButtonText = cancelButtonText,
    )
}