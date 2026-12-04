package de.westnordost.streetcomplete.quests.surface_colour

import androidx.compose.runtime.Composable
import de.westnordost.streetcomplete.data.elementfilter.toElementFilterExpression
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.MapDataWithGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Way
import de.westnordost.streetcomplete.data.osm.osmquests.OsmElementQuestType
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.data.user.achievements.EditTypeAchievement.BICYCLIST
import de.westnordost.streetcomplete.osm.Tags
import de.westnordost.streetcomplete.osm.surface_colour.BOTH_CYCLEWAY_SURFACE_COLOUR_KEY
import de.westnordost.streetcomplete.osm.surface_colour.RoadCyclewaySurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.RoadSide
import de.westnordost.streetcomplete.osm.surface_colour.applyRoadCyclewaySurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.isRoadCyclewaySurfaceColourEligible
import de.westnordost.streetcomplete.osm.surface_colour.roadCyclewaySurfaceColourKey
import de.westnordost.streetcomplete.resources.*

/** Surveys the colour of the surface of road-attached cycle lanes and tracks
 *  (`cycleway:left|right|both:surface:colour`). Only the cycle lane / track is meant, never the road,
 *  so the road's own `surface:colour` is never written. Left / right always refer to the direction of
 *  the OSM way. See [resolveRoadCyclewaySurfaceColourParts][de.westnordost.streetcomplete.osm.surface_colour.resolveRoadCyclewaySurfaceColourParts]
 *  for which roads are (not) eligible. */
class AddRoadAttachedCyclewaySurfaceColour : OsmElementQuestType<RoadCyclewaySurfaceColourAnswer> {

    /** Cheap pre-filter, the actual eligibility is determined by [isRoadCyclewaySurfaceColourEligible] */
    private val filter by lazy { """
        ways with
          highway ~ primary|primary_link|secondary|secondary_link|tertiary|tertiary_link|unclassified|residential|living_street|service|pedestrian|track|busway
          and (
            cycleway ~ lane|track
            or cycleway:both ~ lane|track
            or cycleway:left ~ lane|track
            or cycleway:right ~ lane|track
          )
    """.toElementFilterExpression() }

    override val changesetComment = "Specify surface colours of road-attached cycle lanes and tracks"
    override val wikiLink = "Key:cycleway:surface:colour"
    override val icon = Res.drawable.quest_surface_colour
    override val title = Res.string.quest_roadAttachedCyclewaySurfaceColour_title
    override val achievements = listOf(BICYCLIST)
    override val defaultDisabledMessage = Res.string.default_disabled_msg_ee
    override val hint = Res.string.quest_surfaceColour_hint
    override val previousAnswerKeys = listOf(
        BOTH_CYCLEWAY_SURFACE_COLOUR_KEY,
        roadCyclewaySurfaceColourKey(RoadSide.LEFT),
        roadCyclewaySurfaceColourKey(RoadSide.RIGHT),
    )

    override fun getApplicableElements(mapData: MapDataWithGeometry): Iterable<Element> =
        mapData.ways.filter { isApplicableTo(it) }

    override fun isApplicableTo(element: Element): Boolean =
        element is Way && filter.matches(element) && isRoadCyclewaySurfaceColourEligible(element.tags)

    @Composable
    override fun Form(
        on: (QuestAction<RoadCyclewaySurfaceColourAnswer>) -> Unit,
        element: Element,
        geometry: ElementGeometry,
        countryInfo: CountryInfo,
    ) {
        AddRoadAttachedCyclewaySurfaceColourForm(on, element, geometry, countryInfo)
    }

    override fun applyAnswerTo(
        answer: RoadCyclewaySurfaceColourAnswer,
        tags: Tags,
        geometry: ElementGeometry,
        timestampEdited: Long,
    ) {
        applyRoadCyclewaySurfaceColourAnswer(tags, answer)
    }
}
