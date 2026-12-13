package de.westnordost.streetcomplete.data.meta

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.util.countryboundaries.CountryBoundaries
import org.koin.compose.koinInject
import org.koin.core.qualifier.named

@Composable
fun rememberCountryInfo(position: LatLon): CountryInfo {
    val countryBoundaries: CountryBoundaries = koinInject()
    val countryInfos: CountryInfos = koinInject()
    val nsiRegionBoundaries: CountryBoundaries? = koinInject(named("NsiRegionBoundaries"))
    return remember(position) { countryInfos.get(countryBoundaries, position, nsiRegionBoundaries) }
}