package de.westnordost.streetcomplete.overlays.places

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import de.westnordost.osmfeatures.Feature
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.ApplicationConstants.MAX_OSM_TAG_VALUE_LENGTH
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.edits.create.CreateNodeAction
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.data.osm.edits.update_tags.UpdateElementTagsAction
import de.westnordost.streetcomplete.data.osm.edits.update_tags.createChanges
import de.westnordost.streetcomplete.data.osm.edits.update_tags.updateElementTagsActionOrNull
import de.westnordost.streetcomplete.data.poi_photo_ai.mergePhotoTagReviewRespectingForm
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagsAfterCategoryChange
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagPlacesExtraSummaryTags
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagReviewTagChanges
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.overlays.Edit
import de.westnordost.streetcomplete.data.overlays.OverlayAction
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagAiAvailable
import de.westnordost.streetcomplete.data.preferences.OpenRouterApiKeyStore
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.data.overlays.Action
import de.westnordost.streetcomplete.data.preferences.addLastPicked
import de.westnordost.streetcomplete.data.preferences.getLastPicked
import de.westnordost.streetcomplete.osm.applyTo
import de.westnordost.streetcomplete.osm.hasFixedName
import de.westnordost.streetcomplete.osm.localized_name.LocalizedName
import de.westnordost.streetcomplete.osm.localized_name.applyTo
import de.westnordost.streetcomplete.osm.localized_name.parseLocalizedNames
import de.westnordost.streetcomplete.osm.places.applyReplacePlaceTo
import de.westnordost.streetcomplete.osm.places.getPlaceAsDisused
import de.westnordost.streetcomplete.osm.places.getPlaceOrDisusedPlace
import de.westnordost.streetcomplete.osm.places.isDisusedPlace
import de.westnordost.streetcomplete.osm.places.shouldReplacePlace
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.screens.main.bottom_sheet.note.animateFallDown
import de.westnordost.streetcomplete.ui.common.Pin
import de.westnordost.streetcomplete.ui.common.overlay.OverlayForm
import de.westnordost.streetcomplete.ui.common.quest.AnswerItem
import de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoTagForm
import de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoTagHost
import de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoTagPlacesAdoptedSummary
import de.westnordost.streetcomplete.ui.util.FeatureSaver
import de.westnordost.streetcomplete.ui.util.rememberSerializable
import de.westnordost.streetcomplete.util.locale.getLanguagesForFeatureDictionary
import de.westnordost.streetcomplete.util.nameAndLocationLabel
import de.westnordost.streetcomplete.util.takeFavorites
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import kotlin.time.Duration.Companion.milliseconds

internal fun placesOverlayFormTags(
    elementTags: Map<String, String>,
    selectedFeature: Feature?,
    originalFeature: Feature?,
    localizedNames: List<LocalizedName>,
    isNoName: Boolean,
): Map<String, String> {
    val newFeature = selectedFeature ?: return elementTags.toSortedMap()
    val tagChanges = StringMapChangesBuilder(elementTags)
    newFeature.applyTo(tagChanges, originalFeature)
    val inputNames = localizedNames.filter { it.name.isNotEmpty() }
    if (!newFeature.hasFixedName) {
        inputNames.applyTo(tagChanges)
    }
    if (inputNames.isEmpty() && isNoName) {
        tagChanges["name:signed"] = "no"
    }
    return tagChanges.entries.associate { it.key to it.value }
}

@Composable fun PlacesOverlayForm(
    on: (OverlayAction) -> Unit,
    element: Element?,
    geometry: ElementGeometry,
    countryInfo: CountryInfo,
    preferences: Preferences = koinInject(),
    featureDictionary: FeatureDictionary = koinInject(),
) {
    val favKey = "PlacesOverlayForm"
    val lastPickedFeatures = remember {
        preferences.getLastPicked<String>(favKey)
            .takeFavorites(n = 5, first = 1)
            .mapNotNull { featureId ->
                featureDictionary.getById(
                    id = featureId,
                    languages = getLanguagesForFeatureDictionary(),
                    country = countryInfo.osmFeaturesCountryCode,
                )
            }
    }

    val selectableLanguages = remember {
        preferences.getLanguagesWithPreferredFirst(
            countryInfo.officialLanguages + countryInfo.additionalStreetsignLanguages
        )
    }

    val unknownPlaceString = stringResource(Res.string.unknown_shop_title)
    val disusedString = stringResource(Res.string.disused).uppercase()
    val originalFeature = remember(element) {
        element?.let {
            featureDictionary.getPlaceOrDisusedPlace(
                disusedString = disusedString,
                unknownPlaceString = unknownPlaceString,
                element = element,
                country = countryInfo.osmFeaturesCountryCode
            )
        }
    }
    val originalNoName = remember(element) {
        element?.tags?.get("name:signed") == "no" || element?.tags?.get("noname") == "yes"
    }
    val originalNames = remember(element) {
        parseLocalizedNames(element?.tags.orEmpty()).orEmpty()
    }

    var localizedNames by rememberSerializable(originalNames) { mutableStateOf(
        originalNames.takeIf { it.isNotEmpty() }
            ?: originalFeature?.addTags?.let { parseLocalizedNames(it) }
            ?: listOf(LocalizedName("", ""))
    ) }
    var isNoName by rememberSaveable(originalNoName) { mutableStateOf(originalNoName) }
    var selectedFeature by rememberSaveable(originalFeature, stateSaver = FeatureSaver(featureDictionary)) {
        mutableStateOf(originalFeature)
    }

    var askReplacePlace by remember { mutableStateOf(false) }
    val keyStore: OpenRouterApiKeyStore = koinInject()
    val showPhotoTagAi = photoTagAiAvailable(preferences, keyStore)
    var showPhotoFlow by remember { mutableStateOf(false) }
    var photoFlowOpenedAt by remember { mutableLongStateOf(0L) }
    var photoTagDraft by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var photoTagReviewBase by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    fun placesFormTags(): Map<String, String> = placesOverlayFormTags(
        element?.tags ?: emptyMap(),
        selectedFeature,
        originalFeature,
        localizedNames,
        isNoName,
    )

    fun onSelectedFeature(feature: Feature) {
        photoTagDraft = photoTagsAfterCategoryChange(photoTagDraft, selectedFeature?.addTags.orEmpty())
        selectedFeature = feature
        photoTagReviewBase = emptyMap()
        isNoName = false
        // clear previous names (if necessary, and if any)
        if (feature.hasFixedName == true) {
            localizedNames = listOf()
        } else {
            localizedNames =
                parseLocalizedNames(feature.addTags)
                ?: listOf(LocalizedName("", ""))
        }
    }

    fun onClickOk(replacePlace: Boolean) {
        preferences.preferredLanguageForNames =
            localizedNames.firstOrNull()?.languageTag?.takeIf { it.isNotEmpty() }

        val newFeature = selectedFeature!!
        val inputNames = localizedNames.filter { it.name.isNotEmpty() }

        if (!newFeature.isSuggestion) {
            preferences.addLastPicked(favKey, newFeature.id)
        }

        val tagChanges = StringMapChangesBuilder(element?.tags ?: emptyMap())

        if (replacePlace) {
            newFeature.applyReplacePlaceTo(tagChanges)
        } else {
            newFeature.applyTo(tagChanges, originalFeature)
        }

        if (!newFeature.hasFixedName) {
            // in this case name input was not even shown so newNames will be empty
            // newNames should not be applied as it will erase names provided by NSI
            inputNames.applyTo(tagChanges)
        }
        if (inputNames.isEmpty() && isNoName) {
            tagChanges["name:signed"] = "no"
        }
        val formTags = tagChanges.entries.associate { it.key to it.value }
        val savedTags = if (photoTagDraft.isNotEmpty()) {
            mergePhotoTagReviewRespectingForm(formTags, photoTagReviewBase, photoTagDraft)
        } else {
            formTags
        }

        val edit = if (element != null) {
            updateElementTagsActionOrNull(element, savedTags.createChanges(element.tags).create()) ?: return
        } else {
            CreateNodeAction(geometry.center, savedTags)
        }

        on(Edit(edit))
    }

    if (showPhotoFlow) {
        PhotoTagForm(
            host = PhotoTagHost.Places(
                element = element,
                baseTags = { mergePhotoTagReviewRespectingForm(placesFormTags(), photoTagReviewBase, photoTagDraft) },
                defaultPin = geometry.center,
                onApplyTags = { reviewBase, result ->
                    photoFlowOpenedAt = kotlin.time.Clock.System.now().toEpochMilliseconds()
                    showPhotoFlow = false
                    if (element != null) {
                        val changes = if (reviewBase.isEmpty()) {
                            result.createChanges(element.tags).create()
                        } else {
                            photoTagReviewTagChanges(element.tags, reviewBase, result)
                        }
                        updateElementTagsActionOrNull(element, changes)?.let { on(Edit(it)) }
                    } else if (reviewBase.isEmpty()) {
                        photoTagReviewBase = emptyMap()
                        photoTagDraft = result
                    } else {
                        photoTagReviewBase = reviewBase
                        photoTagDraft = result
                    }
                },
            ),
            countryInfo = countryInfo,
            onDismiss = {
                photoFlowOpenedAt = kotlin.time.Clock.System.now().toEpochMilliseconds()
                showPhotoFlow = false
            },
        )
        return
    }

    OverlayForm(
        on = on,
        mapClickDismissAfterMs = photoFlowOpenedAt,
        isComplete =
            // name is not necessary
            selectedFeature != null &&
            localizedNames.none { it.name.length > MAX_OSM_TAG_VALUE_LENGTH },
        hasChanges =
            photoTagDraft.isNotEmpty() || originalFeature != selectedFeature
            || originalNames != localizedNames.filter { it.name.isNotEmpty() }
            || originalNoName != isNoName,
        onClickOk = {
            val feature = selectedFeature!!
            // new names could either be input by the user, or added by applying a (brand) preset
            val newNames = localizedNames
                .filter { it.name.isNotEmpty() }
                .takeIf { it.isNotEmpty() }
                ?: parseLocalizedNames(feature.addTags).orEmpty()

            val shouldReplacePlace = shouldReplacePlace(
                element = element,
                newFeature = feature,
                newNames = newNames,
                previousFeature = originalFeature,
                previousNames = originalNames
            )

            if (shouldReplacePlace != null) {
                onClickOk(shouldReplacePlace)
            } else {
                askReplacePlace = true
            }
        },
        label =
            // title hint label with name is a duplication, it is displayed in the UI already
            element?.let { nameAndLocationLabel(it, featureDictionary = null) },
        otherAnswers = { listOfNotNull(
            if (element != null && originalFeature?.isDisusedPlace() == false) {
                AnswerItem(stringResource(Res.string.quest_shop_gone_vacant_answer))  {
                    val vacantShop = featureDictionary.getPlaceAsDisused(element, country = countryInfo.osmFeaturesCountryCode)
                    onSelectedFeature(vacantShop)
                }
            } else {
                null
            },
            if (selectedFeature?.hasFixedName != true && !isNoName) {
                AnswerItem(stringResource(Res.string.quest_placeName_no_name_answer)) {
                    isNoName = true
                    localizedNames = listOf()
                }
            } else {
                null
            },
            if (showPhotoTagAi) {
                AnswerItem(stringResource(Res.string.poi_photo_ai_places_action)) {
                    photoFlowOpenedAt = kotlin.time.Clock.System.now().toEpochMilliseconds()
                    showPhotoFlow = true
                }
            } else {
                null
            },
        ) },
        pinContent = {
            if (element == null) {
                Pin(
                    iconPainter = painterResource(Res.drawable.quest_shop),
                    modifier = Modifier.animateFallDown(startDelay = 200.milliseconds)
                )
            }
        }
    ) {
        PlaceForm(
            selectedFeature = selectedFeature,
            onSelectedFeature = ::onSelectedFeature,
            lastPickedFeatures = lastPickedFeatures,
            localizedNames = localizedNames,
            isNoName = isNoName,
            selectableLanguages = selectableLanguages,
            onLocalizedNamesChanged = {
                localizedNames = it
                if (it.isNotEmpty()) isNoName = false
            },
            element = element,
            countryCode = countryInfo.osmFeaturesCountryCode,
            officialLanguages = countryInfo.officialLanguages,
            featureDictionary = featureDictionary,
        )
        PhotoTagPlacesAdoptedSummary(
            photoTagPlacesExtraSummaryTags(placesFormTags(), photoTagDraft, photoTagReviewBase),
        )
    }

    if (askReplacePlace) {
        AskReplacePlaceDialog(
            onDismissRequest = { askReplacePlace = false },
            onAnswer = { replacePlace -> onClickOk(replacePlace) }
        )
    }
}
