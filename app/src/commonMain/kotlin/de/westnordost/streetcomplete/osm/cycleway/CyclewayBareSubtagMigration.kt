package de.westnordost.streetcomplete.osm.cycleway

import de.westnordost.streetcomplete.osm.Tags
import de.westnordost.streetcomplete.osm.mergeSides
import de.westnordost.streetcomplete.osm.oneway.isOneway
import de.westnordost.streetcomplete.osm.oneway.isReversedOneway
import de.westnordost.streetcomplete.osm.removeCheckDatesForKey

private val migratableBareSubtags = listOf("surface", "smoothness", "surface:colour", "width")

private val checkDateKeyPatterns = listOf(
    "%s:check_date",
    "check_date:%s",
    "%s:lastcheck",
    "lastcheck:%s",
    "%s:last_checked",
    "last_checked:%s",
)

internal fun migrateBareCyclewaySubtags(
    originalTags: Map<String, String>,
    tags: Tags,
    isLeftHandTraffic: Boolean,
) {
    val bareCycleway = originalTags["cycleway"] ?: return
    val oldType = bareCycleway
        .removePrefix("opposite_")
        .replaceFirst("opposite", "no")
    val scope = migrationScopeSides(originalTags, bareCycleway, isLeftHandTraffic)

    for (subtag in migratableBareSubtags) {
        migrateOneBareSubtag(tags, oldType, scope, subtag, subtag == "width")
    }
}

private fun migrationScopeSides(
    originalTags: Map<String, String>,
    bareCycleway: String,
    isLeftHandTraffic: Boolean,
): List<String> {
    if (!isOneway(originalTags)) return listOf("left", "right")
    val isReverseSideRight = isReversedOneway(originalTags) xor isLeftHandTraffic
    val isOpposite = bareCycleway.startsWith("opposite")
    return listOf(if (isOpposite == isReverseSideRight) "right" else "left")
}

private fun migrateOneBareSubtag(
    tags: Tags,
    oldCyclewayType: String,
    scope: List<String>,
    subtag: String,
    isWidth: Boolean,
) {
    val bareKey = "cycleway:$subtag"
    val value = tags[bareKey] ?: return

    if (bothSidesExplicitNoWithoutSignedSidewalk(tags)) {
        tags.remove(bareKey)
        tags.removeCheckDatesForKey(bareKey)
        if (isWidth) {
            tags.remove("source:cycleway:width")
        }
        return
    }

    if (scope.any { sideCyclewayValue(tags, it) == "separate" }) return

    val targetSides = scope.filter { oldCyclewayType == sideCyclewayValue(tags, it) }
    if (targetSides.isEmpty() || isWidth && targetSides.size != 1) return

    if (targetSides.size > 1) {
        expandBothSubtagToSides(tags, subtag)
    } else {
        expandBothSubtagToSide(tags, subtag, targetSides.single())
    }
    var copiedToAnySide = false
    for (side in targetSides) {
        val sideKey = "cycleway:$side:$subtag"
        if (tags.containsKey(sideKey)) {
            if (tags[sideKey] == value) {
                copiedToAnySide = true
                copyCheckDates(tags, bareKey, sideKey)
            }
            continue
        }
        tags[sideKey] = value
        copyCheckDates(tags, bareKey, sideKey)
        copiedToAnySide = true
    }
    if (!copiedToAnySide) return

    tags.remove(bareKey)
    tags.removeCheckDatesForKey(bareKey)
    if (isWidth) {
        val source = tags["source:cycleway:width"]
        tags.remove("source:cycleway:width")
        if (source != null && targetSides.size == 1) {
            val sideSourceKey = "source:cycleway:${targetSides.single()}:width"
            if (!tags.containsKey(sideSourceKey)) {
                tags[sideSourceKey] = source
            }
        }
    }
    mergeEqualSideSubtagsToBoth(tags, subtag)
}

private fun bothSidesExplicitNoWithoutSignedSidewalk(tags: Tags): Boolean {
    val left = sideCyclewayValue(tags, "left")
    val right = sideCyclewayValue(tags, "right")
    if (left != "no" || right != "no") return false
    val leftSidewalkOk = tags["sidewalk:left:bicycle"] == "yes" && tags["sidewalk:left:bicycle:signed"] == "yes"
    val rightSidewalkOk = tags["sidewalk:right:bicycle"] == "yes" && tags["sidewalk:right:bicycle:signed"] == "yes"
    return !leftSidewalkOk && !rightSidewalkOk
}

private fun sideCyclewayValue(tags: Map<String, String>, side: String): String? =
    tags["cycleway:$side"] ?: tags["cycleway:both"]

private fun expandBothSubtagToSide(tags: Tags, subtag: String, side: String) {
    val bothKey = "cycleway:both:$subtag"
    val bothValue = tags[bothKey] ?: return
    val sideFullKey = "cycleway:$side:$subtag"
    val otherSide = if (side == "left") "right" else "left"
    val otherFullKey = "cycleway:$otherSide:$subtag"
    if (!tags.containsKey(sideFullKey)) tags[sideFullKey] = bothValue
    val otherCycleway = tags["cycleway:$otherSide"]
    if (otherCycleway != null && otherCycleway != "no" && !tags.containsKey(otherFullKey)) {
        tags[otherFullKey] = bothValue
    }
    tags.remove(bothKey)
    for (pattern in checkDateKeyPatterns) {
        val bothDateKey = pattern.replace("%s", bothKey)
        val bothDate = tags[bothDateKey] ?: continue
        if (!tags.containsKey(pattern.replace("%s", sideFullKey))) {
            tags[pattern.replace("%s", sideFullKey)] = bothDate
        }
        if (otherCycleway != null && otherCycleway != "no" &&
            !tags.containsKey(pattern.replace("%s", otherFullKey))
        ) {
            tags[pattern.replace("%s", otherFullKey)] = bothDate
        }
        tags.remove(bothDateKey)
    }
    if (subtag == "width") {
        val bothSourceKey = "source:cycleway:both:width"
        val bothSource = tags[bothSourceKey] ?: return
        if (!tags.containsKey("source:$sideFullKey")) tags["source:$sideFullKey"] = bothSource
        if (otherCycleway != null && otherCycleway != "no" && !tags.containsKey("source:$otherFullKey")) {
            tags["source:$otherFullKey"] = bothSource
        }
        tags.remove(bothSourceKey)
    }
}

private fun expandBothSubtagToSides(tags: Tags, subtag: String) {
    val bothKey = "cycleway:both:$subtag"
    val bothValue = tags[bothKey] ?: return
    if (!tags.containsKey("cycleway:left:$subtag")) tags["cycleway:left:$subtag"] = bothValue
    if (!tags.containsKey("cycleway:right:$subtag")) tags["cycleway:right:$subtag"] = bothValue
    tags.remove(bothKey)
    for (pattern in checkDateKeyPatterns) {
        val bothDateKey = pattern.replace("%s", bothKey)
        val bothDate = tags[bothDateKey] ?: continue
        for (side in listOf("left", "right")) {
            val sideFullKey = "cycleway:$side:$subtag"
            val sideDateKey = pattern.replace("%s", sideFullKey)
            if (!tags.containsKey(sideDateKey)) tags[sideDateKey] = bothDate
        }
        tags.remove(bothDateKey)
    }
}

private fun copyCheckDates(tags: Tags, fromKey: String, toKey: String) {
    for (pattern in checkDateKeyPatterns) {
        val fromDateKey = pattern.replace("%s", fromKey)
        val date = tags[fromDateKey] ?: continue
        val toDateKey = pattern.replace("%s", toKey)
        if (!tags.containsKey(toDateKey)) tags[toDateKey] = date
    }
}

private fun mergeEqualSideSubtagsToBoth(tags: Tags, subtag: String) {
    val leftKey = "cycleway:left:$subtag"
    val rightKey = "cycleway:right:$subtag"
    val left = tags[leftKey]
    val right = tags[rightKey]
    if (left == null || left != right) return
  for (pattern in checkDateKeyPatterns) {
        val leftDate = tags[pattern.replace("%s", leftKey)]
        val rightDate = tags[pattern.replace("%s", rightKey)]
        if (leftDate != rightDate) return
    }
    tags.remove(leftKey)
    tags.remove(rightKey)
    tags["cycleway:both:$subtag"] = left
    for (pattern in checkDateKeyPatterns) {
        val leftDateKey = pattern.replace("%s", leftKey)
        val date = tags[leftDateKey]
        tags.remove(leftDateKey)
        tags.remove(pattern.replace("%s", rightKey))
        if (date != null) tags[pattern.replace("%s", "cycleway:both:$subtag")] = date
    }
}

/** Merges equal left/right subtags and their check dates to `cycleway:both:<subtag>`. */
internal fun mergeCyclewaySubtagSides(tags: Tags, subtag: String) {
    val leftKey = "cycleway:left:$subtag"
    val rightKey = "cycleway:right:$subtag"
    val left = tags[leftKey]
    val right = tags[rightKey]
    if (left == null || left != right) return
    for (pattern in checkDateKeyPatterns) {
        val leftDate = tags[pattern.replace("%s", leftKey)]
        val rightDate = tags[pattern.replace("%s", rightKey)]
        if (leftDate != rightDate) return
    }
    tags.mergeSides("cycleway", subtag)
    val bothKey = "cycleway:both:$subtag"
    for (pattern in checkDateKeyPatterns) {
        val leftDateKey = pattern.replace("%s", leftKey)
        val rightDateKey = pattern.replace("%s", rightKey)
        val date = tags[leftDateKey] ?: tags[rightDateKey]
        tags.remove(leftDateKey)
        tags.remove(rightDateKey)
        if (date != null) tags[pattern.replace("%s", bothKey)] = date
    }
}