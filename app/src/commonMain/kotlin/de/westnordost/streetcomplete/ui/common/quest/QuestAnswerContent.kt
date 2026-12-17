package de.westnordost.streetcomplete.ui.common.quest

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp

/** Divider and segmented answer bar (incl. „Uh…“ other-answers menu). */
@Composable
fun QuestAnswerButtonRow(
    modifier: Modifier = Modifier,
    answers: List<AnswerItem> = emptyList(),
    otherAnswers: @Composable (() -> List<AnswerItem>)? = null,
    showDividerAbove: Boolean = true,
) {
    if (answers.isEmpty() && otherAnswers == null) return
    Column(modifier) {
        if (showDividerAbove) Divider()
        QuestAnswerButtonBar(
            modifier = Modifier.padding(horizontal = 8.dp),
            answers = answers,
            otherAnswers = otherAnswers,
        )
    }
}

/** Content area for the quest answer, i.e. [content] and/or button bar answers */
@Composable
fun QuestAnswerContent(
    modifier: Modifier = Modifier,
    answers: List<AnswerItem> = emptyList(),
    otherAnswers: @Composable (() -> List<AnswerItem>)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    /** When false, only [content] is shown (button bar via [QuestAnswerButtonRow] in sheet footer). */
    includeButtonBar: Boolean = true,
    content: @Composable (BoxScope.() -> Unit)? = null,
) {
    ProvideTextStyle(MaterialTheme.typography.body1) {
        Column(modifier) {
            if (content != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(contentPadding)
                        .clipToBounds(),
                    contentAlignment = Alignment.TopCenter,
                    content = content
                )
            }
            if (includeButtonBar) {
                QuestAnswerButtonRow(
                    answers = answers,
                    otherAnswers = otherAnswers,
                    showDividerAbove = content != null,
                )
            }
        }
    }
}
