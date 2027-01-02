package de.westnordost.streetcomplete.quests.toilets_disposal

import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.quests.contract.answeredTags
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AddToiletsDisposalTest {
    private val quest = AddToiletsDisposal()
    private val toilets = mapOf("amenity" to "toilets")

    @BeforeTest fun setUp() {
        Prefs.preferences = inMemoryPrefs()
    }

    @Test fun `applicable to free non-seasonal toilets without disposal tag`() {
        assertTrue(quest.isApplicableTo(node(tags = toilets)))
    }

    @Test fun `maps each disposal type to toilets disposal tag`() {
        assertEquals("flush", quest.answeredTags(ToiletsDisposalType.FLUSH, toilets)["toilets:disposal"])
        assertEquals("pitlatrine", quest.answeredTags(ToiletsDisposalType.PIT_LATRINE, toilets)["toilets:disposal"])
        assertEquals("chemical", quest.answeredTags(ToiletsDisposalType.CHEMICAL, toilets)["toilets:disposal"])
    }
}