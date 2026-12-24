package de.westnordost.streetcomplete.overlays.cycleway

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.data.osm.edits.update_tags.UpdateElementTagsAction
import de.westnordost.streetcomplete.data.osm.edits.update_tags.updateElementTagsActionOrNull
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.overlays.Edit
import de.westnordost.streetcomplete.data.overlays.OverlayAction
import de.westnordost.streetcomplete.data.preferences.Preferences
import de.westnordost.streetcomplete.data.visiblequests.QuestsHiddenController
import de.westnordost.streetcomplete.data.preferences.getLastPicked
import de.westnordost.streetcomplete.data.preferences.setLastPicked
import de.westnordost.streetcomplete.osm.Sides
import de.westnordost.streetcomplete.osm.all
import de.westnordost.streetcomplete.osm.bicycle_boulevard.BicycleBoulevard
import de.westnordost.streetcomplete.osm.bicycle_boulevard.applyTo
import de.westnordost.streetcomplete.osm.bicycle_boulevard.parseBicycleBoulevard
import de.westnordost.streetcomplete.osm.bicycle_in_pedestrian_street.BicycleBoulevardSign
import de.westnordost.streetcomplete.osm.bicycle_in_pedestrian_street.BicycleInPedestrianStreet
import de.westnordost.streetcomplete.osm.bicycle_in_pedestrian_street.BicycleInPedestrianStreetAllowedSign
import de.westnordost.streetcomplete.osm.bicycle_in_pedestrian_street.BicycleInPedestrianStreetDesignatedSign
import de.westnordost.streetcomplete.osm.bicycle_in_pedestrian_street.applyTo
import de.westnordost.streetcomplete.osm.bicycle_in_pedestrian_street.hasConfirmedNoBicycleSign
import de.westnordost.streetcomplete.osm.bicycle_in_pedestrian_street.parseBicycleInPedestrianStreet
import de.westnordost.streetcomplete.osm.cycleway.Cycleway
import de.westnordost.streetcomplete.osm.cycleway.CyclewayAndDirection
import de.westnordost.streetcomplete.osm.cycleway.CyclewayForm
import de.westnordost.streetcomplete.osm.cycleway.CyclewayFormSelectionMode
import de.westnordost.streetcomplete.osm.cycleway.SidepathUsageDialogs
import de.westnordost.streetcomplete.osm.cycleway.hideSidepathUsageQuest
import de.westnordost.streetcomplete.osm.cycleway.needsSidepathQuestion
import de.westnordost.streetcomplete.osm.cycleway.needsSidepathFollowUp
import de.westnordost.streetcomplete.osm.cycleway.applyTo
import de.westnordost.streetcomplete.osm.cycleway.isSelectable
import de.westnordost.streetcomplete.osm.cycleway.isCyclewayDirectionAmbiguous
import de.westnordost.streetcomplete.osm.cycleway.parseCyclewaySides
import de.westnordost.streetcomplete.osm.cycleway.selectableOrNullValues
import de.westnordost.streetcomplete.osm.cycleway.withoutAmbiguousDirections
import de.westnordost.streetcomplete.osm.cycleway.wasNoOnewayForCyclistsButNowItIs
import de.westnordost.streetcomplete.osm.cycleway.withDefaultDirection
import de.westnordost.streetcomplete.osm.oneway.Direction
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.ui.common.dialogs.AreYouSureDialog
import de.westnordost.streetcomplete.ui.common.overlay.OverlayForm
import de.westnordost.streetcomplete.ui.common.quest.AnswerItem
import de.westnordost.streetcomplete.ui.common.quest.LocalMapRotation
import de.westnordost.streetcomplete.ui.common.quest.LocalMapTilt
import de.westnordost.streetcomplete.ui.util.rememberSerializable
import de.westnordost.streetcomplete.util.math.getOrientationOrZero
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
fun StreetCyclewayOverlayForm(
    on: (OverlayAction) -> Unit,
    element: Element,
    geometry: ElementGeometry,
    countryInfo: CountryInfo,
    preferences: Preferences = koinInject(),
    questsHiddenController: QuestsHiddenController = koinInject(),
) {
    val favKey = "StreetCyclewayOverlayForm"
    val lastPicked = remember {
        preferences
            .getLastPicked<Sides<Cycleway>>(favKey)
            .map { it.withDefaultDirection(countryInfo.isLeftHandTraffic) }
            .filter { sides -> sides.all { it?.isSelectable(countryInfo) != false } }
    }
    val parsedCycleway = remember(element, countryInfo) {
        parseCyclewaySides(element.tags, countryInfo.isLeftHandTraffic)
            ?.selectableOrNullValues(countryInfo)
            ?: Sides<CyclewayAndDirection>(null, null)
    }
    val originalCycleway = remember(element, parsedCycleway, countryInfo) {
        parsedCycleway.withoutAmbiguousDirections(element.tags, countryInfo.isLeftHandTraffic)
    }
    val showAmbiguousDirectionHint = remember(element, parsedCycleway, countryInfo) {
        listOf(false to parsedCycleway.left, true to parsedCycleway.right).any { (isRight, side) ->
            side != null && isCyclewayDirectionAmbiguous(
                element.tags, isRight, side, countryInfo.isLeftHandTraffic
            )
        }
    }
    val originalBicycleBoulevard = remember(element) { parseBicycleBoulevard(element.tags) }
    val originalBicycleInPedestrianStreet = remember(element) { parseBicycleInPedestrianStreet(element.tags) }
    val originalHasConfirmedNoBicycleSign = remember(element) { hasConfirmedNoBicycleSign(element.tags) }

    val geometryRotation = remember(geometry) { geometry.getOrientationOrZero() }

    var cycleways by rememberSerializable(originalCycleway) {
        mutableStateOf(originalCycleway)
    }
    var bicycleBoulevard by rememberSerializable(originalBicycleBoulevard) {
        mutableStateOf(originalBicycleBoulevard)
    }
    var bicycleInPedestrianStreet by rememberSerializable(originalBicycleInPedestrianStreet) {
        mutableStateOf(originalBicycleInPedestrianStreet)
    }
    var isNoBicycleSignConfirmed by rememberSerializable(originalHasConfirmedNoBicycleSign) {
        mutableStateOf(originalHasConfirmedNoBicycleSign)
    }
    var selectionMode by remember { mutableStateOf(CyclewayFormSelectionMode.SELECT)  }

    var confirmNotOnewayForCyclists by remember { mutableStateOf(false) }
    var confirmSelectReverseCyclewayDirection by remember { mutableStateOf(false) }

    var pendingSidepathSides by remember { mutableStateOf<Sides<CyclewayAndDirection>?>(null) }

    fun finishSaveCycleway(sides: Sides<CyclewayAndDirection>, hideSidepathQuest: Boolean = false) {
        val tags = StringMapChangesBuilder(element.tags)

        if (sides.left != null && sides.right != null) {
            // only persist the cycleway selection, not the direction. For any road that deviates from
            // the default, the user should select this specifically. Simply carrying over the
            // non-default direction to the next answer might result in mistakes
            val cycleways = Sides(left = sides.left.cycleway, right = sides.right.cycleway)
            preferences.setLastPicked("StreetCyclewayOverlayForm", listOf(cycleways))
        }

        sides.applyTo(tags, countryInfo.isLeftHandTraffic)
        bicycleBoulevard.applyTo(tags, countryInfo.countryCode)
        if (
            originalBicycleInPedestrianStreet != bicycleInPedestrianStreet ||
            originalHasConfirmedNoBicycleSign != isNoBicycleSignConfirmed
        ) {
            bicycleInPedestrianStreet?.applyTo(tags)
        }

        updateElementTagsActionOrNull(element, tags.create())?.let { on(Edit(it)) }
        // "No / can't tell": do not ask the same again. After the edit, so it can not get in the way
        if (hideSidepathQuest) runCatching { questsHiddenController.hideSidepathUsageQuest(element) }
    }

    fun saveAndApplyCycleway(sides: Sides<CyclewayAndDirection> = cycleways, forceSidepathFollowUp: Boolean = false) {
        // separate cycleway: ask whether it is compulsory to use (only in supported countries)
        if (
            forceSidepathFollowUp ||
            needsSidepathFollowUp(element.tags, originalCycleway, sides, countryInfo.isLeftHandTraffic, countryInfo.countryCode)
        ) {
            pendingSidepathSides = sides
        } else {
            finishSaveCycleway(sides)
        }
    }

    val canAskSidepathUsage = needsSidepathQuestion(
        element.tags, originalCycleway, cycleways, countryInfo.isLeftHandTraffic, countryInfo.countryCode
    )

    @Composable
    fun createOtherAnswers(): List<AnswerItem> {
        val result = ArrayList<AnswerItem>()

        if (bicycleInPedestrianStreet != null) {
            if (bicycleInPedestrianStreet != BicycleInPedestrianStreet.DESIGNATED) {
                result.add(
                    AnswerItem(stringResource(Res.string.pedestrian_zone_designated)) {
                        bicycleInPedestrianStreet = BicycleInPedestrianStreet.DESIGNATED
                    }
                )
            }
            if (bicycleInPedestrianStreet != BicycleInPedestrianStreet.ALLOWED) {
                result.add(
                    AnswerItem(stringResource(Res.string.pedestrian_zone_allowed_sign)) {
                        bicycleInPedestrianStreet = BicycleInPedestrianStreet.ALLOWED
                    }
                )
            }
            if (bicycleInPedestrianStreet != BicycleInPedestrianStreet.NOT_ALLOWED) {
                result.add(
                    AnswerItem(stringResource(Res.string.separate_cycleway_no_signed)) {
                        bicycleInPedestrianStreet = BicycleInPedestrianStreet.NOT_ALLOWED
                    }
                )
            }
            if (
                bicycleInPedestrianStreet != BicycleInPedestrianStreet.NOT_SIGNED ||
                !isNoBicycleSignConfirmed
            ) {
                result.add(
                    AnswerItem(stringResource(Res.string.pedestrian_zone_no_sign)) {
                        bicycleInPedestrianStreet = BicycleInPedestrianStreet.NOT_SIGNED
                        isNoBicycleSignConfirmed = true
                    }
                )
            }
        }

        if (canAskSidepathUsage) {
            result.add(AnswerItem(stringResource(Res.string.cycleway_sidepath_answer)) {
                saveAndApplyCycleway(forceSidepathFollowUp = true)
            })
        }

        result.add(AnswerItem(stringResource(Res.string.cycleway_reverse_direction)) {
            confirmSelectReverseCyclewayDirection = true
        })

        when (bicycleBoulevard) {
            BicycleBoulevard.YES ->
                result.add(AnswerItem(stringResource(Res.string.bicycle_boulevard_is_not_a2)) {
                    bicycleBoulevard = BicycleBoulevard.NO
                })
            BicycleBoulevard.NO ->
                // don't allow pedestrian roads to be tagged as bicycle roads (should rather be
                // highway=pedestrian + bicycle=designated rather than bicycle_road=yes)
                if (element.tags["highway"] != "pedestrian") {
                    result.add(AnswerItem(stringResource(Res.string.bicycle_boulevard_is_a2)) {
                        bicycleBoulevard = BicycleBoulevard.YES
                    })
                }
        }

        return result
    }

    OverlayForm(
        on = on,
        isComplete =
            cycleways.left != null ||
            cycleways.right != null ||
            originalBicycleBoulevard != bicycleBoulevard ||
            originalBicycleInPedestrianStreet != bicycleInPedestrianStreet ||
            originalHasConfirmedNoBicycleSign != isNoBicycleSignConfirmed,
        hasChanges =
            cycleways != originalCycleway ||
            originalBicycleBoulevard != bicycleBoulevard ||
            originalBicycleInPedestrianStreet != bicycleInPedestrianStreet ||
            originalHasConfirmedNoBicycleSign != isNoBicycleSignConfirmed,
        onClickOk = {
            if (cycleways.wasNoOnewayForCyclistsButNowItIs(element.tags, countryInfo.isLeftHandTraffic)) {
                confirmNotOnewayForCyclists = true
            } else {
                saveAndApplyCycleway()
            }
        },
        otherAnswers = ::createOtherAnswers,
        contentPadding = PaddingValues.Zero,
    ) {
        Column {
            if (showAmbiguousDirectionHint) {
                Text(
                    stringResource(Res.string.quest_cycleway_ambiguous_direction_hint),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp),
                )
            }
        Box(contentAlignment = Alignment.Center) {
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
            )
            Box(Modifier.scale(0.5f).alpha(0.75f)) {
                if (bicycleInPedestrianStreet == BicycleInPedestrianStreet.ALLOWED) {
                    BicycleInPedestrianStreetAllowedSign()
                } else if (bicycleInPedestrianStreet == BicycleInPedestrianStreet.DESIGNATED) {
                    BicycleInPedestrianStreetDesignatedSign()
                } else if (bicycleBoulevard == BicycleBoulevard.YES) {
                    BicycleBoulevardSign()
                }
            }
        }
        }
    }

    if (confirmNotOnewayForCyclists) {
        AreYouSureDialog(
            onDismissRequest = { confirmNotOnewayForCyclists = false },
            onConfirmed = { saveAndApplyCycleway() },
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
            titleText = stringResource(Res.string.quest_generic_confirmation_title),
            text = { Text(stringResource(Res.string.cycleway_reverse_direction_warning)) }
        )
    }
}
