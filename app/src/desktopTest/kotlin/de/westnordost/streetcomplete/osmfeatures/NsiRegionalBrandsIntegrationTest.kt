package de.westnordost.streetcomplete.osmfeatures

import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.data.meta.featureDictionaryCountryCode
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.util.countryboundaries.CountryBoundariesImpl
import de.westnordost.streetcomplete.util.countryboundaries.NsiSupplementalCountryBoundaries
import de.westnordost.streetcomplete.util.countryboundaries.NsiSupplementalRegionIndex
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class NsiRegionalBrandsIntegrationTest {
    private val repoRoot = run {
        System.getProperty("scee.project.root")?.let(::File)
            ?: generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
                .first { File(it, "app/build.gradle.kts").isFile }
    }

    private val osmFeaturesBase =
        repoRoot.resolve("app/src/commonMain/composeResources/files/osmfeatures").path

    private val mainBoundaries = run {
        val serPath = repoRoot.resolve("app/src/commonMain/composeResources/files/boundaries.ser").path
        SystemFileSystem.source(Path(serPath)).buffered().use {
            de.westnordost.countryboundaries.CountryBoundaries.deserializeFrom(it)
        }
    }

    private val nsiBoundaries = run {
        val geoJson = repoRoot.resolve("app/src/commonMain/composeResources/files/nsi-supplemental-regions.geojson").readText()
        NsiSupplementalCountryBoundaries(NsiSupplementalRegionIndex.fromGeoJson(geoJson))
    }

    private val main = CountryBoundariesImpl(mainBoundaries)
    private val nsi = nsiBoundaries

    private val dictionary = FeatureDictionary.create(
        fileSystem = SystemFileSystem,
        presetsBasePath = "$osmFeaturesBase/default",
        brandPresetsBasePath = "$osmFeaturesBase/brands",
    )

    private val frankfurt = LatLon(50.1109, 8.6821)
    private val mainz = LatLon(50.0, 8.2711)
    private val munich = LatLon(48.1351, 11.5820)
    private val sparkasseId = "amenity/bank/frankfurtersparkasse-9ffcae"
    private val aldiNordId = "shop/supermarket/aldinord-8532fd"

    @Test fun `Frankfurter Sparkasse appears in Frankfurt but not in Mainz`() {
        val countryFrankfurt = featureDictionaryCountryCode(frankfurt, main, nsi)
        val countryMainz = featureDictionaryCountryCode(mainz, main, nsi)
        assertEquals("DE-HE", countryFrankfurt.uppercase())
        assertEquals("DE-RP", countryMainz.uppercase())

        val frankfurtHits = dictionary.getByTerm(
            search = "Frankfurter Sparkasse",
            languages = listOf("de", null),
            country = countryFrankfurt,
            isSuggestion = true,
        )
        val matchingId = frankfurtHits.any { it.id == sparkasseId || it.id.contains("frankfurter", ignoreCase = true) }
        assertTrue(matchingId, "Frankfurt search must include Frankfurter Sparkasse (id $sparkasseId)")

        val mainzHits = dictionary.getByTerm(
            search = "Frankfurter Sparkasse",
            languages = listOf("de", null),
            country = countryMainz,
            isSuggestion = true,
        )
        assertFalse(
            mainzHits.any { it.id == sparkasseId || it.id.contains("frankfurtersparkasse", ignoreCase = true) },
            "Mainz search must not include Frankfurter Sparkasse",
        )
    }

    @Test fun `Aldi Nord not suggested in Munich after non-ISO exclude fix`() {
        assertEquals("DE-BY", featureDictionaryCountryCode(munich, main, nsi).uppercase())
        val hits = dictionary.getByTerm(
            search = "Aldi Nord",
            languages = listOf("de", null),
            country = featureDictionaryCountryCode(munich, main, nsi),
            isSuggestion = true,
        )
        assertFalse(hits.any { it.id == aldiNordId }, "Aldi Nord must not appear in Bavaria")
    }

    @Test fun `GB-ENG remains via main boundaries`() {
        val london = LatLon(51.5072, -0.1276)
        assertNotNull(main.getIds(london).firstOrNull { it == "GB-ENG" })
        assertEquals("GB-ENG", featureDictionaryCountryCode(london, main, nsi))
    }
}