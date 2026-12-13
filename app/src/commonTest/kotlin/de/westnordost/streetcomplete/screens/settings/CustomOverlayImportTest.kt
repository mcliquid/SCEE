package de.westnordost.streetcomplete.screens.settings

import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.testutils.SnapshotMapSettings
import de.westnordost.streetcomplete.util.getCustomOverlayIndices
import de.westnordost.streetcomplete.util.getIndexedCustomOverlayPref
import com.russhwolf.settings.ObservableSettings
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CustomOverlayImportTest {
    private val fixtureDir = File("src/commonTest/resources/overlay_import_issue62")

    private fun prefs(initial: Map<String, Any> = emptyMap()) =
        Preferences(SnapshotMapSettings(initial.toMutableMap()))

    private fun fixtureLines(name: String): List<String> =
        File(fixtureDir, name).readText().lines()

    private fun contentLines(name: String): List<String> = fixtureLines(name).drop(1)

    @Test fun `SCEE v63 overlay fixtures import with replace`() {
        for (file in listOf("overlays.txt", "overlays_single_maxspeed.txt", "overlay_single_access.txt")) {
            val target = prefs()
            assertTrue(importCustomOverlaySettings(contentLines(file), replaceExisting = true, target))
            val indices = getCustomOverlayIndices(target)
            assertTrue(indices.isNotEmpty(), file)
            for (index in indices) {
                assertTrue(
                    target.contains(getIndexedCustomOverlayPref(Prefs.CUSTOM_OVERLAY_IDX_FILTER, index))
                        || target.contains(getIndexedCustomOverlayPref(Prefs.CUSTOM_OVERLAY_IDX_NAME, index)),
                    "overlay $index in $file should have data",
                )
            }
        }
    }

    @Test fun `add import reindexes without colliding with existing overlay`() {
        val existingFilter = "nodes with highway=primary"
        val target = prefs(
            mapOf(
                Prefs.CUSTOM_OVERLAY_INDICES to "5",
                getIndexedCustomOverlayPref(Prefs.CUSTOM_OVERLAY_IDX_FILTER, 5) to existingFilter,
                getIndexedCustomOverlayPref(Prefs.CUSTOM_OVERLAY_IDX_NAME, 5) to "Kept",
            ),
        )
        assertTrue(importCustomOverlaySettings(contentLines("overlays_single_maxspeed.txt"), replaceExisting = false, target))
        assertEquals(existingFilter, target.getString(getIndexedCustomOverlayPref(Prefs.CUSTOM_OVERLAY_IDX_FILTER, 5), ""))
        assertEquals("Kept", target.getString(getIndexedCustomOverlayPref(Prefs.CUSTOM_OVERLAY_IDX_NAME, 5), ""))
        val indices = getCustomOverlayIndices(target)
        assertTrue(7 in indices)
        assertEquals("MAXSPEED:TYPE", target.getString(getIndexedCustomOverlayPref(Prefs.CUSTOM_OVERLAY_IDX_NAME, 7), ""))
    }

    @Test fun `multi file add accumulates overlays`() {
        val target = prefs()
        assertTrue(importCustomOverlaySettings(contentLines("overlays_single_maxspeed.txt"), replaceExisting = false, target))
        assertTrue(importCustomOverlaySettings(contentLines("overlay_single_access.txt"), replaceExisting = false, target))
        val indices = getCustomOverlayIndices(target)
        assertEquals(listOf(1, 13), indices.sorted())
    }

    @Test fun `replace rollback keeps existing overlays when file is invalid`() {
        val target = prefs(
            mapOf(
                Prefs.CUSTOM_OVERLAY_INDICES to "2",
                getIndexedCustomOverlayPref(Prefs.CUSTOM_OVERLAY_IDX_FILTER, 2) to "nodes with highway=primary",
                getIndexedCustomOverlayPref(Prefs.CUSTOM_OVERLAY_IDX_NAME, 2) to "Survivor",
            ),
        )
        val badLines = listOf(
            "boolean settings", """{"custom_overlay_0_highlight_missing_data":true}""",
            "string settings", """{"custom_overlay_0_filter":"not json""",
        )
        assertFalse(importCustomOverlaySettings(badLines, replaceExisting = true, target))
        assertEquals(listOf(2), getCustomOverlayIndices(target))
        assertEquals("Survivor", target.getString(getIndexedCustomOverlayPref(Prefs.CUSTOM_OVERLAY_IDX_NAME, 2), ""))
    }

    @Test fun `add rollback leaves indices unchanged when import fails mid apply`() {
        val backing = SnapshotMapSettings(
            mutableMapOf(
                Prefs.CUSTOM_OVERLAY_INDICES to "1",
                getIndexedCustomOverlayPref(Prefs.CUSTOM_OVERLAY_IDX_NAME, 1) to "Stable",
            ),
        )
        val failing = object : ObservableSettings by backing {
            override fun putString(key: String, value: String) {
                if (key.contains("_name")) error("injected")
                backing.putString(key, value)
            }
        }
        val target = Preferences(
            object : de.westnordost.streetcomplete.data.preferences.SettingsWithSnapshot,
                ObservableSettings by failing {
                override val all: Map<String, *> get() = backing.all
            },
        )
        assertFalse(importCustomOverlaySettings(contentLines("overlays_single_maxspeed.txt"), replaceExisting = false, target))
        assertEquals(listOf(1), getCustomOverlayIndices(target))
        assertFalse(target.contains(getIndexedCustomOverlayPref(Prefs.CUSTOM_OVERLAY_IDX_NAME, 7)))
    }

    @Test fun `string set section from SCEE export is accepted`() {
        val target = prefs()
        val lines = listOf(
            "boolean settings", "{}",
            "int settings", "{}",
            "long settings", "{}",
            "float settings", "{}",
            "string settings", "{}",
            "string set settings", "{}",
        )
        assertTrue(readToSettings(lines, target, SettingsImportPolicy.CustomOverlay))
    }
}