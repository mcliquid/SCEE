package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal object PhotoTagReviewColors {
    private val newLight = Color(0xFF2E7D32)
    private val newDark = Color(0xFF81C784)
    private val changedLight = Color(0xFFB45309)
    private val changedDark = Color(0xFFFFB74D)

    @Composable
    fun newValue(): Color = if (isSystemInDarkTheme()) newDark else newLight

    @Composable
    fun changedValue(): Color = if (isSystemInDarkTheme()) changedDark else changedLight
}