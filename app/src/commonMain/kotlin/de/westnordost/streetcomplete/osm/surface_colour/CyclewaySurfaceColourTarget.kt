package de.westnordost.streetcomplete.osm.surface_colour

import de.westnordost.streetcomplete.osm.Tags
import de.westnordost.streetcomplete.osm.surface.PAVED_SURFACES

/** Which part of a crossing the surface colour question is about. */
enum class CyclewaySurfaceColourKind {
    /** Entire crossing surface (foot, cycle, or undivided) */
    CYCLEWAY,
    /** Shared foot- and cycle crossing with one common area (`segregated=no`) */
    SHARED_PATH,
    /** Cycle part of a segregated foot- and cycle crossing (`segregated=yes`) */
    SEGREGATED_CYCLE_PART,
}

/** Where the answer of the crossing surface colour quest goes. */
data class CyclewaySurfaceColourTarget(
    val key: String,
    val kind: CyclewaySurfaceColourKind,
    val isCrossing: Boolean = true,
)

const val SURFACE_COLOUR_KEY = "surface:colour"
const val CYCLEWAY_PART_SURFACE_COLOUR_KEY = "cycleway:surface:colour"

private val NO_CROSSING_VALUES = setOf("no", "unmarked", "informal")
private val DESIGNATED = setOf("designated", "official")
private val CONTRADICTS_FOOT_ACCESS = setOf("no", "private")
private val CONTRADICTS_BICYCLE_ACCESS = setOf("no", "private", "dismount")

/** Any of these on the element blocks the quest, regardless of the resolved target key. */
private val GLOBAL_COLOUR_BLOCKING_KEYS = getSurfaceColourKeys() + getSurfaceColourKeys("cycleway:")

fun resolveCyclewaySurfaceColourTargetForWay(tags: Map<String, String>): CyclewaySurfaceColourTarget? =
    resolveCrossing(tags, forWay = true)?.takeIf { !hasSurfaceColour(tags, it.key) }

fun resolveCyclewaySurfaceColourTargetForNode(tags: Map<String, String>): CyclewaySurfaceColourTarget? =
    resolveCrossing(tags, forWay = false)?.takeIf { !hasSurfaceColour(tags, it.key) }

/** Whether [tags] describe a crossing mapped as a way (nodes of such ways suppress the node quest). */
fun isCrossingWay(tags: Map<String, String>): Boolean {
    if (!isEligibleArea(tags)) return false
    if (tags["highway"] == "crossing") return true
    return matchesCrossingWaySubtype(tags)
}

private fun matchesCrossingSubtype(tags: Map<String, String>, forWay: Boolean): Boolean {
    val highway = tags["highway"] ?: return false
    return when {
        highway == "crossing" -> true
        !forWay && highway == "traffic_signals" && tags["crossing"] == "traffic_signals" -> true
        forWay && matchesCrossingWaySubtype(tags) -> true
        else -> false
    }
}

private fun matchesCrossingWaySubtype(tags: Map<String, String>): Boolean {
    val highway = tags["highway"] ?: return false
    return when (highway) {
        "cycleway" -> tags["cycleway"] == "crossing"
        "path" -> tags["path"] == "crossing"
        "footway" -> tags["footway"] == "crossing"
        else -> false
    }
}

private fun resolveCrossing(tags: Map<String, String>, forWay: Boolean): CyclewaySurfaceColourTarget? {
    if (!isEligibleArea(tags)) return null
    if (!matchesCrossingSubtype(tags, forWay)) return null
    if (tags["crossing"] in NO_CROSSING_VALUES) return null
    if (!isSurfaceEligible(tags["surface"])) return null

    val keyAndKind = resolveTargetKeyAndKind(tags) ?: return null
    return CyclewaySurfaceColourTarget(keyAndKind.first, keyAndKind.second)
}

/** `segregated=yes` on a pure foot crossing still uses `surface:colour`, not the cycle part key. */
private fun resolveTargetKeyAndKind(tags: Map<String, String>): Pair<String, CyclewaySurfaceColourKind>? {
    if (tags["segregated"] == "yes" && hasIdentifiableCyclePart(tags)) {
        val surface = tags["cycleway:surface"] ?: tags["surface"]
        if (!isSurfaceEligible(surface)) return null
        return CYCLEWAY_PART_SURFACE_COLOUR_KEY to CyclewaySurfaceColourKind.SEGREGATED_CYCLE_PART
    }
    if (tags["segregated"] == "no" && isSharedFootAndCycleCrossing(tags)) {
        return SURFACE_COLOUR_KEY to CyclewaySurfaceColourKind.SHARED_PATH
    }
    return SURFACE_COLOUR_KEY to CyclewaySurfaceColourKind.CYCLEWAY
}

private fun hasIdentifiableCyclePart(tags: Map<String, String>): Boolean {
    if (hasContradictoryAccessForSegregatedCyclePart(tags)) return false
    return when (tags["highway"]) {
        "cycleway" -> tags["cycleway"] == "crossing" && tags["foot"] in DESIGNATED
        "path" -> tags["path"] == "crossing" &&
            tags["foot"] in DESIGNATED && tags["bicycle"] in DESIGNATED
        "footway" -> tags["footway"] == "crossing" && tags["bicycle"] in DESIGNATED
        else -> false
    }
}

/** Explicit access restrictions that contradict a segregated foot + cycle crossing. */
private fun hasContradictoryAccessForSegregatedCyclePart(tags: Map<String, String>): Boolean = when (tags["highway"]) {
    "cycleway" -> tags["foot"] in CONTRADICTS_FOOT_ACCESS
    "path" -> tags["foot"] in CONTRADICTS_FOOT_ACCESS || tags["bicycle"] in CONTRADICTS_BICYCLE_ACCESS
    "footway" -> tags["bicycle"] in CONTRADICTS_BICYCLE_ACCESS
    else -> false
}

private fun isSharedFootAndCycleCrossing(tags: Map<String, String>): Boolean {
    if (tags["highway"] != "path" || tags["path"] != "crossing") return false
    return tags["foot"] in DESIGNATED || tags["bicycle"] in DESIGNATED + setOf("yes")
}

fun applyCyclewaySurfaceColourAnswer(tags: Tags, answer: SurfaceColourAnswer) {
    val target = resolveCrossing(tags, forWay = true) ?: resolveCrossing(tags, forWay = false)
    requireNotNull(target) { "Element is not eligible for a crossing surface colour" }
    val targetKey = target.key
    val blocking = colourKeysThatBlock(tags, targetKey).filter { it in tags }
    require(blocking.isEmpty() || (blocking == listOf(targetKey) && tags[targetKey] == answer.value)) {
        "Surface colour is already tagged differently"
    }
    tags[targetKey] = answer.value
}

fun resolveCyclewaySurfaceColourTarget(tags: Map<String, String>): CyclewaySurfaceColourTarget? =
    resolveCyclewaySurfaceColourTargetForWay(tags) ?: resolveCyclewaySurfaceColourTargetForNode(tags)

/** Keys that prevent surveying; [crossing:markings:colour] is intentionally excluded. */
private fun colourKeysThatBlock(tags: Map<String, String>, targetKey: String): List<String> {
    val keys = GLOBAL_COLOUR_BLOCKING_KEYS.toMutableList()
    if (targetKey == SURFACE_COLOUR_KEY) keys += getSurfaceColourKeys("footway:")
    return keys.distinct()
}

private fun hasSurfaceColour(tags: Map<String, String>, targetKey: String): Boolean =
    colourKeysThatBlock(tags, targetKey).any { it in tags }

private fun isEligibleArea(tags: Map<String, String>): Boolean =
    tags["area"] != "yes" &&
        tags["indoor"].let { it == null || it == "no" } &&
        tags["conveying"].let { it == null || it == "no" }

/** Coloured traffic areas are paved; on crossings the surface is often not tagged. */
private fun isSurfaceEligible(surface: String?): Boolean =
    surface == null || surface in PAVED_SURFACES