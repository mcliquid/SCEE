package de.westnordost.streetcomplete.ui.poi_photo_ai

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import de.westnordost.streetcomplete.ui.util.photo.PoiPhotoDisplayImage

@Composable
actual fun PoiPhotoDisplayBitmap(image: PoiPhotoDisplayImage, modifier: Modifier) {
    val bitmap = image.platform as Bitmap
    Image(bitmap.asImageBitmap(), contentDescription = null, modifier = modifier)
}