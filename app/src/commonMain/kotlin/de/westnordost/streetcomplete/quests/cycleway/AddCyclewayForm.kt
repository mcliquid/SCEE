package de.westnordost.streetcomplete.quests.cycleway

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.osmquests.Answer
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.data.visiblequests.QuestsHiddenController
import de.westnordost.streetcomplete.data.preferences.getLastPicked
import de.westnordost.streetcomplete.data.preferences.setLastPicked
import de.westnordost.streetcomplete.osm.Sides
import de.westnordost.streetcomplete.osm.all
import de.westnordost.streetcomplete.osm.cycleway.Cycleway
import de.westnordost.streetcomplete.osm.cycleway.CyclewayAndDirection
import de.westnordost.streetcomplete.osm.cycleway.CyclewayForm
import de.westnordost.streetcomplete.osm.cycleway.CyclewayFormSelectionMode
import de.westnordost.streetcomplete.osm.cycleway.SidepathUsageDialogs
import de.westnordost.streetcomplete.osm.cycleway.hideSidepathUsageQuest
import de.westnordost.streetcomplete.osm.cycleway.needsSidepathFollowUp
import de.westnordost.streetcomplete.osm.cycleway.isSelectable
import de.westnordost.streetcomplete.osm.cycleway.defaultCyclewayDirectionForTags
import de.westnordost.streetcomplete.osm.cycleway.isCyclewayDirectionAmbiguous
import de.westnordost.streetcomplete.osm.cycleway.isPhysicalCycleway
import de.westnordost.streetcomplete.osm.cycleway.parseCyclewaySides
import de.westnordost.streetcomplete.osm.cycleway.selectableOrNullValues
import de.westnordost.streetcomplete.osm.cycleway.withoutAmbiguousDirections
import de.westnordost.streetcomplete.osm.cycleway.wasNoOnewayForCyclistsButNowItIs
import de.westnordost.streetcomplete.osm.cycleway.withDefaultDirection
import de.westnordost.streetcomplete.osm.oneway.Direction
import de.westnordost.streetcomplete.osm.oneway.isOneway
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.ui.common.dialogs.AreYouSureDialog
import de.westnordost.streetcomplete.ui.common.quest.AnswerItem
import de.westnordost.streetcomplete.ui.common.quest.LocalMapRotation
import de.westnordost.streetcomplete.ui.common.quest.LocalQuestType
import de.westnordost.streetcomplete.ui.common.quest.LocalMapTilt
import de.westnordost.streetcomplete.ui.common.quest.QuestForm
import de.westnordost.streetcomplete.ui.util.ReplaceBottomSheetTransitionSpec
import de.westnordost.streetcomplete.ui.util.rememberSerializable
import de.westnordost.streetcomplete.util.math.getOrientationOrZero
import de.westnordost.streetcomplete.util.takeFavorites
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
fun AddCyclewayForm(
    on: (QuestAction<Sides<CyclewayAndDirection>>) -> Unit,
    element: Element,
    geometry: ElementGeometry,
    countryInfo: CountryInfo,
    preferences: Preferences = koinInject(),
    questsHiddenController: QuestsHiddenController = koinInject(),
    /** to use this form for another quest type than AddCycleway: its own title... */
    title: String? = null,
    /** ...whether to show the hint of the quest type... */
    showQuestHint: Boolean = true,
    /** ...and not to ask whether the current tagging is still correct but to edit it right away */
    startEditing: Boolean = false,
) {
    val favKey = "AddCyclewayForm"

    val parsedCycleway = remember(element, countryInfo) {
        parseCyclewaySides(element.tags, countryInfo.isLeftHandTraffic)
            ?.selectableOrNullValues(countryInfo)
            ?: Sides<CyclewayAndDirection>(null, null)
    }
    val originalCycleway = remember(element, parsedCycleway, countryInfo) {
        parsedCycleway.withoutAmbiguousDirections(element.tags, countryInfo.isLeftHandTraffic)
    }

    val sideRelevance = remember(element, parsedCycleway, countryInfo.isLeftHandTraffic) {
        getCyclewaySideRelevance(element, parsedCycleway, countryInfo.isLeftHandTraffic)
    }
    val showAmbiguousDirectionHint = remember(element, parsedCycleway, countryInfo) {
        listOf(false to parsedCycleway.left, true to parsedCycleway.right).any { (isRight, side) ->
            side != null && isCyclewayDirectionAmbiguous(
                element.tags, isRight, side, countryInfo.isLeftHandTraffic
            )
        }
    }
    val showBothSides = sideRelevance.left && sideRelevance.right

    val lastPicked = remember(sideRelevance, countryInfo) {
        mapStoredCyclewayPicksToFormChips(
            preferences.getLastPicked<Sides<Cycleway>>(favKey)
                .takeFavorites(n = 5, history = 15, first = 1),
            sideRelevance,
            countryInfo,
        )
    }

    val geometryRotation = remember(geometry) { geometry.getOrientationOrZero() }

    val isRoundabout = remember(element) {
        element.tags["junction"] == "roundabout" || element.tags["junction"] == "circular"
    }
    val isOneway = remember(element) { isOneway(element.tags) }

    var cycleways by rememberSerializable(originalCycleway) { mutableStateOf(originalCycleway) }
    var isLeftSideVisible by rememberSerializable(sideRelevance) {
        mutableStateOf(sideRelevance.left)
    }
    var isRightSideVisible by rememberSerializable(sideRelevance) {
        mutableStateOf(sideRelevance.right)
    }
    var isDisplayingPrevious by rememberSaveable(originalCycleway) {
        // only show as re-survey (yes/no button) if the previous tagging was complete
        mutableStateOf(
            !startEditing &&
            (originalCycleway.left != null || !isLeftSideVisible) &&
            (originalCycleway.right != null || !isRightSideVisible)
        )
    }

    var selectionMode by rememberSerializable { mutableStateOf(CyclewayFormSelectionMode.SELECT) }

    var confirmNotOnewayForCyclists by remember { mutableStateOf(false) }
    var confirmSelectReverseCyclewayDirection by remember { mutableStateOf(false) }
    var confirmYesResurveyAgainstTraffic by remember { mutableStateOf(false) }

    var pendingSidepathSides by remember { mutableStateOf<Sides<CyclewayAndDirection>?>(null) }

    fun finishSaveCycleway(sides: Sides<CyclewayAndDirection>, hideSidepathQuest: Boolean = false) {
        cyclewayAnswerToStoredPick(sides, sideRelevance)?.let { stored ->
            // only persist the cycleway selection, not the direction. For any road that deviates
            // from the default, the user should select this specifically. Simply carrying over the
            // non-default direction to the next answer might result in mistakes
            preferences.setLastPicked(favKey, listOf(stored))
        }
        on(Answer(sides))
        // "No / can't tell": do not ask the same again. After the answer, so it can not get in the way
        if (hideSidepathQuest) runCatching { questsHiddenController.hideSidepathUsageQuest(element) }
    }

    fun saveAndApplyCycleway(sides: Sides<CyclewayAndDirection>) {
        // separate cycleway: ask whether it is compulsory to use (only in supported countries)
        if (needsSidepathFollowUp(element.tags, originalCycleway, sides, countryInfo.isLeftHandTraffic, countryInfo.countryCode)) {
            pendingSidepathSides = sides
        } else {
            finishSaveCycleway(sides)
        }
    }

    fun sidesNeedContraflowConfirmationOnYes(sides: Sides<CyclewayAndDirection>): Boolean {
        if (isOneway) return false
        fun sideIsContraflow(side: CyclewayAndDirection?, isRight: Boolean): Boolean {
            if (side == null || !isPhysicalCycleway(side.cycleway)) return false
            val default = defaultCyclewayDirectionForTags(element.tags, isRight, countryInfo.isLeftHandTraffic)
            return side.direction == default.reverse()
        }
        return sideIsContraflow(sides.left, false) || sideIsContraflow(sides.right, true)
    }

    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            if (showAmbiguousDirectionHint) {
                Text(
                    stringResource(Res.string.quest_cycleway_ambiguous_direction_hint),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp),
                )
            }
            CyclewayForm(
                value = cycleways,
                onValueChanged = {
                    cycleways = it
                    selectionMode = CyclewayFormSelectionMode.SELECT
                },
                selectionMode = selectionMode,
                geometryRotation = geometryRotation,
                mapRotation = LocalMapRotation.current,
                mapTilt = LocalMapTilt.current,
                countryInfo = countryInfo,
                roadDirection = Direction.from(element.tags),
                lastPicked = lastPicked,
                enabled = !isDisplayingPrevious,
                isLeftSideVisible = isLeftSideVisible,
                isRightSideVisible = isRightSideVisible,
            )
        }
    }

    val questTitle = title ?: stringResource(LocalQuestType.current!!.title)
    val questHint = if (showQuestHint) LocalQuestType.current!!.hint?.let { stringResource(it) } else null

    AnimatedContent(
        targetState = isDisplayingPrevious,
        transitionSpec = ReplaceBottomSheetTransitionSpec
    ) { isDisplayingPrevious2 ->
        if (isDisplayingPrevious2) {
            QuestForm(
                on = on,
                title = questTitle,
                hintText = questHint,
                answers = listOf(
                    AnswerItem(stringResource(Res.string.quest_generic_hasFeature_no)) {
                        isDisplayingPrevious = false
                    },
                    AnswerItem(stringResource(Res.string.quest_generic_hasFeature_yes)) {
                        if (sidesNeedContraflowConfirmationOnYes(cycleways)) {
                            confirmYesResurveyAgainstTraffic = true
                        } else {
                            on(Answer(cycleways))
                        }
                    }
                ),
                isResurvey = true,
                contentPadding = PaddingValues.Zero,
                content = { content() }
            )
        } else {
            QuestForm(
                on = on,
                title = questTitle,
                hintText = questHint,
                isComplete =
                    (cycleways.left != null || !isLeftSideVisible) &&
                    (cycleways.right != null || !isRightSideVisible),
                hasChanges =
                    cycleways != originalCycleway,
                onClickOk = {
                    if (cycleways.wasNoOnewayForCyclistsButNowItIs(element.tags, countryInfo.isLeftHandTraffic)) {
                        confirmNotOnewayForCyclists = true
                    } else {
                        saveAndApplyCycleway(cycleways)
                    }
                },
                otherAnswers = { listOfNotNull(
                    if ((!isLeftSideVisible || !isRightSideVisible) && !isRoundabout) {
                        AnswerItem(stringResource(Res.string.quest_cycleway_answer_contraflow_cycleway)) {
                            isLeftSideVisible = true
                            isRightSideVisible = true
                        }
                    } else {
                        null
                    },
                    // this shortcut is only available for roads where the user doesn't have to
                    // explicitly state whether it is a oneway for cyclists, too
                    if (!isOneway) {
                        AnswerItem(stringResource(Res.string.quest_cycleway_answer_no_bicycle_infrastructure)) {
                            cycleways = Sides(Cycleway.NONE, Cycleway.NONE)
                                .withDefaultDirection(countryInfo.isLeftHandTraffic)
                        }
                    } else {
                        null
                    },
                    AnswerItem(stringResource(Res.string.cycleway_reverse_direction)) {
                        confirmSelectReverseCyclewayDirection = true
                    }
                ) },
                contentPadding = PaddingValues.Zero,
                content = { content() }
            )
        }
    }

    if (confirmNotOnewayForCyclists) {
        AreYouSureDialog(
            onDismissRequest = { confirmNotOnewayForCyclists = false },
            onConfirmed = { saveAndApplyCycleway(cycleways) },
            titleText = null,
            text = { Text(stringResource(Res.string.quest_cycleway_confirmation_oneway_for_cyclists_too)) }
        )
    }

    pendingSidepathSides?.let { pending ->
        SidepathUsageDialogs(
            tags = element.tags,
            original = originalCycleway,
            sides = pending,
            geometryRotation = geometryRotation,
            isLeftHandTraffic = countryInfo.isLeftHandTraffic,
            countryCode = countryInfo.countryCode,
            onResult = {
                pendingSidepathSides = null
                finishSaveCycleway(it.sides, it.hideQuest)
            },
            onDismiss = { pendingSidepathSides = null },
        )
    }

    if (confirmSelectReverseCyclewayDirection) {
        AreYouSureDialog(
            onDismissRequest = { confirmSelectReverseCyclewayDirection = false },
            onConfirmed = { selectionMode = CyclewayFormSelectionMode.REVERSE },
            text = { Text(stringResource(Res.string.cycleway_reverse_direction_warning)) }
        )
    }

    if (confirmYesResurveyAgainstTraffic) {
        AreYouSureDialog(
            onDismissRequest = { confirmYesResurveyAgainstTraffic = false },
            onConfirmed = {
                confirmYesResurveyAgainstTraffic = false
                on(Answer(cycleways))
            },
            text = { Text(stringResource(Res.string.cycleway_reverse_direction_warning)) }
        )
    }
}
