package de.westnordost.streetcomplete.ui.poi_photo_ai

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

/** Records map-survey close-after-save side effects (focus → retain → dismiss). */
class PhotoTagMapSurveyCloseSequenceTest {
    @Test fun closeAfterSaveCallsRetainBeforeDismiss() {
        val events = mutableListOf<String>()
        val focus = LatLon(47.76, 9.16)
        val host = PhotoTagHost.MapSurvey(
            gps = { null },
            mapCenter = { LatLon(0.0, 0.0) },
            onFocusMap = {},
            onFocusMapAwait = {
                events += "focus"
                assertEquals(focus, it)
            },
            onRetainMapPositionOnClose = { events += "retain" },
            onSubmitExisting = { _, _, _ -> },
            onSubmitNew = { _, _ -> },
        )
        runBlocking {
            host.closeAfterSave(focus) { events += "dismiss" }
        }
        assertEquals(listOf("focus", "retain", "dismiss"), events)
    }
}
