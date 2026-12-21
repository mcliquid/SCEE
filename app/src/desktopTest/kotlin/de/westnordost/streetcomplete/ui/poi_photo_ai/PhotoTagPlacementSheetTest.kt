package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.material.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagTargetLoadState
import org.junit.Rule
import org.junit.Test

class PhotoTagPlacementSheetTest {
  @get:Rule val compose = createComposeRule()

  @Test fun placementRejectMessageIsShown() {
    compose.setContent {
      MaterialTheme {
        PhotoTagTargetSheet(
          summary = "Bakery",
          candidates = emptyList(),
          loadState = PhotoTagTargetLoadState.Ready,
          showAddressSearch = false,
          onSelectCandidate = {},
          onCreateNew = {},
          onSearchAddress = {},
          onRetryDownload = {},
          placementActive = true,
          onConfirmPlacement = {},
          placementRejectText = "Too far from address.",
        )
      }
    }
    compose.onNodeWithText("Too far from address.").assertIsDisplayed()
  }
}