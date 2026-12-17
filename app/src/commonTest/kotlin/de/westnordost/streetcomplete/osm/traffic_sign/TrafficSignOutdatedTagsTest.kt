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

/** Removal of possibly outdated designations of a path (REMOVALS in TrafficSignUnverified.kt), e.g.
 *  a shared foot- and cycleway (DE:240) that is now signed as a track with DE:260,1026-36,1022-11 */
class TrafficSignOutdatedTagsTest {

    private val issue = "DE:260,1026-36,1022-11"
    private val sharedPath = mapOf("highway" to "path", "foot" to "designated", "bicycle" to "designated", "segregated" to "no")
    private val sharedTrack = sharedPath + ("highway" to "track")

    private fun signs(forward: String?, backward: String? = forward) =
        TrafficSignWaySigns(forward?.let { parseDE(it) }, backward?.let { parseDE(it) })

    private fun derive(tags: Map<String, String>, forward: String? = issue, backward: String? = forward) =
        signs(forward, backward).deriveWayTags(tags)

    private fun TrafficSignWayTagging.removal(key: String) = proposals.singleOrNull { it.id == removalId(key) }
    private fun TrafficSignWayTagging.removals() = proposals.filter { it.id.startsWith("unverified:remove:") }
    private fun TrafficSignWayTagging.confirm(vararg p: TagProposal) = p.associate { it.id to it.fingerprint }

    private fun save(tags: Map<String, String>, confirmed: Map<String, String>?, value: String = issue): Map<String, String> {
        val builder = StringMapChangesBuilder(tags)
        signs(value).applyTo(builder, confirmed)
        val m = tags.toMutableMap()
        for (c in builder.create().changes) when (c) {
            is StringMapEntryAdd -> m[c.key] = c.value
            is StringMapEntryModify -> m[c.key] = c.value
            is StringMapEntryDelete -> m.remove(c.key)
        }
        return m
    }

    private fun signsOnly(tags: Map<String, String>) = tags + ("traffic_sign" to issue)

    @Test fun `proposed for each designation, never in advance, segregated first`() {
        val t = derive(sharedPath)
        assertEquals(listOf("segregated", "foot", "bicycle").map { removalId(it) }, t.removals().map { it.id })
        for (p in t.removals()) {
            assertEquals(ProposalKind.REMOVAL, p.kind)
            assertEquals(ProposalConfidence.UNVERIFIED, p.confidence)
            assertFalse(p.isPreselected)
            assertFalse(p.changesWayType)
            assertNull(p.direction)
            assertEquals(1, p.changes.size)
        }
        assertEquals(listOf(TrafficSignTagChange.Remove("foot", "designated")), t.removal("foot")!!.changes)
        // designations of foot and bicycle only together with segregated
        assertEquals(removalId("segregated"), t.removal("foot")!!.dependsOn)
        assertEquals(removalId("segregated"), t.removal("bicycle")!!.dependsOn)
        assertNull(t.removal("segregated")!!.dependsOn)
    }

    @Test fun `no selection - nothing removed`() {
        assertEquals(signsOnly(sharedPath), save(sharedPath, null))
        assertEquals(signsOnly(sharedPath), save(sharedPath, emptyMap()))
    }

    @Test fun `single removal`() {
        val t = derive(sharedPath)
        assertEquals(signsOnly(sharedPath) - "segregated", save(sharedPath, t.confirm(t.removal("segregated")!!)))
        val horse = mapOf("highway" to "path", "horse" to "designated")
        val h = derive(horse)
        assertNull(h.removal("horse")!!.dependsOn)
        assertEquals(signsOnly(horse) - "horse", save(horse, h.confirm(h.removal("horse")!!)))
    }

    @Test fun `several removals`() {
        val t = derive(sharedPath)
        val all = t.confirm(*t.removals().toTypedArray())
        assertEquals(mapOf("highway" to "path", "traffic_sign" to issue), save(sharedPath, all))
        val two = t.confirm(t.removal("segregated")!!, t.removal("bicycle")!!)
        assertEquals(signsOnly(sharedPath) - "segregated" - "bicycle", save(sharedPath, two))
    }

    @Test fun `inconsistent partial choice - designation without segregated is not removed`() {
        val t = derive(sharedPath)
        assertEquals(signsOnly(sharedPath), save(sharedPath, t.confirm(t.removal("foot")!!)))
        assertEquals(signsOnly(sharedPath), save(sharedPath, t.confirm(t.removal("foot")!!, t.removal("bicycle")!!)))
        // without segregated, a designation can be removed on its own
        val noSegregated = sharedPath - "segregated"
        val n = derive(noSegregated)
        assertNull(n.removal("foot")!!.dependsOn)
        assertEquals(signsOnly(noSegregated) - "foot", save(noSegregated, n.confirm(n.removal("foot")!!)))
    }

    @Test fun `together with the classification`() {
        val t = derive(sharedPath)
        val c = t.proposals.single { it.id == CLASSIFICATION_ID }
        val all = t.confirm(c, *t.removals().toTypedArray())
        assertEquals(mapOf("highway" to "track", "traffic_sign" to issue), save(sharedPath, all))
        // independent of each other
        assertEquals(signsOnly(sharedPath) + ("highway" to "track"), save(sharedPath, t.confirm(c)))
        assertEquals(signsOnly(sharedPath) - "segregated", save(sharedPath, t.confirm(t.removal("segregated")!!)))
    }

    @Test fun `together with the unverified access proposals`() {
        val t = derive(sharedPath)
        val access = t.proposals.single { it.confidence == ProposalConfidence.UNVERIFIED && it.family == ProposalFamily.BAN }
        val all = t.confirm(access, *t.removals().toTypedArray())
        assertEquals(
            mapOf("highway" to "path", "traffic_sign" to issue, "motor_vehicle" to "agricultural", "mofa" to "yes"),
            save(sharedPath, all)
        )
    }

    @Test fun `also offered on an already classified track`() {
        val t = derive(sharedTrack)
        assertEquals(listOf("segregated", "foot", "bicycle").map { removalId(it) }, t.removals().map { it.id })
        for (p in t.removals()) {
            assertFalse(p.isPreselected)
            assertEquals(ProposalConfidence.UNVERIFIED, p.confidence)
        }
        assertEquals(signsOnly(sharedTrack), save(sharedTrack, null))
        assertEquals(
            mapOf("highway" to "track", "traffic_sign" to issue),
            save(sharedTrack, t.confirm(*t.removals().toTypedArray()))
        )
    }

    @Test fun `only offered what is proposed for checking`() {
        // not designated: nothing to remove
        assertTrue(derive(mapOf("highway" to "path", "foot" to "yes", "bicycle" to "permissive")).removals().isEmpty())
        // path and track only
        for (highway in listOf("footway", "cycleway", "service", "residential")) {
            assertTrue(derive(mapOf("highway" to highway, "foot" to "designated", "bicycle" to "designated")).removals().isEmpty(), highway)
        }
        // not for signs without an unverified ban, e.g. still the shared foot- and cycleway
        for (value in listOf("DE:240", "DE:260", "DE:260,1022-10")) {
            assertTrue(derive(sharedPath, value).removals().isEmpty(), value)
        }
        // no other tags
        val t = derive(sharedPath + mapOf("surface" to "asphalt", "access" to "yes", "width" to "3"))
        assertEquals(setOf("segregated", "foot", "bicycle"), t.removals().map { (it.changes.single() as TrafficSignTagChange.Remove).key }.toSet())
    }

    @Test fun `the other direction is protected`() {
        // one direction not surveyed, different signs
        assertTrue(derive(sharedPath, issue, null).removals().isEmpty())
        assertTrue(derive(sharedPath, issue, "DE:260,1026-36").removals().isEmpty())
        // a directional designation next to it
        assertTrue(derive(sharedPath + ("bicycle:backward" to "no"), issue).removal("bicycle") == null)
    }

    @Test fun `changed value between preview and save`() {
        val t = derive(sharedPath)
        val all = t.confirm(*t.removals().toTypedArray())
        // e.g. somebody changed foot in the meantime: nothing of it is removed
        val changed = sharedPath + ("foot" to "yes")
        assertEquals(changed + ("traffic_sign" to issue), save(changed, all))
        val other = sharedPath + ("surface" to "gravel")
        assertEquals(signsOnly(other), save(other, all))
        // a confirmed removal is outdated then
        assertTrue(derive(changed).confirmedChanges(all).outdated.isNotEmpty())
    }

    @Test fun `upload conflict protection`() {
        val t = derive(sharedPath)
        val builder = StringMapChangesBuilder(sharedPath)
        signs(issue).applyTo(builder, t.confirm(t.removal("segregated")!!))
        assertTrue(builder.create().requireOriginalTags)
        val none = StringMapChangesBuilder(sharedPath)
        signs(issue).applyTo(none, emptyMap())
        assertFalse(none.create().requireOriginalTags)
    }
}
