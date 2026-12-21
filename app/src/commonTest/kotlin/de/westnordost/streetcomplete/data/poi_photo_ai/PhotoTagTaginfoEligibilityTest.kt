package de.westnordost.streetcomplete.data.poi_photo_ai

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhotoTagTaginfoEligibilityTest {
    @Test fun allowsStandardizedTag() {
        assertTrue(photoTagEligibleForTaginfo("shop", "bakery"))
        assertTrue(photoTagEligibleForTaginfo("amenity", "cafe"))
    }

    @Test fun rejectsPersonalOrFreeText() {
        assertFalse(photoTagEligibleForTaginfo("name", "Bakery"))
        assertFalse(photoTagEligibleForTaginfo("phone", "+49123456789"))
        assertFalse(photoTagEligibleForTaginfo("website", "https://example.com"))
        assertFalse(photoTagEligibleForTaginfo("addr:street", "Main_Street"))
        assertFalse(photoTagEligibleForTaginfo("brand", "acme"))
        assertFalse(photoTagEligibleForTaginfo("opening_hours", "Mo-Fr 09:00-18:00"))
    }

    @Test fun rejectsNonStandardValues() {
        assertFalse(photoTagEligibleForTaginfo("shop", "My Custom Shop"))
        assertFalse(photoTagEligibleForTaginfo("note", "hello"))
    }
}