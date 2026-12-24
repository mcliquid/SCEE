package de.westnordost.streetcomplete.quests.fee

import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.data.osm.geometry.ElementPointGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AddGeneralFeeTest {

    private lateinit var questType: AddGeneralFee

    @BeforeTest fun setUp() {
        Prefs.preferences = inMemoryPrefs()
        questType = AddGeneralFee()
    }

    @Test fun `compressed air station without fee is eligible`() {
        assertTrue(
            questType.isApplicableTo(
                node(tags = mapOf("amenity" to "compressed_air"))
            ) == true
        )
    }

    @Test fun `compressed air with fee tag is not eligible`() {
        assertFalse(
            questType.isApplicableTo(
                node(tags = mapOf("amenity" to "compressed_air", "fee" to "no"))
            ) == true
        )
    }

    @Test fun `fuel station with compressed air tag is not eligible for general fee quest`() {
        assertFalse(
            questType.isApplicableTo(
                node(tags = mapOf("amenity" to "fuel", "compressed_air" to "yes"))
            ) == true
        )
    }

    @Test fun `private compressed air is excluded`() {
        assertFalse(
            questType.isApplicableTo(
                node(tags = mapOf("amenity" to "compressed_air", "access" to "private"))
            ) == true
        )
    }

    @Test fun `vacuum cleaner without fee stays eligible`() {
        assertTrue(
            questType.isApplicableTo(
                node(tags = mapOf("amenity" to "vacuum_cleaner"))
            ) == true
        )
    }

    @Test fun `answer no sets fee`() {
        val tags = StringMapChangesBuilder(mapOf("amenity" to "compressed_air"))
        questType.applyAnswerTo(FeeAnswer.NO, tags, ElementPointGeometry(LatLon(0.0, 0.0)), 0)
        assertEquals("no", tags["fee"])
    }

    @Test fun `answer yes sets fee`() {
        val tags = StringMapChangesBuilder(mapOf("amenity" to "compressed_air"))
        questType.applyAnswerTo(FeeAnswer.YES, tags, ElementPointGeometry(LatLon(0.0, 0.0)), 0)
        assertEquals("yes", tags["fee"])
    }

    @Test fun `answer only for non customers sets fee conditional`() {
        val tags = StringMapChangesBuilder(mapOf("amenity" to "compressed_air"))
        questType.applyAnswerTo(
            FeeAnswer.ONLY_FOR_NON_CUSTOMERS,
            tags,
            ElementPointGeometry(LatLon(0.0, 0.0)),
            0
        )
        assertEquals("yes", tags["fee"])
        assertEquals("no @ customers", tags["fee:conditional"])
        assertEquals("yes", tags["access"])
    }
}