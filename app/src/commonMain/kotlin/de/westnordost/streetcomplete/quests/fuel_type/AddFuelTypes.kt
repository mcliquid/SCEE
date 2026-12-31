package de.westnordost.streetcomplete.quests.fuel_type

import androidx.compose.foundation.layout.Column
import androidx.compose.material.ContentAlpha
import androidx.compose.material.LocalContentColor
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import de.westnordost.streetcomplete.data.elementfilter.toElementFilterExpression
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.MapDataWithGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.filter
import de.westnordost.streetcomplete.data.osm.osmquests.OsmElementQuestType
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.data.user.achievements.EditTypeAchievement.CAR
import de.westnordost.streetcomplete.osm.Tags
import de.westnordost.streetcomplete.quests.FullElementSelectionDialog
import de.westnordost.streetcomplete.quests.getPrefixedFullElementSelectionPref
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.ui.common.quest.CheckboxGroupQuestForm
import de.westnordost.streetcomplete.util.countryboundaries.NoCountriesExcept
import org.jetbrains.compose.resources.stringResource

/** Asks which fuels are sold at a fuel station that has no fuel:* tags at all yet.
 *
 *  Only adds fuel:*=yes for what was selected. Not selected does not mean unavailable, so neither
 *  fuel:*=no, fuel:others=no nor a check date is written.
 *
 *  Not an OsmFilterQuestType because its filter can be replaced completely in the quest settings,
 *  but [isWithoutFuelTags] must always hold. */
class AddFuelTypes : OsmElementQuestType<Set<FuelType>> {

    private val filter by lazy {
        prefs
            .getString(getPrefixedFullElementSelectionPref(prefs), DEFAULT_ELEMENT_FILTER)
            .toElementFilterExpression()
    }

    override val changesetComment = "Specify available fuel types"
    override val wikiLink = "Key:fuel:*"
    override val icon = Res.drawable.quest_fuel
    override val title = Res.string.quest_fuelTypes_title
    override val hint = Res.string.quest_fuelTypes_hint
    override val achievements = listOf(CAR)
    override val defaultDisabledMessage = Res.string.default_disabled_msg_ee
    /* The answer options are the products sold in these countries, so this must not be overridable */
    override val enabledInCountries = NoCountriesExcept("DE", "AT")
    override val hasQuestSettings = true

    @Composable
    override fun QuestSettings(onDismissRequest: () -> Unit) {
        FullElementSelectionDialog(
            prefs,
            getPrefixedFullElementSelectionPref(prefs),
            Res.string.quest_settings_element_selection,
            DEFAULT_ELEMENT_FILTER,
            onDismissRequest
        )
    }

    override fun getApplicableElements(mapData: MapDataWithGeometry): Iterable<Element> =
        mapData.filter { isApplicableTo(it) }

    override fun isApplicableTo(element: Element): Boolean =
        isWithoutFuelTags(element.tags) && filter.matches(element)

    override fun getHighlightedElements(element: Element, mapData: MapDataWithGeometry) =
        mapData.filter("nodes, ways, relations with amenity = fuel")

    @Composable
    override fun Form(
        on: (QuestAction<Set<FuelType>>) -> Unit,
        element: Element,
        geometry: ElementGeometry,
        countryInfo: CountryInfo
    ) {
        CheckboxGroupQuestForm(
            on = on,
            items = FuelType.entries,
            itemContent = {
                Column {
                    Text(stringResource(it.text))
                    if (it == FuelType.SUPER_95_UNKNOWN_ETHANOL) {
                        Text(
                            text = stringResource(Res.string.quest_fuelTypes_super_95_unknown_ethanol_description),
                            color = LocalContentColor.current.copy(alpha = ContentAlpha.medium),
                            style = MaterialTheme.typography.body2,
                        )
                    }
                }
            },
        )
    }

    override fun applyAnswerTo(answer: Set<FuelType>, tags: Tags, geometry: ElementGeometry, timestampEdited: Long) {
        if (!isWithoutFuelTags(tags)) return
        for (key in answer.flatMap { it.osmKeys.asList() }) {
            tags[key] = "yes"
        }
        // someone else may have added any fuel:* tag (e.g. fuel:others=no) until this is uploaded
        tags.requireOriginalTags = true
    }

    companion object {
        /** Can be replaced in the quest settings, [isWithoutFuelTags] applies additionally */
        val DEFAULT_ELEMENT_FILTER = """
            nodes, ways, relations with
              amenity = fuel
              and access !~ private|no
        """.trimIndent()

        private fun isWithoutFuelTags(tags: Map<String, String>): Boolean =
            tags["amenity"] == "fuel" && tags.keys.none { it.startsWith("fuel:") }
    }
}
