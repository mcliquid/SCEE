package de.westnordost.streetcomplete.data.osm.edits.update_tags

import de.westnordost.streetcomplete.data.ConflictException
import de.westnordost.streetcomplete.data.osm.edits.ElementIdProvider
import de.westnordost.streetcomplete.data.osm.mapdata.ElementType.WAY
import de.westnordost.streetcomplete.data.osm.mapdata.MapDataRepository
import de.westnordost.streetcomplete.osm.traffic_sign.TrafficSignWaySigns
import de.westnordost.streetcomplete.osm.traffic_sign.applyTo
import de.westnordost.streetcomplete.osm.traffic_sign.deriveWayTags
import de.westnordost.streetcomplete.osm.traffic_sign.parseDE
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.util.ktx.copy
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.mock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** After a protected TrafficSign quest answer, a later manual tag-editor diff must not weaken upload
 *  conflict protection on the earlier edit. */
class TrafficSignTagEditorProtectionTest {

    private val repos: MapDataRepository = mock()
    private val provider = ElementIdProvider(emptyList())
    private val json = kotlinx.serialization.json.Json
    private val serializer = StringMapChanges.serializer()

    private val issue = "DE:260,1026-36,1022-11"
    private val baseTags = mapOf(
        "highway" to "path",
        "foot" to "designated",
        "bicycle" to "designated",
        "segregated" to "no",
    )

    private fun protectedTrafficSignEdit(): UpdateElementTagsAction {
        val w = way(1, listOf(1, 2, 3), baseTags.toMutableMap())
        val signs = TrafficSignWaySigns.both(parseDE(issue))
        val removals = signs.deriveWayTags(w.tags).proposals.filter { it.id.startsWith("unverified:remove:") }
        val builder = StringMapChangesBuilder(w.tags)
        signs.applyTo(builder, removals.associate { it.id to it.fingerprint })
        return UpdateElementTagsAction(w, builder.create())
    }

    private fun roundTrip(changes: StringMapChanges) =
        json.decodeFromString(serializer, json.encodeToString(serializer, changes))

    @Test fun `traffic sign edit keeps requireOriginalTags through serialization`() {
        val edit = protectedTrafficSignEdit()
        assertTrue(edit.changes.requireOriginalTags)
        assertTrue(roundTrip(edit.changes).requireOriginalTags)
    }

    @Test fun `follow up tag editor change is a separate diff without the protection flag`() {
        val edit1 = protectedTrafficSignEdit()
        every { repos.get(WAY, 1) } returns edit1.originalElement
        val localTags = edit1.createUpdates(repos, provider).modifications.single().tags
        val edited = localTags + ("surface" to "gravel")
        val manual = UpdateElementTagsAction(
            edit1.originalElement.copy(tags = localTags),
            edited.createChanges(localTags).create(),
        )
        assertFalse(manual.changes.requireOriginalTags)
        assertTrue(edit1.changes.requireOriginalTags)
    }

    @Test fun `no follow up edit when nothing changed`() {
        val edit1 = protectedTrafficSignEdit()
        every { repos.get(WAY, 1) } returns edit1.originalElement
        val localTags = edit1.createUpdates(repos, provider).modifications.single().tags
        assertTrue(localTags.createChanges(localTags).create().isEmpty())
    }

    @Test fun `protected edit still conflicts when server tags change before upload`() {
        val edit = protectedTrafficSignEdit()
        every { repos.get(WAY, 1) } returns edit.originalElement
        edit.createUpdates(repos, provider)
        every { repos.get(WAY, 1) } returns edit.originalElement.copy(tags = baseTags + ("surface" to "gravel"))
        assertFailsWith<ConflictException> { edit.createUpdates(repos, provider) }
    }

    @Test fun `unrelated manual edit does not disable protection on the earlier edit`() {
        val edit1 = protectedTrafficSignEdit()
        every { repos.get(WAY, 1) } returns edit1.originalElement
        val localTags = edit1.createUpdates(repos, provider).modifications.single().tags
        val manual = UpdateElementTagsAction(
            edit1.originalElement.copy(tags = localTags),
            (localTags + ("name" to "Waldweg")).createChanges(localTags).create(),
        )
        every { repos.get(WAY, 1) } returns edit1.originalElement.copy(tags = localTags + ("name" to "Waldweg"))
        manual.createUpdates(repos, provider)
        // server changed a tag the protected edit depends on
        every { repos.get(WAY, 1) } returns edit1.originalElement.copy(tags = baseTags + ("foot" to "yes"))
        assertFailsWith<ConflictException> { edit1.createUpdates(repos, provider) }
    }

    @Test fun `discardable-tag cleanup keeps requireOriginalTags`() {
        val w = way(1, listOf(1, 2, 3), mutableMapOf("highway" to "path", "created_by" to "old"))
        val builder = StringMapChangesBuilder(w.tags)
        builder["traffic_sign"] = issue
        builder.requireOriginalTags = true
        val rebuilt = StringMapChangesBuilder(w.tags).apply {
            builder.create().changes.forEach { when (it) {
                is StringMapEntryDelete -> remove(it.key)
                is StringMapEntryAdd -> this[it.key] = it.value
                is StringMapEntryModify -> this[it.key] = it.value
            } }
            remove("created_by")
            requireOriginalTags = builder.requireOriginalTags
        }.create()
        assertTrue(rebuilt.requireOriginalTags)
        assertTrue(rebuilt.changes.any { it is StringMapEntryDelete && it.key == "created_by" })
    }
}