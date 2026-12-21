package de.westnordost.streetcomplete.data.poi_photo_ai

import kotlinx.serialization.Serializable

@Serializable
data class PhotoTagResponse(
    val transcript: List<String> = emptyList(),
    val pois: List<PhotoTagPoi> = emptyList(),
    val unreadable: List<String> = emptyList(),
    val conflicts: List<String> = emptyList(),
)

@Serializable
data class PhotoTagPoi(
    val business: String = "",
    val location: String = "",
    val tags: List<PhotoTagSuggestion> = emptyList(),
)

@Serializable
data class PhotoTagSuggestion(
    val evidence: String,
    val key: String,
    val value: String,
    val basis: String,
    val legibility: String,
    val note: String = "",
)