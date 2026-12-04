package de.westnordost.streetcomplete.osm.surface_colour

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SurfaceColourTest {

    @Test fun `none is the first selectable colour`() {
        assertEquals(SurfaceColour.NONE, SurfaceColour.entries.first())
        assertEquals("none", SurfaceColour.NONE.osmValue)
    }

    @Test fun `standard colours use established osm colour names`() {
        assertEquals(
            listOf("none", "red", "green", "blue", "yellow", "white", "grey", "black", "brown", "orange"),
            SurfaceColour.entries.map { it.osmValue },
        )
    }

    @Test fun `none is distinct from grey and black`() {
        val none = SurfaceColour.NONE
        assertNull(none.hexValue)
        assertEquals("#808080", SurfaceColour.GREY.hexValue)
        assertEquals("#000000", SurfaceColour.BLACK.hexValue)
    }

    @Test fun `normalizes colour names`() {
        assertEquals("red", normalizeSurfaceColourValue(" Red "))
        assertEquals("darkred", normalizeSurfaceColourValue("Dark Red"))
        assertEquals("darkred", normalizeSurfaceColourValue("dark-red"))
        assertEquals("lightblue", normalizeSurfaceColourValue("light_blue"))
        assertEquals("rainbow", normalizeSurfaceColourValue("rainbow"))
    }

    @Test fun `normalizes american gray to british grey`() {
        assertEquals("grey", normalizeSurfaceColourValue("gray"))
        assertEquals("darkgrey", normalizeSurfaceColourValue("DarkGray"))
    }

    @Test fun `normalizes hex codes to lower case`() {
        assertEquals("#ff8800", normalizeSurfaceColourValue("#FF8800"))
        assertEquals("#c84", normalizeSurfaceColourValue("#C84"))
    }

    @Test fun `normalizes no to none`() {
        assertEquals("none", normalizeSurfaceColourValue("no"))
        assertEquals("none", normalizeSurfaceColourValue("None"))
    }

    @Test fun `rejects empty, multiple and malformed values`() {
        assertNull(normalizeSurfaceColourValue(""))
        assertNull(normalizeSurfaceColourValue("   "))
        assertNull(normalizeSurfaceColourValue("red;white"))
        assertNull(normalizeSurfaceColourValue("#ff88"))
        assertNull(normalizeSurfaceColourValue("#gg0000"))
        assertNull(normalizeSurfaceColourValue("red2"))
        assertNull(normalizeSurfaceColourValue("rot/weiß"))
    }

    @Test fun `other colour input rejects none, which has its own answer`() {
        assertNull(normalizeOtherSurfaceColourInput("none"))
        assertNull(normalizeOtherSurfaceColourInput("no"))
        assertEquals(SurfaceColourAnswer("beige"), normalizeOtherSurfaceColourInput(" Beige "))
        assertEquals(SurfaceColourAnswer("#c84747"), normalizeOtherSurfaceColourInput("#C84747"))
    }

    @Test fun `answer only accepts normalized values`() {
        assertEquals("red", SurfaceColourAnswer.of(SurfaceColour.RED).value)
        assertEquals(SurfaceColour.NONE, SurfaceColourAnswer("none").standard)
        assertNull(SurfaceColourAnswer("beige").standard)
        assertFailsWith<IllegalArgumentException> { SurfaceColourAnswer("Red") }
        assertFailsWith<IllegalArgumentException> { SurfaceColourAnswer("gray") }
        assertFailsWith<IllegalArgumentException> { SurfaceColourAnswer("red;white") }
        assertFailsWith<IllegalArgumentException> { SurfaceColourAnswer("") }
    }
}
