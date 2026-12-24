package de.westnordost.streetcomplete.osm.cycleway

import de.westnordost.streetcomplete.osm.Sides
import de.westnordost.streetcomplete.osm.Tags
import de.westnordost.streetcomplete.osm.cycleway.Cycleway.*
import de.westnordost.streetcomplete.osm.expandSides
import de.westnordost.streetcomplete.osm.getLastCheckDateKeys
import de.westnordost.streetcomplete.osm.hasCheckDateForKey
import de.westnordost.streetcomplete.osm.mergeSides
import de.westnordost.streetcomplete.osm.removeCheckDatesForKey
import de.westnordost.streetcomplete.osm.oneway.Direction
import de.westnordost.streetcomplete.osm.oneway.Direction.*
import de.westnordost.streetcomplete.osm.oneway.isNotOnewayForCyclists
import de.westnordost.streetcomplete.osm.oneway.isOneway
import de.westnordost.streetcomplete.osm.oneway.isReversedOneway
import de.westnordost.streetcomplete.osm.sidewalk.Sidewalk
import de.westnordost.streetcomplete.osm.sidewalk.applyTo
import de.westnordost.streetcomplete.osm.updateCheckDateForKey

fun Sides<CyclewayAndDirection>.applyTo(tags: Tags, isLeftHandTraffic: Boolean) {
    if (left == null && right == null) return
    val originalTags = tags.toMap()
    val hadSharedOneway = originalHadSharedCyclewayOneway(originalTags)
    /* for being able to modify only one side (e.g. `left` is null while `right` is not null),
       the sides conflated in `:both` keys need to be separated first. E.g. `cycleway=no`
       when left side is made `separate` should become
       - cycleway:right=no
       - cycleway:left=separate
       First separating the values and then later conflating them again, if possible, solves this.
     */

    expandBareTags(tags, isLeftHandTraffic, originalTags)
    tags.expandSides("cycleway", null, false)
    tags.expandSides("cycleway", "lane", false)
    tags.expandSides("cycleway", "oneway", false)
    tags.expandSides("cycleway", "segregated", false)
    tags.expandSides("cycleway", "surface", false)
    tags.expandSides("cycleway", "smoothness", false)
    tags.expandSides("cycleway", "surface:colour", false)
    for (suffix in listOf("surface", "smoothness", "surface:colour")) {
        for (key in getLastCheckDateKeys("cycleway:both:$suffix")) {
            val value = tags[key] ?: continue
            for (side in listOf("left", "right")) {
                val sideKey = key.replace(":both:", ":$side:")
                if (!tags.containsKey(sideKey)) tags[sideKey] = value
            }
            tags.remove(key)
        }
    }
    tags.expandSides("sidewalk", "bicycle", false)
    tags.expandSides("sidewalk", "bicycle:signed", false)
    tags.expandSides("sidewalk", "oneway:bicycle", false)

    applyOnewayNotForCyclists(tags, originalTags)
    val writeContext = CyclewayWriteContext(hadSharedOneway, originalTags)
    left?.applyTo(tags, false, isLeftHandTraffic, writeContext)
    right?.applyTo(tags, true, isLeftHandTraffic, writeContext)

    migrateBareCyclewaySubtags(originalTags, tags, isLeftHandTraffic)

    val preserveBothOneway = restoreAmbiguousOnewayForUnansweredSides(
        originalTags, tags, left, right, isLeftHandTraffic
    )
    removeOrphanOnewayOnNonPhysicalSides(tags, left, right)
    ensureAnsweredCyclewayDirections(tags, left, right, isLeftHandTraffic, preserveBothOneway)

    tags.mergeSides("cycleway")
    tags.mergeSides("cycleway", "lane")
    mergeCyclewayOneway(tags, isLeftHandTraffic, preserveBothOneway)
    tags.mergeSides("cycleway", "segregated")
    for (subtag in listOf("surface", "smoothness", "surface:colour")) {
        mergeCyclewaySubtagSides(tags, subtag)
    }
    tags.mergeSides("sidewalk", "bicycle")
    tags.mergeSides("sidewalk", "bicycle:signed")
    tags.mergeSides("sidewalk", "oneway:bicycle")

    applySidepathUsage(originalTags, tags, isLeftHandTraffic)

    tags.updateCheckDateForKey("cycleway")

    // tag sidewalk after setting the check date because we want to primarily set the check date
    // of the cycleway, not of the sidewalk, if there are no changes
    Sides(
        if (left?.cycleway == SIDEWALK_EXPLICIT) Sidewalk.YES else null,
        if (right?.cycleway == SIDEWALK_EXPLICIT) Sidewalk.YES else null,
    ).applyTo(tags)
}

private data class CyclewayWriteContext(
    val hadSharedOnewayInOriginal: Boolean,
    val originalTags: Map<String, String>,
)

// bare cycleway tags are interpreted differently for oneways
private fun expandBareTags(tags: Tags, isLeftHandTraffic: Boolean, originalTags: Map<String, String>) {
    val cycleway = tags["cycleway"] ?: return
    // i.e. they are only expanded into one side. Which side depends on country, direction of oneway
    // and whether it is an "opposite" tag value
    val side = if (isOneway(tags)) {
        val isReverseSideRight = isReversedOneway(tags) xor isLeftHandTraffic
        val isOpposite = cycleway.startsWith("opposite")
        if (isOpposite == isReverseSideRight) "right" else "left"
    } else {
        "both"
    }
    // an important part of expanding bare tags is to expand the cycleway=opposite_* tagging to
    // oneway:bicycle=no because this information gets lost otherwise
    val isNoOnewayForCyclists = isNotOnewayForCyclists(tags, isLeftHandTraffic)
    val ambiguousBareNoOneway = originalTags["cycleway:oneway"] == "no" &&
        isOneway(tags) &&
        !originalTags.containsKey("cycleway:both:oneway") &&
        !originalTags["cycleway"].orEmpty().startsWith("opposite")
    if (isNoOnewayForCyclists && !tags.containsKey("oneway:bicycle") && !ambiguousBareNoOneway) {
        tags["oneway:bicycle"] = "no"
    }

    val convertsOppositeFacility =
        cycleway.startsWith("opposite_") && !tags.containsKey("cycleway:$side")
    if (!tags.containsKey("cycleway:$side")) {
        tags["cycleway:$side"] = cycleway
            .removePrefix("opposite_") // opposite_track -> track etc.
            .replaceFirst("opposite", "no") // opposite -> no
    }
    tags.remove("cycleway")
    tags.expandBareTagIntoSide("cycleway", "lane", side)
    tags.expandBareTagIntoSide("cycleway", "oneway", side)
    if (convertsOppositeFacility &&
        !tags.containsKey("cycleway:$side:oneway") &&
        !tags.containsKey("cycleway:both:oneway")
    ) {
        tags["cycleway:$side:oneway"] = Direction.from(tags).reverse().onewayValue
    }
    tags.expandBareTagIntoSide("cycleway", "segregated", side)
}

private fun Tags.expandBareTagIntoSide(key: String, suffix: String = "", side: String) {
    val post = if (suffix.isEmpty()) "" else ":$suffix"
    val value = get("$key$post") ?: return
    if (!containsKey("$key:$side$post")) set("$key:$side$post", value)
    remove("$key$post")
}

private fun mergeCyclewayOneway(tags: Tags, isLeftHandTraffic: Boolean, preserveBothOneway: Boolean) {
    splitAmbiguousCyclewayBothOneway(tags, isLeftHandTraffic, preserveBothOneway)
    val left = tags["cycleway:left:oneway"]
    val right = tags["cycleway:right:oneway"]
    if (left != null && left == right) {
        val dir = parseCyclewayOnewayTag(left)
        when {
            dir == BOTH || dir == null -> tags.mergeSides("cycleway", "oneway")
            isOneway(tags) -> {
                val leftDefault = defaultCyclewayDirectionForTags(tags, false, isLeftHandTraffic)
                val rightDefault = defaultCyclewayDirectionForTags(tags, true, isLeftHandTraffic)
                if (dir == leftDefault && dir == rightDefault) {
                    tags.mergeSides("cycleway", "oneway")
                }
            }
        }
    }
}

private fun splitAmbiguousCyclewayBothOneway(
    tags: Tags,
    isLeftHandTraffic: Boolean,
    preserveBothOneway: Boolean,
) {
    if (preserveBothOneway) return
    val value = tags["cycleway:both:oneway"] ?: return
    val direction = parseCyclewayOnewayTag(value) ?: return
    if (direction == BOTH) return
    val leftDefault = defaultCyclewayDirectionForTags(tags, false, isLeftHandTraffic)
    val rightDefault = defaultCyclewayDirectionForTags(tags, true, isLeftHandTraffic)
    if (direction == leftDefault && direction == rightDefault) return
    if (!tags.containsKey("cycleway:left:oneway")) tags["cycleway:left:oneway"] = value
    if (!tags.containsKey("cycleway:right:oneway")) tags["cycleway:right:oneway"] = value
    tags.remove("cycleway:both:oneway")
}

private fun restoreAmbiguousOnewayForUnansweredSides(
    originalTags: Map<String, String>,
    tags: Tags,
    answeredLeft: CyclewayAndDirection?,
    answeredRight: CyclewayAndDirection?,
    isLeftHandTraffic: Boolean,
): Boolean {
    var preserveBothOneway = false
    for (isRight in listOf(false, true)) {
        if (isRight && answeredRight != null || !isRight && answeredLeft != null) continue
        val parsed = parseCyclewaySides(originalTags, isLeftHandTraffic) ?: continue
        val side = if (isRight) parsed.right else parsed.left
        if (!isCyclewayDirectionAmbiguous(originalTags, isRight, side, isLeftHandTraffic)) continue
        val sideLabel = if (isRight) "right" else "left"
        val sideOnewayKey = "cycleway:$sideLabel:oneway"
        if (originalTags.containsKey(sideOnewayKey)) {
            tags[sideOnewayKey] = originalTags.getValue(sideOnewayKey)
        } else {
            tags.remove(sideOnewayKey)
            val sourceKey = when {
                originalTags.containsKey("cycleway:both:oneway") -> "cycleway:both:oneway"
                originalTags.containsKey("cycleway:oneway") -> "cycleway:oneway"
                else -> null
            }
            if (sourceKey != null) {
                tags[sourceKey] = originalTags.getValue(sourceKey)
                if (sourceKey == "cycleway:both:oneway") preserveBothOneway = true
            }
        }
        val otherAnswered = if (isRight) answeredLeft else answeredRight
        if (otherAnswered != null && isPhysicalCycleway(otherAnswered.cycleway)) {
            val otherSide = if (isRight) "left" else "right"
            tags["cycleway:$otherSide:oneway"] = otherAnswered.direction.onewayValue
        }
    }
    return preserveBothOneway
}

private fun removeOrphanOnewayOnNonPhysicalSides(
    tags: Tags,
    answeredLeft: CyclewayAndDirection?,
    answeredRight: CyclewayAndDirection?,
) {
    if (answeredLeft != null) {
        val cycleway = tags["cycleway:left"]
        if (cycleway == "no" || cycleway == "separate") {
            tags.remove("cycleway:left:oneway")
        }
    }
    if (answeredRight != null) {
        val cycleway = tags["cycleway:right"]
        if (cycleway == "no" || cycleway == "separate") {
            tags.remove("cycleway:right:oneway")
        }
    }
}

private fun ensureAnsweredCyclewayDirections(
    tags: Tags,
    left: CyclewayAndDirection?,
    right: CyclewayAndDirection?,
    isLeftHandTraffic: Boolean,
    preserveBothOneway: Boolean,
) {
    repeat(2) {
        val parsed = parseCyclewaySides(tags.toMap(), isLeftHandTraffic) ?: return
        if (left != null && isPhysicalCycleway(left.cycleway)) {
            val parsedLeft = parsed.left
            if (parsedLeft != null && parsedLeft.direction != left.direction) {
                tags["cycleway:left:oneway"] = left.direction.onewayValue
            }
        }
        if (right != null && isPhysicalCycleway(right.cycleway)) {
            val parsedRight = parsed.right
            if (parsedRight != null && parsedRight.direction != right.direction) {
                tags["cycleway:right:oneway"] = right.direction.onewayValue
            }
        }
    }
    splitAmbiguousCyclewayBothOneway(tags, isLeftHandTraffic, preserveBothOneway)
}

private fun Sides<CyclewayAndDirection>.applyOnewayNotForCyclists(
    tags: Tags,
    originalTags: Map<String, String>,
) {
    val isNotOnewayForCyclistsNow = isNotOnewayForCyclistsNow(tags)
    if (!isOneway(tags) || isNotOnewayForCyclistsNow == false) {
        if (tags["oneway:bicycle"] == "no") {
            tags.remove("oneway:bicycle")
        }
    } else if (isNotOnewayForCyclistsNow == true) {
        tags["oneway:bicycle"] = "no"
    }
}

private fun CyclewayAndDirection.applyTo(
    tags: Tags,
    isRight: Boolean,
    isLeftHandTraffic: Boolean,
    writeContext: CyclewayWriteContext,
) {
    val side = if (isRight) "right" else "left"
    val cyclewayKey = "cycleway:$side"
    // A confirmed track can coexist with independent bicycle access on the sidewalk.
    val confirmsExistingTrack = cycleway == TRACK && tags[cyclewayKey] == "track" &&
        tags["$cyclewayKey:segregated"] != "no"

    when (cycleway) {
        NONE, NONE_NO_ONEWAY -> {
            tags[cyclewayKey] = "no"
        }
        UNSPECIFIED_LANE -> {
            tags[cyclewayKey] = "lane"
            tags.remove("$cyclewayKey:lane")
        }
        ADVISORY_LANE -> {
            tags[cyclewayKey] = "lane"
            tags["$cyclewayKey:lane"] = "advisory"
        }
        EXCLUSIVE_LANE -> {
            tags[cyclewayKey] = "lane"
            tags["$cyclewayKey:lane"] = "exclusive"
        }
        TRACK -> {
            tags[cyclewayKey] = "track"
            // only set if already set, because "yes" is considered the implicit default
            if (tags.containsKey("$cyclewayKey:segregated")) {
                tags["$cyclewayKey:segregated"] = "yes"
            }
        }
        SIDEWALK_EXPLICIT -> {
            // https://wiki.openstreetmap.org/wiki/File:Z240GemeinsamerGehundRadweg.jpeg
            tags[cyclewayKey] = "track"
            tags["$cyclewayKey:segregated"] = "no"
        }
        PICTOGRAMS -> {
            tags[cyclewayKey] = "shared_lane"
            tags["$cyclewayKey:lane"] = "pictogram"
        }
        SUGGESTION_LANE -> {
            tags[cyclewayKey] = "shared_lane"
            tags["$cyclewayKey:lane"] = "advisory"
        }
        UNSPECIFIED_SHARED_LANE -> {
            tags[cyclewayKey] = "shared_lane"
            // does not remove any cycleway:lane tag because value is not considered explicit
        }
        BUSWAY -> {
            tags[cyclewayKey] = "share_busway"
        }
        SHOULDER -> {
            tags[cyclewayKey] = "shoulder"
        }
        SEPARATE -> {
            tags[cyclewayKey] = "separate"
        }
        SIDEWALK_OK -> {
            tags[cyclewayKey] = "no"
            tags["sidewalk:$side:bicycle"] = "yes"
            tags["sidewalk:$side:bicycle:signed"] = "yes"
        }
        else -> {
            throw IllegalArgumentException("Invalid cycleway")
        }
    }

    val isPhysicalCycleway = cycleway != NONE && cycleway != SEPARATE && cycleway != NONE_NO_ONEWAY
    if (!isPhysicalCycleway || cycleway == SIDEWALK_OK) {
        tags.remove("$cyclewayKey:oneway")
    }
    if (isPhysicalCycleway) {
        /* explicitly tag cycleway direction when either
           - the selected direction is not the one assumed by default when the key is missing
           - or the road is a oneway and the cycleway is on the contra-flow side
           - or it is already tagged (to correct it if need be)
         */
        val defaultDirection = Direction.from(tags).takeUnless { it == BOTH }
            ?: Direction.getDefault(isRight, isLeftHandTraffic)
        val isDefaultDirection = defaultDirection == direction
        val roadDirection = Direction.from(tags)
        val isInContraflowOfOneway = roadDirection.isReverseOf(direction)
        val directionKey = if (cycleway == SIDEWALK_OK) "sidewalk:$side:oneway:bicycle" else "$cyclewayKey:oneway"
        val hadSideOnewayInOriginal = writeContext.originalTags.containsKey(directionKey)
        if (
            !isDefaultDirection ||
            isInContraflowOfOneway ||
            tags.containsKey(directionKey) ||
            hadSideOnewayInOriginal ||
            writeContext.hadSharedOnewayInOriginal
        ) {
            if (cycleway == SIDEWALK_OK) {
                tags["sidewalk:$side:oneway:bicycle"] = direction.onewayValue
            } else {
                tags["$cyclewayKey:oneway"] = direction.onewayValue
            }
        }
    }

    if (!cycleway.isLane && cycleway != TRACK && cycleway != SIDEWALK_EXPLICIT) {
        tags.remove("$cyclewayKey:surface")
        tags.remove("$cyclewayKey:smoothness")
        // the colour of the surface of a lane / track is gone with the lane / track
        tags.remove("$cyclewayKey:surface:colour")
        tags.removeCheckDatesForKey("$cyclewayKey:surface")
        tags.removeCheckDatesForKey("$cyclewayKey:smoothness")
        tags.removeCheckDatesForKey("$cyclewayKey:surface:colour")
    }

    // clear previous cycleway:lane value
    if (!cycleway.isLane) {
        tags.remove("$cyclewayKey:lane")
    }

    // clear previous cycleway:segregated value
    val touchedSegregatedValue = cycleway in listOf(SIDEWALK_EXPLICIT, TRACK)
    if (!touchedSegregatedValue) {
        tags.remove("$cyclewayKey:segregated")
    }
    // Clear former sidewalk access when changing facilities, but not when confirming a track.
    if (!confirmsExistingTrack && cycleway != SIDEWALK_OK && tags["sidewalk:$side:bicycle"] == "yes" && tags["sidewalk:$side:bicycle:signed"] == "yes") {
        tags.remove("sidewalk:$side:bicycle")
        tags.remove("sidewalk:$side:bicycle:signed")
        tags.remove("sidewalk:$side:oneway:bicycle")
    }
    // if anything that is not SIDEWALK_EXPLICIT is chosen, remove sidewalk:<side>:bicycle=designated if it's there
    if (!confirmsExistingTrack && cycleway != SIDEWALK_EXPLICIT && tags["sidewalk:$side:bicycle"] == "designated") {
        tags.remove("sidewalk:$side:bicycle")
        tags.remove("sidewalk:$side:oneway:bicycle")
    }
}

private val Direction.onewayValue get() = when (this) {
    FORWARD -> "yes"
    BACKWARD -> "-1"
    BOTH -> "no"
}
