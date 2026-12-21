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
        assertFalse(photoTagEligibleForTaginfo("name", "bakery"))
        assertFalse(photoTagEligibleForTaginfo("name:en", "acme"))
        assertFalse(photoTagEligibleForTaginfo("operator:short", "smith"))
        assertFalse(photoTagEligibleForTaginfo("ref:vatin", "123456789"))
        assertFalse(photoTagEligibleForTaginfo("phone", "4912345"))
        assertFalse(photoTagEligibleForTaginfo("website", "https_example_com"))
        assertFalse(photoTagEligibleForTaginfo("addr:street", "main_street"))
        assertFalse(photoTagEligibleForTaginfo("brand", "acme"))
        assertFalse(photoTagEligibleForTaginfo("opening_hours", "mo_fr"))
    }

    @Test fun allowsListedCompoundPaymentTags() {
        assertTrue(photoTagEligibleForTaginfo("payment:credit_cards", "yes"))
    }

    @Test fun rejectsNonStandardValues() {
        assertFalse(photoTagEligibleForTaginfo("shop", "My Custom Shop"))
        assertFalse(photoTagEligibleForTaginfo("note", "hello"))
    }
}