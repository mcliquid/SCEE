package de.westnordost.streetcomplete.osm.surface_colour

import de.westnordost.streetcomplete.osm.Tags
import de.westnordost.streetcomplete.osm.surface.PAVED_SURFACES

/** Which part of a separately mapped cycleway (or bicycle crossing) the surface colour question is about. */
enum class CyclewaySurfaceColourKind {
    /** Cycleway (or path designated for cyclists) not shared with designated pedestrian traffic */
    CYCLEWAY,
    /** Shared foot- and cycleway with one common, not segregated traffic area (`segregated=no`) */
    SHARED_PATH,
    /** Only the cycle part of a foot- and cycleway segregated on the same way (`segregated=yes`) */
    SEGREGATED_CYCLE_PART,
}

/** Where the answer of the surface colour quest for a separately mapped cycleway or crossing goes. */
data class CyclewaySurfaceColourTarget(
    val key: String,
    val kind: CyclewaySurfaceColourKind,
    val isCrossing: Boolean,
)

const val SURFACE_COLOUR_KEY = "surface:colour"
const val CYCLEWAY_PART_SURFACE_COLOUR_KEY = "cycleway:surface:colour"

/** If any of these keys is set, the colour of the (cycle part of the) surface is already
 *  answered or tagged in a competing way. Such values are never overwritten. */
private val ANSWERED_KEYS = getSurfaceColourKeys() + getSurfaceColourKeys("cycleway:")

private val NO_SIDEWALK_VALUES = setOf("no", "none", "separate")
private val SIDEWALK_KEYS = listOf("sidewalk", "sidewalk:left", "sidewalk:right", "sidewalk:both")
private val NO_CROSSING_VALUES = setOf("no", "unmarked", "informal")
private val DESIGNATED = setOf("designated", "official")
private val NOT_BICYCLE_ACCESSIBLE = setOf("no", "private", "dismount")
private val NOT_ACCESSIBLE = setOf("no", "private")

/** Resolves the surface colour target of a separately mapped cycleway, shared or segregated foot-
 *  and cycleway or bicycle crossing *way*. Returns null if the way is not eligible or the colour is
 *  already tagged (in any way). */
fun resolveCyclewaySurfaceColourTargetForWay(tags: Map<String, String>): CyclewaySurfaceColourTarget? =
    resolveForWay(tags)?.takeIf { !hasSurfaceColour(tags) }

private fun resolveForWay(tags: Map<String, String>): CyclewaySurfaceColourTarget? {
    if (!isEligibleArea(tags)) return null
    val highway = tags["highway"] ?: return null
    val bicycle = tags["bicycle"]
    val isForCyclists = when (highway) {
        "cycleway" -> true
        "path", "footway" -> bicycle in DESIGNATED
        else -> false
    }
    if (!isForCyclists) return null
    if (!isBicycleAccessible(tags)) return null
    // links between the cycleway network and roads are no traffic areas of their own
    if (tags[highway] == "link") return null
    // a sidewalk mapped on the same way would make it unclear which area is meant
    if (SIDEWALK_KEYS.any { key -> tags[key]?.let { it !in NO_SIDEWALK_VALUES } == true }) return null

    val isCrossing = tags[highway] == "crossing"
    if (isCrossing && isUnmarkedCrossing(tags)) return null

    val isSharedWithPedestrians = highway == "footway" || tags["foot"] in DESIGNATED
    val kind = when (tags["segregated"]) {
        "yes" -> CyclewaySurfaceColourKind.SEGREGATED_CYCLE_PART
        "no" -> if (isSharedWithPedestrians) CyclewaySurfaceColourKind.SHARED_PATH else CyclewaySurfaceColourKind.CYCLEWAY
        // shared but unknown whether segregated: unclear whether a colouring covers the whole way
        else -> if (isSharedWithPedestrians) return null else CyclewaySurfaceColourKind.CYCLEWAY
    }
    val surface = when (kind) {
        CyclewaySurfaceColourKind.SEGREGATED_CYCLE_PART -> tags["cycleway:surface"] ?: tags["surface"]
        else -> tags["surface"]
    }
    if (!isSurfaceEligible(surface, isCrossing)) return null

    val key = when (kind) {
        CyclewaySurfaceColourKind.SEGREGATED_CYCLE_PART -> CYCLEWAY_PART_SURFACE_COLOUR_KEY
        else -> SURFACE_COLOUR_KEY
    }
    return CyclewaySurfaceColourTarget(key, kind, isCrossing)
}

/** Resolves the surface colour target of a crossing *node* usable by cyclists. Whether the node is
 *  also part of a crossing way (in which case the way should be asked instead) needs to be checked
 *  separately, see [isCrossingWay]. */
fun resolveCyclewaySurfaceColourTargetForNode(tags: Map<String, String>): CyclewaySurfaceColourTarget? =
    resolveForNode(tags)?.takeIf { !hasSurfaceColour(tags) }

private fun resolveForNode(tags: Map<String, String>): CyclewaySurfaceColourTarget? {
    val highway = tags["highway"]
    val isCrossingNode = highway == "crossing" ||
        (highway == "traffic_signals" && tags["crossing"] == "traffic_signals")
    if (!isCrossingNode) return null
    if (tags["bicycle"] !in setOf("yes", "designated", "official")) return null
    if (isUnmarkedCrossing(tags)) return null
    if (!isSurfaceEligible(tags["surface"], isCrossing = true)) return null
    return CyclewaySurfaceColourTarget(SURFACE_COLOUR_KEY, CyclewaySurfaceColourKind.CYCLEWAY, isCrossing = true)
}

/** Whether the way with the given [tags] is a crossing way (i.e. the crossing is mapped as a way) */
fun isCrossingWay(tags: Map<String, String>): Boolean {
    val highway = tags["highway"] ?: return false
    return highway in setOf("cycleway", "path", "footway") && tags[highway] == "crossing"
}

/** Applies the surface colour [answer] to the key of the target resolved from the [tags]. Only that
 *  key is ever written. Applying the same answer again is a no-op, but an existing, different or
 *  competing colour value is never overwritten. Eligible ways (cycleway, path, footway) and crossing
 *  nodes (crossing, traffic_signals) have disjoint highway values, so the target can be resolved
 *  from the tags alone. */
fun applyCyclewaySurfaceColourAnswer(tags: Tags, answer: SurfaceColourAnswer) {
    val target = resolveForWay(tags) ?: resolveForNode(tags)
    requireNotNull(target) { "Element is not eligible for a cycleway surface colour" }
    val existingKeys = ANSWERED_KEYS.filter { it in tags }
    require(existingKeys.isEmpty() || (existingKeys == listOf(target.key) && tags[target.key] == answer.value)) {
        "Surface colour is already tagged differently"
    }
    tags[target.key] = answer.value
}

/** The target for the form of the given element, null if not eligible or the colour is known */
fun resolveCyclewaySurfaceColourTarget(tags: Map<String, String>): CyclewaySurfaceColourTarget? =
    resolveCyclewaySurfaceColourTargetForWay(tags) ?: resolveCyclewaySurfaceColourTargetForNode(tags)

private fun hasSurfaceColour(tags: Map<String, String>): Boolean = ANSWERED_KEYS.any { it in tags }

private fun isEligibleArea(tags: Map<String, String>): Boolean =
    tags["area"] != "yes" &&
        tags["indoor"].let { it == null || it == "no" } &&
        tags["conveying"].let { it == null || it == "no" }

private fun isUnmarkedCrossing(tags: Map<String, String>): Boolean =
    tags["crossing"] in NO_CROSSING_VALUES || tags["crossing:markings"] == "no"

/** Coloured traffic areas are paved. On crossings, the surface is often not tagged at all. */
private fun isSurfaceEligible(surface: String?, isCrossing: Boolean): Boolean =
    if (surface == null) isCrossing else surface in PAVED_SURFACES

/** Same semantics as [FILTER_BICYCLE_ACCESSIBLE][de.westnordost.streetcomplete.osm.FILTER_BICYCLE_ACCESSIBLE] */
private fun isBicycleAccessible(tags: Map<String, String>): Boolean {
    val bicycle = tags["bicycle"]
    if (bicycle != null) return bicycle !in NOT_BICYCLE_ACCESSIBLE
    val vehicle = tags["vehicle"]
    if (vehicle != null) return vehicle !in NOT_ACCESSIBLE
    return tags["access"] !in NOT_ACCESSIBLE
}
