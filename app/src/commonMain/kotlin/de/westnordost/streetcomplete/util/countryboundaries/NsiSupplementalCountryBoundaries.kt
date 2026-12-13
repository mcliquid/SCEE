package de.westnordost.streetcomplete.util.countryboundaries

import de.westnordost.streetcomplete.data.osm.mapdata.BoundingBox
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon

/** [CountryBoundaries] adapter used only for NSI search region codes from [index]. */
class NsiSupplementalCountryBoundaries(
    private val index: NsiSupplementalRegionIndex,
) : CountryBoundaries {
    override fun isInAny(position: LatLon, countries: Countries): Boolean = false

    override fun getIds(position: LatLon): List<String> = index.getIds(position)

    override fun intersects(bbox: BoundingBox, countries: Countries): Boolean = false

    override fun getContainingIds(bbox: BoundingBox): Set<String> = emptySet()
}