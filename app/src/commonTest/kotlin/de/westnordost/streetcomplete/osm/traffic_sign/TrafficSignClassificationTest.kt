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

/** The unverified classification highway=path -> highway=track and independent access proposals (CLASSIFICATION in TrafficSignUnverified.kt) */
class TrafficSignClassificationTest {

    private val path = "highway" to "path"
    private val issue = "DE:260,1026-36,1022-11"

    private fun signs(forward: String?, backward: String? = forward) = TrafficSignWaySigns(
        forward?.let { parseDE(it) }, backward?.let { parseDE(it) },
    )

    private fun derive(tags: Map<String, String>, forward: String?, backward: String? = forward) =
        signs(forward, backward).deriveWayTags(tags)

    private fun TrafficSignWayTagging.unverified() = proposals.filter { it.confidence == ProposalConfidence.UNVERIFIED }
    private fun TrafficSignWayTagging.classification() = proposals.singleOrNull { it.id == CLASSIFICATION_ID }
    private fun TrafficSignWayTagging.access() = unverified().filter { it.family == ProposalFamily.BAN }
    private fun TrafficSignWayTagging.confirm(vararg p: TagProposal) = p.associate { it.id to it.fingerprint }

    /** what quest and overlay write */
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

    private fun signsOnly(tags: Map<String, String>, value: String = issue) = tags + ("traffic_sign" to value)

    /* ------------------------------------------- the case of the issue ------------------------------------------- */

    @Test fun `highway=path with the signs of the issue`() {
        val t = derive(mapOf(path), issue)
        val c = t.classification()!!
        assertEquals(listOf(TrafficSignTagChange.Set("highway", "track", "path")), c.changes)
        assertEquals(ProposalConfidence.UNVERIFIED, c.confidence)
        assertTrue(c.changesWayType)
        assertNull(c.direction)
        assertFalse(c.isPreselected)
        val a = t.access().single()
        assertEquals(
            listOf(TrafficSignTagChange.Set("motor_vehicle", "agricultural", null), TrafficSignTagChange.Set("mofa", "yes", null)),
            a.changes
        )
        assertNull(a.dependsOn)
        assertFalse(a.isPreselected)
        // highway=path is not shown as blocking any more
        assertTrue(t.unverifiedBlockedBy.isEmpty())
    }

    @Test fun `no confirmation, only the signs`() {
        val tags = mapOf(path)
        val t = derive(tags, issue)
        for (confirmed in listOf<Map<String, String>?>(null, emptyMap())) {
            assertEquals(signsOnly(tags), save(tags, signs(issue), confirmed))
        }
    }

    @Test fun `only the classification confirmed`() {
        val tags = mapOf(path)
        val t = derive(tags, issue)
        assertEquals(
            mapOf("highway" to "track", "traffic_sign" to issue),
            save(tags, signs(issue), t.confirm(t.classification()!!))
        )
    }

    @Test fun `classification and access confirmed`() {
        val tags = mapOf(path)
        val t = derive(tags, issue)
        assertEquals(
            mapOf("highway" to "track", "traffic_sign" to issue, "motor_vehicle" to "agricultural", "mofa" to "yes"),
            save(tags, signs(issue), t.confirm(t.classification()!!, t.access().single()))
        )
    }

    @Test fun `access without classification is valid on a path`() {
        val tags = mapOf(path)
        val t = derive(tags, issue)
        val confirmed = t.confirm(t.access().single())
        assertEquals(signsOnly(tags) + mapOf("motor_vehicle" to "agricultural", "mofa" to "yes"), save(tags, signs(issue), confirmed))
        assertTrue(t.confirmedChanges(confirmed).outdated.isEmpty())
    }

    @Test fun `the order of the additional signs does not matter`() {
        val a = derive(mapOf(path), "DE:260,1026-36,1022-11")
        val b = derive(mapOf(path), "DE:260,1022-11,1026-36")
        assertEquals(a.classification()!!.changes, b.classification()!!.changes)
        assertEquals(a.access().single().changes, b.access().single().changes)
    }

    @Test fun `all signs that indicate a track`() {
        for ((value, access) in listOf(
            "DE:260,1026-36,1022-11" to mapOf("motor_vehicle" to "agricultural", "mofa" to "yes"),
            "DE:260,1026-37,1022-11" to mapOf("motor_vehicle" to "forestry", "mofa" to "yes"),
            "DE:260,1026-38,1024-10" to mapOf("motor_vehicle" to "agricultural;forestry", "motorcar" to "yes"),
            "DE:250,1026-36,1022-10" to mapOf("vehicle" to "agricultural", "bicycle" to "yes"),
        )) {
            val t = derive(mapOf(path), value)
            assertTrue(t.classification() != null, value)
            assertEquals(access, t.access().single().changes.associate { (it as TrafficSignTagChange.Set).key to it.value }, value)
        }
    }

    /* --------------------------------------------- limits --------------------------------------------- */

    @Test fun `not from the ban alone or from other additional signs`() {
        // 250/260 with only vehicle types, residents (rather service), delivery
        for (value in listOf("DE:260,1022-11", "DE:250,1022-10", "DE:260,1020-30,1022-11", "DE:260,1026-35,1022-11")) {
            val t = derive(mapOf(path), value)
            assertNull(t.classification(), value)
            assertEquals(ProposalFamily.BAN, t.access().single().family)
            assertEquals(signsOnly(mapOf(path), value), save(mapOf(path), signs(value), null))
        }
    }

    @Test fun `no other highway is reclassified`() {
        for (highway in listOf("footway", "cycleway", "bridleway", "steps", "pedestrian")) {
            val t = derive(mapOf("highway" to highway), issue)
            assertNull(t.classification(), highway)
            assertTrue(t.unverified().isEmpty(), highway)
        }
        // roads: as before, no classification and nothing that depends on it
        for (highway in listOf("track", "service", "unclassified", "residential")) {
            val t = derive(mapOf("highway" to highway), issue)
            assertNull(t.classification(), highway)
            assertTrue(t.access().all { it.dependsOn == null }, highway)
        }
    }

    @Test fun `the surveyed path keeps its designation under every selection`() {
        val tags = mapOf(path, "foot" to "designated", "bicycle" to "designated", "segregated" to "no", "name" to "Test")
        val t = derive(tags, issue)
        assertTrue(t.unverifiedBlockedBy.isEmpty())
        val access = t.access().single()
        val track = t.classification()!!
        for (c in listOf(false, true)) for (a in listOf(false, true)) {
            val chosen = listOfNotNull(track.takeIf { c }, access.takeIf { a })
            val expected = signsOnly(tags).toMutableMap()
            if (c) expected["highway"] = "track"
            if (a) expected.putAll(mapOf("motor_vehicle" to "agricultural", "mofa" to "yes"))
            assertEquals(expected, save(tags, signs(issue), t.confirm(*chosen.toTypedArray())))
        }
    }

    @Test fun `corrections and removal are one explicit access decision`() {
        val tags = mapOf(path, "motor_vehicle" to "no", "mofa" to "no", "motorcar" to "yes", "surface" to "gravel")
        val t = derive(tags, issue)
        val p = t.access().single()
        assertFalse(p.isPreselected)
        assertEquals(ProposalKind.CONFLICT, p.kind)
        assertTrue(TrafficSignTagChange.Remove("motorcar", "yes") in p.changes)
        assertEquals(signsOnly(tags), save(tags, signs(issue), null))
        assertEquals(signsOnly(tags) + ("highway" to "track"), save(tags, signs(issue), t.confirm(t.classification()!!)))
        val result = signsOnly(tags) - "motorcar" + mapOf("motor_vehicle" to "agricultural", "mofa" to "yes")
        assertEquals(result, save(tags, signs(issue), t.confirm(p)))
        val builder = StringMapChangesBuilder(tags)
        signs(issue).applyTo(builder, t.confirm(p))
        assertTrue(builder.create().requireOriginalTags)
        val changed = tags + ("mofa" to "yes")
        assertEquals(signsOnly(changed), save(changed, signs(issue), t.confirm(p)))
        val removal = derive(result + ("motorcar" to "yes"), issue).access().single()
        assertEquals(ProposalKind.REMOVAL, removal.kind)
        assertFalse(removal.isPreselected)
        assertTrue(derive(result + ("motorcar" to "yes"), issue).confirmedChanges(null).remainingExceptions.isEmpty())
    }

    @Test fun `conditional, lane and oneway tags are not bypassed`() {
        for (extra in listOf(
            "motor_vehicle:conditional" to "no @ (22:00-06:00)",
            "access:lanes" to "yes|no",
            "oneway" to "yes",
            "oneway:mofa" to "yes",
        )) {
            val t = derive(mapOf(path, extra), issue)
            assertNull(t.classification(), "$extra")
            assertTrue(t.unverified().isEmpty(), "$extra")
        }
    }

    /* ------------------------------------------- directions ------------------------------------------- */

    @Test fun `never for one direction only`() {
        // different signs per direction
        assertNull(derive(mapOf(path), issue, "DE:260,1026-36,1022-12").classification())
        assertEquals(2, derive(mapOf(path), issue, "DE:260,1026-36,1022-12").access().size)
        // the other direction not surveyed
        val oneSided = derive(mapOf(path), issue, null)
        assertNull(oneSided.classification())
        assertTrue(oneSided.access().single().changes.all { it.key.endsWith(":forward") })
        // the other direction has no signs
        assertNull(derive(mapOf(path), issue, "none").classification())
        // the same signs, but access tagged differently per direction
        val directional = derive(mapOf(path, "mofa:backward" to "yes"), issue)
        assertNull(directional.classification())
        assertTrue(directional.unverified().none { it.dependsOn == CLASSIFICATION_ID })
    }

    @Test fun `the unsurveyed direction keeps its signs`() {
        val tags = mapOf(path, "traffic_sign:backward" to "DE:260")
        val t = derive(tags, issue, null)
        assertNull(t.classification())
        assertEquals("DE:260", save(tags, signs(issue, null), t.proposals.associate { it.id to it.fingerprint })["traffic_sign:backward"])
    }

    /* ---------------------------------------- changes in between ---------------------------------------- */

    @Test fun `highway changed between preview and save`() {
        val shown = derive(mapOf(path), issue)
        val confirmed = shown.confirm(shown.classification()!!, shown.access().single())
        for (now in listOf(mapOf("highway" to "track"), mapOf("highway" to "footway"), mapOf("highway" to "service"))) {
            val t = derive(now, issue)
            assertTrue(t.confirmedChanges(confirmed).outdated.isNotEmpty(), "$now")
            // nothing confirmed for highway=path is written to what it is now
            assertEquals(signsOnly(now), save(now, signs(issue), confirmed), "$now")
        }
    }

    @Test fun `a real track is not the same proposal as a reclassified path`() {
        val onPath = derive(mapOf(path), issue).access().single()
        val onTrack = derive(mapOf("highway" to "track"), issue).access().single()
        assertEquals(onPath.changes, onTrack.changes)
        assertNull(onTrack.dependsOn)
        assertTrue(onPath.fingerprint != onTrack.fingerprint)
    }

    @Test fun `other tags changed between preview and save`() {
        val shown = derive(mapOf(path), issue)
        val confirmed = shown.confirm(shown.classification()!!, shown.access().single())
        val now = mapOf(path, "width" to "1")
        assertEquals(signsOnly(now), save(now, signs(issue), confirmed))
        val now2 = mapOf(path, "surface" to "gravel")
        // the basis includes all tags of the way: a new confirmation is needed
        assertEquals(signsOnly(now2), save(now2, signs(issue), confirmed))
    }

    /* ----------------------------------------- no regression ----------------------------------------- */

    @Test fun `curated combinations on a path are unchanged`() {
        for (value in listOf("DE:260", "DE:250", "DE:260,1026-36", "DE:260,1020-30", "DE:239", "DE:240")) {
            val t = derive(mapOf(path), value)
            assertNull(t.classification(), value)
            assertTrue(t.unverified().isEmpty(), value)
        }
    }

    @Test fun `upload protection is requested for the classification`() {
        val tags = mapOf(path)
        val t = derive(tags, issue)
        val builder = StringMapChangesBuilder(tags)
        signs(issue).applyTo(builder, t.confirm(t.classification()!!))
        assertTrue(builder.create().requireOriginalTags)
        // not for the signs alone
        val plain = StringMapChangesBuilder(tags)
        signs(issue).applyTo(plain, emptyMap())
        assertFalse(plain.create().requireOriginalTags)
    }

    /* ---------------------------------- existing access tags (device test) ---------------------------------- */

    @Test fun `access group is written only together and only if confirmed`() {
        val tags = mapOf(path)
        val t = derive(tags, issue)
        val c = t.classification()!!
        val a = t.access().single()
        assertEquals(signsOnly(tags), save(tags, signs(issue), t.confirm()))
        assertEquals(signsOnly(tags) + mapOf("motor_vehicle" to "agricultural", "mofa" to "yes"), save(tags, signs(issue), t.confirm(a)))
        val both = save(tags, signs(issue), t.confirm(c, a))
        assertEquals(signsOnly(tags) + mapOf("highway" to "track", "motor_vehicle" to "agricultural", "mofa" to "yes"), both)
    }

    @Test fun `existing motor_vehicle=agricultural - only mofa is missing`() {
        val tags = mapOf(path, "motor_vehicle" to "agricultural")
        val t = derive(tags, issue)
        val c = t.classification()!!
        val a = t.access().single()
        assertEquals(listOf(TrafficSignTagChange.Set("mofa", "yes", null)), a.changes)
        assertNull(a.dependsOn)
        assertTrue(t.unverifiedBlockedBy.isEmpty())
        assertEquals(signsOnly(tags) + mapOf("highway" to "track", "mofa" to "yes"), save(tags, signs(issue), t.confirm(c, a)))
    }

    @Test fun `existing mofa=yes - only motor_vehicle is missing`() {
        val tags = mapOf(path, "mofa" to "yes")
        val t = derive(tags, issue)
        val a = t.access().single()
        assertEquals(listOf(TrafficSignTagChange.Set("motor_vehicle", "agricultural", null)), a.changes)
        assertNull(a.dependsOn)
        assertTrue(t.unverifiedBlockedBy.isEmpty())
    }

    @Test fun `both access tags already there - the classification alone`() {
        val tags = mapOf(path, "motor_vehicle" to "agricultural", "mofa" to "yes")
        val t = derive(tags, issue)
        val c = t.classification()!!
        assertEquals(listOf(c), t.unverified())
        assertTrue(t.unverifiedBlockedBy.isEmpty())
        assertTrue(t.unverifiedClassificationBlockedBy.isEmpty())
        assertEquals(signsOnly(tags), save(tags, signs(issue), t.confirm()))
        assertEquals(signsOnly(tags) + ("highway" to "track"), save(tags, signs(issue), t.confirm(c)))
        // the confirmation is for these access tags only
        val other = derive(mapOf(path, "motor_vehicle" to "agricultural"), issue).classification()!!
        assertFalse(c.fingerprint == other.fingerprint)
        // on a track: nothing to do
        assertTrue(derive(mapOf("highway" to "track", "motor_vehicle" to "agricultural", "mofa" to "yes"), issue).unverified().isEmpty())
    }

    @Test fun `compatible general access tags do not block`() {
        for (extra in listOf("access" to "yes", "vehicle" to "yes", "agricultural" to "yes", "foot" to "yes", "bicycle" to "yes", "horse" to "yes")) {
            val tags = mapOf(path, extra)
            val t = derive(tags, issue)
            val c = t.classification()
            val a = t.access().singleOrNull()
            assertTrue(c != null && a != null, extra.toString())
            assertTrue(t.unverifiedBlockedBy.isEmpty(), extra.toString())
            val result = save(tags, signs(issue), t.confirm(c!!, a!!))
            assertEquals(extra.second, result[extra.first])
            assertEquals("agricultural", result["motor_vehicle"])
        }
        // forestry=yes is not what 1026-36 allows
        val t = derive(mapOf(path, "forestry" to "yes"), issue)
        assertTrue(t.classification() != null)
        assertTrue(t.access().isEmpty())
        assertEquals(listOf("forestry=yes"), t.unverifiedBlockedBy.map { "${it.key}=${it.value}" })
    }

    @Test fun `contradicting tags block and are shown`() {
        for (extra in listOf("motorcar" to "no", "access" to "no", "vehicle" to "no", "agricultural" to "no")) {
            val tags = mapOf(path, extra)
            val t = derive(tags, issue)
            assertEquals(listOf(t.classification()!!), t.unverified(), extra.toString())
            assertTrue(t.unverifiedBlockedBy.any { it.key == extra.first }, extra.toString())
            assertEquals(signsOnly(tags), save(tags, signs(issue), null), extra.toString())
        }
    }

    @Test fun `exclusions of the classification are shown`() {
        for (extra in listOf("width" to "1.5", "width" to "1 m", "area" to "yes")) {
            val t = derive(mapOf(path, extra), issue)
            assertNull(t.classification(), extra.toString())
            assertEquals(listOf(extra), t.unverifiedClassificationBlockedBy.map { it.key to it.value }, extra.toString())
            assertFalse(t.unverifiedClassificationNeedsBothDirections)
        }
    }

    @Test fun `differing directions are shown as the reason`() {
        assertTrue(derive(mapOf(path), issue, null).unverifiedClassificationNeedsBothDirections)
        assertTrue(derive(mapOf(path), issue, "DE:260,1026-36").unverifiedClassificationNeedsBothDirections)
        assertTrue(derive(mapOf(path, "mofa:backward" to "yes"), issue).unverifiedClassificationNeedsBothDirections)
        assertFalse(derive(mapOf(path), issue).unverifiedClassificationNeedsBothDirections)
        // not for signs that are no indication of a track
        assertFalse(derive(mapOf(path), "DE:260,1022-11", null).unverifiedClassificationNeedsBothDirections)
    }
}
