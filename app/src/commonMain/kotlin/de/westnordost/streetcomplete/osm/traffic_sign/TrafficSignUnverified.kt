package de.westnordost.streetcomplete.osm.traffic_sign

import de.westnordost.streetcomplete.osm.ALL_ROADS

/* Unverified proposals: tags for a combination of signs that has no curated rule in WAY_RULES, put
 * together from parts whose meaning is documented. Only one narrow kind of combination:
 *
 *   a ban (DE:250 or DE:260) + at most one additional sign that names the kind of traffic that is
 *   still allowed + at least one additional sign that allows a vehicle type
 *
 * e.g. DE:260,1026-36,1022-11 -> motor_vehicle=agricultural + mofa=yes
 *
 * Corrections and removals require explicit confirmation. No conditional or lane edits. The
 * lists below are fixed in code: an update of the catalogues never adds anything. Their tagging
 * (checked 2026-12) follows
 * - https://wiki.openstreetmap.org/wiki/DE:Verkehrszeichen_in_Deutschland (Zusatzzeichen 1020-30,
 *   1022-10, 1022-11, 1022-12, 1024-10, 1026-30, 1026-35 to 1026-38 "in Kombination mit Zeichen
 *   250/260")
 * - https://wiki.openstreetmap.org/wiki/DE:Tag:traffic_sign%3DDE:250 and ...%3DDE:260
 * - https://wiki.openstreetmap.org/wiki/Key:access (hierarchy: mofa, moped and motorcycle are
 *   siblings below motor_vehicle; motorcar too; taxi below psv below motor_vehicle)
 * Left out because the tag does not clearly match the sign: 1024-12 (hgv, but the sign also allows
 * tractors), 1024-14 and 1026-32 (bus/psv), 1026-33/34 (emergency), 1022-13/16, 1024-17, 1026-39,
 * "Kleinkrafträder frei" (not an official sign).
 *
 * CLASSIFICATION: highway=path -> highway=track, as a proposal of its own that the mapper has to
 * check on site, only
 * - for a ban whose additional sign allows agricultural and/or forestry traffic (1026-36, 1026-37,
 *   1026-38): https://wiki.openstreetmap.org/wiki/DE:Tag:highway%3Dtrack names a ban 250/260 with
 *   such a sign as an indication of a track ("Wirtschaftsweg hauptsächlich für die Land- oder
 *   Forstwirtschaft"), "Anlieger frei" as one of highway=service; not from 250/260 alone
 * - for highway=path exactly, never for other values
 * - with the same signs in both directions, both surveyed: highway is a property of the whole way
 * - areas and narrow paths excluded. Designations are reviewed, never cleared by classification.
 * Access is derived independently, including for a path.
 *
 * REMOVALS: on highway=path or highway=track with such a ban, foot/bicycle/horse=designated and
 * segregated=* may be outdated (the signs do not tell, a missing sign is no proof that a designation
 * was lifted). Each
 * is a proposal of its own to remove it, never selected in advance, independent of the
 * classification. Only if the signs are the same in both directions: like highway, these are
 * properties of the whole way. segregated=* only means something for a way designated for foot and
 * bicycle traffic: removing one of these designations is only done together with segregated=*. */

/** main sign -> key of the ban */
private val BAN_KEYS = mapOf("250" to "vehicle", "260" to "motor_vehicle")

/** additional signs that name the traffic that is still allowed: the value of the ban */
private val VALUE_EXCEPTIONS = mapOf(
    "1020-30" to "destination",
    "1026-35" to "delivery",
    "1026-36" to "agricultural",
    "1026-37" to "forestry",
    "1026-38" to "agricultural;forestry",
)

/** additional signs that allow vehicle types (each of them tagged on its own, see 1022-12 in the
 *  wiki), only for types that the ban forbids */
private val MOTOR_VEHICLE_EXCEPTIONS = mapOf(
    "1022-11" to listOf("mofa" to "yes"),
    "1022-12" to listOf("motorcycle" to "yes", "moped" to "yes", "mofa" to "yes"),
    "1024-10" to listOf("motorcar" to "yes"),
    "1026-30" to listOf("taxi" to "yes"),
)
private val TYPE_EXCEPTIONS = mapOf(
    "250" to MOTOR_VEHICLE_EXCEPTIONS + ("1022-10" to listOf("bicycle" to "yes")),
    "260" to MOTOR_VEHICLE_EXCEPTIONS,
)

/** A ban with its exceptions, independent of the order of the additional signs */
internal data class UnverifiedBan(
    val key: String,
    val value: String,
    /** additional sign -> tags it allows, sorted by sign */
    val exceptions: Map<String, List<Pair<String, String>>>,
) {
    val exceptionKeys: Set<String> get() = exceptions.values.flatten().map { it.first }.toSet()

    /** whether the signs are an indication of a track, see CLASSIFICATION at the top */
    val indicatesTrack: Boolean get() = value in TRACK_VALUES
}

/** values of the ban (from 1026-36, 1026-37, 1026-38) that indicate a track */
private val TRACK_VALUES = setOf("agricultural", "forestry", "agricultural;forestry")

internal const val CLASSIFICATION_ID = "unverified:highway"

/** id of the proposal to remove [key], see REMOVALS at the top */
internal fun removalId(key: String) = "unverified:remove:$key"

/** highway values on which outdated foot/cycle designations may be offered for removal */
private val REMOVAL_HIGHWAYS = setOf("path", "track")

/** Tags on [REMOVAL_HIGHWAYS] that the ban does not speak about, but that may be outdated if a way
 *  signed as foot/cycle way now has a ban for motor vehicles (e.g. DE:240 replaced by DE:260 with
 *  additional signs): only removed if the mapper selects it, see REMOVALS */
private fun removableDesignations(tags: Map<String, String>): List<Pair<String, String>> =
    listOf("segregated", "foot", "bicycle", "horse").mapNotNull { key ->
        val value = tags[key] ?: return@mapNotNull null
        if (key == "segregated" || value == "designated") key to value else null
    }

/** The tags of a highway=path that speak against proposing it to be a track (see CLASSIFICATION),
 *  empty if there are none */
private fun notATrackBecauseOf(view: Map<String, String>): List<TrafficSignTagConflict> {
    val result = ArrayList<TrafficSignTagConflict>()
    fun add(key: String) { view[key]?.let { result.add(TrafficSignTagConflict(key, it, TrafficSignTagConflict.Reason.CONTRADICTS_SIGN)) } }
    if (view["area"] == "yes") add("area")
    val width = view["width"]?.trim()?.removeSuffix("m")?.trim()?.toDoubleOrNull()
    if (width != null && width < 2.0) add("width")
    return result
}

private fun contextOf(view: Map<String, String>): String =
    view.entries.sortedBy { it.key }.joinToString("") { (k, v) -> "${k.length}:$k${v.length}:$v" }

/** The ban these signs stand for if they are exactly of the kind described above, otherwise null */
internal fun TrafficSignValue.unverifiedBan(): UnverifiedBan? {
    if (isUnparseable || country != "DE") return null
    if (parts.any { !it.isRecognized || it.isNamedValue || it.value != null || it.isMissingValue || it.hasUnexpectedValue }) return null
    val group = groups.singleOrNull() ?: return null
    val main = group.main ?: return null
    val key = BAN_KEYS[main.text] ?: return null
    val types = TYPE_EXCEPTIONS.getValue(main.text)
    val modifiers = group.modifiers.map { it.text }
    if (group.modifiers.any { it.kind != TrafficSignKind.EXCEPTION_MODIFIER }) return null
    if (modifiers.toSet().size != modifiers.size) return null
    val valueSigns = modifiers.filter { it in VALUE_EXCEPTIONS }
    val typeSigns = modifiers.filter { it in types }
    // any other additional sign (unknown, conditions, contradicting ones like 1012-32): nothing
    if (valueSigns.size + typeSigns.size != modifiers.size) return null
    if (valueSigns.size > 1 || typeSigns.isEmpty()) return null
    return UnverifiedBan(
        key = key,
        value = valueSigns.singleOrNull()?.let { VALUE_EXCEPTIONS.getValue(it) } ?: "no",
        exceptions = typeSigns.sorted().associateWith { types.getValue(it) },
    )
}

internal class UnverifiedResult(
    val proposals: List<TagProposal>,
    val blockedBy: List<TrafficSignTagConflict>,
    /** tags because of which highway=path is not proposed to be a track although the signs would be
     *  an indication of one (see CLASSIFICATION) */
    val classificationBlockedBy: List<TrafficSignTagConflict> = emptyList(),
    /** the same, because the signs are not the same in both directions or not surveyed in both */
    val classificationNeedsBothDirections: Boolean = false,
)

/** What is missing in the tags of one direction. [ban] is null if the ban is already tagged so */
private data class Missing(
    val ban: Pair<String, String>?,
    val exceptions: Map<String, List<Pair<String, String>>>,
    val removals: List<TrafficSignTagConflict>,
)

/** Reuse the curated rule's explicit conflict decisions. A missing key in a derived map
 *  is never sufficient evidence for deletion. */
private fun UnverifiedBan.missingIn(view: Map<String, String>, blocked: MutableList<TrafficSignTagConflict>): Missing? {
    val highway = view["highway"] ?: return null
    if ((highway !in ALL_ROADS && highway != "path") ||
        highway in setOf("motorway", "motorway_link", "pedestrian", "busway") ||
        view["motorroad"] == "yes" || view["junction"] in setOf("roundabout", "circular")) {
        blocked.add(TrafficSignTagConflict("highway", highway, TrafficSignTagConflict.Reason.ACCESS_IMPLIED_BY_HIGHWAY))
        return null
    }
    val parents = if (key == "vehicle") setOf("access") else setOf("access", "vehicle")
    val children = if (key == "vehicle") VEHICLE_TYPES else MOTOR_VEHICLE_TYPES
    for ((k, v) in view) {
        val unclear = when {
            k.substringBefore(':') == "oneway" -> v !in setOf("no", "false", "0")
            k == key -> v !in VALUE_EXCEPTIONS.values && v !in setOf("yes", "no", "private", "permissive")
            k in parents -> v != "yes"
            k in exceptionKeys -> v !in setOf("yes", "no", "private", "destination", "delivery", "agricultural", "forestry", "permissive", "designated")
            k in ACCESS_USE_CATEGORIES && v == "yes" && k in value.split(';') -> false
            k in children && v == "yes" -> false // checked by AccessBanRule below
            k in children || k in ACCESS_USE_CATEGORIES -> value != "no" && v != value
            k.substringBefore(':') in setOf("small_electric_vehicle", "electric_scooter", "double_tracked_motor_vehicle") -> true
            else -> false
        }
        if (unclear) {
            val reason = if (k in parents) TrafficSignTagConflict.Reason.MORE_RESTRICTIVE_GENERAL_ACCESS
                else TrafficSignTagConflict.Reason.UNCLEAR_ACCESS
            blocked.add(TrafficSignTagConflict(k, v, reason))
        }
    }
    if (blocked.isNotEmpty()) return null
    val reasons = ArrayList<TrafficSignNotDerived>()
    val derived = AccessBanRule(key, value.takeIf { it != "no" }, allowedKeys = exceptionKeys).derive(view, null, reasons)
    if (derived == null) {
        for (reason in reasons) for (k in reason.detail.orEmpty().split(',')) {
            view[k]?.let { blocked.add(TrafficSignTagConflict(k, it, TrafficSignTagConflict.Reason.UNCLEAR_ACCESS)) }
        }
        return null
    }
    blocked.addAll(derived.unresolved)
    val removals = derived.resolved.filter { it.key != key }
    // Only a plain, more specific yes that bypasses this ban can inherit it instead.
    // Other permissions may encode a separate purpose or designation.
    blocked.addAll(removals.filterNot { it.key in children && it.value == "yes" &&
        it.reason == TrafficSignTagConflict.Reason.CONTRADICTS_SIGN })
    if (blocked.isNotEmpty()) return null
    val ban = (key to value).takeUnless { view[key] == value }
    val missing = exceptions.mapValues { (_, tags) -> tags.filter { (k, v) -> view[k] != v && view[k] != "designated" } }.filterValues { it.isNotEmpty() }
    if (ban == null && missing.isEmpty() && removals.isEmpty()) return null
    return Missing(ban, missing, removals)
}

/** The unverified proposals for the signs of both directions, see top of file. Only for directions
 *  whose signs have no curated rule. If the ban is not tagged yet, it is one proposal together with
 *  all exceptions that the signs show: a ban without them would forbid what is signed as allowed,
 *  an exception without the ban would allow something that nothing forbids. If the ban is already
 *  tagged, each missing exception is a proposal of its own. */
internal fun deriveUnverified(
    signs: TrafficSignWaySigns,
    original: Map<String, String>,
    views: Map<TrafficSignDirection, Map<String, String>>,
    hasVerifiedRule: (TrafficSignDirection) -> Boolean,
    /** keys changed by verified proposals: never touched here as well */
    verifiedKeys: Set<String>,
    signValueOf: (TrafficSignDirection) -> String?,
): UnverifiedResult {
    val blocked = ArrayList<TrafficSignTagConflict>()
    val missing = LinkedHashMap<TrafficSignDirection, Missing>()
    var trackIndicated = false
    for (dir in TrafficSignDirection.entries) {
        val value = signs[dir] ?: continue
        if (value.isNone || hasVerifiedRule(dir)) continue
        val ban = value.unverifiedBan() ?: continue
        val view = views.getValue(dir)
        if (ban.indicatesTrack && view["highway"] == "path") trackIndicated = true
        val dirBlocked = ArrayList<TrafficSignTagConflict>()
        ban.missingIn(view, dirBlocked)?.let { missing[dir] = it }
        blocked.addAll(dirBlocked.map { it.copy(direction = dir) })
    }
    if (missing.isEmpty() && blocked.isEmpty() && !trackIndicated && original["highway"] != "path") return UnverifiedResult(emptyList(), emptyList())
    val classificationBlocked = if (trackIndicated) notATrackBecauseOf(original) else emptyList()
    val both = signs.isSameInBothDirections && views.values.distinct().size == 1
    val needsBothDirections = trackIndicated && classificationBlocked.isEmpty() && !both
    // A conflicting plain access value does not determine the physical class.
    // Avoid changing implicit access around conditional, lane or one-way restrictions.
    val complexAccess = trackIndicated && original.keys.any { key ->
        key.split(':').drop(1).any { it == "conditional" || it == "lanes" } ||
            (key.substringBefore(':') == "oneway" && original[key] !in setOf("no", "false", "0"))
    }
    val classifyWay = trackIndicated && both && classificationBlocked.isEmpty() && !complexAccess &&
        blocked.none { it.reason == TrafficSignTagConflict.Reason.ACCESS_IMPLIED_BY_HIGHWAY }
    // the same in both directions: tagged without direction
    val scopes: Map<TrafficSignDirection?, Missing> =
        if (missing.size == 2 && missing.values.distinct().size == 1 && both) {
            mapOf(null to missing.values.first())
        } else {
            missing.entries.associate { (dir, m) -> dir as TrafficSignDirection? to m }
        }

    val proposals = ArrayList<TagProposal>()
    if (classifyWay) {
        proposals.add(TagProposal(
            id = CLASSIFICATION_ID,
            kind = ProposalKind.CONFLICT,
            family = ProposalFamily.PATH,
            direction = null,
            changes = listOf(TrafficSignTagChange.Set("highway", "track", original["highway"])),
            dependsOn = null,
            changesWayType = true,
            confidence = ProposalConfidence.UNVERIFIED,
            basis = "F=${signValueOf(TrafficSignDirection.FORWARD)};B=${signValueOf(TrafficSignDirection.BACKWARD)}" +
                "|T ${contextOf(original)}",
        ))
    }
    for ((scope, m) in scopes) {
        val suffix = scope?.let { ":${it.osmSuffix}" }.orEmpty()
        fun set(key: String, value: String) = TrafficSignTagChange.Set(key + suffix, value, original[key + suffix])
        val basis = when (scope) {
            null -> "F=${signValueOf(TrafficSignDirection.FORWARD)};B=${signValueOf(TrafficSignDirection.BACKWARD)}"
            TrafficSignDirection.FORWARD -> "F=${signValueOf(scope)}"
            TrafficSignDirection.BACKWARD -> "B=${signValueOf(scope)}"
        } + "|U ${contextOf(original)}"
        // (key, value) of each group; a key that several signs allow is in the first group only
        val groups = ArrayList<Pair<String, List<Pair<String, String>>>>()
        if (m.ban != null || m.removals.isNotEmpty()) {
            groups.add("ban" to (listOfNotNull(m.ban) + m.exceptions.values.flatten()).distinctBy { it.first })
        } else {
            val seen = HashSet<String>()
            // Keep 1022-12 together even when 1022-11 also allows mofa.
            for ((sign, tags) in m.exceptions.entries.sortedByDescending { it.value.size }) {
                val newTags = tags.filter { seen.add(it.first) }
                if (newTags.isNotEmpty()) groups.add(sign to newTags)
            }
        }
        for ((name, tags) in groups) {
            val sets = tags.map { (k, v) -> set(k, v) }
            // Never remove a general permission on behalf of only one direction or
            // overwrite a directional override. It can describe a separate restriction.
            val unsafe = m.removals.filter { removal ->
                scope != null || original[removal.key] != removal.value ||
                    TrafficSignDirection.entries.any { "${removal.key}:${it.osmSuffix}" in original }
            }.map { it.key } +
                tags.flatMap { (key, _) ->
                    if (scope == null) TrafficSignDirection.entries.map { "$key:${it.osmSuffix}" }
                    else listOf(key, key + suffix)
                }.filter { it in original }
            if (unsafe.isNotEmpty()) {
                for (key in unsafe) blocked.add(TrafficSignTagConflict(
                    key, original[key] ?: views.getValue(scope ?: TrafficSignDirection.FORWARD).getValue(key),
                    TrafficSignTagConflict.Reason.DIFFERS_BY_DIRECTION, scope
                ))
                continue
            }
            val changes = sets + m.removals.map { TrafficSignTagChange.Remove(it.key, it.value) }
            if (changes.any { it.key in verifiedKeys }) continue
            val kind = when {
                sets.isEmpty() -> ProposalKind.REMOVAL
                m.removals.isNotEmpty() || sets.any { it.previousValue != null } -> ProposalKind.CONFLICT
                else -> ProposalKind.NEW
            }
            proposals.add(TagProposal(
                id = "unverified:$name$suffix",
                kind = kind,
                family = ProposalFamily.BAN,
                direction = scope,
                changes = changes,
                dependsOn = null,
                changesWayType = false,
                confidence = ProposalConfidence.UNVERIFIED,
                basis = basis,
            ))
        }
    }
    fun merged(list: List<TrafficSignTagConflict>) = list.groupBy { Triple(it.key, it.value, it.reason) }.map { (_, l) ->
        if (l.size > 1) l.first().copy(direction = null) else l.single()
    }
    val blockedMerged = merged(blocked)
    val bothBans = TrafficSignDirection.entries.all { dir ->
        signs[dir]?.let { !it.isNone && !hasVerifiedRule(dir) && it.unverifiedBan() != null } == true
    }
    if (original["highway"] in REMOVAL_HIGHWAYS && bothBans && signs.isSameInBothDirections) {
        val removable = removableDesignations(original).filter { (key, _) ->
            key !in verifiedKeys && blockedMerged.none { it.key == key } &&
                // a directional value next to it: not clear what is outdated
                TrafficSignDirection.entries.none { "$key:${it.osmSuffix}" in original }
        }
        val hasSegregated = removable.any { it.first == "segregated" }
        // segregated first: the designations of foot and bicycle depend on it
        for ((key, value) in removable) {
            proposals.add(TagProposal(
                id = removalId(key),
                kind = ProposalKind.REMOVAL,
                family = ProposalFamily.PATH,
                direction = null,
                changes = listOf(TrafficSignTagChange.Remove(key, value)),
                dependsOn = if (hasSegregated && key in setOf("foot", "bicycle")) removalId("segregated") else null,
                changesWayType = false,
                confidence = ProposalConfidence.UNVERIFIED,
                basis = "F=${signValueOf(TrafficSignDirection.FORWARD)};B=${signValueOf(TrafficSignDirection.BACKWARD)}" +
                    "|D ${contextOf(original)}",
            ))
        }
    }
    return UnverifiedResult(
        proposals, blockedMerged,
        classificationBlockedBy = merged(classificationBlocked),
        classificationNeedsBothDirections = needsBothDirections,
    )
}

/** Recheck the selected groups against the resulting directional access, including edits
 *  by verified rules on the other side. Independent exemptions may remain unchecked
 *  only when their ban was already in place. */
internal fun TrafficSignWayTagging.consistentAccess(selected: List<TagProposal>, changes: List<TrafficSignTagChange>): Boolean {
    val access = selected.filter { it.confidence == ProposalConfidence.UNVERIFIED && it.family == ProposalFamily.BAN }
    if (access.isEmpty()) return true
    val result = sourceTags.toMutableMap()
    for (change in changes) when (change) {
        is TrafficSignTagChange.Set -> result[change.key] = change.value
        is TrafficSignTagChange.Remove -> result.remove(change.key)
    }
    for (dir in TrafficSignDirection.entries) {
        val groups = access.filter { it.direction == null || it.direction == dir }
        if (groups.isEmpty()) continue
        val ban = sourceSigns?.get(dir)?.unverifiedBan() ?: return false
        val blocked = ArrayList<TrafficSignTagConflict>()
        val remaining = ban.missingIn(directionalView(result, dir), blocked)
        if (blocked.isNotEmpty() || remaining?.ban != null || !remaining?.removals.isNullOrEmpty()) return false
        if (remaining != null && directionalView(sourceTags, dir)[ban.key] != ban.value) return false
    }
    return true
}
