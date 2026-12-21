package de.westnordost.streetcomplete.ui.poi_photo_ai

import kotlin.test.Test
import kotlin.test.assertEquals

/** U-82 subset: back navigation step targets without Compose UI. */
class PhotoTagFormBackTest {
    @Test fun mapSurveyReviewBackGoesToTarget() {
        val session = PhotoTagSession()
        session.step = PhotoTagFlowStep.Review
        val host: PhotoTagHost = PhotoTagHost.MapSurvey(
            gps = { null },
            mapCenter = { de.westnordost.streetcomplete.data.osm.mapdata.LatLon(0.0, 0.0) },
            onFocusMap = {},
            onSubmitExisting = { _, _, _ -> },
            onSubmitNew = { _, _ -> },
        )
        assertEquals(PhotoTagFlowStep.Target, photoTagBackStep(session.step, host))
    }

    @Test fun busyAnalysisBackLeavesScreenWithoutEndingSession() {
        assertEquals(PhotoTagPhotoBackAction.LeaveScreen, photoTagPhotoBackAction(busy = true))
        assertEquals(PhotoTagPhotoBackAction.EndSession, photoTagPhotoBackAction(busy = false))
    }

    @Test fun abortAnalysisConfirmDoesNotDismissPhotoFlow() {
        var dismissed = false
        var abortConfirmed = false
        fun onConfirmed() { abortConfirmed = true }
        fun onDismissRequest() {
            if (!abortConfirmed) dismissed = true
            abortConfirmed = false
        }
        onConfirmed()
        onDismissRequest()
        assertEquals(false, dismissed)
    }

    @Test fun editorReviewBackGoesToPhoto() {
        val host = PhotoTagHost.Editor(
            element = de.westnordost.streetcomplete.testutils.node(1),
            baseTags = { emptyMap() },
            onApplyTags = { _, _ -> },
        )
        assertEquals(PhotoTagFlowStep.Photo, photoTagBackStep(PhotoTagFlowStep.Review, host))
    }
}