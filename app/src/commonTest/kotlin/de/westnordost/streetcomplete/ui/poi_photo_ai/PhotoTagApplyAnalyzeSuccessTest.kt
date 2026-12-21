package de.westnordost.streetcomplete.ui.poi_photo_ai

import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagPoi
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagResponse
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagSuggestion
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.poi_photo_ai_analyze_error_empty
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhotoTagApplyAnalyzeSuccessTest {
  @Test fun emptyResultKeepsPreviousResponseAndSetsError() {
    val session = PhotoTagSession()
    val prior = PhotoTagResponse(
      pois = listOf(
        PhotoTagPoi(
          business = "Old",
          tags = listOf(PhotoTagSuggestion("shop", "bakery", "", "observed", "clear", "")),
        ),
      ),
    )
    session.bindResponse(prior, session.fingerprint("/p.jpg"))
    applyPhotoTagAnalyzeSuccess(session, PhotoTagResponse(), session.fingerprint("/p.jpg")) { error("no step") }
    assertEquals(prior, session.response)
    assertEquals(Res.string.poi_photo_ai_analyze_error_empty, session.errorRes)
  }

  @Test fun successAdvancesOnlyOnPhotoStep() {
    val session = PhotoTagSession()
  val response = PhotoTagResponse(
      pois = listOf(PhotoTagPoi(business = "T", tags = listOf(PhotoTagSuggestion("shop", "tea", "", "observed", "clear", "")))),
    )
    session.step = PhotoTagFlowStep.Target
    var advanced = false
    applyPhotoTagAnalyzeSuccess(session, response, session.fingerprint("/f.jpg")) { advanced = true }
    assertFalse(advanced)
    assertEquals(response, session.response)
    session.step = PhotoTagFlowStep.Photo
    applyPhotoTagAnalyzeSuccess(session, response, session.fingerprint("/f.jpg")) { advanced = true }
    assertTrue(advanced)
  }
}