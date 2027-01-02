package de.westnordost.streetcomplete.quests.charge

import de.westnordost.streetcomplete.osm.duration.DurationUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChargeFormInitialStateTest {

    @Test fun `year tag preselects year unit`() {
        val state = chargeFormInitialState("60 EUR/year")
        assertEquals(60.0, state.amount)
        assertEquals(DurationUnit.YEARS, state.durationUnit)
        assertTrue(state.showTimeUnit)
        assertTrue(state.isComplete(state.amount, state.durationUnit))
    }

    @Test fun `unknown unit leaves selection empty`() {
        val state = chargeFormInitialState("60 EUR/fortnight")
        assertEquals(60.0, state.amount)
        assertNull(state.durationUnit)
        assertTrue(state.showTimeUnit)
        assertFalse(state.isComplete(state.amount, state.durationUnit))
    }

    @Test fun `flat charge hides time unit`() {
        val state = chargeFormInitialState("5 EUR")
        assertEquals(5.0, state.amount)
        assertNull(state.durationUnit)
        assertFalse(state.showTimeUnit)
        assertTrue(state.isComplete(state.amount, state.durationUnit))
    }

    @Test fun `new form defaults to hour`() {
        val state = chargeFormInitialState(null)
        assertNull(state.amount)
        assertEquals(DurationUnit.HOURS, state.durationUnit)
        assertTrue(state.showTimeUnit)
        assertFalse(state.isComplete(null, state.durationUnit))
    }

    @Test fun `unreadable existing charge cannot be confirmed`() {
        val state = chargeFormInitialState("€2/hour")
        assertTrue(state.existingChargeUnreadable)
        assertFalse(state.showTimeUnit)
        assertNull(state.durationUnit)
        assertFalse(state.isComplete(2.0, DurationUnit.HOURS))
    }

    @Test fun `plural osm time unit maps to editor unit`() {
        val state = chargeFormInitialState("2 EUR/hours")
        assertEquals(2.0, state.amount)
        assertEquals(DurationUnit.HOURS, state.durationUnit)
        assertTrue(state.isComplete(2.0, DurationUnit.HOURS))
    }
}