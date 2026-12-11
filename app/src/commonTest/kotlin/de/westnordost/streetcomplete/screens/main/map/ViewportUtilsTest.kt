package de.westnordost.streetcomplete.screens.main.map

import androidx.compose.ui.unit.dp
import org.maplibre.compose.util.DpPadding
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    /** Regression GH-59: [MainScreen] must pass form [sheetPadding] into [Viewport.positionAtCenter], not [DpPadding.Zero]. */
    @Test fun `GH-59 padded and unpadded crosshair screen centers differ on portrait note form`() {
        val noteFormPadding = DpPadding(left = 0.dp, top = 56.dp, right = 0.dp, bottom = 280.dp)
        val unpadded = crosshairScreenOffset(400.dp, 800.dp, DpPadding.Zero)
        val padded = crosshairScreenOffset(400.dp, 800.dp, noteFormPadding)
        assertNotEquals(unpadded, padded)
        assertTrue(padded.y < unpadded.y, "DpPadding.Zero places the geo point south of the note pin")
        assertEquals(112.dp, unpadded.y - padded.y)
    }

    @Test fun `GH-59 MainScreen passes sheetPadding to positionAtCenter`() {
        val text = readRepoSource("screens/main/MainScreen.kt")
        assertTrue("positionAtCenter(sheetPadding)" in text)
        assertFalse(
            Regex("""getCrosshairPosition\(\)[\s\S]*?positionAtCenter\(DpPadding\.Zero\)""").containsMatchIn(text),
            "getCrosshairPosition must not use DpPadding.Zero",
        )
    }

    @Test fun `positionAtCenter delegates screen offset to crosshairScreenOffset`() {
        val text = readRepoSource("screens/main/map/ViewportUtils.kt")
        assertTrue("crosshairScreenOffset(size.width, size.height, padding)" in text)
    }

    private fun readRepoSource(relativePath: String): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null) {
            val candidate = File(dir, "app/src/commonMain/kotlin/de/westnordost/streetcomplete/$relativePath")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        error("Could not find source: $relativePath")
    }
}