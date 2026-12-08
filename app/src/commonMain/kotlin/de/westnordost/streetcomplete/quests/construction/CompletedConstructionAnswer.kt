package de.westnordost.streetcomplete.quests.construction

import kotlinx.datetime.LocalDate

sealed interface CompletedConstructionAnswer

/** Whether the construction is completed ([value]).
 *
 *  [removedAccessTags] are only used when the construction is completed: The access tags (key to
 *  the value that was displayed to the mapper) which the mapper explicitly chose not to keep. Each
 *  is only removed if the element still has exactly that value, see [removeDeselectedAccessTags]. */
data class ConstructionState(
    val value: Boolean,
    val removedAccessTags: Map<String, String> = emptyMap(),
) : CompletedConstructionAnswer

data class OpeningDate(val date: LocalDate) : CompletedConstructionAnswer
