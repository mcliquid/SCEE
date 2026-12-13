import de.westnordost.countryboundaries.CountryBoundaries
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

/** Real bundled assets; mirrors app [featureDictionaryCountryCode] + supplemental index (keep in sync). */
class NsiGeoRuntimeAcceptanceTest {
    private val repo = File(System.getProperty("scee.project.root"))

    private val mainBoundaries: CountryBoundaries by lazy {
        val serPath = repo.resolve("app/src/commonMain/composeResources/files/boundaries.ser").path
        SystemFileSystem.source(Path(serPath)).buffered().use { CountryBoundaries.deserializeFrom(it) }
    }

    private val supplementalIndex: SupplementalRegionIndex by lazy {
        val geoJson = repo.resolve("app/src/commonMain/composeResources/files/nsi-supplemental-regions.geojson").readText()
        SupplementalRegionIndex.fromGeoJson(geoJson)
    }

    @Test fun frankfurt_mainz_leipzig_london() {
        assertEquals("DE-HE", code(50.1109, 8.6821))
        assertEquals("DE-RP", code(50.0, 8.2711))
        assertEquals("DE-SN", code(51.3397, 12.3731))
        assertEquals("GB-ENG", code(51.5072, -0.1276))
    }

    @Test fun bremen_not_in_de_ni_hole() {
        val lat = 53.0758
        val lon = 8.8072
        assertEquals("DE-HB", code(lat, lon))
        assertFalse(supplementalIndex.getIds(lat, lon).contains("DE-NI"))
    }

    private fun code(lat: Double, lon: Double): String {
        val mainPrimary = mainBoundaries.getIds(lon, lat).firstOrNull() ?: return "001"
        if (mainPrimary.contains('-')) return mainPrimary
        val mainCountry = mainPrimary.substringBefore('-')
        val nsiSubdivision = supplementalIndex.getIds(lat, lon).firstOrNull { id ->
            OSM_FEATURES_ISO_SUBDIVISION.matches(id) &&
                id.substringBefore('-').equals(mainCountry, ignoreCase = true)
        }
        return nsiSubdivision ?: mainPrimary
    }

    companion object {
        private val OSM_FEATURES_ISO_SUBDIVISION = Regex("^[A-Z]{2}-[A-Z0-9]{1,3}$")
    }
}