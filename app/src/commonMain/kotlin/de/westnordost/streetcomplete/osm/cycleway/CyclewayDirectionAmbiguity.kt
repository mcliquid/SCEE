package de.westnordost.streetcomplete.osm.cycleway

import de.westnordost.streetcomplete.osm.Sides
import de.westnordost.streetcomplete.osm.cycleway.Cycleway.*
import de.westnordost.streetcomplete.osm.oneway.Direction
/** Reads [Key:cycleway:oneway](https://wiki.openstreetmap.org/wiki/Key:cycleway:oneway) values.
 *  Unknown strings are not normalized to a direction. */
fun parseCyclewayOnewayTag(value: String?): Direction? = when (value) {
    "yes", "1", "true" -> Direction.FORWARD
    "-1" -> Direction.BACKWARD
    "no", "0", "false" -> Direction.BOTH
    else -> null
}

private val cyclewaysWithoutDirection = setOf(
    NONE, NONE_NO_ONEWAY, SEPARATE, SIDEWALK_OK, UNKNOWN, INVALID
)

/** Whether the tagged direction for this side is not clear enough to pre-fill the form. */
fun isCyclewayDirectionAmbiguous(
    tags: Map<String, String>,
    isRight: Boolean,
    side: CyclewayAndDirection?,
    isLeftHandTraffic: Boolean,
): Boolean {
    if (side == null || side.cycleway in cyclewaysWithoutDirection) return false

    val sideKey = if (isRight) "cycleway:right" else "cycleway:left"
    val ownOneway = tags["$sideKey:oneway"]
    if (ownOneway != null) {
        return parseCyclewayOnewayTag(ownOneway) == null
    }

    val sharedValue = tags["cycleway:both:oneway"] ?: tags["cycleway:oneway"] ?: return false
    val sharedDirection = parseCyclewayOnewayTag(sharedValue)
        ?: return true

    if (sharedDirection == Direction.BOTH) {
        if (tags.containsKey("cycleway:both:oneway")) return false
        val parsed = parseCyclewaySides(tags, isLeftHandTraffic)
        if (parsed != null) {
            val hasPhysicalOnBoth = parsed.left?.cycleway?.let { it !in cyclewaysWithoutDirection } == true
                && parsed.right?.cycleway?.let { it !in cyclewaysWithoutDirection } == true
            if (hasPhysicalOnBoth) return true
        }
        return tags.containsKey("cycleway:oneway") && tags.containsKey("cycleway")
    }

    val default = defaultCyclewayDirectionForTags(tags, isRight, isLeftHandTraffic)
    return sharedDirection != default
}

/** Removes the sides whose direction is tagged in a way that can be understood differently,
 *  so that the user has to select it explicitly. */
fun Sides<CyclewayAndDirection>.withoutAmbiguousDirections(
    tags: Map<String, String>,
    isLeftHandTraffic: Boolean,
): Sides<CyclewayAndDirection> = Sides(
    left = left?.takeUnless { isCyclewayDirectionAmbiguous(tags, false, left, isLeftHandTraffic) },
    right = right?.takeUnless { isCyclewayDirectionAmbiguous(tags, true, right, isLeftHandTraffic) },
)

internal fun defaultCyclewayDirectionForTags(
    tags: Map<String, String>,
    isRight: Boolean,
    isLeftHandTraffic: Boolean,
): Direction {
    val roadDirection = Direction.from(tags)
  return if (roadDirection != Direction.BOTH) roadDirection
    else Direction.getDefault(isRight, isLeftHandTraffic)
}

internal fun originalHadSharedCyclewayOneway(tags: Map<String, String>): Boolean =
    tags.containsKey("cycleway:oneway") || tags.containsKey("cycleway:both:oneway")

internal fun isPhysicalCycleway(cycleway: Cycleway): Boolean =
    cycleway !in cyclewaysWithoutDirection