package de.westnordost.streetcomplete.overlays.traffic_sign

import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryAdd
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryDelete
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryModify
import de.westnordost.streetcomplete.osm.traffic_sign.CLASSIFICATION_ID
import de.westnordost.streetcomplete.osm.traffic_sign.removalId
import de.westnordost.streetcomplete.osm.traffic_sign.ProposalKind
import de.westnordost.streetcomplete.osm.traffic_sign.ProposalFamily
import de.westnordost.streetcomplete.osm.traffic_sign.DirectionSelection
import de.westnordost.streetcomplete.osm.traffic_sign.ProposalConfidence
import de.westnordost.streetcomplete.osm.traffic_sign.TrafficSignCatalogue
import de.westnordost.streetcomplete.osm.traffic_sign.TrafficSignCombination
import de.westnordost.streetcomplete.osm.traffic_sign.TrafficSignDirection
import de.westnordost.streetcomplete.osm.traffic_sign.TrafficSignTestData
import de.westnordost.streetcomplete.osm.traffic_sign.WaySignSelection
import de.westnordost.streetcomplete.osm.traffic_sign.applyTo
import de.westnordost.streetcomplete.osm.traffic_sign.deriveWayTags
import de.westnordost.streetcomplete.osm.traffic_sign.parseDE
import de.westnordost.streetcomplete.quests.answerAppliedTo
import de.westnordost.streetcomplete.quests.traffic_sign.AddTrafficSignType
import de.westnordost.streetcomplete.quests.traffic_sign.TrafficSignAnswer
import de.westnordost.streetcomplete.testutils.mockPrefs3
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The editor with unverified proposals: only in expert mode, never selected in advance, choices
 *  only for the signs they were made for, nothing saved that changed after the confirmation */
class TrafficSignUnverifiedStateTest {

    private val catalogue = TrafficSignTestData.catalogueDE
    private val F = TrafficSignDirection.FORWARD
    private val B = TrafficSignDirection.BACKWARD
    private val track = "highway" to "track"
    private val road = "highway" to "residential"

    /** like rememberTrafficSignWayEditorState, without compose */
    private class Editor(var tags: Map<String, String>, val catalogue: TrafficSignCatalogue, val expert: Boolean) {
        val original = WaySignSelection.of(tags, catalogue)
        var forward = original.forward.encode()
        var backward = original.backward.encode()
        var choices = listOf<String>()
        var outdated = false

        val state: TrafficSignWayEditorState get() {
            val selection = WaySignSelection(DirectionSelection.decode(forward, catalogue), DirectionSelection.decode(backward, catalogue))
            return TrafficSignWayEditorState(
                catalogue, original, selection, selection.toWaySigns(original).deriveWayTags(tags),
                selection.replacesSignsWithNone(tags, catalogue), tags, choices, { choices = it },
                isExpertMode = expert,
                confirmationOutdated = outdated,
                setConfirmationOutdated = { outdated = it },
            ) { direction, encoded ->
                when (direction) {
                    TrafficSignDirection.FORWARD -> forward = encoded
                    TrafficSignDirection.BACKWARD -> backward = encoded
                    null -> { forward = encoded; backward = encoded }
                }
            }
        }

        fun sign(value: String, direction: TrafficSignDirection? = null) = state.set(direction, DirectionSelection.Signed(parseDE(value)))

        /** what the overlay does on OK (and in the dialog) with what was confirmed when OK was pressed */
        fun overlaySave(snapshot: Map<String, String> = state.confirmed): Map<String, String>? {
            if (!state.isStillAsConfirmed(snapshot)) return null
            val builder = StringMapChangesBuilder(tags)
            state.waySigns.applyTo(builder, snapshot)
            return apply(tags, builder.create().changes)
        }

        /** what the quest does: the answer, applied to the tags as they are then */
        fun questSave(snapshot: Map<String, String> = state.confirmed, tagsThen: Map<String, String> = tags): Map<String, String>? {
            if (!state.isStillAsConfirmed(snapshot)) return null
            val answer = TrafficSignAnswer(state.waySigns, snapshot)
            return apply(tagsThen, AddTrafficSignType({ null }).answerAppliedTo(answer, tagsThen))
        }
    }

    companion object {
        fun apply(tags: Map<String, String>, changes: Collection<*>): Map<String, String> {
            val m = tags.toMutableMap()
            for (c in changes) when (c) {
                is StringMapEntryAdd -> m[c.key] = c.value
                is StringMapEntryModify -> m[c.key] = c.value
                is StringMapEntryDelete -> m.remove(c.key)
            }
            return m
        }
    }

    private fun editor(vararg tags: Pair<String, String>, expert: Boolean = true) = Editor(mapOf(*tags), catalogue, expert)

    private val Editor.unverified get() = state.unverifiedProposals

    @BeforeTest fun setUp() {
        Prefs.preferences = mockPrefs3()
    }

    @Test fun `verified choice cannot authorize the unverified ban`() {
        val e = editor(road)
        e.sign("DE:260")
        e.state.setProposalAccepted(e.state.proposals.single(), true)
        val old = e.state.confirmed
        e.sign("DE:260,1022-11")
        assertFalse(e.state.isAccepted(e.unverified.single()))
        assertNull(e.overlaySave(old))
    }

    @Test fun `only in expert mode`() {
        val normal = editor(track, expert = false)
        normal.sign("DE:260,1026-36,1022-11")
        assertTrue(normal.state.proposals.isEmpty())
        assertTrue(normal.unverified.isEmpty())
        // a confirmation that is there anyhow does not count
        val expert = editor(track)
        expert.sign("DE:260,1026-36,1022-11")
        val p = expert.unverified.single()
        normal.choices = listOf(listOf(p.id, p.fingerprint, "1").joinToString("\u0001"))
        assertTrue(normal.state.appliedProposals.isEmpty())
        assertEquals(mapOf(track, "traffic_sign" to "DE:260,1026-36,1022-11"), normal.overlaySave())
    }

    @Test fun `unchecked at first, checkable, and the dialog is needed`() {
        val e = editor(track)
        e.sign("DE:260,1026-36,1022-11")
        val p = e.unverified.single()
        assertFalse(e.state.isAccepted(p))
        assertFalse(e.state.needsConfirmation)
        assertEquals(mapOf(track, "traffic_sign" to "DE:260,1026-36,1022-11"), e.overlaySave())
        e.state.setProposalAccepted(p, true)
        assertTrue(e.state.isAccepted(p))
        assertTrue(e.state.needsConfirmation)
        assertEquals(ProposalConfidence.UNVERIFIED, e.state.appliedProposals.single().confidence)
        assertEquals("agricultural", e.overlaySave()!!["motor_vehicle"])
    }

    @Test fun `checking one proposal never checks another`() {
        val e = editor(road, "motor_vehicle" to "no")
        e.sign("DE:260,1022-11,1024-10")
        val (a, b) = e.unverified
        e.state.setProposalAccepted(a, true)
        assertTrue(e.state.isAccepted(a))
        assertFalse(e.state.isAccepted(b))
    }

    @Test fun `all subsets with verified and unverified in both directions`() {
        val e = editor(road)
        e.sign("DE:260", F)
        e.sign("DE:260,1022-11", B)
        val v = e.state.verifiedProposals.single()
        val u = e.unverified.single()
        for (acceptV in listOf(true, false)) for (acceptU in listOf(true, false)) {
            e.state.setProposalAccepted(v, acceptV)
            e.state.setProposalAccepted(u, acceptU)
            val r = e.overlaySave()!!
            assertEquals(if (acceptV) "no" else null, r["motor_vehicle:forward"], "$acceptV $acceptU")
            assertEquals(if (acceptU) "no" else null, r["motor_vehicle:backward"], "$acceptV $acceptU")
            assertEquals(if (acceptU) "yes" else null, r["mofa:backward"], "$acceptV $acceptU")
            assertEquals(r, e.questSave(), "$acceptV $acceptU")
        }
    }

    @Test fun `a change of the signs forgets all choices`() {
        val e = editor(track)
        e.sign("DE:260,1026-36,1022-11")
        e.state.setProposalAccepted(e.unverified.single(), true)
        e.sign("DE:260,1026-37,1022-11")
        assertTrue(e.choices.isEmpty())
        // also back to the same signs
        e.sign("DE:260,1026-36,1022-11")
        assertFalse(e.state.isAccepted(e.unverified.single()))
    }

    @Test fun `a combination from the history does not restore a confirmation`() {
        val e = editor(track)
        e.sign("DE:260,1026-36,1022-11")
        val encoded = e.forward
        e.state.setProposalAccepted(e.unverified.single(), true)
        e.sign("DE:250")
        e.state.applyCombination(TrafficSignCombination(encoded, encoded))
        assertFalse(e.state.isAccepted(e.unverified.single()))
        assertEquals(mapOf(track, "traffic_sign" to "DE:260,1026-36,1022-11"), e.overlaySave())
    }

    @Test fun `tags that change between preview and save are not saved and the user is told`() {
        val e = editor(road, "motor_vehicle" to "no")
        e.sign("DE:260,1022-11,1024-10")
        for (p in e.unverified) e.state.setProposalAccepted(p, true)
        val snapshot = e.state.confirmed
        // the element is updated while the dialog is open
        e.tags = mapOf(road, "motor_vehicle" to "no", "motorcar" to "yes")
        assertNull(e.overlaySave(snapshot))
        assertTrue(e.outdated)
        assertNull(e.questSave(snapshot))
        // after looking again, the user can save
        e.state.setProposalAccepted(e.unverified.single(), true)
        assertFalse(e.outdated)
        assertEquals("yes", e.overlaySave()!!["mofa"])
    }

    @Test fun `a verified confirmation is just as invalid after the tags change`() {
        val e = editor(road, "vehicle" to "yes")
        e.sign("DE:250")
        e.state.setProposalAccepted(e.state.proposals.single(), true)
        val snapshot = e.state.confirmed
        e.tags = mapOf(road, "vehicle" to "destination")
        assertNull(e.overlaySave(snapshot))
        assertTrue(e.outdated)
    }

    @Test fun `the quest writes what the overlay writes`() {
        for ((tags, value) in listOf(
            mapOf(track) to "DE:260,1026-36,1022-11",
            mapOf(road) to "DE:250,1022-10,1022-11",
            mapOf(road, "motor_vehicle" to "no") to "DE:260,1022-11,1024-10",
            mapOf(road, "mofa" to "no") to "DE:260,1022-11",
        )) {
            val e = Editor(tags, catalogue, true)
            e.sign(value)
            assertEquals(e.overlaySave(), e.questSave(), value)
            for (p in e.state.proposals) e.state.setProposalAccepted(p, true)
            assertEquals(e.overlaySave(), e.questSave(), "$value (all)")
        }
    }

    @Test fun `the quest does not write an unverified proposal whose tags changed after the answer`() {
        val e = editor(track)
        e.sign("DE:260,1026-36,1022-11")
        e.state.setProposalAccepted(e.unverified.single(), true)
        val later = mapOf(track, "motor_vehicle" to "no")
        val r = e.questSave(tagsThen = later)!!
        assertEquals("no", r["motor_vehicle"])
        assertNull(r["mofa"])
        assertEquals("DE:260,1026-36,1022-11", r["traffic_sign"])
    }

    /* ------------------------------- classification of a path as track ------------------------------- */

    private val issue = "DE:260,1026-36,1022-11"
    private val Editor.classification get() = unverified.single { it.id == CLASSIFICATION_ID }
    private val Editor.access get() = unverified.single { it.family == ProposalFamily.BAN }
    private fun Editor.removal(key: String) = unverified.single { it.id == removalId(key) }

    @Test fun `path - designation review and access correction stay independent`() {
        val e = editor("highway" to "path", "bicycle" to "designated", "foot" to "designated",
            "segregated" to "no", "motor_vehicle" to "no", "mofa" to "no", "motorcar" to "yes")
        e.sign(issue)
        assertEquals(listOf("segregated", "foot", "bicycle").map { removalId(it) }, e.unverified.filter { it.kind == ProposalKind.REMOVAL && it.family == ProposalFamily.PATH }.map { it.id })
        assertTrue(e.state.confirmationPreview.notDerived.isEmpty())
        e.state.setProposalAccepted(e.access, true)
        assertTrue(e.state.isEffective(e.access))
        assertTrue(e.state.needsConfirmation)
        assertFalse(e.state.isAccepted(e.classification))
        e.state.setProposalAccepted(e.classification, true)
        e.state.setProposalAccepted(e.classification, false)
        assertTrue(e.state.isAccepted(e.access))
        val expected = e.tags - "motorcar" + mapOf("traffic_sign" to issue, "motor_vehicle" to "agricultural", "mofa" to "yes")
        assertEquals(expected, e.overlaySave())
        assertEquals(expected, e.questSave())
        val snapshot = e.state.confirmed
        e.tags = e.tags + ("motorcar" to "private")
        assertNull(e.overlaySave(snapshot))
        assertNull(e.questSave(snapshot))
    }

    @Test fun `path - quest and overlay write the same for every choice`() {
        for (c in listOf(false, true)) for (a in listOf(false, true)) {
            val e = editor("highway" to "path")
            e.sign(issue)
            e.state.setProposalAccepted(e.classification, c)
            e.state.setProposalAccepted(e.access, a)
            val overlay = e.overlaySave()!!
            assertEquals(overlay, e.questSave(), "$c $a")
            assertEquals(if (c) "track" else "path", overlay["highway"], "$c $a")
            assertEquals(if (a) "yes" else null, overlay["mofa"], "$c $a")
        }
    }

    @Test fun `path - highway changed between preview and save`() {
        val e = editor("highway" to "path")
        e.sign(issue)
        e.state.setProposalAccepted(e.classification, true)
        e.state.setProposalAccepted(e.access, true)
        val snapshot = e.state.confirmed
        e.tags = mapOf("highway" to "track")
        assertNull(e.overlaySave(snapshot))
        assertTrue(e.outdated)
        assertNull(e.questSave(snapshot))
    }

    @Test fun `path - the quest answer applied to a changed highway writes only the signs`() {
        val e = editor("highway" to "path")
        e.sign(issue)
        e.state.setProposalAccepted(e.classification, true)
        e.state.setProposalAccepted(e.access, true)
        val r = e.questSave(tagsThen = mapOf("highway" to "footway"))!!
        assertEquals(mapOf("highway" to "footway", "traffic_sign" to issue), r)
    }

    @Test fun `path - nothing without expert mode`() {
        val e = editor("highway" to "path", expert = false)
        e.sign(issue)
        assertTrue(e.state.proposals.isEmpty())
        assertEquals(mapOf("highway" to "path", "traffic_sign" to issue), e.overlaySave())
    }

    @Test fun `path with complete access tags - quest and overlay write the same`() {
        for (existing in listOf(
            mapOf("motor_vehicle" to "agricultural", "mofa" to "yes"),
            mapOf("motor_vehicle" to "agricultural"),
            mapOf("mofa" to "yes"),
        )) {
            for (c in listOf(false, true)) for (a in listOf(false, true)) {
                val e = editor(*(mapOf("highway" to "path") + existing).toList().toTypedArray())
                e.sign(issue)
                e.state.setProposalAccepted(e.classification, c)
                val access = e.unverified.singleOrNull { it.family == ProposalFamily.BAN }
                if (access != null) e.state.setProposalAccepted(access, a)
                val overlay = e.overlaySave()!!
                assertEquals(overlay, e.questSave(), "$existing $c $a")
                assertEquals(if (c) "track" else "path", overlay["highway"])
                // nothing existing is lost, access requires its own confirmation
                for ((k, v) in existing) assertEquals(v, overlay[k])
                if (!a && !c) assertEquals(mapOf("highway" to "path", "traffic_sign" to issue) + existing, overlay)
            }
        }
    }

    /* ------------------------------- possibly outdated tags to remove ------------------------------- */

    private val sharedPath = arrayOf("highway" to "path", "foot" to "designated", "bicycle" to "designated", "segregated" to "no")

    @Test fun `outdated tags - nothing removed unless chosen, quest and overlay alike`() {
        val keys = listOf("segregated", "foot", "bicycle")
        for (mask in 0 until 8) {
            val e = editor(*sharedPath)
            e.sign(issue)
            val chosen = keys.filterIndexed { i, _ -> mask and (1 shl i) != 0 }
            for (k in chosen) e.state.setProposalAccepted(e.removal(k), true)
            val overlay = e.overlaySave()!!
            assertEquals(overlay, e.questSave(), chosen.toString())
            // foot and bicycle only together with segregated
            val removed = if ("segregated" in chosen) chosen else emptyList()
            assertEquals(e.tags + ("traffic_sign" to issue) - removed.toSet(), overlay, chosen.toString())
            assertEquals(removed.isNotEmpty(), e.state.needsConfirmation, chosen.toString())
        }
    }

    @Test fun `outdated tags - deselected again`() {
        val e = editor(*sharedPath)
        e.sign(issue)
        e.state.setProposalAccepted(e.removal("segregated"), true)
        e.state.setProposalAccepted(e.removal("foot"), true)
        assertTrue(e.state.isEffective(e.removal("foot")))
        e.state.setProposalAccepted(e.removal("foot"), false)
        assertEquals(e.tags + ("traffic_sign" to issue) - "segregated", e.overlaySave())
        // declining segregated also declines what depends on it, choosing it again does not bring it back
        e.state.setProposalAccepted(e.removal("foot"), true)
        e.state.setProposalAccepted(e.removal("segregated"), false)
        assertFalse(e.state.isAccepted(e.removal("foot")))
        e.state.setProposalAccepted(e.removal("segregated"), true)
        assertFalse(e.state.isAccepted(e.removal("foot")))
        assertEquals(e.tags + ("traffic_sign" to issue) - "segregated", e.overlaySave())
    }

    @Test fun `outdated tags - with classification and access`() {
        val e = editor(*sharedPath)
        e.sign(issue)
        for (p in e.unverified) e.state.setProposalAccepted(p, true)
        for (p in e.unverified) e.state.setProposalAccepted(p, true) // dependent ones after their dependency
        val expected = mapOf("highway" to "track", "traffic_sign" to issue, "motor_vehicle" to "agricultural", "mofa" to "yes")
        assertEquals(expected, e.overlaySave())
        assertEquals(expected, e.questSave())
    }

    @Test fun `outdated tags - value changed between preview and save`() {
        val e = editor(*sharedPath)
        e.sign(issue)
        e.state.setProposalAccepted(e.removal("segregated"), true)
        val snapshot = e.state.confirmed
        e.tags = e.tags + ("segregated" to "yes")
        assertNull(e.overlaySave(snapshot))
        assertTrue(e.outdated)
        assertNull(e.questSave(snapshot))
        // the quest answer applied to tags changed later: nothing of it removed
        val f = editor(*sharedPath)
        f.sign(issue)
        f.state.setProposalAccepted(f.removal("segregated"), true)
        val later = f.tags + ("segregated" to "yes")
        assertEquals(later + ("traffic_sign" to issue), f.questSave(tagsThen = later))
    }

    @Test fun `outdated tags - not without expert mode`() {
        val e = editor(*sharedPath, expert = false)
        e.sign(issue)
        assertTrue(e.unverified.isEmpty())
        assertEquals(e.tags + ("traffic_sign" to issue), e.overlaySave())
    }
}
