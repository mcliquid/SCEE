package de.westnordost.streetcomplete.osm.surface_colour

import kotlinx.serialization.Serializable

/** Value of the colour (coating / colouring) of a traffic area surface, e.g. `surface:colour=red`.
 *
 *  This is about the colour of the *area* (e.g. a red-coated cycle crossing), never about the colour
 *  of individual painted lines (see `crossing:markings:colour`).
 *
 *  [NONE] (`none`) is an explicit answer: the surface has no special colouring, e.g. plain
 *  uncoloured asphalt. It is not the same as an unknown colour. [GREY] and [BLACK] are only for
 *  surfaces whose colour actually is (deliberately) grey or black. */
enum class SurfaceColour(val osmValue: String, val hexValue: String?) {
    NONE("none", null),
    RED("red", "#ff0000"),
    GREEN("green", "#008000"),
    BLUE("blue", "#0000ff"),
    YELLOW("yellow", "#ffff00"),
    WHITE("white", "#ffffff"),
    GREY("grey", "#808080"),
    BLACK("black", "#000000"),
    BROWN("brown", "#a52a2a"),
    ORANGE("orange", "#ffa500"),
    ;

    companion object {
        private val byOsmValue = entries.associateBy { it.osmValue }

        fun fromOsmValue(value: String): SurfaceColour? = byOsmValue[value]
    }
}

/** A normalized colour value to be written into a `*surface:colour` key. Either one of the
 *  [SurfaceColour] values or a custom, normalized colour name / sRGB hex code. */
@Serializable
data class SurfaceColourAnswer(val value: String) {
    init {
        require(normalizeSurfaceColourValue(value) == value) { "Not a normalized surface colour: $value" }
    }

    val standard: SurfaceColour? get() = SurfaceColour.fromOsmValue(value)

    companion object {
        fun of(colour: SurfaceColour) = SurfaceColourAnswer(colour.osmValue)
    }
}

private val HEX_COLOUR = Regex("#([0-9a-f]{3}|[0-9a-f]{6})")
private val COLOUR_NAME = Regex("[a-z]+")
private val NAME_SEPARATORS = Regex("[\\s_-]+")

/** Normalizes a user-entered colour into an OSM `colour=*`-style value: lower-case CSS colour name
 *  without separators (`Dark Red` -> `darkred`), American `gray` spelling to `grey`, or a lower-case
 *  sRGB hex code (`#FF8800` -> `#ff8800`). Returns null for empty, multiple (`;`) or malformed values.
 *  `none` is returned as is, `no` is normalized to `none` (both are used for "no colouring"). */
fun normalizeSurfaceColourValue(input: String): String? {
    val trimmed = input.trim().lowercase()
    if (trimmed.isEmpty()) return null
    if (HEX_COLOUR.matches(trimmed)) return trimmed
    val name = trimmed.replace(NAME_SEPARATORS, "")
    if (!COLOUR_NAME.matches(name)) return null
    return when (name) {
        "no" -> "none"
        "gray" -> "grey"
        else -> name.replace("gray", "grey")
    }
}

/** Like [normalizeSurfaceColourValue], but for the free-text "other colour" input: `none` / `no` must
 *  be answered with the dedicated answer, so they are rejected here. */
fun normalizeOtherSurfaceColourInput(input: String): SurfaceColourAnswer? {
    val value = normalizeSurfaceColourValue(input) ?: return null
    if (value == SurfaceColour.NONE.osmValue) return null
    return SurfaceColourAnswer(value)
}

/** Keys that, if present, already describe the colour of the surface designated by `[prefix]surface:colour`
 *  (including legacy / competing spellings). If any of them is set, no new value must be added, so
 *  that existing, possibly unusual, values are never overwritten or contradicted. */
fun getSurfaceColourKeys(prefix: String = ""): List<String> = listOf(
    "${prefix}surface:colour",
    "${prefix}surface:color",
    "${prefix}colour",
    "${prefix}color",
)
