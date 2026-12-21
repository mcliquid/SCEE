package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.preferences.OpenRouterApiKeyStore
import de.westnordost.streetcomplete.data.preferences.Preferences

/** Earlier disclosure (OpenRouter only) does not cover Photon lookup; feature requires v2. */
fun photoTagDisclosureV1WithoutV2(prefs: Preferences): Boolean =
    prefs.getBoolean(Prefs.POI_PHOTO_AI_DISCLOSURE_ACCEPTED, false) &&
        !prefs.getBoolean(Prefs.POI_PHOTO_AI_DISCLOSURE_V2_ACCEPTED, false)

/** Prefs and model only; disclosure v1 alone never passes (v2 required). */
internal fun photoTagAiPrefsAllowFeature(prefs: Preferences): Boolean {
    if (!prefs.getBoolean(Prefs.POI_PHOTO_AI_ENABLED, false)) return false
    if (!prefs.getBoolean(Prefs.POI_PHOTO_AI_DISCLOSURE_V2_ACCEPTED, false)) return false
    return OpenRouterPhotoTagModels.resolveStoredModelId(prefs.getStringOrNull(Prefs.POI_PHOTO_AI_MODEL)) != null
}

fun photoTagAiAvailable(
    prefs: Preferences,
    keyStore: OpenRouterApiKeyStore,
): Boolean =
    supportsPoiPhotoTagAiKeyStorage && photoTagAiPrefsAllowFeature(prefs) && keyStore.has()