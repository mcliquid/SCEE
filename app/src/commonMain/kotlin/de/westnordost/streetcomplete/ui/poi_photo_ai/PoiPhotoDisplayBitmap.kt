package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import de.westnordost.streetcomplete.ui.util.photo.PoiPhotoDisplayImage

@Composable
expect fun PoiPhotoDisplayBitmap(image: PoiPhotoDisplayImage, modifier: Modifier = Modifier)