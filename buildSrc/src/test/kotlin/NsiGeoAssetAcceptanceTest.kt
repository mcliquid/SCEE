import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File
import java.util.regex.Pattern

/** Static checks on regenerated NSI-GEO assets (no osmfeatures runtime). */
class NsiGeoAssetAcceptanceTest {
    private val repo = File(System.getProperty("scee.project.root"))
    private val brands = repo.resolve("app/src/commonMain/composeResources/files/osmfeatures/brands")
    private val isoSubdivision = Pattern.compile("^[A-Z]{2}-[A-Z0-9]{1,3}$")

    @Test fun supplementalGeoJsonOnlyIsoSubdivisions() {
        val geo = repo.resolve("app/src/commonMain/composeResources/files/nsi-supplemental-regions.geojson").readText()
        val ids = Regex(""""id"\s*:\s*"([^"]+)"""").findAll(geo).map { it.groupValues[1] }.toList()
        assert(ids.isNotEmpty())
        val bad = ids.filter { !isoSubdivision.matcher(it).matches() }
        assertEquals(emptyList<String>(), bad)
    }

    @Test fun shardFilenamesAreIsoOrCountry() {
        val bad = brands.listFiles { f -> f.name.startsWith("nsi-") && f.name.endsWith(".json") }
            ?.map { it.name.removePrefix("nsi-").removeSuffix(".json") }
            ?.filter { it.length > 2 && !isoSubdivision.matcher(it).matches() }
            .orEmpty()
        assertEquals(emptyList<String>(), bad)
    }

    @Test fun aldiNordNotInCountryShard() {
        val de = brands.resolve("nsi-DE.json").readText()
        assertFalse(de.contains("aldinord-8532fd"))
    }
}