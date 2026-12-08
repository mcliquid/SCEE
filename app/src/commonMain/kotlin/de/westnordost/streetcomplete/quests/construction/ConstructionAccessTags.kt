package de.westnordost.streetcomplete.quests.construction

import de.westnordost.streetcomplete.osm.Tags
import de.westnordost.streetcomplete.osm.accessKeys

/* When a road construction is marked as completed, existing access tags may either describe a
 * permanent situation (e.g. access=no + psv=designated) or only the closure during the construction
 * works. So, the mapper is asked which of them still apply (#7420).
 *
 * Which tags are part of that review:
 * - the transport mode keys of the access hierarchy as also used by the access manager
 *   ([accessKeys]), plus `agricultural` and `forestry`
 * - optionally suffixed with any combination of `:lanes`, one direction (`:forward`, `:backward`,
 *   `:both_ways`) and `:conditional`, e.g. `motor_vehicle:forward:conditional`
 * - the same keys with a single `temporary:` prefix at the start, e.g. `temporary:access:conditional`
 *
 * Deliberately not part of it (always kept as is): `oneway*` (incl. `oneway:bicycle`), `maxspeed*`,
 * physical or legal dimension limits (`maxweight`, `maxheight`, `maxwidth`, `maxlength`, ...),
 * `motorroad`, `toll`, `barrier`, `surface`, `smoothness`, `width`, `lanes`, lifecycle prefixes,
 * namespaced metadata (`source:access`, `note:access`, `check_date:access`, ...) and any key with
 * other suffixes (e.g. `hazmat:water`, `bicycle:class`). */

private val accessReviewModeKeys: Set<String> = accessKeys.toSet() + setOf("agricultural", "forestry")
private val accessReviewDirections = setOf("forward", "backward", "both_ways")
private val accessReviewSuffixes = accessReviewDirections + setOf("lanes", "conditional")
private const val temporaryAccessPrefix = "temporary:"

/** Whether the given [key] is an access tag that is reviewed when a road construction is completed */
fun isConstructionAccessReviewKey(key: String): Boolean {
    val accessKey = key.removePrefix(temporaryAccessPrefix)
    if (accessKey.isEmpty() || accessKey.startsWith(temporaryAccessPrefix)) return false
    val parts = accessKey.split(':')
    if (parts.first() !in accessReviewModeKeys) return false
    val suffixes = parts.drop(1)
    return suffixes.all { it in accessReviewSuffixes }
        && suffixes.size == suffixes.toSet().size
        && suffixes.count { it in accessReviewDirections } <= 1
}

/** The access tags (key to value) of [tags] that the mapper should review when the construction is
 *  completed, sorted by key like in the access manager */
fun getConstructionAccessTagsToReview(tags: Map<String, String>): List<Pair<String, String>> =
    tags.entries
        .filter { isConstructionAccessReviewKey(it.key) }
        .sortedBy { it.key }
        .map { it.key to it.value }

/** Removes those of the [removedAccessTags] that are reviewable access tags and still have exactly
 *  the given value. Anything else - tags that are not part of the review or tags whose value
 *  changed or that were added since the mapper made the selection - is left untouched. */
fun removeDeselectedAccessTags(tags: Tags, removedAccessTags: Map<String, String>) {
    for ((key, value) in removedAccessTags) {
        if (isConstructionAccessReviewKey(key) && tags[key] == value) {
            tags.remove(key)
        }
    }
}
