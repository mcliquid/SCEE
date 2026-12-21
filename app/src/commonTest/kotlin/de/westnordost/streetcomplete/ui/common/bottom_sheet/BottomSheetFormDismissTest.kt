package de.westnordost.streetcomplete.ui.common.bottom_sheet

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BottomSheetFormDismissTest {
    @Test fun map_click_processed_once() {
        assertTrue(shouldDismissOnMapClick(clickTimestamp = 100, minClickTimestamp = 0, consumedAfterMs = 0))
        assertFalse(shouldDismissOnMapClick(clickTimestamp = 100, minClickTimestamp = 0, consumedAfterMs = 100))
        assertFalse(shouldDismissOnMapClick(clickTimestamp = 50, minClickTimestamp = 60, consumedAfterMs = 0))
        assertTrue(shouldDismissOnMapClick(clickTimestamp = 200, minClickTimestamp = 60, consumedAfterMs = 100))
    }

    @Test fun `persistent close or expanded back shows close control`() {
        assertFalse(shouldShowBottomSheetCloseButton(swipeExpandedBackVisible = false, persistentCloseButton = false))
        assertTrue(shouldShowBottomSheetCloseButton(swipeExpandedBackVisible = true, persistentCloseButton = false))
        assertTrue(shouldShowBottomSheetCloseButton(swipeExpandedBackVisible = false, persistentCloseButton = true))
    }
}
