package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagPoi
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagReview
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagReviewRow
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagReviewRowKind
import de.westnordost.streetcomplete.ui.common.bottom_sheet.BottomSheetFormScaffold
import de.westnordost.streetcomplete.ui.common.bottom_sheet.BottomSheetState
import de.westnordost.streetcomplete.ui.util.photo.PhotoCropRect
import de.westnordost.streetcomplete.ui.util.photo.PoiPhotoDisplayImage
import io.github.vinceglb.filekit.PlatformFile
import org.junit.Rule
import org.junit.Test

/** GH-78 AP4: photo fullscreen layout, review list, places adopted tags, no nested-scroll crash. */
class PhotoTagAp4LayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun photoPrepareFitsSmallDisplayWithLargeFontAndShowsAnalyzeButton() {
        val session = PhotoAnalysisSession()
        val file = PlatformFile("crop.jpg")
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 1.5f)) {
                MaterialTheme {
                    Box(Modifier.size(360.dp, 640.dp)) {
                        PhotoPrepareScreen(
                            session = session,
                            rotationQuarterTurns = 0,
                            crop = PhotoCropRect(),
                            onRotationChange = {},
                            onCropChange = {},
                            onTakePhoto = null,
                            onPickGallery = {},
                            onAnalyze = {},
                            canAnalyze = true,
                            decode = { _, _ -> PoiPhotoDisplayImage(400, 300, Unit) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        compose.runOnIdle { session.select(file) }
        compose.waitForIdle()
        compose.onNodeWithTag("photo_tag_analyze_button").assertIsDisplayed()
        compose.onNodeWithTag("photo_tag_prepare_toolbar").assertIsDisplayed()
        for (tag in listOf(
            "photo_tag_tool_rotate_ccw",
            "photo_tag_tool_rotate_cw",
            "photo_tag_tool_reset_crop",
            "photo_tag_tool_gallery",
        )) {
            compose.onNodeWithTag(tag).assertIsDisplayed()
        }
    }

    @Test fun reviewShowsLongValuesInsideBottomSheetScaffold() {
        val long = "https://example.com/" + "segment/".repeat(30)
        val review = PhotoTagReview(
            rows = listOf(
                PhotoTagReviewRow(
                    id = "web",
                    key = "website",
                    oldValue = null,
                    newValue = long,
                    kind = PhotoTagReviewRowKind.New,
                    uncertain = false,
                    ticked = true,
                    enabled = true,
                ),
            ),
            uncertainRows = emptyList(),
            removedByReplacement = emptyList(),
            unusableKeys = emptySet(),
            result = mapOf("website" to long),
            canSave = true,
            replacePlace = false,
        )
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(360.dp, 640.dp)) {
                    BottomSheetFormScaffold(
                        onDismissRequest = {},
                        modifier = Modifier.fillMaxSize(),
                        initialState = BottomSheetState.Expanded,
                        header = { },
                        content = {
                            PhotoTagReviewSheet(
                                review = review,
                                targetLabel = "Shop",
                                showEditorApply = false,
                                showSuccessorChoice = false,
                                successorAnswer = null,
                                onReplaceAnswer = {},
                                onToggleRow = { _, _ -> },
                                onOpenTagsEditor = {},
                                onSave = {},
                            )
                        },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText(long, substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun branchTabsSitInNoteWithoutHidingHeader() {
        val pois = listOf(
            PhotoTagPoi(business = "Brand", location = "A-Str. 1"),
            PhotoTagPoi(business = "Brand", location = "B-Str. 2"),
        )
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(360.dp, 640.dp)) {
                    BottomSheetFormScaffold(
                        onDismissRequest = {},
                        modifier = Modifier.fillMaxSize(),
                        initialState = BottomSheetState.Expanded,
                        header = { Text("Photo tags") },
                        note = {
                            PhotoTagBranchTabs(
                                pois = pois,
                                selectedIndex = 0,
                                saved = { false },
                                onSelect = {},
                            )
                        },
                        content = { Text("Target body") },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Photo tags").assertIsDisplayed()
        compose.onNodeWithTag("photo_tag_branch_tabs").assertIsDisplayed()
        compose.onNodeWithText("Target body").assertIsDisplayed()
        compose.onNodeWithText("A-Str. 1").assertIsDisplayed()
    }

    @Test fun placesAdoptedSummaryListsPhotoTags() {
        compose.setContent {
            MaterialTheme {
                PhotoTagPlacesAdoptedSummary(
                    mapOf("opening_hours" to "Mo-Fr 09:00-18:00", "phone" to "+49 1"),
                )
            }
        }
        compose.onNodeWithText("opening_hours=Mo-Fr 09:00-18:00").assertIsDisplayed()
        compose.onNodeWithText("phone=+49 1").assertIsDisplayed()
    }
}