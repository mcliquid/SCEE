package de.westnordost.streetcomplete.data.meta

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.util.countryboundaries.CountryBoundaries

/** ISO 3166-2 style codes osmfeatures 9 accepts as region (see upstream shard loader). */
internal val OSM_FEATURES_ISO_SUBDIVISION = Regex("^[A-Z]{2}-[A-Z0-9]{1,3}$")

/** Country/subregion code passed to osmfeatures for brand search. Uses [nsiRegionBoundaries] when
 *  the main JOSM boundaries lack NSI subdivisions (e.g. DE-HE) without changing quest country rules. */
fun featureDictionaryCountryCode(
    position: LatLon,
    mainBoundaries: CountryBoundaries,
    nsiRegionBoundaries: CountryBoundaries?,
): String {
    val mainPrimary = mainBoundaries.getIds(position).firstOrNull() ?: return "001"
    if (mainPrimary.contains('-')) return mainPrimary
    val mainCountry = mainPrimary.substringBefore('-')
    val nsiSubdivision = nsiRegionBoundaries?.getIds(position)?.firstOrNull { id ->
        OSM_FEATURES_ISO_SUBDIVISION.matches(id) &&
            id.substringBefore('-').equals(mainCountry, ignoreCase = true)
    }
    return nsiSubdivision ?: mainPrimary
}