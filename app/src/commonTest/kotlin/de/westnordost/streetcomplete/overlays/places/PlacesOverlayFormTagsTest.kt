package de.westnordost.streetcomplete.overlays.places

import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.osm.localized_name.LocalizedName
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals

class PlacesOverlayFormTagsTest {
    private val featureDictionary = FeatureDictionary.create(
        fileSystem = SystemFileSystem,
        presetsBasePath = "src/commonMain/composeResources/files/osmfeatures/default",
        brandPresetsBasePath = "src/commonMain/composeResources/files/osmfeatures/brands",
    )

    @Test fun manualCategoryAndNameMatchOkPath() {
        val cafe = featureDictionary.byTags(mapOf("amenity" to "cafe")).find().first()
        val tags = placesOverlayFormTags(
            elementTags = emptyMap(),
            selectedFeature = cafe,
            originalFeature = null,
            localizedNames = listOf(LocalizedName("", "Corner Cafe")),
            isNoName = false,
        )
        assertEquals("cafe", tags["amenity"])
        assertEquals("Corner Cafe", tags["name"])
    }
}