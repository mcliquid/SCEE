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
import androidx.compose.material.ContentAlpha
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
import androidx.compose.runtime.key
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
     *  [originalElement] (or to newer ones, if Photo AI found any), so tags that are neither shown
     *  nor edited are never touched. */
    initialTags: Map<String, String> = originalElement.tags,
    /** The OSM tags [initialTags] are based on, if these are older than the tags of [originalElement] */
    initialBaseTags: Map<String, String> = originalElement.tags,
    enablePhotoTagAiButton: Boolean = true,
) {
    val mapDataSource: MapDataWithEditsSource = koinInject()
    val featureDictionary: FeatureDictionary = koinInject()
    val prefs: Preferences = koinInject()
    val osmQuestController: OsmQuestController = koinInject()
    val openRouterApiKeyStore: OpenRouterApiKeyStore = koinInject()
    // the element may be deleted while it is edited, then its geometry is not available anymore
    val lastGeometry = remember(originalElement.type, originalElement.id) { arrayOfNulls<ElementGeometry>(1) }
    val geometry = mapDataSource.getGeometry(originalElement.type, originalElement.id)
        ?: lastGeometry[0]
        ?: (originalElement as? Node)?.let { ElementPointGeometry(it.position) }
    lastGeometry[0] = geometry
    val countryInfo = geometry?.let { rememberCountryInfo(it.center) }
    val draft = rememberSaveable(originalElement.type, originalElement.id, saver = TagEditorDraft.saver) { TagEditorDraft(initialTags, initialBaseTags) }
    // the element may be newer than the one the draft was based on, especially if the draft was restored
    remember(draft, originalElement.tags) {
        if (originalElement.id == 0L) draft.base = originalElement.tags else draft.rebase(originalElement.tags)
    }
    val tags = remember(draft.rows) { draft.tags }
    val questElement = remember(tags) { tags?.let { originalElement.copy(tags = it, timestampEdited = nowAsEpochMilliseconds()) } }
    val conflictingIds = remember(draft.rows) { draft.conflictingIds }
    val osConflicts = draft.osConflicts
    var confirmDiscard by remember { mutableStateOf(false) }
    var showPhotoTagWizard by remember { mutableStateOf(false) }
    var photoFlowOpenedAt by remember { mutableLongStateOf(0L) }
    val showPhotoTagAiAction = enablePhotoTagAiButton && geometry != null && photoTagAiAvailable(prefs, openRouterApiKeyStore)
    var shownQuest by remember { mutableStateOf<OsmQuest?>(null) }
    var focusedRowId by rememberSaveable(originalElement.type.name, originalElement.id) { mutableStateOf<Int?>(null) }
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
    val lastFeature = remember { featureDictionary.byTags(tags ?: initialTags).isSuggestion(false).find().firstOrNull() }
    val keySuggestions = remember { getKeySuggestions(lastFeature?.id, tags ?: initialTags, prefs).toList() }

    if (showPhotoTagWizard && tags != null && countryInfo != null) {
        PhotoTagForm(
            host = PhotoTagHost.Editor(
                element = originalElement,
                baseTags = { tags },
                onApplyTags = { reviewBase, result ->
                    draft.accept(reviewBase, result)
                    photoFlowOpenedAt = kotlin.time.Clock.System.now().toEpochMilliseconds()
                    showPhotoTagWizard = false
                },
                onRebaseForOsUpdate = { draft.rebase(it) },
            ),
            countryInfo = countryInfo,
            onDismiss = {
                photoFlowOpenedAt = kotlin.time.Clock.System.now().toEpochMilliseconds()
                showPhotoTagWizard = false
            },
        )
        return
    }

    if (shownQuest == null || questElement == null) // better don't show behind the quest form, can still interact with some parts!
    BottomSheetFormScaffold(
        onDismissRequest = ::dismiss,
        keyboardDismissEnabled = !confirmDiscard,
        content = {
            ProvideTextStyle(MaterialTheme.typography.body1) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) { // lazy column has infinite height, so we need a normal column
                    val scope = rememberCoroutineScope { Dispatchers.IO }
                    var questsJob by remember { mutableStateOf<Job?>(null) }
                    // together with the tags they were created for
                    var quests by remember { mutableStateOf<Pair<Map<String, String>?, List<OsmQuest>>>(null to emptyList()) }
                    LaunchedEffect(Unit) { if (geometry != null) questElement?.let { quests = it.tags to osmQuestController.createNonPoiQuestsForElement(it, geometry) } }
                    LaunchedEffect(tags) {
                        questsJob?.cancel()
                        if (tags != null && geometry != null) questsJob = scope.launch {
                            delay(500.milliseconds)
                            quests = tags to osmQuestController.createNonPoiQuestsForElement(originalElement.copy(tags = tags, timestampEdited = nowAsEpochMilliseconds()), geometry)
                        }
                    }

                    fun openQuest(quest: OsmQuest) {
                        if (geometry == null || draft.conflictingIds.isNotEmpty()) return
                        val currentTags = draft.tags ?: return
                        val element = originalElement.copy(tags = currentTags, timestampEdited = nowAsEpochMilliseconds())
                        // quests are only updated with a delay after an edit
                        when (if (currentTags == quests.first && quest in quests.second) true else quest.type.isApplicableTo(element)) {
                            true -> shownQuest = quest
                            false -> {}
                            null -> scope.launch { // depends on surrounding map data
                                val isApplicable = osmQuestController.createQuestsForElement(element, geometry, listOf(quest.type)).isNotEmpty()
                                if (isApplicable && shownQuest == null && draft.tags == currentTags) shownQuest = quest
                            }
                        }
                    }
                    FlowRow(Modifier.fillMaxWidth(), itemVerticalAlignment = Alignment.CenterVertically) {
                        quests.second.forEach {
                            IconButton(
                                onClick = { openQuest(it) },
                                modifier = Modifier.size(56.dp),
                                enabled = conflictingIds.isEmpty(),
                            ) {
                                Image(
                                    painter = painterResource(it.type.icon),
                                    contentDescription = it.type.name,
                                    alpha = if (conflictingIds.isEmpty()) 1f else ContentAlpha.disabled,
                                )
                            }
                        }
                    }
                    if (geometry == null) {
                        Text(stringResource(Res.string.poi_photo_ai_object_deleted), Modifier.fillMaxWidth(), color = MaterialTheme.colors.error)
                    }
                    if (draft.isRebased || osConflicts.isNotEmpty()) {
                        Text(stringResource(Res.string.tag_editor_newer_data), Modifier.fillMaxWidth(), color = MaterialTheme.colors.error)
                    }
                    osConflicts.forEach { (key, value) ->
                        Text(
                            text = if (value != null) stringResource(Res.string.tag_editor_newer_value, key, value)
                                else stringResource(Res.string.tag_editor_newer_value_deleted, key),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val own = draft.valueOf(key)
                        if (draft.isAmbiguous(key)) {
                            Text(stringResource(Res.string.tag_editor_newer_value_ambiguous, key), Modifier.fillMaxWidth(), color = MaterialTheme.colors.error)
                        } else Text(
                            text = if (own != null) stringResource(Res.string.tag_editor_newer_value_own, own)
                                else stringResource(Res.string.tag_editor_newer_value_own_deleted),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (!draft.isAmbiguous(key)) FlowRow(Modifier.fillMaxWidth()) {
                            TextButton({ draft.keepOwn(key) }) { Text(stringResource(Res.string.tag_editor_newer_value_keep_own)) }
                            TextButton({ draft.useCurrent(key) }) { Text(stringResource(Res.string.tag_editor_newer_value_use_current)) }
                        }
                    }
                    draft.rows.forEach { row -> key(row.id) {
                        // todo: width is weird, why is 0.4 and 0.8 necessary to have almost equal widths? this has weird effect on AutoCompleteTextField dropdown
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            var key by remember { mutableStateOf(TextFieldValue(row.key)) }
                            var value by remember { mutableStateOf(TextFieldValue(row.value)) }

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
                                if (row.key.isEmpty() && row.value.isEmpty()) keyFocusRequester.requestFocus()
                            }
                            val trackFocus = Modifier.onFocusChanged {
                                if (it.hasFocus) focusedRowId = row.id
                            }
                            AutoCompleteTextField(
                                value = key,
                                onValueChange = {
                                    key = it
                                    draft.setKey(row.id, it.text)
                                },
                                modifier = Modifier.fillMaxWidth(0.4f).then(trackFocus).focusRequester(keyFocusRequester),
                                suggestions = keySuggestions,
                                isError = row.id in conflictingIds || draft.keyOf(row) in osConflicts,
                                startExpanded = true,
                                onSelectedSuggestion = { valueFocusRequester.requestFocus() },
                                keyboardActions = KeyboardActions(onDone = { valueFocusRequester.requestFocus() }),
                                singleLine = true,
                                compact = true,
                            )
                            AutoCompleteTextField(
                                value = value,
                                onValueChange = {
                                    value = it
                                    draft.setValue(row.id, it.text)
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
                                                draft.setValue(row.id, "")
                                            } else {
                                                draft.remove(row.id)
                                            }
                                        },
                                        onLongClick = { draft.remove(row.id) }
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
                    } }
                    if (conflictingIds.isNotEmpty()) {
                        Text(
                            text = stringResource(Res.string.tag_editor_keys_not_unique),
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colors.error,
                        )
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
                            { draft.addRow() },
                            Modifier.size(56.dp)
                        ) { Icon(painterResource(Res.drawable.ic_add_24), "add tag") }
                        if (showPhotoTagAiAction) {
                            IconButton(
                                onClick = {
                                    if (draft.conflictingIds.isEmpty()) {
                                        photoFlowOpenedAt = kotlin.time.Clock.System.now().toEpochMilliseconds()
                                        showPhotoTagWizard = true
                                    }
                                },
                                modifier = Modifier.size(56.dp),
                                enabled = conflictingIds.isEmpty(),
                            ) {
                                Icon(
                                    painterResource(Res.drawable.ic_add_photo_24),
                                    stringResource(Res.string.poi_photo_ai_editor_action),
                                )
                            }
                        }
                        val focusedTag = draft.rows.find { it.id == focusedRowId }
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
                                IconButton({ draft.replaceAll(previousTagsForFeature) }, Modifier.size(56.dp)) {
                                    Icon(painterResource(Res.drawable.ic_undo_24), "redo", modifier = Modifier.scale(-0.7f, 0.7f))
                                }
                        }
                    }
                }
            }
        },
        fab = {
            fun canConfirm() = geometry != null && draft.conflictingIds.isEmpty() && draft.osConflicts.isEmpty()
                && draft.tags?.let { tagsChangedAndOk(originalElement.copy(tags = draft.base.orEmpty()), it, mapDataSource) } == true
            val canConfirm = canConfirm()
            FloatingOkButton(
                visible = canConfirm,
                enabled = canConfirm, // button is still clickable while fading out
                onClick = {
                    // the draft may have changed since the button was last drawn
                    if (!canConfirm()) return@FloatingOkButton
                    val changes = draft.confirm(draft.base.orEmpty()) ?: return@FloatingOkButton
                    val newTags = normalizeEditedTags(draft.tags.orEmpty(), draft.base.orEmpty())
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

                    onConfirmed(changes)
                },
            )
        },
    )
    if (confirmDiscard) {
        ConfirmDiscardDialog(
            onDismissRequest = { confirmDiscard = false },
            onConfirmed = {
                draft.replaceAll(initialTags)
                onDismiss()
            },
        )
    }
    if (shownQuest != null && questElement != null && geometry != null && countryInfo != null) {
        TagEditorQuestFormContainer(
            shownQuest!!.type,
            { shownQuest = null },
            questElement,
            geometry,
            countryInfo
        ) { draft.acceptQuestAnswer(questElement.tags, it) }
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
    /** the changes to the tags of [questElement], including confirmations of unchanged values */
    onAnswered: (StringMapChanges) -> Unit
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
                    onAnswered(changesBuilder.create())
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

/** Tags as confirmed in the tag editor: blank rows dropped, keys and values trimmed. Those that are
 *  exactly like this in [originalTags] were not typed by the user and stay as they are. */
internal fun normalizeEditedTags(editedTags: Map<String, String>, originalTags: Map<String, String>): Map<String, String> =
    editedTags.mapNotNull { (k, v) ->
        when {
            k.isNotEmpty() && originalTags[k] == v -> k to v
            k.isBlank() && v.isBlank() -> null
            else -> (if (k in originalTags) k else k.trim()) to v.trim()
        }
    }.toMap()

/** The diff the tag editor reports on confirmation: edited tags compared to [originalTags]. */
internal fun editedTagsToChanges(editedTags: Map<String, String>, originalTags: Map<String, String>): StringMapChanges =
    normalizeEditedTags(editedTags, originalTags).createChanges(originalTags).create()

private fun tagsChangedAndOk(originalElement: Element, newTags: Map<String, String>, mapDataSource: MapDataWithEditsSource): Boolean {
    val originalTags = originalElement.tags
    // tags of existing elements that were not edited are not for the user to clean up
    val edited = if (originalElement.id == 0L) newTags else newTags.filter { (k, v) -> originalTags[k] != v }
    return newTags != mapOf(emptyEntry)
        && (originalElement.id == 0L || originalTags != normalizeEditedTags(newTags, originalTags))
        && edited.none { (it.key.isBlank() && it.value.isNotBlank()) || (it.value.isBlank() && it.key.isNotBlank()) }
        && edited.keys.all { it.length < 255 }
        && edited.values.all { it.length < 255 }
        && (newTags.isNotEmpty() || mapDataSource.getWaysForNode(originalElement.id).isNotEmpty()) // allow deleting all tags if node is part of a way
        && edited.keys.none { it !in originalTags && problematicKeyCharacters.containsMatchIn(it.trim()) } // trim happens on ok, so no need to fail a check. see #822 / #824
}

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
