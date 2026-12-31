package de.westnordost.streetcomplete.screens.main.errors

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import de.westnordost.streetcomplete.data.upload.DiscardedEdits
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.ui.common.ToastPopup
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.seconds

/** Tells the user how many edits were discarded during upload since the last such message was shown */
@Composable
fun DiscardedEditsEffect(discardedEdits: DiscardedEdits) {
    val count by discardedEdits.count.collectAsState()
    val shownCount = count
    if (shownCount > 0) key(shownCount) {
        ToastPopup(
            onDismissRequest = { discardedEdits.onShown(shownCount) },
            text = if (shownCount == 1) stringResource(Res.string.upload_edit_discarded)
                else stringResource(Res.string.upload_edits_discarded, shownCount),
            duration = 6.seconds,
        )
    }
}
