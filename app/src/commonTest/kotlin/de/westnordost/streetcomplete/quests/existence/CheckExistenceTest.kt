package de.westnordost.streetcomplete.quests.existence

import de.westnordost.streetcomplete.osm.nowAsCheckDateString
import de.westnordost.streetcomplete.quests.contract.answeredTags
import de.westnordost.streetcomplete.quests.shop_type.CheckShopExistence
import de.westnordost.streetcomplete.testutils.feature
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.util.ktx.nowAsEpochMilliseconds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CheckExistenceTest {
    private val questType = CheckExistence { element ->
        when (element.tags["amenity"]) {
            "telephone" -> feature()
            "bicycle_rental" ->
                if (element.tags["bicycle_rental"] == "docking_station") feature() else null
            "bench" -> feature()
            "compressed_air" -> feature()
            "bicycle_repair_station" -> feature()
            else -> null
        }
    }

    private val millisecondsFor800Days: Long = 1000L * 60 * 60 * 24 * 800
    private val millisecondsFor5Years: Long = 1000L * 60 * 60 * 24 * 365 * 5
    private val millisecondsFor7Years: Long = 1000L * 60 * 60 * 24 * 365 * 7

    private fun oldDockingStation(extraTags: Map<String, String> = emptyMap()) = node(
        tags = mapOf(
            "amenity" to "bicycle_rental",
            "bicycle_rental" to "docking_station",
        ) + extraTags,
        timestamp = nowAsEpochMilliseconds() - millisecondsFor5Years
    )

    @Test
    fun `isApplicableTo returns false for known places with recently edited amenity=telephone`() {
        assertFalse(
            questType.isApplicableTo(
                node(
                    tags = mapOf(
                        "amenity" to "telephone",
                    ), timestamp = nowAsEpochMilliseconds()
                )
            )
        )
    }

    @Test
    fun `isApplicableTo returns true for known places with old amenity=telephone`() {
        assertTrue(
            questType.isApplicableTo(
                node(
                    tags = mapOf(
                        "amenity" to "telephone",
                    ), timestamp = nowAsEpochMilliseconds() - millisecondsFor800Days
                )
            )
        )
    }

    @Test
    fun `applicable to old bicycle rental docking station`() {
        assertTrue(questType.isApplicableTo(oldDockingStation()))
    }

    @Test
    fun `applicable to old bicycle rental docking station with gbfs station id`() {
        assertTrue(questType.isApplicableTo(oldDockingStation(mapOf("gbfs:station_id" to "123"))))
    }

    @Test
    fun `applicable to old bicycle rental docking station with other gbfs tags`() {
        assertTrue(
            questType.isApplicableTo(
                oldDockingStation(
                    mapOf(
                        "gbfs:station_id" to "abc",
                        "gbfs:system_id" to "system-1",
                        "gbfs:feed" to "feed-1",
                    )
                )
            )
        )
    }

    @Test
    fun `not applicable to bicycle rental dropoff point`() {
        assertFalse(
            questType.isApplicableTo(
                node(
                    tags = mapOf(
                        "amenity" to "bicycle_rental",
                        "bicycle_rental" to "dropoff_point",
                    ),
                    timestamp = nowAsEpochMilliseconds() - millisecondsFor5Years
                )
            )
        )
    }

    @Test
    fun `not applicable to bicycle rental without subtype`() {
        assertFalse(
            questType.isApplicableTo(
                node(
                    tags = mapOf("amenity" to "bicycle_rental"),
                    timestamp = nowAsEpochMilliseconds() - millisecondsFor5Years
                )
            )
        )
    }

    @Test
    fun `not applicable to shop bicycle rental`() {
        assertFalse(
            questType.isApplicableTo(
                node(
                    tags = mapOf("shop" to "bicycle_rental"),
                    timestamp = nowAsEpochMilliseconds() - millisecondsFor5Years
                )
            )
        )
    }

    @Test
    fun `not applicable to docking station with recent check date`() {
        assertFalse(
            questType.isApplicableTo(
                node(
                    tags = mapOf(
                        "amenity" to "bicycle_rental",
                        "bicycle_rental" to "docking_station",
                        "check_date" to nowAsCheckDateString(),
                    ),
                    timestamp = nowAsEpochMilliseconds()
                )
            )
        )
    }

    @Test
    fun `not applicable to seasonal docking station`() {
        assertFalse(
            questType.isApplicableTo(oldDockingStation(mapOf("seasonal" to "yes")))
        )
    }

    @Test
    fun `not applicable to private docking station`() {
        assertFalse(
            questType.isApplicableTo(oldDockingStation(mapOf("access" to "private")))
        )
    }

    @Test
    fun `and has higher precedence so docking station alone is not enough`() {
        assertFalse(
            questType.isApplicableTo(
                node(
                    tags = mapOf("bicycle_rental" to "docking_station"),
                    timestamp = nowAsEpochMilliseconds() - millisecondsFor5Years
                )
            )
        )
    }

    @Test
    fun `two year block still applies to telephone after less than four years`() {
        assertTrue(
            questType.isApplicableTo(
                node(
                    tags = mapOf("amenity" to "telephone"),
                    timestamp = nowAsEpochMilliseconds() - millisecondsFor800Days
                )
            )
        )
    }

    @Test
    fun `six year block still requires more than four years for bench`() {
        assertFalse(
            questType.isApplicableTo(
                node(
                    tags = mapOf("amenity" to "bench"),
                    timestamp = nowAsEpochMilliseconds() - millisecondsFor5Years
                )
            )
        )
        assertTrue(
            questType.isApplicableTo(
                node(
                    tags = mapOf("amenity" to "bench"),
                    timestamp = nowAsEpochMilliseconds() - millisecondsFor7Years
                )
            )
        )
    }

    @Test
    fun isThingWhoseExistenceIsResurveyed() {
        assertTrue(node(tags = mapOf("amenity" to "telephone")).isThingWhoseExistenceIsResurveyed())
        assertTrue(node(tags = mapOf("amenity" to "compressed_air")).isThingWhoseExistenceIsResurveyed())
        assertFalse(node(tags = mapOf("natural" to "tree")).isThingWhoseExistenceIsResurveyed())
    }

    private fun oldCompressedAir(extraTags: Map<String, String> = emptyMap()) = node(
        tags = mapOf("amenity" to "compressed_air") + extraTags,
        timestamp = nowAsEpochMilliseconds() - millisecondsFor5Years
    )

    @Test fun `applicable to old compressed air station`() {
        assertTrue(questType.isApplicableTo(oldCompressedAir()))
    }

    @Test fun `not applicable to recent compressed air station`() {
        assertFalse(
            questType.isApplicableTo(
                node(
                    tags = mapOf("amenity" to "compressed_air"),
                    timestamp = nowAsEpochMilliseconds()
                )
            )
        )
    }

    @Test fun `not applicable to fuel station tagged with compressed air only as property`() {
        assertFalse(
            questType.isApplicableTo(
                node(
                    tags = mapOf("amenity" to "fuel", "compressed_air" to "yes"),
                    timestamp = nowAsEpochMilliseconds() - millisecondsFor5Years
                )
            )
        )
    }

    @Test fun `not applicable to private compressed air station`() {
        assertFalse(questType.isApplicableTo(oldCompressedAir(mapOf("access" to "private"))))
    }

    @Test fun `applicable to old bicycle repair station`() {
        assertTrue(
            questType.isApplicableTo(
                node(
                    tags = mapOf("amenity" to "bicycle_repair_station"),
                    timestamp = nowAsEpochMilliseconds() - millisecondsFor5Years
                )
            )
        )
    }

    @Test fun `compressed air needs feature dictionary match`() {
        assertFalse(
            CheckExistence { null }.isApplicableTo(oldCompressedAir())
        )
    }

    private val anyFeature = CheckExistence { feature() }

    private fun oldNode(vararg tags: Pair<String, String>) = node(
        tags = mapOf(*tags),
        timestamp = nowAsEpochMilliseconds() - millisecondsFor7Years
    )

    @Test fun `applicable to old water tap`() {
        assertTrue(anyFeature.isApplicableTo(oldNode("man_made" to "water_tap")))
        assertTrue(anyFeature.isApplicableTo(oldNode("man_made" to "water_tap", "drinking_water" to "no")))
        assertTrue(anyFeature.isApplicableTo(oldNode("man_made" to "water_tap", "seasonal" to "no")))
    }

    @Test fun `applicable to old boating facilities`() {
        assertTrue(anyFeature.isApplicableTo(oldNode("waterway" to "water_point")))
        assertTrue(anyFeature.isApplicableTo(oldNode("waterway" to "sanitary_dump_station")))
        assertTrue(anyFeature.isApplicableTo(oldNode("waterway" to "fuel")))
    }

    @Test fun `water taps and boating facilities are asked for after six years only`() {
        for ((key, value) in newThings) {
            val tags = mapOf(key to value)
            val now = nowAsEpochMilliseconds()
            assertFalse(anyFeature.isApplicableTo(node(tags = tags, timestamp = now)), value)
            assertFalse(anyFeature.isApplicableTo(node(tags = tags, timestamp = now - millisecondsFor5Years)), value)
            assertTrue(anyFeature.isApplicableTo(node(tags = tags, timestamp = now - millisecondsFor7Years)), value)
        }
    }

    @Test fun `general exclusions apply to water taps and boating facilities`() {
        for (thing in newThings) {
            assertTrue(anyFeature.isApplicableTo(oldNode(thing)), "$thing")
            for (exclusion in listOf(
                "access" to "private", "access" to "no", "seasonal" to "yes", "seasonal" to "summer",
                "intermittent" to "yes", "permanent" to "yes", "heritage" to "4", "listed_status" to "yes",
            )) {
                assertFalse(anyFeature.isApplicableTo(oldNode(thing, exclusion)), "$thing $exclusion")
            }
            assertFalse(CheckExistence { null }.isApplicableTo(oldNode(thing)), "$thing")
        }
    }

    // answering "no" deletes the whole node, including any other feature mapped on the same node
    @Test fun `not applicable if the node is also another feature`() {
        for (thing in newThings) {
            for (other in listOf(
                "addr:housenumber" to "1", "advertising" to "billboard", "aerialway" to "pylon", "aeroway" to "helipad",
                "amenity" to "fountain", "attraction" to "animal", "barrier" to "gate", "boundary" to "marker",
                "building" to "yes", "cemetery" to "grave", "climbing" to "route", "club" to "sailing",
                "craft" to "boatbuilder", "crossing" to "marked", "cycleway" to "asl", "disc_golf" to "basket",
                "education" to "sailing_school", "emergency" to "fire_hydrant", "entrance" to "yes", "ford" to "yes",
                "golf" to "hole", "healthcare" to "centre", "highway" to "rest_area", "historic" to "memorial",
                "junction" to "yes", "landuse" to "harbour", "leisure" to "slipway", "manhole" to "water",
                "marker" to "post", "military" to "bunker", "natural" to "spring", "noexit" to "yes",
                "office" to "company", "pipeline" to "valve", "place" to "locality", "playground" to "water",
                "police" to "checkpoint", "power" to "pole", "public_transport" to "platform", "railway" to "crossing",
                "shop" to "boat", "telecom" to "exchange", "tourism" to "caravan_site", "traffic_calming" to "table",
                "traffic_sign" to "yes", "man_made" to "pier", "waterway" to "dock",
                "seamark:type" to "beacon_lateral", "seamark:type" to "notice",
            )) {
                if (other.first == thing.first) continue
                assertFalse(anyFeature.isApplicableTo(oldNode(thing, other)), "$thing $other")
            }
        }
    }

    @Test fun `not applicable if the node is several boating facilities`() {
        for (tags in listOf(
            arrayOf("waterway" to "fuel", "man_made" to "water_tap"),
            arrayOf("waterway" to "sanitary_dump_station", "man_made" to "water_tap"),
            arrayOf("waterway" to "fuel", "seamark:type" to "small_craft_facility",
                "seamark:small_craft_facility:category" to "fuel_station;pump-out"),
        )) {
            assertFalse(anyFeature.isApplicableTo(oldNode(*tags)), tags.joinToString())
        }
    }

    @Test fun `applicable if the other tags describe the same facility`() {
        for (tags in listOf(
            arrayOf("man_made" to "water_tap", "waterway" to "water_point"),
            arrayOf("man_made" to "water_tap", "name" to "X", "indoor" to "yes", "fountain" to "bubbler", "ref" to "1"),
            arrayOf("waterway" to "fuel", "seamark:type" to "small_craft_facility",
                "seamark:small_craft_facility:category" to "fuel_station", "seamark:name" to "X"),
            arrayOf("waterway" to "fuel", "seamark:type" to "bunker_station", "fuel:diesel" to "yes", "operator" to "X"),
            arrayOf("waterway" to "sanitary_dump_station", "seamark:type" to "small_craft_facility",
                "seamark:small_craft_facility:category" to "pump-out", "water_point" to "yes", "fee" to "yes"),
            arrayOf("waterway" to "water_point", "drinking_water" to "yes", "access" to "customers"),
        )) {
            assertTrue(anyFeature.isApplicableTo(oldNode(*tags)), tags.joinToString())
        }
    }

    // CheckShopExistence offers to replace the place rather than deleting it
    @Test fun `either this or the shop existence quest asks about boat fuel stations`() {
        val shopExistence = CheckShopExistence { feature() }
        for (tags in listOf(
            arrayOf("name" to "X"), arrayOf("brand" to "X"), arrayOf("noname" to "yes"), arrayOf("name:signed" to "no"),
        )) {
            val node = oldNode("waterway" to "fuel", *tags)
            assertFalse(anyFeature.isApplicableTo(node), tags.joinToString())
            assertTrue(shopExistence.isApplicableTo(node), tags.joinToString())
        }
        for (tags in listOf(arrayOf(), arrayOf("operator" to "X"), arrayOf("seamark:name" to "X"))) {
            val node = oldNode("waterway" to "fuel", *tags)
            assertTrue(anyFeature.isApplicableTo(node), tags.joinToString())
            assertFalse(shopExistence.isApplicableTo(node), tags.joinToString())
        }
    }

    @Test fun `taps and water points tagged as amenity stay applicable`() {
        for (tags in listOf(
            arrayOf("amenity" to "water_tap"),
            arrayOf("amenity" to "drinking_water"),
            arrayOf("amenity" to "drinking_water", "man_made" to "water_tap"),
            arrayOf("amenity" to "water_point", "man_made" to "water_tap"),
            arrayOf("amenity" to "water_point", "waterway" to "water_point"),
            arrayOf("amenity" to "sanitary_dump_station", "waterway" to "sanitary_dump_station"),
        )) {
            assertTrue(anyFeature.isApplicableTo(oldNode(*tags)), tags.joinToString())
        }
    }

    @Test fun `confirming a water tap only adds a check date and silences the quest`() {
        val before = oldNode("man_made" to "water_tap", "drinking_water" to "no", "note" to "keep")
        assertTrue(anyFeature.isApplicableTo(before))
        val after = anyFeature.answeredTags(Unit, before.tags)
        assertEquals(before.tags + ("check_date" to nowAsCheckDateString()), after)
        assertFalse(anyFeature.isApplicableTo(node(tags = after, timestamp = nowAsEpochMilliseconds())))
    }

    @Test fun `existence of water taps and boating facilities is resurveyed`() {
        for ((key, value) in newThings) {
            assertTrue(node(tags = mapOf(key to value)).isThingWhoseExistenceIsResurveyed(), value)
        }
        assertFalse(node(tags = mapOf("waterway" to "river")).isThingWhoseExistenceIsResurveyed())
        assertFalse(node(tags = mapOf("man_made" to "water_well")).isThingWhoseExistenceIsResurveyed())
    }

    private val newThings = listOf(
        "man_made" to "water_tap",
        "waterway" to "water_point",
        "waterway" to "sanitary_dump_station",
        "waterway" to "fuel",
    )
}
