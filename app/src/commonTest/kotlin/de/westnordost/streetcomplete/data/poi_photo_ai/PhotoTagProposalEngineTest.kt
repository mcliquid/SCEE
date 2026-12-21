package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.osm_opening_hours.parser.toOpeningHoursOrNull
import de.westnordost.osmfeatures.FeatureDictionary
import de.westnordost.streetcomplete.ApplicationConstants.MAX_OSM_TAG_VALUE_LENGTH
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoTagProposalEngineTest {
    private val engine = PhotoTagProposalEngine(
        FeatureDictionary.create(
            fileSystem = SystemFileSystem,
            presetsBasePath = "src/commonMain/composeResources/files/osmfeatures/default",
            brandPresetsBasePath = "src/commonMain/composeResources/files/osmfeatures/brands",
        ),
    )

    @Test fun ap7_brandSkippedWhenNobrandYes() {
        val response = responseFromSuggestions(
            tag("brand", "Idealrad", "observed", "clear"),
            tag("shop", "bicycle", "observed", "clear"),
        )
        val rows = engine.buildProposals(response, 0, mapOf("nobrand" to "yes", "shop" to "bicycle")).rows
        assertFalse(rows.any { it.key == "brand" })
    }

    @Test fun `forbidden keys are dropped`() {
        val response = responseFromSuggestions(
            tag("source", "survey", "observed", "clear"),
            tag("note", "x", "observed", "clear"),
            tag("shop", "bakery", "observed", "clear"),
        )
        val rows = engine.buildProposals(response, 0, emptyMap()).rows
        assertEquals(1, rows.size)
        assertEquals("shop", rows.single().key)
    }

    @Test fun `observed clear onsite is selected by default`() {
        val response = responseFromSuggestions(tag("shop", "bakery", "observed", "clear"))
        val row = engine.buildProposals(response, 0, emptyMap()).rows.single()
        assertTrue(row.selectedByDefault)
    }

    @Test fun `inferred is not selected by default`() {
        val response = responseFromSuggestions(tag("shop", "bakery", "inferred", "clear"))
        val row = engine.buildProposals(response, 0, emptyMap()).rows.single()
        assertFalse(row.selectedByDefault)
    }

    @Test fun `conflicting existing value is not selected by default`() {
        val response = responseFromSuggestions(tag("shop", "bakery", "observed", "clear"))
        val row = engine.buildProposals(
            response,
            0,
            mapOf("shop" to "convenience"),
        ).rows.single()
        assertEquals("convenience", row.existingValue)
        assertFalse(row.selectedByDefault)
    }


    @Test fun `long opening hours blocked without safe compact`() {
        val long = "Mo " + "08:00-12:00,14:00-18:00; ".repeat(18) + "Sa 08:00-12:00"
        assertTrue(long.length > MAX_OSM_TAG_VALUE_LENGTH)
        val response = responseFromSuggestions(
            PhotoTagSuggestion("Mo-Sa", "opening_hours", long, "observed", "clear"),
        )
        val row = engine.buildProposals(response, 0, emptyMap()).rows.single()
        assertFalse(row.enabled)
    }

    @Test fun `invalid email is blocked`() {
        val response = responseFromSuggestions(
            PhotoTagSuggestion("info@", "email", "not-an-email", "observed", "clear"),
        )
        val row = engine.buildProposals(response, 0, emptyMap()).rows.single()
        assertEquals("email", row.blockReason ?: "")
        assertFalse(row.enabled)
    }

    @Test fun `contact dedup prefers existing schema`() {
        val response = responseFromSuggestions(tag("phone", "+491234", "observed", "clear"))
        val rows = engine.buildProposals(
            response,
            0,
            mapOf("contact:phone" to "+49999"),
        ).rows
        assertEquals("contact:phone", rows.single().key)
    }

    @Test fun `empty pois still returns transcript and conflicts`() {
        val response = PhotoTagResponse(
            transcript = listOf("Foo"),
            pois = emptyList(),
            unreadable = emptyList(),
            conflicts = listOf("unclear"),
        )
        val bundle = engine.buildProposals(response, 0, emptyMap())
        assertTrue(bundle.rows.isEmpty())
        assertEquals(listOf("Foo"), bundle.transcript)
        assertEquals(listOf("unclear"), bundle.conflicts)
    }

    @Test fun `opening hours compactor returns null for non mergeable`() {
        assertNull(OpeningHoursCompactor.compact("Mo-Fr ab 8 Uhr"))
    }

    @Test fun `opening hours compactor merges same time ranges`() {
        val input = "Mo 08:00-12:00; Tu 08:00-12:00"
        val compact = OpeningHoursCompactor.compact(input)
        assertNotNull(compact)
        assertTrue(compact.length < input.length)
        assertEquals("Mo,Tu 08:00-12:00", compact)
    }

    @Test fun `short opening hours are compacted in proposals`() {
        val input = "Mo 08:00-12:00; Tu 08:00-12:00"
        val response = responseFromSuggestions(tag("opening_hours", input, "observed", "clear"))
        val row = engine.buildProposals(response, 0, emptyMap()).rows.single()
        assertEquals("Mo,Tu 08:00-12:00", row.value)
    }

    @Test fun `duplicate phone values become conflict alternatives`() {
        val response = responseFromSuggestions(
            tag("phone", "+49 111", "observed", "clear"),
            PhotoTagSuggestion("+49 222", "phone", "+49 222", "observed", "clear"),
        )
        val rows = engine.buildProposals(response, 0, emptyMap()).rows
        assertEquals(2, rows.size)
        assertEquals("phone", rows[0].conflictGroup)
        assertEquals("phone", rows[1].conflictGroup)
        assertFalse(rows.any { it.selectedByDefault })
        val merged = engine.mergeAccepted(rows, setOf(rows[0].id))
        assertEquals(mapOf("phone" to "+49 111"), merged)
    }

    @Test fun `mixed contact schema keeps instagram and maps phone to contact phone`() {
        val response = responseFromSuggestions(
            tag("phone", "+49111", "observed", "clear"),
            PhotoTagSuggestion("@shop", "instagram", "shop", "observed", "clear"),
        )
        val rows = engine.buildProposals(
            response,
            0,
            mapOf("contact:phone" to "+49000", "contact:instagram" to "old"),
        ).rows
        assertEquals(2, rows.size)
        assertEquals("contact:phone", rows.single { it.value == "+49111" }.key)
        assertEquals("contact:instagram", rows.single { it.key.contains("instagram") }.key)
    }

    @Test fun `mobile is preserved separate from phone without contact prefix`() {
        val response = responseFromSuggestions(
            tag("mobile", "+49111", "observed", "clear"),
            tag("phone", "+49222", "observed", "clear"),
        )
        val keys = engine.buildProposals(response, 0, emptyMap()).rows.map { it.key }
        assertEquals(listOf("mobile", "phone"), keys.sorted())
    }

    @Test fun `value length 254 fits editor 255 and 256 blocked`() {
        val ok254 = "a".repeat(254)
        val blocked255 = "a".repeat(255)
        val rowOk = engine.buildProposals(
            responseFromSuggestions(tag("name", ok254, "observed", "clear")),
            0,
            emptyMap(),
        ).rows.single()
        assertNull(rowOk.blockReason)
        val row255 = engine.buildProposals(
            responseFromSuggestions(tag("name", blocked255, "observed", "clear")),
            0,
            emptyMap(),
        ).rows.single()
        assertEquals("too_long", row255.blockReason)
        assertFalse(row255.enabled)
    }

    @Test fun `unicode value length uses editor code unit rule`() {
        val surfing = "\uD83C\uDFC4".repeat(127) // 127 code points, 254 UTF-16 units
        assertEquals(254, surfing.length)
        val row = engine.buildProposals(
            responseFromSuggestions(tag("name", surfing, "observed", "clear")),
            0,
            emptyMap(),
        ).rows.single()
        assertNull(row.blockReason)
        val tooLong = surfing + "\uD83C\uDFC4"
        assertEquals(256, tooLong.length)
        val blocked = engine.buildProposals(
            responseFromSuggestions(tag("name", tooLong, "observed", "clear")),
            0,
            emptyMap(),
        ).rows.single()
        assertEquals("too_long", blocked.blockReason)
    }

    @Test fun `unsupported opening hours selectors do not crash proposal build`() {
        val response = responseFromSuggestions(
            PhotoTagSuggestion("x", "opening_hours", "week 1-52 Mo 08:00-12:00; week 53 Mo 09:00-12:00", "observed", "clear"),
        )
        val row = engine.buildProposals(response, 0, emptyMap()).rows.single()
        assertEquals("opening_hours", row.key)
    }

    @Test fun `plain number survives mixed schema and conflicting aliases are exclusive`() {
        val tags = mapOf("phone" to "+49000", "contact:instagram" to "handle")
        val response = responseFromSuggestions(
            tag("phone", "+49111", "observed", "clear"),
            tag("contact:phone", "+49222", "observed", "clear"),
        )
        for (existing in listOf(tags, emptyMap())) {
            val rows = engine.buildProposals(response, 0, existing).rows
            assertEquals(listOf("phone", "phone"), rows.map { it.key })
            assertTrue(rows.none { it.selectedByDefault })
            assertEquals(mapOf("phone" to "+49111"), engine.mergeAccepted(rows, setOf(rows.first().id)))
            assertTrue(engine.mergeAccepted(rows, rows.map { it.id }.toSet()).isEmpty())
        }
    }

    @Test fun `editor boundaries and invalid URLs block merge`() {
        for ((key, value) in listOf("a".repeat(255) to "x", "website" to "garbage",
            "website" to "javascript:alert(1)", "opening_hours" to ("\"" + "a".repeat(253) + "\""))) {
            val rows = engine.buildProposals(responseFromSuggestions(tag(key, value, "observed", "clear")),
                0, emptyMap()).rows
            assertFalse(rows.single().enabled)
        }
    }

    @Test fun `compaction rejects overnight and holiday overrides`() {
        assertNull(OpeningHoursCompactor.compact("Mo 20:00-02:00; Tu 20:00-02:00"))
        assertNull(OpeningHoursCompactor.compact("Mo 08:00-12:00; PH 08:00-12:00"))
    }

    @Test fun `long disjoint seasonal hours fit editor without losing selectors or times`() {
        val months = listOf("Jan", "Feb", "Mar")
        val days = listOf("Mo", "Tu", "We", "Th", "Fr")
        val input = months.flatMap { month -> days.map { "$month: $it 08:00-16:00" } }.joinToString("; ")
        assertTrue(input.length > 255)
        val response = responseFromSuggestions(tag("opening_hours", input, "observed", "clear"))
        val row = engine.buildProposals(response, 0, emptyMap()).rows.single()
        assertTrue(row.enabled, row.blockReason)
        assertEquals(months.joinToString("; ") { "$it: Mo,Tu,We,Th,Fr 08:00-16:00" }, row.value)
    }

    private fun responseFromSuggestions(vararg tags: PhotoTagSuggestion): PhotoTagResponse = PhotoTagResponse(
        transcript = listOf("x"),
        pois = listOf(PhotoTagPoi(business = "Test", location = "", tags = tags.toList())),
        unreadable = emptyList(),
        conflicts = emptyList(),
    )

    private fun tag(
        key: String,
        value: String,
        basis: String,
        legibility: String,
        evidence: String = value,
    ) = PhotoTagSuggestion(evidence = evidence, key = key, value = value, basis = basis, legibility = legibility)
}