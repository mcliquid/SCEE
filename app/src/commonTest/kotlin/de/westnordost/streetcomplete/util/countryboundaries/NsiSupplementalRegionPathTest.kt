package de.westnordost.streetcomplete.util.countryboundaries

import de.westnordost.countryboundaries.CountryBoundaries as LibCountryBoundaries
import de.westnordost.streetcomplete.data.meta.featureDictionaryCountryCode
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Bundled boundaries.ser + supplemental GeoJSON → [featureDictionaryCountryCode]. */
class NsiSupplementalRegionPathTest {
    private val repoRoot: File = System.getProperty("scee.project.root")?.let(::File)
        ?: generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
            .first { File(it, "app/build.gradle.kts").isFile }

    private val mainBoundaries: CountryBoundaries by lazy {
        val serPath = repoRoot.resolve("app/src/commonMain/composeResources/files/boundaries.ser").path
        CountryBoundariesImpl(
            SystemFileSystem.source(Path(serPath)).buffered().use { LibCountryBoundaries.deserializeFrom(it) },
        )
    }

    private val supplementalBoundaries: CountryBoundaries by lazy {
        NsiSupplementalCountryBoundaries(
            NsiSupplementalRegionIndex.fromGeoJson(geoJsonFile().readText()),
        )
    }

    @Test fun frankfurt_mainz_leipzig_london() {
        assertEquals("DE-HE", featureDictionaryCountryCode(LatLon(50.1109, 8.6821), mainBoundaries, supplementalBoundaries))
        assertEquals("DE-RP", featureDictionaryCountryCode(LatLon(50.0, 8.2711), mainBoundaries, supplementalBoundaries))
        assertEquals("DE-SN", featureDictionaryCountryCode(LatLon(51.3397, 12.3731), mainBoundaries, supplementalBoundaries))
        assertEquals("GB-ENG", featureDictionaryCountryCode(LatLon(51.5072, -0.1276), mainBoundaries, supplementalBoundaries))
    }

    @Test fun bremen_not_in_de_ni_hole() {
        val bremen = LatLon(53.0758, 8.8072)
        assertEquals("DE-HB", featureDictionaryCountryCode(bremen, mainBoundaries, supplementalBoundaries))
        assertFalse(supplementalBoundaries.getIds(bremen).contains("DE-NI"))
    }

    @Test fun missing_supplemental_falls_back_to_country_only() {
        assertEquals("DE", featureDictionaryCountryCode(LatLon(50.1109, 8.6821), mainBoundaries, null))
    }

    private fun geoJsonFile() =
        repoRoot.resolve("app/src/commonMain/composeResources/files/nsi-supplemental-regions.geojson")
}