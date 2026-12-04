package de.westnordost.streetcomplete.osm.cycleway

import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.osm.Sides
import de.westnordost.streetcomplete.osm.cycleway.Cycleway.*
import de.westnordost.streetcomplete.osm.oneway.Direction.BACKWARD
import de.westnordost.streetcomplete.osm.oneway.Direction.FORWARD
import kotlin.test.Test
import kotlin.test.assertEquals

/** How the colour of the surface of road-attached cycle lanes / tracks
 *  (`cycleway:<side>:surface:colour`) behaves when the cycleway infrastructure is edited. It is
 *  treated just like `cycleway:<side>:surface`: kept as long as there is a lane / track on that
 *  side, removed together with it. */
class CyclewaySurfaceColourLifecycleTest {

    private val road = mapOf("highway" to "residential", "surface" to "asphalt", "surface:colour" to "none")

    @Test fun `both is split into left and right when only one side changes`() {
        assertEquals(
            road + mapOf(
                "cycleway:left" to "no",
                "cycleway:right" to "lane",
                "cycleway:right:surface:colour" to "red",
            ),
            applied(
                road + mapOf("cycleway:both" to "lane", "cycleway:both:surface:colour" to "red"),
                left = NONE, right = null,
            )
        )
    }

    @Test fun `identical colours on left and right are combined into both`() {
        assertEquals(
            road + mapOf("cycleway:both" to "lane", "cycleway:both:surface:colour" to "red"),
            applied(
                road + mapOf(
                    "cycleway:left" to "lane", "cycleway:right" to "lane",
                    "cycleway:left:surface:colour" to "red", "cycleway:right:surface:colour" to "red",
                ),
                left = UNSPECIFIED_LANE, right = UNSPECIFIED_LANE,
            )
        )
    }

    @Test fun `different colours on left and right are kept`() {
        val tags = road + mapOf(
            "cycleway:both" to "lane",
            "cycleway:left:surface:colour" to "red", "cycleway:right:surface:colour" to "none",
        )
        assertEquals(tags, applied(tags, left = UNSPECIFIED_LANE, right = UNSPECIFIED_LANE))
    }

    @Test fun `colour of the side not edited is kept`() {
        assertEquals(
            road + mapOf(
                "cycleway:left" to "separate",
                "cycleway:right" to "lane",
                "cycleway:right:surface:colour" to "green",
            ),
            applied(
                road + mapOf(
                    "cycleway:both" to "lane",
                    "cycleway:left:surface:colour" to "red", "cycleway:right:surface:colour" to "green",
                ),
                left = SEPARATE, right = null,
            )
        )
    }

    @Test fun `colour is removed with the cycle lane`() {
        assertEquals(
            road + ("cycleway:right" to "no"),
            applied(
                road + mapOf("cycleway:right" to "lane", "cycleway:right:surface:colour" to "red"),
                left = null, right = NONE,
            )
        )
    }

    @Test fun `colour is removed when the cycleway is now mapped separately`() {
        assertEquals(
            road + ("cycleway:both" to "separate"),
            applied(
                road + mapOf("cycleway:both" to "track", "cycleway:both:surface:colour" to "red"),
                left = SEPARATE, right = SEPARATE,
            )
        )
    }

    @Test fun `colour is removed for shoulders and bus lanes`() {
        for ((cycleway, value) in listOf(SHOULDER to "shoulder", BUSWAY to "share_busway")) {
            assertEquals(
                cycleway.name to (road + ("cycleway:right" to value)),
                cycleway.name to applied(
                    road + mapOf(
                        "cycleway:right" to "lane",
                        "cycleway:right:surface" to "asphalt",
                        "cycleway:right:surface:colour" to "red",
                    ),
                    left = null, right = cycleway,
                ),
            )
        }
    }

    @Test fun `colour is kept for shared lanes, just like the surface of the lane`() {
        // upstream treats shared lanes as lanes (Cycleway.isLane) and keeps cycleway:<side>:surface
        assertEquals(
            road + mapOf(
                "cycleway:right" to "shared_lane",
                "cycleway:right:lane" to "pictogram",
                "cycleway:right:surface" to "asphalt",
                "cycleway:right:surface:colour" to "green",
            ),
            applied(
                road + mapOf(
                    "cycleway:right" to "lane",
                    "cycleway:right:surface" to "asphalt",
                    "cycleway:right:surface:colour" to "green",
                ),
                left = null, right = PICTOGRAMS,
            ),
        )
    }

    @Test fun `colour is kept when only the kind of lane or track changes`() {
        assertEquals(
            road + mapOf("cycleway:right" to "track", "cycleway:right:surface:colour" to "red"),
            applied(
                road + mapOf("cycleway:right" to "lane", "cycleway:right:surface:colour" to "red"),
                left = null, right = TRACK,
            )
        )
        assertEquals(
            road + mapOf(
                "cycleway:right" to "lane", "cycleway:right:lane" to "exclusive",
                "cycleway:right:surface:colour" to "green",
            ),
            applied(
                road + mapOf("cycleway:right" to "lane", "cycleway:right:surface:colour" to "green"),
                left = null, right = EXCLUSIVE_LANE,
            )
        )
    }

    @Test fun `contradicting both and side colour - side is more specific`() {
        assertEquals(
            road + mapOf(
                "cycleway:left" to "no", "cycleway:right" to "lane",
                "cycleway:right:surface:colour" to "green",
            ),
            applied(
                road + mapOf(
                    "cycleway:both" to "lane",
                    "cycleway:both:surface:colour" to "red", "cycleway:right:surface:colour" to "green",
                ),
                left = NONE, right = null,
            )
        )
    }

    @Test fun `check dates of the colour are split and removed together with it`() {
        assertEquals(
            road + mapOf(
                "cycleway:left" to "no", "cycleway:right" to "lane",
                "cycleway:right:surface:colour" to "red",
                "check_date:cycleway:right:surface:colour" to "2020-01-01",
            ),
            applied(
                road + mapOf(
                    "cycleway:both" to "lane",
                    "cycleway:both:surface:colour" to "red",
                    "check_date:cycleway:both:surface:colour" to "2020-01-01",
                ),
                left = NONE, right = null,
            ).filterKeys { it != "check_date:cycleway" }
        )
    }

    @Test fun `bare cycleway surface colour on the road is left alone`() {
        val tags = road + mapOf("cycleway:both" to "lane", "cycleway:surface:colour" to "red")
        assertEquals(tags, applied(tags, left = UNSPECIFIED_LANE, right = UNSPECIFIED_LANE).filterKeys { it != "check_date:cycleway" })
    }

    @Test fun `idempotent`() {
        val tags = road + mapOf(
            "cycleway:both" to "lane",
            "cycleway:left:surface:colour" to "red", "cycleway:right:surface:colour" to "none",
        )
        val once = applied(tags, left = UNSPECIFIED_LANE, right = TRACK)
        val twice = applied(once, left = UNSPECIFIED_LANE, right = TRACK)
        assertEquals(once - "check_date:cycleway", twice - "check_date:cycleway")
    }

    private fun applied(tags: Map<String, String>, left: Cycleway?, right: Cycleway?): Map<String, String> {
        val sides = Sides(
            left?.let { CyclewayAndDirection(it, BACKWARD) },
            right?.let { CyclewayAndDirection(it, FORWARD) },
        )
        val builder = StringMapChangesBuilder(tags)
        sides.applyTo(builder, isLeftHandTraffic = false)
        // the check date of the cycleway infrastructure itself is not subject of this test
        return tags.toMutableMap().also { builder.create().applyTo(it) } - "check_date:cycleway"
    }
}
