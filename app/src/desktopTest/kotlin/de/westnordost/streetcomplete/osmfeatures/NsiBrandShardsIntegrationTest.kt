package de.westnordost.streetcomplete.osmfeatures

import de.westnordost.osmfeatures.FeatureDictionary
import kotlinx.io.files.SystemFileSystem
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Loads the checked-in NSI brand shards (not mocks) through osmfeatures. */
class NsiBrandShardsIntegrationTest {
    private val osmFeaturesBase = run {
        val root = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
            .first { File(it, "app/src/commonMain/composeResources/files/osmfeatures/brands/nsi.json").isFile }
        File(root, "app/src/commonMain/composeResources/files/osmfeatures").path
    }
    private val dictionary = FeatureDictionary.create(
        fileSystem = SystemFileSystem,
        presetsBasePath = "$osmFeaturesBase/default",
        brandPresetsBasePath = "$osmFeaturesBase/brands",
    )

    @Test fun `German country shard resolves Deutsche Post operator by search`() {
        val id = "amenity/post_office/deutschepost-8c0db3"
        val feature = dictionary.getById(id, languages = listOf("de", null), country = "DE")
        assertNotNull(feature, "expected DE post operator from presets-DE.json")
        assertTrue(feature.isSearchable)
        assertEquals("Deutsche Post", feature.name)
        assertTrue(
            dictionary.getByTerm("Deutsche Post", languages = listOf("de", null), country = "DE", isSuggestion = true)
                .any { it.id == id },
            "editor brand search must surface the DE Deutsche Post entry",
        )
    }

    @Test fun `global shard contributes worldwide operator from presets json`() {
        val id = "man_made/surveillance/mcdonalds-ef9f33"
        val feature = dictionary.getById(id, languages = listOf(null), country = "de")
        assertNotNull(feature, "expected worldwide operator from presets.json global shard")
        assertTrue(feature.isSearchable)
        assertTrue(
            dictionary.getByTerm("McDonald", languages = listOf(null), country = "de", isSuggestion = true)
                .any { it.id == id },
            "editor brand search must surface the global-shard operator entry",
        )
    }

    @Test fun `dissolved Shopko stays in dictionary but is not searchable`() {
        val dissolvedId = "shop/department_store/shopko-592fe0"
        val feature = dictionary.getById(dissolvedId, languages = listOf(null), country = "US")
        assertNotNull(feature, "dissolved brands remain addressable by id")
        assertFalse(feature.isSearchable)
        val searchable = dictionary
            .getByTerm("Shopko", languages = listOf(null), country = "US", isSuggestion = true)
            .any { it.id == dissolvedId }
        assertFalse(searchable, "dissolved ids must not appear in brand search")
    }
}