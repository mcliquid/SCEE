package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.testutils.SnapshotMapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhotoTagAiAvailabilityTest {
    private fun prefs(vararg pairs: Pair<String, Any>) =
        Preferences(SnapshotMapSettings(mutableMapOf(*pairs)))

    @Test fun `v1 alone does not allow feature prefs`() {
        val p = prefs(
            Prefs.POI_PHOTO_AI_ENABLED to true,
            Prefs.POI_PHOTO_AI_DISCLOSURE_ACCEPTED to true,
            Prefs.POI_PHOTO_AI_DISCLOSURE_V2_ACCEPTED to false,
            Prefs.POI_PHOTO_AI_MODEL to "openai/gpt-6.2-sol",
        )
        assertTrue(photoTagDisclosureV1WithoutV2(p))
        assertFalse(photoTagAiPrefsAllowFeature(p))
    }

    @Test fun storedModelIdRoundTripsViaPrefs() {
        val p = prefs()
        val haiku = OpenRouterPhotoTagModels.byModelId("anthropic/claude-haiku-5.5")!!
        p.putString(Prefs.POI_PHOTO_AI_MODEL, haiku.modelId)
        assertEquals(haiku, OpenRouterPhotoTagModels.resolveStoredModelId(p.getStringOrNull(Prefs.POI_PHOTO_AI_MODEL)))
    }

    @Test fun `v2 allows feature prefs when model valid`() {
        val p = prefs(
            Prefs.POI_PHOTO_AI_ENABLED to true,
            Prefs.POI_PHOTO_AI_DISCLOSURE_V2_ACCEPTED to true,
            Prefs.POI_PHOTO_AI_MODEL to "openai/gpt-6.2-sol",
        )
        assertTrue(photoTagAiPrefsAllowFeature(p))
    }
}