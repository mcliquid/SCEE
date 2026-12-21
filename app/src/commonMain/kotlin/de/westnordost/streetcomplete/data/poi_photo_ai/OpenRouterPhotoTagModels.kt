package de.westnordost.streetcomplete.data.poi_photo_ai

data class OpenRouterPhotoTagModel(
    val displayName: String,
    val modelId: String,
    val providerOnly: String,
    val maxPricePrompt: Double,
    val maxPriceCompletion: Double,
    val reasoningEffort: String,
    val isDefault: Boolean = false,
)

object OpenRouterPhotoTagModels {
    val all: List<OpenRouterPhotoTagModel> = listOf(
        OpenRouterPhotoTagModel(
            displayName = "GPT-6.2 Sol",
            modelId = "openai/gpt-6.2-sol",
            providerOnly = "openai",
            maxPricePrompt = 2.0,
            maxPriceCompletion = 10.0,
            reasoningEffort = "low",
            isDefault = true,
        ),
        OpenRouterPhotoTagModel(
            displayName = "GPT-6 Luna",
            modelId = "openai/gpt-6-luna",
            providerOnly = "openai",
            maxPricePrompt = 0.1,
            maxPriceCompletion = 0.5,
            reasoningEffort = "low",
        ),
        OpenRouterPhotoTagModel(
            displayName = "Gemini Flash-Lite",
            modelId = "google/gemini-3.5-flash-lite",
            providerOnly = "google-ai-studio",
            maxPricePrompt = 0.3,
            maxPriceCompletion = 2.5,
            reasoningEffort = "low",
        ),
        OpenRouterPhotoTagModel(
            displayName = "Claude Sonnet",
            modelId = "anthropic/claude-sonnet-5.5",
            providerOnly = "anthropic",
            maxPricePrompt = 2.0,
            maxPriceCompletion = 10.0,
            reasoningEffort = "low",
        ),
        OpenRouterPhotoTagModel(
            displayName = "Claude Haiku",
            modelId = "anthropic/claude-haiku-5.5",
            providerOnly = "anthropic",
            maxPricePrompt = 0.1,
            maxPriceCompletion = 0.5,
            reasoningEffort = "low",
        ),
    )

    fun byModelId(modelId: String): OpenRouterPhotoTagModel? = all.find { it.modelId == modelId }

    val defaultModel: OpenRouterPhotoTagModel get() = all.first { it.isDefault }

    /** Absent stored id → default. Unknown id → null (caller must not send a request). */
    fun resolveStoredModelId(storedModelId: String?): OpenRouterPhotoTagModel? {
        if (storedModelId == null) return defaultModel
        return byModelId(storedModelId)
    }
}