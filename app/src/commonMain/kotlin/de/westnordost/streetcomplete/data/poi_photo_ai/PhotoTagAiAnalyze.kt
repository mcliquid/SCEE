package de.westnordost.streetcomplete.data.poi_photo_ai

internal suspend fun runPhotoTagAnalyzeIfModelKnown(
    storedModelId: String?,
    apiKey: String,
    jpegBytes: ByteArray,
    countryCode: String,
    client: OpenRouterPhotoTagClient,
): PhotoTagAnalyzeResult? {
    val model = OpenRouterPhotoTagModels.resolveStoredModelId(storedModelId) ?: return null
    return client.analyze(apiKey, model, jpegBytes, countryCode)
}