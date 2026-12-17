package de.westnordost.streetcomplete.osm.traffic_sign

import de.westnordost.streetcomplete.osm.Tags

/* The tags that follow from the signs, other than traffic_sign itself, as proposals the user can
 * accept or decline as a unit (a group of changes that belong together). The rules that derive them
 * are the ones of deriveWayTags (WAY_RULES, which are checked against the catalogue by a test). This
 * file only groups and classifies the resulting changes, it has no rules of its own. */

/** Which kind of rule a proposal belongs to */
enum class ProposalFamily {
    /** DE:237, 239, 240, 241: highway, foot, bicycle, segregated, bicycle:signed */
    PATH,
    /** DE:250, 260 (with exceptions): a ban for vehicle or motor_vehicle */
    BAN,
    /** DE:274.1: maxspeed, zone:maxspeed. Not pre-selected: that the sign applies to the whole way
     *  (and not only to a part of it) is not known */
    ZONE,
}

enum class ProposalKind {
    /** only adds tags (or changes the way type that the sign defines). Pre-selected */
    NEW,
    /** overwrites an existing value that contradicts the sign. Not pre-selected */
    CONFLICT,
    /** removes existing tags, e.g. bicycle=yes below a ban for all vehicles that it would lift.
     *  Not pre-selected, only removed on explicit confirmation */
    REMOVAL,
}

/** How sure the derivation of a proposal is */
enum class ProposalConfidence {
    /** from a curated rule of WAY_RULES for exactly this combination of signs */
    VERIFIED,
    /** the combination is not covered by a curated rule, the proposal is put together from
     *  reviewed parts (see TrafficSignUnverified.kt). Never pre-selected, only written if the user
     *  confirmed exactly this proposal */
    UNVERIFIED,
}

/** A group of changes that are only done together or not at all */
data class TagProposal(
    /** e.g. "path", "ban", "ban:forward", "remove:bicycle" */
    val id: String,
    val kind: ProposalKind,
    val family: ProposalFamily,
    /** null: both directions (or not directional) */
    val direction: TrafficSignDirection?,
    val changes: List<TrafficSignTagChange>,
    /** id of the proposal that has to be accepted for this one to make sense, if any: tags that
     *  would be lifted by a ban are only removed together with the ban */
    val dependsOn: String?,
    /** whether the way type (highway) is changed */
    val changesWayType: Boolean,
    val confidence: ProposalConfidence = ProposalConfidence.VERIFIED,
    /** what the proposal was derived from besides the changed tags: the signs (as tagged, in their
     *  order) and the existing tags that decided about it. Part of the [fingerprint] */
    val basis: String = "",
) {
    /** Describes exactly what this proposal does to which tags with which old and new values, from
     *  which signs, and how sure it is. A confirmation is only valid for the same fingerprint: if
     *  the signs, the tags or the values change after the user confirmed, the proposal is a
     *  different one and needs a new confirmation. */
    val fingerprint: String get() = changes.sortedBy { it.key }.joinToString("|") {
        when (it) {
            is TrafficSignTagChange.Set -> "S ${it.key}=${it.previousValue}>${it.value}"
            is TrafficSignTagChange.Remove -> "R ${it.key}=${it.previousValue}"
        }
    } + "|C ${confidence.name}|B $basis"

    val isPreselected: Boolean get() =
        confidence == ProposalConfidence.VERIFIED && kind == ProposalKind.NEW && family != ProposalFamily.ZONE
}

private val ZONE_KEYS = setOf("maxspeed", "zone:maxspeed")
private val PATH_GLOBAL_KEYS = setOf("highway", "segregated")
private val PATH_ACCESS_KEYS = setOf("foot", "bicycle")

private fun scopeOf(key: String): TrafficSignDirection? {
    val segments = key.split(':')
    return TrafficSignDirection.entries.firstOrNull { it.osmSuffix in segments.drop(1) }
}

private fun scopeId(direction: TrafficSignDirection?) = direction?.let { ":${it.osmSuffix}" }.orEmpty()

/** Groups the changes of the tags (not the ones of traffic_sign) into proposals.
 *  [familiesOf] tells which kinds of rules are at work for a direction (null: for both) */
internal fun buildProposals(
    changes: List<TrafficSignTagChange>,
    familiesOf: (TrafficSignDirection?) -> Set<ProposalFamily>,
    /** the basis (see [TagProposal.basis]) of a proposal for this direction (null: both) */
    basisOf: (TrafficSignDirection?) -> String = { "" },
): List<TagProposal> {
    val path = ArrayList<TrafficSignTagChange>()
    val zone = ArrayList<TrafficSignTagChange>()
    val banSets = LinkedHashMap<TrafficSignDirection?, MutableList<TrafficSignTagChange>>()
    val removals = ArrayList<Pair<TrafficSignDirection?, TrafficSignTagChange.Remove>>()

    for (change in changes) {
        val key = change.key
        if (key in TRAFFIC_SIGN_KEYS_FOR_PROPOSALS) continue
        val scope = scopeOf(key)
        val families = familiesOf(scope)
        val base = key.substringBefore(':')
        val isPath = key in PATH_GLOBAL_KEYS || key.startsWith("bicycle:signed") ||
            (ProposalFamily.PATH in families && base in PATH_ACCESS_KEYS) ||
            (families.isNotEmpty() && ProposalFamily.BAN !in families && ProposalFamily.ZONE !in families)
        when {
            ProposalFamily.ZONE in families && key in ZONE_KEYS -> zone.add(change)
            isPath -> path.add(change)
            change is TrafficSignTagChange.Set -> banSets.getOrPut(scope) { ArrayList() }.add(change)
            change is TrafficSignTagChange.Remove -> removals.add(scope to change)
        }
    }

    val result = ArrayList<TagProposal>()
    if (path.isNotEmpty()) {
        val kind = when {
            path.any { it is TrafficSignTagChange.Remove } -> ProposalKind.REMOVAL
            path.any { it is TrafficSignTagChange.Set && it.previousValue != null && it.key != "highway" } -> ProposalKind.CONFLICT
            else -> ProposalKind.NEW
        }
        result.add(TagProposal("path", kind, ProposalFamily.PATH, null, path, null, path.any { it.key == "highway" }, basis = basisOf(null)))
    }
    if (zone.isNotEmpty()) {
        val kind = if (zone.any { it is TrafficSignTagChange.Set && it.previousValue != null }) ProposalKind.CONFLICT else ProposalKind.NEW
        result.add(TagProposal("zone", kind, ProposalFamily.ZONE, null, zone, null, false, basis = basisOf(null)))
    }
    // Moving a general value to one direction (or the reverse) is a single edit.
    // Removing only the override can change access on the untouched side of the way.
    val setKeys = banSets.values.flatten().map { it.key.substringBefore(':') }.toSet()
    val moved = removals.filter { it.second.key.substringBefore(':') in setKeys }
    if (moved.isNotEmpty()) {
        val group = banSets.values.flatten() + moved.map { it.second }
        result.add(TagProposal("ban:directions", ProposalKind.CONFLICT, ProposalFamily.BAN, null,
            group, null, false, basis = basisOf(null)))
        for ((scope, removal) in removals - moved.toSet()) {
            result.add(TagProposal("remove:${removal.key}", ProposalKind.REMOVAL, ProposalFamily.BAN,
                scope, listOf(removal), "ban:directions", false, basis = basisOf(scope)))
        }
        return result
    }
    val banIds = HashMap<TrafficSignDirection?, String>()
    for ((scope, sets) in banSets) {
        val id = "ban" + scopeId(scope)
        banIds[scope] = id
        val kind = if (sets.any { it is TrafficSignTagChange.Set && it.previousValue != null }) ProposalKind.CONFLICT else ProposalKind.NEW
        result.add(TagProposal(id, kind, ProposalFamily.BAN, scope, sets, null, false, basis = basisOf(scope)))
    }
    for ((scope, removal) in removals) {
        result.add(TagProposal("remove:${removal.key}", ProposalKind.REMOVAL, ProposalFamily.BAN, scope, listOf(removal), banIds[scope], false, basis = basisOf(scope)))
    }
    return result
}

private val TRAFFIC_SIGN_KEYS_FOR_PROPOSALS = setOf("traffic_sign", "traffic_sign:forward", "traffic_sign:backward")

/** What of a [TrafficSignWayTagging] is done, given what the user confirmed */
class ConfirmedChanges(
    /** all changes that are written: the ones of traffic_sign, always, and the accepted proposals */
    val applied: List<TrafficSignTagChange>,
    /** proposals that are not done: declined, not confirmed (for the same fingerprint), or without
     *  the proposal they depend on */
    val skipped: List<TagProposal>,
    /** removals that are not done below a ban that is done: tags that still allow what the ban
     *  forbids. To be shown to the user */
    val remainingExceptions: List<TrafficSignTagChange.Remove>,
    /** ids of confirmed proposals that are not done because there is no such proposal (with this
     *  fingerprint) any more: the signs or the tags changed since the user confirmed */
    val outdated: List<String> = emptyList(),
)

/** [confirmed]: id → fingerprint of the proposals the user accepted. null: the default, that is
 *  exactly the verified proposals that only add tags ([TagProposal.isPreselected]). An unverified
 *  proposal is only ever done with an explicit confirmation */
fun TrafficSignWayTagging.confirmedChanges(confirmed: Map<String, String>? = null): ConfirmedChanges {
    val applied = ArrayList<TrafficSignTagChange>(signChanges)
    val appliedIds = HashSet<String>()
    // proposals are ordered so that the one they depend on comes first
    for (p in proposals) {
        val accepted = if (confirmed == null) p.isPreselected else confirmed[p.id] == p.fingerprint
        if (accepted && (p.dependsOn == null || p.dependsOn in appliedIds)) {
            appliedIds.add(p.id)
            applied.addAll(p.changes)
        }
    }
    val selected = proposals.filter { it.id in appliedIds }
    if (!consistentAccess(selected, applied)) {
        return ConfirmedChanges(signChanges, proposals, emptyList(), appliedIds.toList())
    }
    val skipped = proposals.filter { it.id !in appliedIds }
    val remaining = skipped.filter {
        it.confidence == ProposalConfidence.VERIFIED && it.kind == ProposalKind.REMOVAL &&
            it.family == ProposalFamily.BAN && (it.dependsOn == null || it.dependsOn in appliedIds)
    }
        .flatMap { it.changes.filterIsInstance<TrafficSignTagChange.Remove>() }
    val outdated = confirmed.orEmpty().filter { (id, fingerprint) -> proposals.none { it.id == id && it.fingerprint == fingerprint } }.keys.toList()
    return ConfirmedChanges(applied, skipped, remaining, outdated)
}

/** The changes written for the given confirmation */
internal fun TrafficSignWayTagging.applyConfirmed(tags: Tags, confirmed: Map<String, String>? = null): ConfirmedChanges {
    val result = confirmedChanges(confirmed)
    if (proposals.any { it.confidence == ProposalConfidence.UNVERIFIED && it !in result.skipped }) {
        tags.requireOriginalTags = true
    }
    for (change in result.applied) {
        when (change) {
            is TrafficSignTagChange.Set -> tags[change.key] = change.value
            is TrafficSignTagChange.Remove -> tags.remove(change.key)
        }
    }
    return result
}

/** The one way to write signs and confirmed proposals to a way, for quest and overlay alike:
 *  everything is derived again from [tags] as they are at the time of writing, and a proposal is
 *  only written if the user confirmed exactly this one (same id and fingerprint) */
fun TrafficSignWaySigns.applyTo(tags: Tags, confirmed: Map<String, String>?): ConfirmedChanges =
    deriveWayTags(tags).applyConfirmed(tags, confirmed)
