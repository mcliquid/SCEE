package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChanges
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.data.osm.edits.update_tags.createChanges
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.osm.localized_name.LocalizedName
import de.westnordost.streetcomplete.osm.localized_name.parseLocalizedNames
import de.westnordost.streetcomplete.osm.places.isDisusedPlace
import de.westnordost.streetcomplete.osm.places.removePlaceRelatedTags
import de.westnordost.streetcomplete.osm.places.shouldReplacePlace

enum class PhotoTagReviewRowKind { New, Changed, ReplacingPrimary }

data class PhotoTagReviewRow(
    val id: String,
    val key: String,
    val oldValue: String?,
    val newValue: String,
    val kind: PhotoTagReviewRowKind,
    val uncertain: Boolean,
    val ticked: Boolean,
    val enabled: Boolean,
    val conflictGroup: String? = null,
)

data class PhotoTagReview(
    val rows: List<PhotoTagReviewRow>,
    val uncertainRows: List<PhotoTagReviewRow>,
    val removedByReplacement: List<String>,
    val unusableKeys: Set<String>,
    val result: Map<String, String>,
    val canSave: Boolean,
    val replacePlace: Boolean?,
)

fun photoTagRowId(key: String, old: String?, new: String) = "$key|${old.orEmpty()}|$new"

/** Applies review onto OSM tags: [reviewBase] scope removals, [result] additions and updates. */
fun mergePhotoTagReviewOnto(
    elementTags: Map<String, String>,
    reviewBase: Map<String, String>,
    result: Map<String, String>,
    dropKeys: Set<String> = emptySet(),
): Map<String, String> {
    val out = elementTags.toMutableMap()
    dropKeys.forEach { out.remove(it) }
    for (key in reviewBase.keys) {
        val value = result[key]
        if (value != null) out[key] = value else out.remove(key)
    }
    for ((key, value) in result) {
        if (key !in reviewBase) out[key] = value
    }
    return out.toSortedMap()
}

fun photoTagReviewTagChanges(
    elementTags: Map<String, String>,
    reviewBase: Map<String, String>,
    result: Map<String, String>,
): StringMapChanges = mergePhotoTagReviewOnto(elementTags, reviewBase, result).createChanges(elementTags).create()

/** A manually selected category replaces the photo category and its preset defaults. */
internal fun photoTagsAfterCategoryChange(
    draft: Map<String, String>,
    previousPreset: Map<String, String>,
): Map<String, String> = draft.filterNot { (key, value) ->
    val independent = key.startsWith("addr:") || key.startsWith("contact:") || key.startsWith("opening_hours") ||
        key in setOf("phone", "mobile", "fax", "email", "website")
    key.removePrefix("disused:") in PHOTO_TAG_PRIMARY_KEYS || (!independent && previousPreset[key] == value)
}

/** Tags from photo review that are not already reflected in the live form. */
fun photoTagPlacesExtraSummaryTags(
    formTags: Map<String, String>,
    draft: Map<String, String>,
    reviewBase: Map<String, String> = formTags,
): Map<String, String> = mergePhotoTagReviewRespectingForm(formTags, reviewBase, draft)
    .filter { (key, value) -> value.isNotBlank() && formTags[key] != value }

fun mergePhotoTagReviewRespectingForm(
    formTags: Map<String, String>,
    reviewBase: Map<String, String>,
    photoResult: Map<String, String>,
): Map<String, String> {
    val merged = mergePhotoTagReviewOnto(formTags, reviewBase, photoResult)
    val out = merged.toMutableMap()
    for ((key, value) in formTags) {
        if (reviewBase[key] != value) out[key] = value
    }
    return out.toSortedMap()
}

fun photoTagOsElementTagsStale(snapshot: Map<String, String>, current: Map<String, String>): Boolean =
    snapshot != current

/** Rebases a user-edited draft when OSM element tags changed underneath [snapshot]. */
fun rebasePhotoTagDraftAfterOsUpdate(
    snapshot: Map<String, String>,
    freshOs: Map<String, String>,
    draft: Map<String, String>,
): Map<String, String> {
    val out = freshOs.toMutableMap()
    for (key in snapshot.keys) {
        if (key !in draft) out.remove(key)
    }
    for ((key, value) in draft) {
        if (snapshot[key] != value) out[key] = value
    }
    return out.toSortedMap()
}

fun reviewPhotoTags(
    original: Map<String, String>,
    base: Map<String, String>,
    proposals: List<PhotoTagProposalRow>,
    replace: Boolean?,
    choices: Map<String, Boolean>,
    featureDictionary: FeatureDictionary,
    targetElement: Element? = null,
    recognizedBusiness: String = "",
    isNewPlace: Boolean = targetElement == null,
    countryCode: String? = null,
): PhotoTagReview {
    val unusable = proposals.filter { it.blockReason != null }.map { it.key }.toSet()
    val usable = proposals.filter { it.enabled && it.blockReason == null }
    val alternativesByKey = usable.groupBy { it.key }.filter { it.value.size > 1 }

    val replaceDecision = photoTagReplacePlaceDecision(
        replace, base, targetElement, usable, recognizedBusiness, featureDictionary, countryCode,
    )
    val questionPending = replaceDecision == null && targetElement != null

    val d3 = findD3ReplacingPrimary(usable, base, replaceDecision == true)

    val built = mutableListOf<PhotoTagReviewRow>()
    d3?.let { built += it.row.copy(ticked = choices[it.row.id] ?: false) }
    for (row in usable) {
        if (d3 != null && row.key == d3.oldPrimaryKey) continue
        if (d3 != null && row.key == d3.newPrimaryKey && row.value == d3.newValue) continue
        val old = base[row.key]
        if (old != null && photoTagValuesEqual(row.key, old, row.value)) continue
        val id = photoTagRowId(row.key, old, row.value)
        val contradictsEdit = original[row.key] != base[row.key]
        val uncertain = questionPending ||
            row.legibility != "clear" ||
            (row.basis != "observed" && row.key !in PHOTO_TAG_PRIMARY_KEYS) ||
            row.evidenceWarning || row.presetWarning || row.nsiDerived ||
            alternativesByKey.containsKey(row.key) ||
            contradictsEdit
        val kind = when {
            d3 != null && row.key == d3.newPrimaryKey -> PhotoTagReviewRowKind.ReplacingPrimary
            old == null -> PhotoTagReviewRowKind.New
            else -> PhotoTagReviewRowKind.Changed
        }
        val addrDiffers = photoTagRecognizedAddrDiffers(base, row.key, row.value)
        val defaultTick = !uncertain && !addrDiffers && defaultProposalTick(row, contradictsEdit) &&
            kind != PhotoTagReviewRowKind.ReplacingPrimary
        var ticked = choices[id] ?: defaultTick
        ticked = applyExclusiveAlternatives(ticked, row, alternativesByKey, choices, id, defaultTick, uncertain)
        built += PhotoTagReviewRow(
            id = id,
            key = row.key,
            oldValue = old?.takeIf { kind != PhotoTagReviewRowKind.New },
            newValue = row.value,
            kind = kind,
            uncertain = uncertain,
            ticked = ticked,
            enabled = true,
            conflictGroup = alternativesByKey[row.key]?.let { row.key },
        )
    }

    val certain = built.filter { !it.uncertain }
        .sortedWith(compareBy<PhotoTagReviewRow> { it.kind != PhotoTagReviewRowKind.Changed }.thenBy { it.key })
    val uncertainRows = built.filter { it.uncertain }
    val tickedRows = (certain + uncertainRows).filter { it.ticked }
    val start = if (replaceDecision == true) {
        val unchanged = usable.filter { it.key in PHOTO_TAG_PRIMARY_KEYS && base[it.key] == it.value }
        applyPlaceReplacementRemovals(original, base, tickedRows, unchanged.map { it.key })
    } else base
    val result = buildPhotoTagResult(start, tickedRows, d3, replaceDecision == true)
    val removed = if (replaceDecision == true) base.keys.filter { it !in result && !it.startsWith("addr:") }.sorted()
        else emptyList()
    val hasDiff = result.any { (k, v) -> original[k] != v }
    val hasCategory = photoTagResultHasCategory(result, featureDictionary, isNewPlace, base)
    val canSave = hasDiff && !questionPending && hasCategory

    return PhotoTagReview(
        rows = certain,
        uncertainRows = uncertainRows,
        removedByReplacement = removed,
        unusableKeys = unusable,
        result = result,
        canSave = canSave,
        replacePlace = replaceDecision,
    )
}

private data class D3Replacing(
    val row: PhotoTagReviewRow,
    val oldPrimaryKey: String,
    val newPrimaryKey: String,
    val newValue: String,
)

private fun findD3ReplacingPrimary(
    rows: List<PhotoTagProposalRow>,
    base: Map<String, String>,
    replaceSuccessor: Boolean,
): D3Replacing? {
    if (replaceSuccessor) return null
    val photoPrimaries = rows.filter { it.key in PHOTO_TAG_PRIMARY_KEYS }
    if (photoPrimaries.size != 1) return null
    val newRow = photoPrimaries.single()
    val oldKey = PHOTO_TAG_PRIMARY_KEYS.singleOrNull { base.containsKey(it) && it != newRow.key } ?: return null
    if (base.keys.count { it in PHOTO_TAG_PRIMARY_KEYS } != 1) return null
    return D3Replacing(
        row = PhotoTagReviewRow(
            id = photoTagRowId(newRow.key, base[oldKey], newRow.value),
            key = newRow.key,
            oldValue = "$oldKey=${base[oldKey]}",
            newValue = newRow.value,
            kind = PhotoTagReviewRowKind.ReplacingPrimary,
            uncertain = false,
            ticked = false,
            enabled = true,
        ),
        oldPrimaryKey = oldKey,
        newPrimaryKey = newRow.key,
        newValue = newRow.value,
    )
}

private fun photoTagRecognizedAddrDiffers(base: Map<String, String>, key: String, value: String): Boolean {
    if (!key.startsWith("addr:")) return false
    val existing = base[key] ?: return false
    return !photoTagValuesEqual(key, existing, value)
}

private fun defaultProposalTick(row: PhotoTagProposalRow, contradictsEdit: Boolean): Boolean =
    !contradictsEdit && !row.nsiDerived && !row.evidenceWarning && !row.presetWarning

private fun applyExclusiveAlternatives(
    ticked: Boolean,
    row: PhotoTagProposalRow,
    alternativesByKey: Map<String, List<PhotoTagProposalRow>>,
    choices: Map<String, Boolean>,
    id: String,
    defaultTick: Boolean,
    uncertain: Boolean,
): Boolean {
    val alts = alternativesByKey[row.key] ?: return ticked
    val anyChosen = alts.any { alt ->
        val aid = photoTagRowId(alt.key, alt.existingValue, alt.value)
        choices[aid] ?: (defaultTick && alt.id == row.id && !uncertain)
    }
    if (!ticked) return false
    val chosenId = alts.firstOrNull { alt ->
        val aid = photoTagRowId(alt.key, alt.existingValue, alt.value)
        (choices[aid] ?: (defaultTick && alt.id == row.id && !uncertain))
    }?.let { photoTagRowId(it.key, it.existingValue, it.value) }
    return chosenId == id && anyChosen
}

fun photoTagReplacePlaceDecision(
    replace: Boolean?,
    base: Map<String, String>,
    target: Element?,
    rows: List<PhotoTagProposalRow>,
    business: String,
    featureDictionary: FeatureDictionary? = null,
    countryCode: String? = null,
): Boolean? {
    if (replace != null) return replace
    val tags = target?.tags ?: return null
    if (target.isDisusedPlace() && rows.any { it.key in PHOTO_TAG_PRIMARY_KEYS }) return true
    val recName = rows.firstOrNull { it.key == "name" }?.value ?: business
    val recStreet = rows.firstOrNull { it.key == "addr:street" }?.value
    val recHn = rows.firstOrNull { it.key == "addr:housenumber" }?.value
    if (photoTagNamesDiffer(recName, tags["name"])) return null
    if (recStreet != null && recHn != null &&
        tags["addr:street"] != null && tags["addr:housenumber"] != null &&
        (!photoTagStreetEqual(recStreet, tags["addr:street"]) ||
            !photoTagHousenumberEqual(recHn, tags["addr:housenumber"]))
    ) return null
    if (tags["name"].isNullOrBlank()) {
        val recPrimary = rows.firstOrNull { it.key in PHOTO_TAG_PRIMARY_KEYS }
        if (recPrimary != null && tags[recPrimary.key] != recPrimary.value) return null
    }
    if (featureDictionary != null && countryCode != null) {
        val merged = base.toMutableMap()
        rows.forEach { merged[it.key] = it.value }
        val newFeature = photoTagFeatureFromTags(merged, featureDictionary) ?: return false
        val previousFeature = photoTagFeatureFromTags(tags, featureDictionary)
        val newNames = parseLocalizedNames(merged).orEmpty().ifEmpty {
            merged["name"]?.let { listOf(LocalizedName("", it)) }.orEmpty()
        }
        val previousNames = parseLocalizedNames(tags).orEmpty()
        when (shouldReplacePlace(target, newFeature, newNames, previousFeature, previousNames)) {
            true -> return null
            false -> return false
            null -> { }
        }
    }
    return false
}

private fun buildPhotoTagResult(
    base: Map<String, String>,
    ticked: List<PhotoTagReviewRow>,
    d3: D3Replacing?,
    replaceSuccessor: Boolean,
): Map<String, String> {
    val tags = StringMapChangesBuilder(base)
    val tickedPrimaryKeys = ticked.mapNotNull { row ->
        row.key.takeIf {
            it in PHOTO_TAG_PRIMARY_KEYS || it.removePrefix("disused:") in PHOTO_TAG_PRIMARY_KEYS
        }
    }.toSet()
    for (row in ticked) {
        if (row.kind == PhotoTagReviewRowKind.ReplacingPrimary && d3 != null) {
            tags.remove(d3.oldPrimaryKey)
            photoTagPrimaryGroupKeys(d3.oldPrimaryKey).forEach { tags.remove(it) }
        }
        tags[row.key] = row.newValue
        if (replaceSuccessor || row.kind == PhotoTagReviewRowKind.ReplacingPrimary) {
            if (row.key in PHOTO_TAG_PRIMARY_KEYS || row.key.removePrefix("disused:") in PHOTO_TAG_PRIMARY_KEYS) {
                photoTagPrimaryGroupKeys(row.key)
                    .filter { it != row.key && it !in tickedPrimaryKeys }
                    .forEach { tags.remove(it) }
            }
            if (row.key == "name") listOf("old_name").forEach { tags.remove(it) }
            if (row.key == "brand") listOf("not:brand", "nobrand").forEach { tags.remove(it) }
        }
    }
    return tags.entries.associate { it.key to it.value }.toSortedMap()
}

/** Keys treated as one primary slot (active / disused main category). */
private fun photoTagPrimaryGroupKeys(key: String): Set<String> = when (key) {
    in PHOTO_TAG_PRIMARY_KEYS -> PHOTO_TAG_PRIMARY_KEYS + PHOTO_TAG_PRIMARY_KEYS.map { "disused:$it" }
    else -> if (key.removePrefix("disused:") in PHOTO_TAG_PRIMARY_KEYS) {
        PHOTO_TAG_PRIMARY_KEYS + PHOTO_TAG_PRIMARY_KEYS.map { "disused:$it" }
    } else {
        emptySet()
    }
}

private fun applyPlaceReplacementRemovals(
    original: Map<String, String>,
    base: Map<String, String>,
    ticked: List<PhotoTagReviewRow>,
    unchanged: List<String>,
): Map<String, String> {
    val protectedKeys = buildSet {
        addAll(unchanged)
        for ((key, value) in base) {
            if (original[key] != value) add(key)
        }
        ticked.forEach { add(it.key) }
    }
    val builder = StringMapChangesBuilder(base)
    removePlaceRelatedTags(builder)
    val removed = builder.entries.associate { it.key to it.value }.toMutableMap()
    for (key in protectedKeys) {
        base[key]?.let { removed[key] = it }
    }
    return removed.toSortedMap()
}

internal fun photoTagFeatureFromTags(tags: Map<String, String>, dictionary: FeatureDictionary): de.westnordost.osmfeatures.Feature? {
    val main = PHOTO_TAG_PRIMARY_KEYS.firstOrNull { tags.containsKey(it) } ?: return null
    val slice = mapOf(main to tags[main]!!)
    return dictionary.byTags(slice).isSuggestion(false).find().firstOrNull()
        ?: dictionary.byTags(slice).isSuggestion(true).find().firstOrNull()
}

private fun photoTagResultHasCategory(
    result: Map<String, String>,
    featureDictionary: FeatureDictionary,
    isNewPlace: Boolean,
    base: Map<String, String>,
): Boolean {
    // Existing objects without a place category may still receive additional tags.
    if (!isNewPlace && result.isNotEmpty() && base.keys.none { it.removePrefix("disused:") in PHOTO_TAG_PRIMARY_KEYS }) {
        return true
    }
    if (result.keys.any { it in PHOTO_TAG_PRIMARY_KEYS }) return true
    return featureDictionary.byTags(result)
        .isSuggestion(false)
        .find()
        .any { f ->
            val t = f.addTags
            PHOTO_TAG_PRIMARY_KEYS.any { t.containsKey(it) } &&
                !t.keys.all { it.startsWith("addr:") || it == "building" }
        }
}