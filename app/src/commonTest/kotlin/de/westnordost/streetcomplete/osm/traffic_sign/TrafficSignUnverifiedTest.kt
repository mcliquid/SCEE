package de.westnordost.streetcomplete.osm.traffic_sign

import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryAdd
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryDelete
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryModify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Unverified proposals for DE:250/DE:260 with exceptions that no curated rule covers
 *  (TrafficSignUnverified.kt) */
class TrafficSignUnverifiedTest {

    private val F = TrafficSignDirection.FORWARD
    private val B = TrafficSignDirection.BACKWARD
    private val track = "highway" to "track"
    private val road = "highway" to "residential"

    private fun signs(forward: String?, backward: String? = forward) = TrafficSignWaySigns(
        forward?.let { if (it == "none") TrafficSignValue.NONE else parseDE(it) },
        backward?.let { if (it == "none") TrafficSignValue.NONE else parseDE(it) },
    )

    private fun derive(tags: Map<String, String>, forward: String?, backward: String? = forward) =
        signs(forward, backward).deriveWayTags(tags)

    private fun TrafficSignWayTagging.unverified() = proposals.filter { it.confidence == ProposalConfidence.UNVERIFIED }
    private fun TrafficSignWayTagging.verified() = proposals.filter { it.confidence == ProposalConfidence.VERIFIED }
    private fun TrafficSignWayTagging.confirm(vararg p: TagProposal) = p.associate { it.id to it.fingerprint }
    private fun TrafficSignWayTagging.confirmAll() = proposals.associate { it.id to it.fingerprint }

    /** what the quest and the overlay write: [TrafficSignWaySigns.applyTo] on the tags as they are */
    private fun save(tags: Map<String, String>, signs: TrafficSignWaySigns, confirmed: Map<String, String>?): Map<String, String> {
        val builder = StringMapChangesBuilder(tags)
        signs.applyTo(builder, confirmed)
        val m = tags.toMutableMap()
        for (c in builder.create().changes) when (c) {
            is StringMapEntryAdd -> m[c.key] = c.value
            is StringMapEntryModify -> m[c.key] = c.value
            is StringMapEntryDelete -> m.remove(c.key)
        }
        return m
    }

    private fun TagProposal.tags() = changes.associate { (it as TrafficSignTagChange.Set).key to it.value }

    /* ------------------------------------------ grammar ------------------------------------------ */

    @Test fun `directional consolidation never removes the basis of an exception`() {
        for (dir in TrafficSignDirection.entries) {
            val tags = mapOf(road, "motor_vehicle" to "yes", "motor_vehicle:${dir.osmSuffix}" to "no")
            for (survey in listOf(null, "DE:260,1022-11")) {
                val s = if (dir == F) signs(survey, "DE:260") else signs("DE:260", survey)
                val t = s.deriveWayTags(tags)
                assertTrue(t.verified().none { it.isPreselected })
                for (mask in 0 until (1 shl t.proposals.size)) {
                    val chosen = t.proposals.filterIndexed { i, _ -> mask and (1 shl i) != 0 }
                    val result = save(tags, s, t.confirm(*chosen.toTypedArray()))
                    assertEquals("no", result["motor_vehicle:${dir.osmSuffix}"] ?: result["motor_vehicle"])
                    val builder = StringMapChangesBuilder(tags)
                    s.applyTo(builder, t.confirm(*chosen.toTypedArray()))
                    assertEquals(chosen.any { it.confidence == ProposalConfidence.UNVERIFIED }, builder.create().requireOriginalTags)
                }
            }
        }
    }

    @Test fun `access matrix respects effective restrictions`() {
        val example = "DE:260,1026-36,1022-11"
        for ((key, values) in mapOf(
            "access" to "no private destination", "vehicle" to "no",
            "motor_vehicle" to "yes no destination", "motorcar" to "yes no",
            "mofa" to "no", "moped" to "yes no", "motorcycle" to "yes no",
            "taxi" to "yes no", "hgv" to "yes no designated", "oneway" to "yes -1",
            // highway=path: a classification as track is proposed, see TrafficSignClassificationTest
            "highway" to "footway motorway steps cycleway pedestrian busway",
            "access:conditional" to "yes", "mofa:conditional" to "no", "hgv:lanes" to "yes",
        )) for (v in values.split(' ')) {
            val tags = mapOf(road, key to v)
            val t = derive(tags, example)
            if (key in setOf("motor_vehicle", "mofa") || (v == "yes" && key in setOf("motorcar", "moped", "motorcycle", "hgv"))) {
                val p = t.unverified().single()
                assertFalse(p.isPreselected)
                assertEquals(tags + ("traffic_sign" to example), save(tags, signs(example), null))
                val corrected = save(tags, signs(example), t.confirm(p))
                assertEquals("agricultural", corrected["motor_vehicle"])
                assertEquals("yes", corrected["mofa"])
                if (key !in setOf("motor_vehicle", "mofa")) assertNull(corrected[key])
                continue
            }
            assertTrue(t.unverified().isEmpty(), tags.toString())
            assertTrue(t.unverifiedBlockedBy.any { it.key == key }, tags.toString())
            assertEquals(tags + ("traffic_sign" to example), save(tags, signs(example), t.confirmAll()))
        }
        for (extra in listOf("access" to "yes", "vehicle" to "yes", "motor_vehicle" to "agricultural",
            "bicycle" to "yes", "bicycle" to "no", "mofa" to "yes")) {
            val tags = mapOf(road, extra)
            val result = save(tags, signs(example), derive(tags, example).confirmAll())
            assertEquals("agricultural", result["motor_vehicle"])
            assertEquals("yes", result["mofa"])
            assertEquals(extra.second, result[extra.first])
        }
        for (main in listOf("250", "260")) {
            val taxi = mapOf(road, "taxi" to "no")
            val s = signs("DE:$main,1026-30")
            val t = s.deriveWayTags(taxi)
            assertEquals("no", save(taxi, s, null)["taxi"])
            assertEquals("yes", save(taxi, s, t.confirm(t.unverified().single()))["taxi"])
            assertTrue(derive(mapOf(road, "oneway" to "-1", "oneway:bicycle" to "no"), "DE:$main,1022-11").unverified().isEmpty())
        }
    }

    @Test fun `every subset of existing ban exemptions preserves other modes`() {
        val modes = mapOf("1022-11" to setOf("mofa"), "1022-12" to setOf("motorcycle", "moped", "mofa"),
            "1024-10" to setOf("motorcar"), "1026-30" to setOf("taxi"), "1022-10" to setOf("bicycle"))
        for ((main, key) in listOf("250" to "vehicle", "260" to "motor_vehicle")) {
            val tags = mapOf(road, key to "no")
            val types = modes.keys.filter { main == "250" || it != "1022-10" }
            for (mask in 1 until (1 shl types.size)) {
                val selected = types.filterIndexed { i, _ -> mask and (1 shl i) != 0 }
                val sign = "DE:$main," + selected.joinToString(",")
                val t = derive(tags, sign)
                val proposals = t.unverified()
                assertEquals(selected.flatMap { modes.getValue(it) }.toSet(), proposals.flatMap { it.tags().keys }.toSet(), sign)
                for (subset in 0 until (1 shl proposals.size)) {
                    val chosen = proposals.filterIndexed { i, _ -> subset and (1 shl i) != 0 }
                    val allowed = chosen.flatMap { modes.getValue(it.id.substringAfter(':')) }.associateWith { "yes" }
                    assertEquals(tags + ("traffic_sign" to sign) + allowed, save(tags, signs(sign), t.confirm(*chosen.toTypedArray())), sign)
                }
            }
        }
    }

    @Test fun `overlapping exemptions stay atomic with an existing ban`() {
        val tags = mapOf(road, "motor_vehicle" to "no")
        val t = derive(tags, "DE:260,1022-11,1022-12")
        assertEquals(setOf("mofa", "moped", "motorcycle"), t.unverified().single().tags().keys)
    }

    @Test fun `every allowed combination adds only the confirmed group in the surveyed direction`() {
        for (main in listOf("250", "260")) {
            val types = listOf("1022-11", "1022-12", "1024-10", "1026-30") +
                if (main == "250") listOf("1022-10") else emptyList()
            for (value in listOf("", "1020-30", "1026-35", "1026-36", "1026-37", "1026-38"))
                for (mask in 1 until (1 shl types.size)) {
                    val sign = (listOf("DE:$main", value) + types.filterIndexed { i, _ -> mask and (1 shl i) != 0 })
                        .filter { it.isNotEmpty() }.joinToString(",")
                    for (dir in TrafficSignDirection.entries) {
                        val s = if (dir == F) signs(sign, null) else signs(sign, null).reversed()
                        val tags = mapOf(road, "access" to "yes", "moped:${dir.opposite.osmSuffix}" to "yes")
                        val t = s.deriveWayTags(tags)
                        val p = t.unverified().single()
                        assertFalse(p.isPreselected)
                        assertTrue(p.changes.all { it is TrafficSignTagChange.Set && it.previousValue == null &&
                            it.key.endsWith(":${dir.osmSuffix}") && it.key.substringBefore(':') in
                            setOf("vehicle", "motor_vehicle", "mofa", "motorcycle", "moped", "bicycle", "motorcar", "taxi") })
                        val onlySigns = tags + ("traffic_sign:${dir.osmSuffix}" to sign)
                        assertEquals(onlySigns, save(tags, s, null))
                        assertEquals(onlySigns, save(tags, s, mapOf("unverified:mofa" to p.fingerprint)))
                        assertEquals(onlySigns + p.tags(), save(tags, s, t.confirm(p)))
                    }
                }
        }
    }

    @Test fun `unsupported combinations stay signs only across countries`() {
        for (v in listOf(parseDE("DE:260,1020-30,1026-36"), parseDE("DE:260,1022-11,1040-30[16-18]"),
            parseDE("DE:239,1022-10,1020-30"), parseTrafficSignValue("FR:B0,M4a,M4b",
                requireNotNull(TrafficSignTestData.bundledCatalogues.get("FR"))))) {
            val t = TrafficSignWaySigns.both(v).deriveWayTags(mapOf(road))
            assertTrue(t.proposals.isEmpty(), v.toString())
            assertEquals(t.signChanges, t.changes)
        }
    }

    @Test fun `the example of the issue`() {
        val tags = mapOf(track)
        val t = derive(tags, "DE:260,1026-36,1022-11")
        assertEquals(TrafficSignDerivation.TRAFFIC_SIGN_ONLY, t.derivation)
        assertEquals(t.signChanges, t.changes)
        assertTrue(t.verified().isEmpty())
        val p = t.unverified().single()
        assertEquals(mapOf("motor_vehicle" to "agricultural", "mofa" to "yes"), p.tags())
        assertEquals(ProposalKind.NEW, p.kind)
        assertNull(p.direction)
        assertFalse(p.isPreselected)
        // nothing but the signs without a confirmation
        assertEquals(mapOf(track, "traffic_sign" to "DE:260,1026-36,1022-11"), save(tags, t.let { signs("DE:260,1026-36,1022-11") }, null))
        assertEquals(
            mapOf(track, "traffic_sign" to "DE:260,1026-36,1022-11", "motor_vehicle" to "agricultural", "mofa" to "yes"),
            save(tags, signs("DE:260,1026-36,1022-11"), t.confirm(p))
        )
    }

    @Test fun `the order of the additional signs does not change the proposal, but is kept`() {
        val tags = mapOf(track)
        val a = derive(tags, "DE:260,1026-36,1022-11").unverified().single()
        val b = derive(tags, "DE:260,1022-11,1026-36").unverified().single()
        assertEquals(a.changes, b.changes)
        assertEquals(a.id, b.id)
        assertEquals("DE:260,1022-11,1026-36", save(tags, signs("DE:260,1022-11,1026-36"), null)["traffic_sign"])
        // but a confirmation is for the signs as they were shown
        val confirmed = derive(tags, "DE:260,1026-36,1022-11").let { it.confirm(it.unverified().single()) }
        assertEquals(null, save(tags, signs("DE:260,1022-11,1026-36"), confirmed)["mofa"])
    }

    @Test fun `all allowed exceptions with both bans`() {
        val cases = listOf(
            "DE:250,1022-10" to mapOf("vehicle" to "no", "bicycle" to "yes"),
            "DE:250,1022-10,1022-11" to mapOf("vehicle" to "no", "bicycle" to "yes", "mofa" to "yes"),
            "DE:250,1020-30,1022-10" to mapOf("vehicle" to "destination", "bicycle" to "yes"),
            "DE:260,1022-12" to mapOf("motor_vehicle" to "no", "motorcycle" to "yes", "moped" to "yes", "mofa" to "yes"),
            "DE:260,1024-10" to mapOf("motor_vehicle" to "no", "motorcar" to "yes"),
            "DE:260,1026-30" to mapOf("motor_vehicle" to "no", "taxi" to "yes"),
            "DE:260,1026-35,1022-11" to mapOf("motor_vehicle" to "delivery", "mofa" to "yes"),
            "DE:260,1026-37,1022-11" to mapOf("motor_vehicle" to "forestry", "mofa" to "yes"),
            "DE:260,1026-38,1024-10" to mapOf("motor_vehicle" to "agricultural;forestry", "motorcar" to "yes"),
            // two signs that allow the same type: one tag
            "DE:260,1022-11,1022-12" to mapOf("motor_vehicle" to "no", "mofa" to "yes", "motorcycle" to "yes", "moped" to "yes"),
        )
        for ((value, expected) in cases) {
            val t = derive(mapOf(road), value)
            assertTrue(t.verified().isEmpty(), value)
            assertEquals(expected, t.unverified().single().tags(), value)
        }
    }

    @Test fun `curated combinations stay verified`() {
        for (value in listOf("DE:250", "DE:260", "DE:250,1020-30", "DE:260,1020-30", "DE:260,1026-36")) {
            val t = derive(mapOf(track), value)
            assertTrue(t.unverified().isEmpty(), value)
        }
    }

    @Test fun `nothing for combinations outside the grammar`() {
        for (value in listOf(
            "DE:250,1024-12",              // hgv: not clear enough
            "DE:260,1026-32",              // bus/psv
            "DE:260,1022-10",              // bicycles are not forbidden by 260
            "DE:260,1026-36,1026-37",      // two values
            "DE:260,1026-36",              // no type exception (and curated)
            "DE:260,1022-11,1022-11",      // duplicate
            "DE:260,1022-11,1020-30,1053-33", // an unknown or other additional sign
            "DE:260,1022-11;DE:250,1022-11",  // more than one main sign
            "DE:251,1022-11",              // other main sign
            "DE:274[50],1022-11",
        )) {
            val t = derive(mapOf(road), value)
            assertTrue(t.unverified().isEmpty(), value)
        }
    }

    @Test fun `the catalogue alone never adds anything`() {
        // a modifier the catalogue knows as exception but that is not on the fixed lists
        val t = derive(mapOf(road), "DE:260,1026-33")
        assertTrue(t.unverified().isEmpty())
    }

    /* --------------------------------------- existing tags --------------------------------------- */

    @Test fun `the ban already in effect gives the exceptions one by one`() {
        val tags = mapOf(road, "motor_vehicle" to "no")
        val t = derive(tags, "DE:260,1022-11,1024-10")
        val u = t.unverified()
        assertEquals(setOf("unverified:1022-11", "unverified:1024-10"), u.map { it.id }.toSet())
        assertEquals(mapOf("mofa" to "yes"), u.single { it.id == "unverified:1022-11" }.tags())
        // each subset can be saved and is consistent: the ban is there already
        for (subset in listOf(emptyList(), listOf(u[0]), listOf(u[1]), u)) {
            val result = save(tags, signs("DE:260,1022-11,1024-10"), t.confirm(*subset.toTypedArray()))
            assertEquals("no", result["motor_vehicle"])
            for (p in u) assertEquals(if (p in subset) "yes" else null, result[p.tags().keys.single()], "$subset")
        }
    }

    @Test fun `an exception already tagged is not proposed again`() {
        val tags = mapOf(road, "motor_vehicle" to "no", "mofa" to "yes")
        val t = derive(tags, "DE:260,1022-11,1024-10")
        assertEquals(mapOf("motorcar" to "yes"), t.unverified().single().tags())
        // all done
        assertTrue(derive(mapOf(road, "motor_vehicle" to "no", "mofa" to "yes", "motorcar" to "yes"), "DE:260,1022-11,1024-10").proposals.isEmpty())
    }

    @Test fun `the ban is never proposed without its exceptions`() {
        val tags = mapOf(road, "mofa" to "yes")
        val p = derive(tags, "DE:260,1022-11,1024-10").unverified().single()
        // mofa=yes is there already, motorcar is part of the same proposal as the ban
        assertEquals(mapOf("motor_vehicle" to "no", "motorcar" to "yes"), p.tags())
    }

    @Test fun `a direct conflict is an explicit correction with the previous value`() {
        for ((key, old) in listOf("motor_vehicle" to "yes", "motor_vehicle" to "destination", "mofa" to "no")) {
            val tags = mapOf(road, key to old)
            val s = signs("DE:260,1022-11")
            val t = s.deriveWayTags(tags)
            val p = t.unverified().single()
            assertEquals(ProposalKind.CONFLICT, p.kind)
            assertEquals(old, (p.changes.single { it.key == key } as TrafficSignTagChange.Set).previousValue)
            assertEquals(old, save(tags, s, null)[key])
            assertEquals(mapOf(road, "traffic_sign" to "DE:260,1022-11", "motor_vehicle" to "no", "mofa" to "yes"),
                save(tags, s, t.confirm(p)))
        }
    }

    @Test fun `existing compatible general access tags`() {
        // the ban already tagged: only the exception
        val tags = mapOf(road, "motor_vehicle" to "no")
        assertEquals(mapOf("mofa" to "yes"), derive(tags, "DE:260,1022-11").unverified().single().tags())
        // access=yes and vehicle=yes stay, like with the verified rule for DE:260: the more
        // specific tags apply
        for (general in listOf("access" to "yes", "vehicle" to "yes")) {
            val t = derive(mapOf(road, general), "DE:260,1022-11")
            assertEquals(derive(mapOf(road, general), "DE:260").verified().single().tags(), t.unverified().single().tags() - "mofa", "$general")
        }
    }

    @Test fun `existing specific access tags block`() {
        // allowing what the ban forbids
        for (specific in listOf("motorcar" to "permissive", "hgv" to "designated")) {
            val t = derive(mapOf(road, specific), "DE:260,1022-11")
            assertTrue(t.unverified().isEmpty(), "$specific")
            assertTrue(t.unverifiedBlockedBy.any { it.key == specific.first }, "$specific")
        }
        // forbidding what the ban forbids anyway: consistent, stays
        val t = derive(mapOf(road, "taxi" to "no"), "DE:260,1022-11")
        assertEquals(mapOf("motor_vehicle" to "no", "mofa" to "yes"), t.unverified().single().tags())
    }

    @Test fun `conditional and lane tags block`() {
        for (extra in listOf("motor_vehicle:conditional" to "no @ (22:00-06:00)", "access:lanes" to "yes|no")) {
            val t = derive(mapOf(road, extra), "DE:260,1022-11")
            assertTrue(t.unverified().isEmpty(), "$extra")
            assertTrue(t.unverifiedBlockedBy.any { it.key == extra.first }, "$extra")
        }
    }

    @Test fun `access changes never touch highway conditions or lanes and replacements require confirmation`() {
        val all = listOf(
            "DE:260,1026-36,1022-11", "DE:250,1022-10,1022-11", "DE:260,1022-12", "DE:260,1026-30",
        ).flatMap { derive(mapOf(track), it).unverified() + derive(mapOf(road, "motor_vehicle" to "no"), it).unverified() }
        assertTrue(all.isNotEmpty())
        for (p in all) for (c in p.changes) {
            assertTrue(c is TrafficSignTagChange.Set, "$c")
            if (c.previousValue != null) {
                assertEquals(TrafficSignTagChange.Set("motor_vehicle", "agricultural", "no"), c)
                assertFalse(p.isPreselected)
                assertEquals(ProposalKind.CONFLICT, p.kind)
            }
            assertFalse(c.key.startsWith("highway") || ":conditional" in c.key || ":lanes" in c.key, c.key)
        }
    }

    /* ----------------------------------------- directions ----------------------------------------- */

    @Test fun `different signs per direction give directional tags`() {
        val t = derive(mapOf(road), "DE:260,1022-11", "DE:260,1024-10")
        val u = t.unverified().associateBy { it.direction }
        assertEquals(mapOf("motor_vehicle:forward" to "no", "mofa:forward" to "yes"), u.getValue(F).tags())
        assertEquals(mapOf("motor_vehicle:backward" to "no", "motorcar:backward" to "yes"), u.getValue(B).tags())
        assertTrue(u.getValue(F).fingerprint != u.getValue(B).fingerprint)
        // one direction confirmed only
        val result = save(mapOf(road), signs("DE:260,1022-11", "DE:260,1024-10"), t.confirm(u.getValue(F)))
        assertEquals("yes", result["mofa:forward"])
        assertNull(result["motorcar:backward"])
        assertNull(result["motor_vehicle:backward"])
    }

    @Test fun `verified and unverified in different directions`() {
        val tags = mapOf(road)
        val t = derive(tags, "DE:260", "DE:260,1022-11")
        val v = t.verified().single()
        val u = t.unverified().single()
        assertEquals(F, v.direction)
        assertEquals(B, u.direction)
        assertTrue(v.isPreselected)
        assertFalse(u.isPreselected)
        // default: only the verified one
        val default = save(tags, signs("DE:260", "DE:260,1022-11"), null)
        assertEquals("no", default["motor_vehicle:forward"])
        assertNull(default["motor_vehicle:backward"])
        assertNull(default["mofa:backward"])
        val both = save(tags, signs("DE:260", "DE:260,1022-11"), t.confirmAll())
        assertEquals("yes", both["mofa:backward"])
        assertEquals("no", both["motor_vehicle:backward"])
    }

    @Test fun `no effect on the unsurveyed direction`() {
        val tags = mapOf(road, "traffic_sign:backward" to "DE:260,1022-11")
        val t = derive(tags, "DE:260,1024-10", null)
        val u = t.unverified().single()
        assertEquals(F, u.direction)
        assertTrue(u.changes.all { it.key.endsWith(":forward") })
        val result = save(tags, signs("DE:260,1024-10", null), t.confirmAll())
        assertEquals("DE:260,1022-11", result["traffic_sign:backward"])
        assertTrue(result.keys.none { it.endsWith(":backward") && it != "traffic_sign:backward" })
    }

    @Test fun `a changed directional restriction or unknown value requires manual review`() {
        for (extra in listOf("motor_vehicle" to "unknown", "mofa" to "use_sidepath",
            "mofa:forward" to "no", "motorcar:forward" to "yes")) {
            val tags = mapOf(road, extra)
            val s = signs("DE:260,1022-11", null)
            val t = s.deriveWayTags(tags)
            assertTrue(t.unverified().isEmpty(), "$extra")
            assertEquals(tags + ("traffic_sign:forward" to "DE:260,1022-11"), save(tags, s, t.confirmAll()))
        }
    }

    @Test fun `no deletion affecting the opposite direction`() {
        val tags = mapOf(road, "motorcar" to "yes")
        val t = derive(tags, "DE:260,1022-11", null)
        assertTrue(t.unverified().isEmpty())
        assertEquals(tags + ("traffic_sign:forward" to "DE:260,1022-11"), save(tags, signs("DE:260,1022-11", null), t.confirmAll()))
    }

    @Test fun `blocked in one direction only`() {
        val tags = mapOf(road, "mofa:backward" to "no")
        val t = derive(tags, "DE:260,1022-11")
        val u = t.unverified().single()
        assertEquals(F, u.direction)
        assertEquals(B, t.unverifiedBlockedBy.single().direction)
    }

    /* --------------------------------------- confirmations --------------------------------------- */

    @Test fun `a confirmation is invalid after the signs change`() {
        val tags = mapOf(track)
        val shown = derive(tags, "DE:260,1026-36,1022-11")
        val confirmed = shown.confirmAll()
        // other value sign, same exception tags: different proposal
        val now = signs("DE:260,1026-37,1022-11")
        val result = save(tags, now, confirmed)
        assertNull(result["mofa"])
        assertNull(result["motor_vehicle"])
        assertEquals("DE:260,1026-37,1022-11", result["traffic_sign"])
    }

    @Test fun `a confirmation is invalid after relevant tags change`() {
        val shown = derive(mapOf(road, "motor_vehicle" to "no"), "DE:260,1022-11,1024-10")
        val confirmed = shown.confirmAll()
        // between preview and save, somebody tagged motorcar=yes: same proposal id for mofa, other basis
        val now = mapOf(road, "motor_vehicle" to "no", "motorcar" to "yes")
        val t = derive(now, "DE:260,1022-11,1024-10")
        val c = t.confirmedChanges(confirmed)
        assertTrue("unverified:1022-11" in c.outdated)
        assertNull(save(now, signs("DE:260,1022-11,1024-10"), confirmed)["mofa"])
        // and the ban that was tagged in the meantime: a confirmed atomic proposal is gone
        val shown2 = derive(mapOf(road), "DE:260,1022-11")
        val now2 = mapOf(road, "motor_vehicle" to "agricultural")
        val r = save(now2, signs("DE:260,1022-11"), shown2.confirmAll())
        assertEquals("agricultural", r["motor_vehicle"])
        assertNull(r["mofa"])
    }

    @Test fun `a confirmation of a verified proposal is invalid after the signs change`() {
        val tags = mapOf(road)
        val shown = derive(tags, "DE:260", "DE:260")
        val confirmed = shown.confirmAll()
        // the other direction now has an exception: the general ban is no longer the same proposal
        val result = save(tags, signs("DE:260", "DE:260,1022-11"), confirmed)
        assertNull(result["motor_vehicle"])
        assertNull(result["motor_vehicle:forward"])
    }

    @Test fun `nothing unverified is applied without an explicit confirmation`() {
        for ((tags, value) in listOf(
            mapOf(track) to "DE:260,1026-36,1022-11",
            mapOf(road) to "DE:250,1022-10,1022-11",
            mapOf(road, "motor_vehicle" to "no") to "DE:260,1022-11,1024-10",
        )) {
            val t = derive(tags, value)
            assertTrue(t.unverified().isNotEmpty(), value)
            // default (null), nothing confirmed, only the verified ones confirmed
            for (confirmed in listOf(null, emptyMap(), t.confirm(*t.verified().toTypedArray()))) {
                val result = save(tags, signs(value), confirmed)
                assertEquals(tags + ("traffic_sign" to value), result, "$value $confirmed")
            }
        }
    }
}
