package de.westnordost.streetcomplete.data.osm.edits.update_tags

import de.westnordost.streetcomplete.data.ConflictException
import de.westnordost.streetcomplete.data.osm.edits.ElementIdProvider
import de.westnordost.streetcomplete.data.osm.mapdata.ElementKey
import de.westnordost.streetcomplete.data.osm.mapdata.ElementType.*
import de.westnordost.streetcomplete.data.osm.mapdata.MapDataRepository
import de.westnordost.streetcomplete.data.osm.mapdata.Way
import de.westnordost.streetcomplete.osm.traffic_sign.TrafficSignWaySigns
import de.westnordost.streetcomplete.osm.traffic_sign.applyTo
import de.westnordost.streetcomplete.osm.traffic_sign.deriveWayTags
import de.westnordost.streetcomplete.osm.traffic_sign.parseDE
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.p
import de.westnordost.streetcomplete.testutils.way
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.mock
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class UpdateElementTagsActionTest {

    private lateinit var repos: MapDataRepository
    private val provider = ElementIdProvider(emptyList())

    @BeforeTest fun setUp() {
        repos = mock()
    }

    @Test
    fun `conflict if node moved too much`() {
        every { repos.get(NODE, 1) } returns node(1, p(1.0, 0.0))

        assertFailsWith<ConflictException> {
            UpdateElementTagsAction(
                node(1, p(0.0, 0.0)),
                StringMapChanges(listOf(StringMapEntryAdd("a", "b")))
            ).createUpdates(repos, provider)
        }
    }

    @Test
    fun `conflict if changes are not applicable`() {
        val w = way(1, listOf(1, 2, 3), mutableMapOf("highway" to "residential"))
        every { repos.get(WAY, 1) } returns w

        assertFailsWith<ConflictException> {
            UpdateElementTagsAction(
                w,
                StringMapChanges(listOf(StringMapEntryAdd("highway", "living_street")))
            ).createUpdates(repos, provider)
        }
    }

    @Test fun `confirmed exception depends on unchanged tags after serialization`() {
        val w = way(1, listOf(1, 2, 3), mutableMapOf("highway" to "track", "motor_vehicle" to "no"))
        val builder = StringMapChangesBuilder(w.tags)
        builder["mofa"] = "yes"
        builder.requireOriginalTags = true
        val json = kotlinx.serialization.json.Json
        val serializer = StringMapChanges.serializer()
        val diff = json.decodeFromString(serializer, json.encodeToString(serializer, builder.create()))
        val action = UpdateElementTagsAction(w, diff)
        every { repos.get(WAY, 1) } returns w
        assertEquals("yes", action.createUpdates(repos, provider).modifications.single().tags["mofa"])
        every { repos.get(WAY, 1) } returns w.copy(tags = w.tags - "motor_vehicle")
        assertFailsWith<ConflictException> { action.createUpdates(repos, provider) }
    }

    @Test fun `confirmed classification of a path conflicts with a highway changed before upload`() {
        val w = way(1, listOf(1, 2, 3), mutableMapOf("highway" to "path"))
        val signs = TrafficSignWaySigns.both(parseDE("DE:260,1026-36,1022-11"))
        val tagging = signs.deriveWayTags(w.tags)
        val confirmed = tagging.proposals.associate { it.id to it.fingerprint }
        val builder = StringMapChangesBuilder(w.tags)
        signs.applyTo(builder, confirmed)
        val json = kotlinx.serialization.json.Json
        val serializer = StringMapChanges.serializer()
        val diff = json.decodeFromString(serializer, json.encodeToString(serializer, builder.create()))
        val action = UpdateElementTagsAction(w, diff)
        every { repos.get(WAY, 1) } returns w
        val tags = action.createUpdates(repos, provider).modifications.single().tags
        assertEquals("track", tags["highway"])
        assertEquals("agricultural", tags["motor_vehicle"])
        assertEquals("yes", tags["mofa"])
        // somebody else changed highway in the meantime: the whole edit is a conflict
        for (highway in listOf("footway", "track", "service")) {
            every { repos.get(WAY, 1) } returns w.copy(tags = mapOf("highway" to highway))
            assertFailsWith<ConflictException> { action.createUpdates(repos, provider) }
        }
    }

    @Test fun `confirmed replacements and deletion conflict as a group when another permission appears`() {
        val w = way(1, listOf(1, 2, 3), mutableMapOf("highway" to "path",
            "motor_vehicle" to "no", "mofa" to "no", "motorcar" to "yes"))
        val signs = TrafficSignWaySigns.both(parseDE("DE:260,1026-36,1022-11"))
        val access = signs.deriveWayTags(w.tags).proposals.single { !it.changesWayType }
        val builder = StringMapChangesBuilder(w.tags)
        signs.applyTo(builder, mapOf(access.id to access.fingerprint))
        val action = UpdateElementTagsAction(w, builder.create())
        every { repos.get(WAY, 1) } returns w
        assertEquals(mapOf("highway" to "path", "traffic_sign" to "DE:260,1026-36,1022-11",
            "motor_vehicle" to "agricultural", "mofa" to "yes"),
            action.createUpdates(repos, provider).modifications.single().tags)
        every { repos.get(WAY, 1) } returns w.copy(tags = w.tags + ("hgv" to "yes"))
        assertFailsWith<ConflictException> { action.createUpdates(repos, provider) }
    }

    @Test fun `confirmed removal of an outdated designation conflicts with a value changed before upload`() {
        val tags = mapOf("highway" to "path", "foot" to "designated", "bicycle" to "designated", "segregated" to "no")
        val w = way(1, listOf(1, 2, 3), tags.toMutableMap())
        val signs = TrafficSignWaySigns.both(parseDE("DE:260,1026-36,1022-11"))
        val removals = signs.deriveWayTags(w.tags).proposals.filter { it.id.startsWith("unverified:remove:") }
        val builder = StringMapChangesBuilder(w.tags)
        signs.applyTo(builder, removals.associate { it.id to it.fingerprint })
        val json = kotlinx.serialization.json.Json
        val serializer = StringMapChanges.serializer()
        val diff = json.decodeFromString(serializer, json.encodeToString(serializer, builder.create()))
        val action = UpdateElementTagsAction(w, diff)
        every { repos.get(WAY, 1) } returns w
        val result = action.createUpdates(repos, provider).modifications.single().tags
        assertEquals(mapOf("highway" to "path", "traffic_sign" to "DE:260,1026-36,1022-11"), result)
        // somebody else changed a value in the meantime: the whole edit is a conflict
        for (changed in listOf(tags + ("segregated" to "yes"), tags + ("foot" to "yes"), tags + ("surface" to "gravel"))) {
            every { repos.get(WAY, 1) } returns w.copy(tags = changed)
            assertFailsWith<ConflictException> { action.createUpdates(repos, provider) }
        }
    }

    @Test fun `apply changes`() {
        val w = way(1, listOf(1, 2, 3))
        every { repos.get(WAY, 1) } returns w
        val data = UpdateElementTagsAction(
            w,
            StringMapChanges(listOf(StringMapEntryAdd("highway", "living_street")))
        ).createUpdates(repos, provider)
        val updatedWay = data.modifications.single() as Way
        assertEquals(mapOf("highway" to "living_street"), updatedWay.tags)
    }

    @Test fun idsUpdatesApplied() {
        val way = way(id = -1)
        val action = UpdateElementTagsAction(way, StringMapChanges(listOf(
            StringMapEntryAdd("highway", "living_street")
        )))
        val idUpdates = mapOf(ElementKey(WAY, -1) to 5L)

        assertEquals(
            UpdateElementTagsAction(way.copy(id = 5), StringMapChanges(listOf(
                StringMapEntryAdd("highway", "living_street")
            ))),
            action.idsUpdatesApplied(idUpdates)
        )
    }

    @Test fun elementKeys() {
        assertEquals(
            listOf(ElementKey(WAY, -1)),
            UpdateElementTagsAction(way(id = -1), StringMapChanges(listOf(
                StringMapEntryAdd("highway", "living_street")
            ))).elementKeys
        )
    }
}
