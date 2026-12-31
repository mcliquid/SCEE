package de.westnordost.streetcomplete.screens.main.bottom_sheet

import de.westnordost.streetcomplete.data.poi_photo_ai.TagEditorDraft
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.ProvideTextStyle
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import de.westnordost.streetcomplete.ui.common.NonPredictiveBackHandler
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.preferences.OpenRouterApiKeyStore
import de.westnordost.streetcomplete.data.poi_photo_ai.photoTagAiAvailable
import de.westnordost.streetcomplete.data.poi_photo_ai.rebasePhotoTagDraftAfterOsUpdate
import de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoTagForm
import de.westnordost.streetcomplete.ui.poi_photo_ai.PhotoTagHost
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.meta.rememberCountryInfo
import de.westnordost.streetcomplete.data.meta.get
import de.westnordost.streetcomplete.data.osm.edits.MapDataWithEditsSource
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChanges
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.data.osm.edits.update_tags.createChanges
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometry
import de.westnordost.streetcomplete.data.osm.geometry.ElementPointGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.Node
import de.westnordost.streetcomplete.data.osm.osmquests.Action
import de.westnordost.streetcomplete.data.osm.osmquests.Answer
import de.westnordost.streetcomplete.data.osm.osmquests.OsmElementQuestType
import de.westnordost.streetcomplete.data.osm.osmquests.OsmQuest
import de.westnordost.streetcomplete.data.osm.osmquests.OsmQuestController
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.ui.common.FloatingOkButton
import de.westnordost.streetcomplete.ui.common.auto_complete_text.AutoCompleteTextField
import de.westnordost.streetcomplete.ui.common.bottom_sheet.BottomSheetFormScaffold
import de.westnordost.streetcomplete.ui.common.bottom_sheet.BottomSheetMapClickDismissEffect
import de.westnordost.streetcomplete.ui.common.dialogs.ConfirmDiscardDialog
import de.westnordost.streetcomplete.ui.common.quest.LocalElement
import de.westnordost.streetcomplete.ui.common.quest.LocalIsTagEditor
import de.westnordost.streetcomplete.ui.common.quest.LocalQuestType
import de.westnordost.streetcomplete.ui.ktx.tryOpenUri
import de.westnordost.streetcomplete.util.countryboundaries.CountryBoundaries
import de.westnordost.streetcomplete.util.ktx.copy
import de.westnordost.streetcomplete.util.ktx.nowAsEpochMilliseconds
import de.westnordost.streetcomplete.util.locale.getLanguagesForFeatureDictionary
import de.westnordost.streetcomplete.util.logs.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import de.westnordost.streetcomplete.util.readBundledText
import kotlinx.coroutines.runBlocking
import org.koin.compose.koinInject
import java.net.URLEncoder
import java.text.DateFormat
import java.util.Date
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun EditTagsForm(
    onConfirmed: (StringMapChanges) -> Unit,
    onDismiss: () -> Unit,
    originalElement: Element = LocalElement.current!!,
    /** Tags shown initially. The result passed to [onConfirmed] is always the diff to the tags of
     *  [originalElement], so tags that are neither shown nor edited are never touched. */
    initialTags: Map<String, String> = originalElement.tags,
    enablePhotoTagAiButton: Boolean = true,
) {
    val mapDataSource: MapDataWithEditsSource = koinInject()
    val featureDictionary: FeatureDictionary = koinInject()
    val prefs: Preferences = koinInject()
    val osmQuestController: OsmQuestController = koinInject()
    val openRouterApiKeyStore: OpenRouterApiKeyStore = koinInject()
    val geometry = mapDataSource.getGeometry(originalElement.type, originalElement.id) ?: ElementPointGeometry((originalElement as Node).position)
    val countryInfo = rememberCountryInfo(geometry.center)
    val draft = rememberSaveable(originalElement.type, originalElement.id, saver = TagEditorDraft.saver) { TagEditorDraft(initialTags) }
    val questElement = remember(draft.tags) { originalElement.copy(tags = draft.tags, timestampEdited = nowAsEpochMilliseconds()) }
    val ambiguousKeys = remember(draft.tags) { getAmbiguousKeys(draft.tags) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var showPhotoTagWizard by remember { mutableStateOf(false) }
    var photoFlowOpenedAt by remember { mutableLongStateOf(0L) }
    val showPhotoTagAiAction = enablePhotoTagAiButton && photoTagAiAvailable(prefs, openRouterApiKeyStore)
    var shownQuest by remember { mutableStateOf<OsmQuest?>(null) }
    // last-focused tag row; index + key must still match after list edits (delete, restore, …)
    var focusedTagRow by rememberSaveable(originalElement.type.name, originalElement.id) { mutableStateOf<Int?>(null) }
    var focusedTagKeyAtRow by rememberSaveable(originalElement.type.name, originalElement.id) { mutableStateOf<String?>(null) }
    val wikiActionDescription = stringResource(Res.string.tag_editor_open_osm_wiki)
    val uriHandler = LocalUriHandler.current

    fun dismiss() {
        if (draft.tags != initialTags) {
            confirmDiscard = true
        } else {
            onDismiss()
        }
    }

    NonPredictiveBackHandler { dismiss() }
    BottomSheetMapClickDismissEffect(
        enabled = !confirmDiscard && !showPhotoTagWizard,
        onDismiss = ::dismiss,
        minClickTimestamp = photoFlowOpenedAt,
    )
    val lastFeature = remember { featureDictionary.byTags(draft.tags).isSuggestion(false).find().firstOrNull() }
    val keySuggestions = remember { getKeySuggestions(lastFeature?.id, draft.tags, prefs).toList() }

    if (showPhotoTagWizard) {
        PhotoTagForm(
            host = PhotoTagHost.Editor(
                element = originalElement,
                baseTags = { draft.tags },
                onApplyTags = { reviewBase, result ->
                    draft.accept(reviewBase, result)
                    photoFlowOpenedAt = kotlin.time.Clock.System.now().toEpochMilliseconds()
                    showPhotoTagWizard = false
                },
                onRebaseForOsUpdate = { snapshot, fresh ->
                    draft.accept(emptyMap(), rebasePhotoTagDraftAfterOsUpdate(snapshot, fresh, draft.tags))
                },
            ),
            countryInfo = countryInfo,
            onDismiss = {
                photoFlowOpenedAt = kotlin.time.Clock.System.now().toEpochMilliseconds()
                showPhotoTagWizard = false
            },
        )
        return
    }

    if (shownQuest == null) // better don't show behind the quest form, can still interact with some parts!
    BottomSheetFormScaffold(
        onDismissRequest = ::dismiss,
        keyboardDismissEnabled = !confirmDiscard,
        content = {
            ProvideTextStyle(MaterialTheme.typography.body1) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) { // lazy column has infinite height, so we need a normal column
                    val scope = rememberCoroutineScope { Dispatchers.IO }
                    var questsJob by remember { mutableStateOf<Job?>(null) }
                    var quests by remember { mutableStateOf<List<OsmQuest>>(emptyList()) }
                    LaunchedEffect(Unit) { quests = osmQuestController.createNonPoiQuestsForElement(originalElement.copy(tags = draft.tags, timestampEdited = nowAsEpochMilliseconds()), geometry) }
                    LaunchedEffect(draft.tags) {
                        questsJob?.cancel()
                        questsJob = scope.launch {
                            delay(500.milliseconds)
                            quests = osmQuestController.createNonPoiQuestsForElement(originalElement.copy(tags = draft.tags, timestampEdited = nowAsEpochMilliseconds()), geometry)
                        }
                    }
                    FlowRow(Modifier.fillMaxWidth(), itemVerticalAlignment = Alignment.CenterVertically) {
                        quests.forEach {
                            IconButton({ shownQuest = it }, Modifier.size(56.dp)) {
                                Image(painterResource(it.type.icon), it.type.name)
                            }
                        }
                    }
                    draft.tags.entries.forEachIndexed { index, (k, v) ->
                        // todo: width is weird, why is 0.4 and 0.8 necessary to have almost equal widths? this has weird effect on AutoCompleteTextField dropdown
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            var key by remember { mutableStateOf(TextFieldValue(k)) }
                            var value by remember { mutableStateOf(TextFieldValue(v)) }
                            // deleting has some issues, try updating here
                            if (key.text != k)
                                key = TextFieldValue(k)
                            if (value.text != v)
                                value = TextFieldValue(v)

                            var valueSuggestions by remember { mutableStateOf(listOf<String>()) }
                            LaunchedEffect(key) {
                                val suggestions = mutableListOf<String>()
                                prefs.getString("EditTagsAdapter_${key.text}_values", "")
                                    .split("§§").forEach {
                                        if (it.startsWith(value.text) && it.isNotEmpty())
                                            suggestions.add(it)
                                    }
                                suggestions.addAll(valueSuggestionsByKey[key.text].orEmpty())
                                valueSuggestions = suggestions
                            }

                            val valueFocusRequester = remember { FocusRequester() }
                            val keyFocusRequester = remember { FocusRequester() }
                            val deleteDescription = stringResource(Res.string.quest_openingHours_delete)
                            LaunchedEffect(Unit) {
                                if (k.isEmpty() && v.isEmpty()) keyFocusRequester.requestFocus()
                            }
                            val trackFocus = Modifier.onFocusChanged {
                                if (it.hasFocus) {
                                    focusedTagRow = index
                                    focusedTagKeyAtRow = key.text
                                }
                            }
                            AutoCompleteTextField(
                                value = key,
                                onValueChange = {
                                    // use entries here, because we want to preserve the order in the map
                                    val entries = draft.tags.entries.mapTo(mutableListOf()) { it.key to it.value }
                                    val i = entries.indexOfFirst { it.first == key.text }
                                    entries[i] = it.text to entries[i].second
                                    key = it
                                    draft.tags = mapOf(*entries.toTypedArray())
                                },
                                modifier = Modifier.fillMaxWidth(0.4f).then(trackFocus).focusRequester(keyFocusRequester),
                                suggestions = keySuggestions,
                                isError = k in ambiguousKeys,
                                startExpanded = true,
                                onSelectedSuggestion = { valueFocusRequester.requestFocus() },
                                keyboardActions = KeyboardActions(onDone = { valueFocusRequester.requestFocus() }),
                                singleLine = true,
                                compact = true,
                            )
                            AutoCompleteTextField(
                                value = value,
                                onValueChange = {
                                    val m = draft.tags.toMutableMap()
                                    m[key.text] = it.text
                                    value = it
                                    draft.tags = m
                                },
                                modifier = Modifier.fillMaxWidth(0.8f).then(trackFocus).focusRequester(valueFocusRequester),
                                suggestions = valueSuggestions,
                                startExpanded = true,
                                singleLine = true,
                                compact = true,
                            )
                            // ≥48 dp touch target; compact icon
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .combinedClickable(
                                        onClick = {
                                            if (value.text.isNotEmpty()) {
                                                value = TextFieldValue()
                                                draft.tags += key.text to ""
                                            } else {
                                                draft.tags -= key.text
                                            }
                                        },
                                        onLongClick = { draft.tags -= key.text }
                                    )
                                    .semantics { contentDescription = deleteDescription },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(Res.drawable.ic_delete_24),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    if (originalElement.id != 0L) {
                        val date = Date(originalElement.timestampEdited)
                        val dateText = stringResource(Res.string.tag_editor_last_edited, DateFormat.getDateTimeInstance().format(date))
                        val url = "https://www.openstreetmap.org/${originalElement.type.name.lowercase()}/${originalElement.id}/history"
                        val text = buildAnnotatedString {
                            withLink(LinkAnnotation.Url(url)) {
                                append(dateText)
                            }
                        }
                        Text(text, Modifier.fillMaxWidth())
                    }
                    FlowRow(Modifier.fillMaxWidth(), itemVerticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            { draft.tags += emptyEntry },
                            Modifier.size(56.dp)
                        ) { Icon(painterResource(Res.drawable.ic_add_24), "add tag") }
                        if (showPhotoTagAiAction) {
                            IconButton(
                                onClick = {
                                    photoFlowOpenedAt = kotlin.time.Clock.System.now().toEpochMilliseconds()
                                    showPhotoTagWizard = true
                                },
                                modifier = Modifier.size(56.dp),
                            ) {
                                Icon(
                                    painterResource(Res.drawable.ic_add_photo_24),
                                    stringResource(Res.string.poi_photo_ai_editor_action),
                                )
                            }
                        }
                        val focusedTag = focusedTagRow?.let { row ->
                            draft.tags.entries.elementAtOrNull(row)
                                ?.takeIf { it.key == focusedTagKeyAtRow }
                        }
                        IconButton(
                            onClick = {
                                focusedTag?.let {
                                    readSuggestions()
                                    uriHandler.tryOpenUri(osmWikiUrl(it.key, it.value))
                                }
                            },
                            modifier = Modifier
                                .size(56.dp)
                                .semantics { contentDescription = wikiActionDescription },
                            enabled = focusedTag != null && focusedTag.key.isNotBlank(),
                        ) {
                            Icon(
                                painterResource(Res.drawable.ic_open_in_browser_24),
                                contentDescription = null,
                            )
                        }
                        if (originalElement.id == 0L) {
                            val previousTagsForFeature: Map<String, String>? = try { featureDictionary
                                .getByTags(
                                    tags = originalElement.tags,
                                    isSuggestion = false,
                                    languages = getLanguagesForFeatureDictionary()
                                ).firstOrNull()
                                ?.let { prefs.getString(Prefs.CREATE_NODE_LAST_TAGS_FOR_FEATURE + it, "") }
                                ?.let { Json.decodeFromString(it) }
                            } catch (_: Exception) { null }
                            if (previousTagsForFeature?.isNotEmpty() == true && previousTagsForFeature != originalElement.tags)
                                IconButton({ draft.tags = previousTagsForFeature.toSortedMap() }, Modifier.size(56.dp)) {
                                    Icon(painterResource(Res.drawable.ic_undo_24), "redo", modifier = Modifier.scale(-0.7f, 0.7f))
                                }
                        }
                    }
                }
            }
        },
        fab = {
            FloatingOkButton(
                visible = ambiguousKeys.isEmpty() && tagsChangedAndOk(originalElement, draft.tags, mapDataSource),
                enabled = ambiguousKeys.isEmpty(), // button is still clickable while fading out
                onClick = {
                    val newTags = normalizeEditedTags(draft.tags)
                    if (lastFeature != null)
                        newTags.forEach { (k, v) ->
                            // store key for feature
                            if (!originalElement.tags.contains(k)) {
                                val keys = linkedSetOf(k)
                                val pref = "EditTagsAdapter_${lastFeature.id}_keys"
                                keys.addAll(prefs.getString(pref, "").split("§§"))
                                prefs.putString(pref, keys.take(15).joinToString("§§"))
                            }
                            // store value for key
                            if (originalElement.tags[k] != v) {
                                val values = linkedSetOf(v)
                                val pref = "EditTagsAdapter_${k}_values"
                                values.addAll(prefs.getString(pref, "").split("§§"))
                                prefs.putString(pref, values.take(15).joinToString("§§"))
                            }
                        }

                    onConfirmed(draft.confirm(originalElement.tags))
                },
            )
        },
    )
    if (confirmDiscard) {
        ConfirmDiscardDialog(
            onDismissRequest = { confirmDiscard = false },
            onConfirmed = {
                draft.discard(initialTags)
                onDismiss()
            },
        )
    }
    if (shownQuest != null) {
        TagEditorQuestFormContainer(
            shownQuest!!.type,
            { shownQuest = null },
            questElement,
            geometry,
            countryInfo
        ) { draft.accept(emptyMap(), it) }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun <T> TagEditorQuestFormContainer(
    questType: OsmElementQuestType<T>,
    onDismiss: () -> Unit,
    questElement: Element,
    geometry: ElementGeometry,
    countryInfo: CountryInfo,
    onUpdateTags: (Map<String, String>) -> Unit
) {
    CompositionLocalProvider(
        LocalQuestType provides questType,
        LocalElement provides questElement,
        LocalIsTagEditor provides true, // to remove default otherAnswers
    ) {
        questType.Form(
            { action ->
                if (action is Answer) {
                    val changesBuilder = StringMapChangesBuilder(questElement.tags)
                    questType.applyAnswerTo(action.value, changesBuilder, geometry, questElement.timestampEdited)
                    val changes = changesBuilder.create()
                    val tags = questElement.tags.toMutableMap()
                    changes.applyTo(tags)
                    onUpdateTags(tags)
                    onDismiss()
                } else if (action == Action.Dismiss) {
                    onDismiss()
                }
            },
            questElement,
            geometry,
            countryInfo
        )
    }
}

private val emptyEntry = "" to ""

/** OSM wiki page for a tag: the Tag: page if [value] is a known value of [key] in the bundled
 *  value suggestions, otherwise the Key: page (e.g. for empty or free values like name=…) */
internal fun osmWikiUrl(
    key: String,
    value: String,
    knownValues: Collection<String>? = valueSuggestionsByKey[key.trim()],
): String {
    val k = key.trim()
    val v = value.trim()
    val page = if (v.isNotEmpty() && knownValues?.contains(v) == true) "Tag:" + encodeWikiTitle("$k=$v") else "Key:" + encodeWikiTitle(k)
    return "https://wiki.openstreetmap.org/wiki/$page"
}

// MediaWiki titles use '_' for spaces; URLEncoder encodes a literal '+' as %2B
private fun encodeWikiTitle(title: String): String = URLEncoder.encode(title, "UTF-8").replace("+", "_")

/** Tags as confirmed in the tag editor: blank rows dropped, keys and values trimmed */
internal fun normalizeEditedTags(editedTags: Map<String, String>): Map<String, String> =
    editedTags.mapNotNull { (k, v) ->
        if (k.isBlank() && v.isBlank()) null else k.trim() to v.trim()
    }.toMap()

/** Keys as entered that are the same key once trimmed: only one of their values would be saved */
private fun getAmbiguousKeys(editedTags: Map<String, String>): Set<String> =
    editedTags.keys.filter { it.isNotBlank() }.groupBy { it.trim() }.values.filter { it.size > 1 }.flatten().toSet()

/** The diff the tag editor reports on confirmation: edited tags compared to [originalTags] */
internal fun editedTagsToChanges(
    editedTags: Map<String, String>,
    originalTags: Map<String, String>,
): StringMapChanges = normalizeEditedTags(editedTags).createChanges(originalTags).create()

private fun tagsChangedAndOk(originalElement: Element, newTags: Map<String, String>, mapDataSource: MapDataWithEditsSource): Boolean =
    newTags != mapOf(emptyEntry)
        && (originalElement.id == 0L || originalElement.tags != HashMap<String, String>().apply {
            newTags.forEach { (k, v) ->
                if (k.isBlank() || v.isBlank()) return@forEach
                put(k.trim(), v.trim())
            }
        })
        && newTags.none {
            (it.key.isBlank() && it.value.isNotBlank()) || (it.value.isBlank() && it.key.isNotBlank())
        }
        && newTags.keys.all { it.length < 255 }
        && newTags.values.all { it.length < 255 }
        && (newTags.isNotEmpty() || mapDataSource.getWaysForNode(originalElement.id).isNotEmpty()) // allow deleting all tags if node is part of a way
        && newTags.keys.none { problematicKeyCharacters.containsMatchIn(it.trim()) } // trim happens on ok, so no need to fail a check. see #822 / #824

// characters that should not be in keys, see https://taginfo.openstreetmap.org/reports/characters_in_keys
private val problematicKeyCharacters = "[\\s=+/&<>;'\"?%#@,\\\\]".toRegex()

private fun getKeySuggestions(featureId: String?, tags: Map<String, String>, prefs: Preferences): Collection<String> {
    readSuggestions()
    val suggestions = prefs.getString("EditTagsAdapter_${featureId}_keys", "").split("§§").filter { it.isNotEmpty() }.toMutableSet()
    if (featureId == null) return suggestions.filterNot { it in tags.keys }
    val fields = getMainSuggestions(featureId)
    val moreFields = getSecondarySuggestions(featureId)
    val fieldSuggestions = mutableListOf<String>()
    val moreFieldSuggestions = mutableListOf<String>()
    fields.forEach {
        if (it == "building" || it.startsWith("gnis:feature_id") ) return@forEach
        if (it.startsWith('{')) // does this actually trigger? or is it unnecessary?
            fieldSuggestions.addAll(getMainSuggestions(it.substringAfter('{').substringBefore('}')))
        else fieldSuggestions.add(it)
    }
    moreFields.forEach {
        // ignore some moreFields that often are inappropriate (but keep if in fields!)
        if (it.startsWith("ref:") || it.startsWith("building") || it == "gnis:feature_id" || it == "ele" || it == "height" ) return@forEach
        if (it.startsWith('{'))
            moreFieldSuggestions.addAll(getSecondarySuggestions(it.substringAfter('{').substringBefore('}')))
        else moreFieldSuggestions.add(it)
    }

    // suggestions should not be cluttered with all those address tags, but we don't want to ignore them completely
    // but we want to ignore some refs, and building which shows up for shops, but is usually not a good idea because we ignore geometry
    val fieldsMoveToEnd = fieldSuggestions.filter { it.startsWith("addr:") || it.startsWith("ref:") || it.startsWith("tiger:") }
    fieldSuggestions.removeAll(fieldsMoveToEnd)
    fieldSuggestions.removeAll { it.startsWith("{") } // appeared in the latest presets update, maybe we should actually go deeper for this '{'?
    val moreFieldsMoveToEnd = moreFieldSuggestions.filter { it.startsWith("addr:") || it.startsWith("ref:") || it.startsWith("tiger:") }
    moreFieldSuggestions.removeAll(moreFieldsMoveToEnd)
    moreFieldSuggestions.removeAll { it.startsWith("{") }

    // order: previously entered values, fields, moreFields, addr fields, addr moreFields
    // do it in this complicated way because we don't want to (re)move keys the user has entered
    suggestions.addAll(fieldSuggestions)
    suggestions.addAll(moreFieldSuggestions)
    suggestions.addAll(fieldsMoveToEnd)
    suggestions.addAll(moreFieldsMoveToEnd)

    suggestions.removeAll(tags.keys) // don't suggest what we already have
    return suggestions
    // can be optimized, but likely not worth the work
}

private fun getMainSuggestions(featureId: String): List<String> {
    val suggestions = keySuggestionsForFeatureId[featureId]?.first
    return suggestions ?: if (featureId.contains('/')) getMainSuggestions(featureId.substringBeforeLast('/')) else emptyList()
}

private fun getSecondarySuggestions(featureId: String): List<String> {
    val suggestions = keySuggestionsForFeatureId[featureId]?.second
    return suggestions ?: if (featureId.contains('/')) getSecondarySuggestions(featureId.substringBeforeLast('/')) else emptyList()
}

private val keySuggestionsForFeatureId = hashMapOf<String, Pair<List<String>?, List<String>?>>()
private val valueSuggestionsByKey = hashMapOf<String, List<String>>()

private fun readSuggestions() {
    if (keySuggestionsForFeatureId.isEmpty() && valueSuggestionsByKey.isEmpty()) {
        try {
            val keySuggestions = runBlocking { readBundledText("tag_editor/keySuggestionsForFeature.json") }
            val valueSuggestions = runBlocking { readBundledText("tag_editor/valueSuggestionsByKey.json") }
            // decode both before filling any map, so a broken file never leaves half-initialized suggestions behind
            val decodedKeys = Json.decodeFromString<Map<String, Pair<List<String>?, List<String>?>>>(keySuggestions)
            val decodedValues = Json.decodeFromString<Map<String, List<String>>>(valueSuggestions)
            // filling maps twice is a bit inefficient, but there are so many duplicate strings that interning is worth it
            decodedKeys.forEach {
                keySuggestionsForFeatureId[it.key.intern()] = it.value.first?.map { it.intern() } to it.value.second?.map { it.intern() }
            }
            decodedValues.forEach {
                valueSuggestionsByKey[it.key.intern()] = it.value.map { it.intern() }
            }
        } catch (e: Exception) {
            Log.w("EditTagsForm", "failed to read and parse suggestions: ${e.message}")
            throw e
        }
    }
}
