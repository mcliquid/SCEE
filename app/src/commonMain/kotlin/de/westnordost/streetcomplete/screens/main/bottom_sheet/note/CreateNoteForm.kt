package de.westnordost.streetcomplete.screens.main.bottom_sheet.note

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.ProvideTextStyle
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.ApplicationConstants
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.download.tiles.DownloadedTilesSource
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.osmtracks.Trackpoint
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.quests.note_comments.NoteForm
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.screens.main.bottom_sheet.EditSubmission
import de.westnordost.streetcomplete.ui.common.FloatingOkButton
import de.westnordost.streetcomplete.ui.common.FloatingSmallerButton
import de.westnordost.streetcomplete.ui.common.Pin
import de.westnordost.streetcomplete.ui.common.bottom_sheet.BottomSheetFormScaffold
import de.westnordost.streetcomplete.ui.common.dialogs.OutsideAreaDialog
import de.westnordost.streetcomplete.ui.common.quest.LocalLastMapClick
import de.westnordost.streetcomplete.ui.common.quest.MapClick
import de.westnordost.streetcomplete.ui.common.quest.QuestHeader
import de.westnordost.streetcomplete.ui.theme.Dimensions
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import kotlin.time.Duration.Companion.milliseconds

/** Bottom sheet form with which the user can create a new note, including moving the note */
@Composable
fun CreateNoteForm(
    onLeaveNote: (noteText: String, noteImagePaths: List<String>, trackpoints: List<Trackpoint>?, isGpx: Boolean) -> Unit,
    onDismiss: () -> Unit,
    trackpoints: List<Trackpoint>?,
    position: LatLon,
    lastMapClick: MapClick?,
    modifier: Modifier = Modifier,
) {
    var noteText by rememberSaveable { mutableStateOf("") }
    var noteImagePaths by rememberSaveable { mutableStateOf(listOf<String>()) }
    var trackpointsDeleted by rememberSaveable { mutableStateOf(false) }
    val prefs: Preferences = koinInject()
    val downloadedTilesSource: DownloadedTilesSource = koinInject()
    val hasGpxButton = prefs.getBoolean(Prefs.GPX_BUTTON, false)
    val swapGpxOsm = hasGpxButton && prefs.getBoolean(Prefs.SWAP_GPX_NOTE_BUTTONS, false)
    val submission = remember { EditSubmission() }
    var answer: (() -> Unit)? by remember { mutableStateOf(null) }

    var requestDismiss by remember { mutableStateOf(false) }

    val trackpoints = if (trackpointsDeleted) null else trackpoints
    val openFormPadding = Dimensions.getOpenQuestFormMapPadding(
        LocalWindowInfo.current,
        WindowInsets.safeDrawing.asPaddingValues()
    )

    CompositionLocalProvider(
        LocalLastMapClick provides lastMapClick,
    ) {
        Box(
            modifier = modifier.fillMaxSize()
        ) {
            Pin(
                iconPainter = painterResource(Res.drawable.quest_create_note),
                modifier = Modifier
                    .padding(openFormPadding)
                    .align(Alignment.Center)
                    .animateFallDown(startDelay = 200.milliseconds)
            )

            BottomSheetFormScaffold(
                onDismissRequest = { requestDismiss = true },
                header = {
                    QuestHeader(
                        title = stringResource(Res.string.map_btn_create_note),
                        subtitle = null,
                        hintText =
                            stringResource(Res.string.create_new_note_description) +
                            "\n" +
                            stringResource(Res.string.create_new_note_hint),
                        hintImages = emptyList()
                    )
                },
                content = {
                    ProvideTextStyle(MaterialTheme.typography.body1) {
                        NoteForm(
                            onDismiss = onDismiss,
                            requestDismiss = requestDismiss,
                            text = noteText,
                            onTextChange = { noteText = it },
                            imagePaths = noteImagePaths,
                            onImagePathsChange = { noteImagePaths = it },
                            trackpoints = trackpoints,
                            onDeleteTrackpoints = { trackpointsDeleted = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(PaddingValues(horizontal = 24.dp, vertical = 12.dp))
                        )
                    }
                },
                fab = {
                    FloatingOkButton(
                        visible = noteText.isNotBlank(),
                        onClick = {
                            answer = {
                                onLeaveNote(
                                    noteTextWithApplicationPrefix(noteText),
                                    noteImagePaths,
                                    trackpoints,
                                    swapGpxOsm
                                )
                            }
                        },
                    ) {
                        if (hasGpxButton) Text(if (swapGpxOsm) "GPX" else "OSM")
                        else Icon(painterResource(Res.drawable.ic_check_32), stringResource(Res.string.ok))
                    }
                },
                fab2 = {
                    if (hasGpxButton) {
                        FloatingSmallerButton(
                            visible = noteText.isNotBlank(),
                            onClick = {
                                answer = {
                                    onLeaveNote(
                                        noteTextWithApplicationPrefix(noteText),
                                        noteImagePaths,
                                        trackpoints,
                                        !swapGpxOsm
                                    )
                                }
                            },
                            content = { Text(if (swapGpxOsm) "OSM" else "GPX") }
                        )
                    }
                },
            )
        }
    }
    if (answer != null) {
        OutsideAreaDialog(position, downloadedTilesSource, { submission.run { answer?.invoke() } }, { answer = null })
    }
}

private fun noteTextWithApplicationPrefix(noteText: String): String {
    val context = "via ${ApplicationConstants.USER_AGENT}:"
    return "$context\n\n${noteText.trim()}"
}