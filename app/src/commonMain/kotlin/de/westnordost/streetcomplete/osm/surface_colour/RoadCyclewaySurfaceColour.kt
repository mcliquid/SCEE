package de.westnordost.streetcomplete.osm.surface_colour

import de.westnordost.streetcomplete.osm.Tags
import de.westnordost.streetcomplete.osm.oneway.isOneway
import kotlinx.serialization.Serializable

/** Side of a road, relative to the direction of the OSM way (never swapped by traffic side) */
enum class RoadSide(val osmValue: String) {
    LEFT("left"),
    RIGHT("right"),
}

/** A road-attached cycle lane or track on one side of a road and the state of its surface colour. */
data class RoadCyclewaySurfaceColourPart(
    val side: RoadSide,
    /** `lane` or `track` */
    val infrastructure: String,
    /** The colour value that is already tagged for this side (in any of the supported keys), if any */
    val existingValue: String?,
) {
    val needsSurvey: Boolean get() = existingValue == null
    val key: String get() = roadCyclewaySurfaceColourKey(side)
}

fun roadCyclewaySurfaceColourKey(side: RoadSide) = "cycleway:${side.osmValue}:surface:colour"

const val BOTH_CYCLEWAY_SURFACE_COLOUR_KEY = "cycleway:both:surface:colour"

/** Answer for the surface colour of road-attached cycle lanes / tracks. null = not answered for that side. */
@Serializable
data class RoadCyclewaySurfaceColourAnswer(
    val left: SurfaceColourAnswer? = null,
    val right: SurfaceColourAnswer? = null,
) {
    operator fun get(side: RoadSide): SurfaceColourAnswer? = when (side) {
        RoadSide.LEFT -> left
        RoadSide.RIGHT -> right
    }

    fun with(side: RoadSide, value: SurfaceColourAnswer?) = when (side) {
        RoadSide.LEFT -> copy(left = value)
        RoadSide.RIGHT -> copy(right = value)
    }
}

private val ROAD_HIGHWAYS = setOf(
    "primary", "primary_link", "secondary", "secondary_link", "tertiary", "tertiary_link",
    "unclassified", "residential", "living_street", "service", "pedestrian", "track", "busway",
)
private val COLOURED_INFRASTRUCTURE = setOf("lane", "track")
private val NOT_BICYCLE_ACCESSIBLE = setOf("no", "private", "dismount")

/** Resolves the road-attached cycle lanes and tracks of a road and whether the colour of their
 *  surface is already known. Returns an empty list if the road is not eligible or its cycleway
 *  tagging is contradictory or ambiguous, so that nothing is ever written into such a state:
 *
 *  - bare `cycleway=*` on a oneway road: which side is meant depends on the traffic side
 *  - `cycleway=*`, `cycleway:both=*` and `cycleway:<side>=*` contradicting each other
 *  - `cycleway[:both|:<side>]:surface:colour` contradicting each other
 *  - lane-based tagging (`cycleway:lanes`, `bicycle:lanes`)
 *
 *  Tracks shared with pedestrians (`segregated=no`) are not included, there the colouring is not
 *  necessarily one of the cycle track. */
fun resolveRoadCyclewaySurfaceColourParts(tags: Map<String, String>): List<RoadCyclewaySurfaceColourPart> {
    if (tags["area"] == "yes" ||
        tags["indoor"]?.let { it != "no" } == true ||
        tags["conveying"]?.let { it != "no" } == true
    ) return emptyList()
    if (tags["highway"] !in ROAD_HIGHWAYS) return emptyList()
    if (!isBicycleAccessible(tags)) return emptyList()
    if ("cycleway:lanes" in tags || "bicycle:lanes" in tags) return emptyList()

    val bare = tags["cycleway"]
    if (bare != null && isOneway(tags)) return emptyList()

    val parts = ArrayList<RoadCyclewaySurfaceColourPart>(2)
    for (side in RoadSide.entries) {
        val prefix = "cycleway:${side.osmValue}"
        val infrastructures = listOfNotNull(tags[prefix], tags["cycleway:both"], bare).distinct()
        if (infrastructures.size > 1) return emptyList()
        val infrastructure = infrastructures.singleOrNull() ?: continue
        if (infrastructure !in COLOURED_INFRASTRUCTURE) continue

        val segregations = listOfNotNull(
            tags["$prefix:segregated"], tags["cycleway:both:segregated"], tags["cycleway:segregated"]
        ).distinct()
        if (segregations.size > 1) return emptyList()
        if (infrastructure == "track" && segregations.singleOrNull() == "no") continue

        val colours = listOfNotNull(
            tags["$prefix:surface:colour"], tags[BOTH_CYCLEWAY_SURFACE_COLOUR_KEY], tags["cycleway:surface:colour"]
        ).distinct()
        if (colours.size > 1) return emptyList()
        val existing = colours.singleOrNull()
            ?: ALIAS_SUFFIXES.firstNotNullOfOrNull { suffix ->
                listOf("$prefix:$suffix", "cycleway:both:$suffix", "cycleway:$suffix").firstNotNullOfOrNull { tags[it] }
            }
        parts.add(RoadCyclewaySurfaceColourPart(side, infrastructure, existing))
    }
    return parts
}

/** Competing / legacy spellings of `cycleway[:<side>]:surface:colour`. If present, the side is not asked. */
private val ALIAS_SUFFIXES = listOf("surface:color", "colour", "color")

fun isRoadCyclewaySurfaceColourEligible(tags: Map<String, String>): Boolean =
    resolveRoadCyclewaySurfaceColourParts(tags).any { it.needsSurvey }

fun canApplyRoadCyclewaySurfaceColourAnswer(
    answer: RoadCyclewaySurfaceColourAnswer,
    parts: List<RoadCyclewaySurfaceColourPart>,
): Boolean {
    if (answer.left == null && answer.right == null) return false
    return RoadSide.entries.all { side ->
        val value = answer[side] ?: return@all true
        // (re-)applying the colour that is already tagged is allowed, overwriting another one is not
        parts.any { it.side == side && (it.needsSurvey || it.existingValue == value.value) }
    }
}

/** Writes the answered colours into `cycleway:<side>:surface:colour`. If afterwards both sides have a
 *  cycle lane / track with the same colour, the values are combined into `cycleway:both:surface:colour`
 *  (just like [CyclewayCreator][de.westnordost.streetcomplete.osm.cycleway.applyTo] does).
 *  Never touches the road's own `surface:colour` or any other tag. */
fun applyRoadCyclewaySurfaceColourAnswer(tags: Tags, answer: RoadCyclewaySurfaceColourAnswer) {
    val parts = resolveRoadCyclewaySurfaceColourParts(tags)
    require(canApplyRoadCyclewaySurfaceColourAnswer(answer, parts)) {
        "Road cycleway surface colour answer does not match the surveyed parts"
    }
    for (side in RoadSide.entries) {
        val value = answer[side] ?: continue
        if (parts.single { it.side == side }.existingValue == value.value) continue
        tags[roadCyclewaySurfaceColourKey(side)] = value.value
    }
    val leftKey = roadCyclewaySurfaceColourKey(RoadSide.LEFT)
    val rightKey = roadCyclewaySurfaceColourKey(RoadSide.RIGHT)
    val left = tags[leftKey]
    val bothSidesHaveInfrastructure = parts.size == 2
    if (bothSidesHaveInfrastructure && left != null && left == tags[rightKey] && !tags.containsKey(BOTH_CYCLEWAY_SURFACE_COLOUR_KEY)) {
        tags[BOTH_CYCLEWAY_SURFACE_COLOUR_KEY] = left
        tags.remove(leftKey)
        tags.remove(rightKey)
    }
}

private fun isBicycleAccessible(tags: Map<String, String>): Boolean {
    val value = tags["bicycle"] ?: tags["vehicle"] ?: tags["access"]
    return value !in NOT_BICYCLE_ACCESSIBLE
}
