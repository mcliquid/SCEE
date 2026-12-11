package de.westnordost.streetcomplete.screens.main.map

import androidx.compose.ui.unit.dp
import org.maplibre.compose.util.DpPadding
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ViewportUtilsTest {
    @Test fun `crosshair screen offset is map center without padding`() {
        val offset = crosshairScreenOffset(400.dp, 800.dp, DpPadding.Zero)
        assertEquals(200.dp, offset.x)
        assertEquals(400.dp, offset.y)
    }

    @Test fun `crosshair screen offset shifts up when bottom sheet obscures the map`() {
        val padding = DpPadding(left = 0.dp, top = 56.dp, right = 0.dp, bottom = 280.dp)
        val offset = crosshairScreenOffset(400.dp, 800.dp, padding)
        assertEquals(200.dp, offset.x)
        assertEquals(56.dp + (800.dp - 56.dp - 280.dp) / 2, offset.y)
        assertEquals(288.dp, offset.y)
    }

    @Test fun `crosshair screen offset shifts left when quest form is in landscape`() {
        val padding = DpPadding(left = 320.dp, top = 56.dp, right = 16.dp, bottom = 56.dp)
        val offset = crosshairScreenOffset(900.dp, 500.dp, padding)
        assertEquals(320.dp + (900.dp - 320.dp - 16.dp) / 2, offset.x)
        assertEquals(602.dp, offset.x)
    }

    @Test fun `padded and unpadded crosshair screen centers differ on portrait open form`() {
        val noteFormPadding = DpPadding(left = 0.dp, top = 56.dp, right = 0.dp, bottom = 280.dp)
        val unpadded = crosshairScreenOffset(400.dp, 800.dp, DpPadding.Zero)
        val padded = crosshairScreenOffset(400.dp, 800.dp, noteFormPadding)
        assertNotEquals(unpadded, padded)
        assertTrue(padded.y < unpadded.y, "Unpadded geo is south of the open-form pin on portrait")
        assertEquals(112.dp, unpadded.y - padded.y)
    }
}