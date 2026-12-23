package de.westnordost.streetcomplete.quests.surface_colour

import androidx.compose.runtime.Composable
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.geometry.ElementGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.MapDataWithGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.Node
import de.westnordost.streetcomplete.data.osm.mapdata.Way
import de.westnordost.streetcomplete.data.osm.osmquests.OsmElementQuestType
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.data.user.achievements.EditTypeAchievement.BICYCLIST
import de.westnordost.streetcomplete.osm.Tags
import de.westnordost.streetcomplete.osm.surface_colour.CYCLEWAY_PART_SURFACE_COLOUR_KEY
import de.westnordost.streetcomplete.osm.surface_colour.SURFACE_COLOUR_KEY
import de.westnordost.streetcomplete.osm.surface_colour.SurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.applyCyclewaySurfaceColourAnswer
import de.westnordost.streetcomplete.osm.surface_colour.isCrossingWay
import de.westnordost.streetcomplete.osm.surface_colour.resolveCyclewaySurfaceColourTargetForNode
import de.westnordost.streetcomplete.osm.surface_colour.resolveCyclewaySurfaceColourTargetForWay
import de.westnordost.streetcomplete.resources.*

/** Surveys the colour of the surface (coating) of pedestrian and bicycle crossings (`surface:colour`
 *  / `cycleway:surface:colour` on segregated foot- and cycle crossings), whether mapped as node or way.
 *
 *  Not to be confused with [AddCrossingMarkingsColour][de.westnordost.streetcomplete.quests.crossing_markings_colour.AddCrossingMarkingsColour]
 *  (`crossing:markings:colour`). E.g. white boundary lines plus `surface:colour=none`.
 *
 *  A crossing node is not asked when it is part of a crossing way (same physical crossing). */
class AddCyclewaySurfaceColour : OsmElementQuestType<SurfaceColourAnswer> {

    override val changesetComment = "Specify surface colours of pedestrian and bicycle crossings"
    override val wikiLink = "Key:surface:colour"
    override val icon = Res.drawable.quest_surface_colour
    override val title = Res.string.quest_surfaceColour_title
    override val achievements = listOf(BICYCLIST)
    override val defaultDisabledMessage = Res.string.default_disabled_msg_ee
    override val hint = Res.string.quest_surfaceColour_hint
    override val previousAnswerKeys = listOf(SURFACE_COLOUR_KEY, CYCLEWAY_PART_SURFACE_COLOUR_KEY)

    override fun getApplicableElements(mapData: MapDataWithGeometry): Iterable<Element> {
        val nodeIdsOfCrossingWays = mapData.ways
            .filter { isCrossingWay(it.tags) }
            .flatMapTo(HashSet()) { it.nodeIds }
        val ways = mapData.ways.filter { resolveCyclewaySurfaceColourTargetForWay(it.tags) != null }
        val nodes = mapData.nodes.filter {
            it.id !in nodeIdsOfCrossingWays && resolveCyclewaySurfaceColourTargetForNode(it.tags) != null
        }
        return ways + nodes
    }

    override fun isApplicableTo(element: Element): Boolean? = when (element) {
        is Way -> resolveCyclewaySurfaceColourTargetForWay(element.tags) != null
        // whether the node is part of a crossing way can only be determined with the surrounding data
        is Node -> if (resolveCyclewaySurfaceColourTargetForNode(element.tags) == null) false else null
        else -> false
    }

    @Composable
    override fun Form(
        on: (QuestAction<SurfaceColourAnswer>) -> Unit,
        element: Element,
        geometry: ElementGeometry,
        countryInfo: CountryInfo,
    ) {
        AddCyclewaySurfaceColourQuestForm(on, element, geometry)
    }

    override fun applyAnswerTo(
        answer: SurfaceColourAnswer,
        tags: Tags,
        geometry: ElementGeometry,
        timestampEdited: Long,
    ) {
        applyCyclewaySurfaceColourAnswer(tags, answer)
    }
}
