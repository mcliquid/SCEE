package de.westnordost.streetcomplete.screens.main.bottom_sheet

import androidx.compose.runtime.saveable.SaverScope
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.ConflictException
import de.westnordost.streetcomplete.data.osm.edits.ElementIdProvider
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChanges
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryAdd
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryChange
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryDelete
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryModify
import de.westnordost.streetcomplete.data.osm.edits.update_tags.UpdateElementTagsAction
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.MapDataRepository
import de.westnordost.streetcomplete.data.osm.osmquests.OsmElementQuestType
import de.westnordost.streetcomplete.data.poi_photo_ai.TagEditorDraft
import de.westnordost.streetcomplete.osm.surface.*
import de.westnordost.streetcomplete.osm.lit.LitStatus
import de.westnordost.streetcomplete.osm.getKeyOfLastCheckDateKey
import de.westnordost.streetcomplete.osm.getLastCheckDateKeys
import de.westnordost.streetcomplete.osm.nowAsCheckDateString
import de.westnordost.streetcomplete.quests.air_pump.AddAirCompressor
import de.westnordost.streetcomplete.quests.barrier_type.*
import de.westnordost.streetcomplete.quests.bike_parking_capacity.AddBikeParkingCapacity
import de.westnordost.streetcomplete.quests.bike_rental_capacity.AddBikeRentalCapacity
import de.westnordost.streetcomplete.quests.bike_shop.*
import de.westnordost.streetcomplete.quests.brewery.*
import de.westnordost.streetcomplete.quests.bus_stop_bench.AddBenchStatusOnBusStop
import de.westnordost.streetcomplete.quests.bus_stop_bin.AddBinStatusOnBusStop
import de.westnordost.streetcomplete.quests.bus_stop_lit.AddBusStopLit
import de.westnordost.streetcomplete.quests.camping.*
import de.westnordost.streetcomplete.quests.diet_type.*
import de.westnordost.streetcomplete.quests.existence.CheckExistence
import de.westnordost.streetcomplete.quests.handrail.AddHandrail
import de.westnordost.streetcomplete.quests.internet_access.*
import de.westnordost.streetcomplete.quests.kerb_height.*
import de.westnordost.streetcomplete.quests.motorcycle_parking_capacity.AddMotorcycleParkingCapacity
import de.westnordost.streetcomplete.quests.opening_hours_signed.CheckOpeningHoursSigned
import de.westnordost.streetcomplete.quests.payment.*
import de.westnordost.streetcomplete.quests.pharmacy.AddIsPharmacyDispensing
import de.westnordost.streetcomplete.quests.pitch_lit.AddPitchLit
import de.westnordost.streetcomplete.quests.railway_crossing.*
import de.westnordost.streetcomplete.quests.smoking.*
import de.westnordost.streetcomplete.quests.smoothness.*
import de.westnordost.streetcomplete.quests.summit.*
import de.westnordost.streetcomplete.quests.surface.*
import de.westnordost.streetcomplete.quests.tactile_paving.*
import de.westnordost.streetcomplete.quests.tracktype.AddTracktype
import de.westnordost.streetcomplete.quests.traffic_signals_sound.AddTrafficSignalsSound
import de.westnordost.streetcomplete.quests.traffic_signals_vibrate.AddTrafficSignalsVibration
import de.westnordost.streetcomplete.quests.way_lit.*
import de.westnordost.streetcomplete.quests.wheelchair_access.*
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.util.ktx.copy
import de.westnordost.streetcomplete.util.ktx.nowAsEpochMilliseconds
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.matcher.any
import dev.mokkery.mock
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** A quest answered in the tag editor that confirms the existing value must be a conflict if that
 *  value was changed until the upload, just like when the quest is answered normally. */
class TagEditorQuestConfirmationTest {
    @BeforeTest fun setUp() { Prefs.preferences = inMemoryPrefs() }

    private val old = "2005-01-01"
    private fun cd(key: String) = "check_date:$key" to old

    private fun <T> answer(quest: OsmElementQuestType<T>, answer: T, tags: Map<String, String>): StringMapChanges {
        val changes = StringMapChangesBuilder(tags)
        quest.applyAnswerTo(answer, changes, pGeom(), nowAsEpochMilliseconds())
        return changes.create()
    }

    private fun upload(changes: StringMapChanges, original: Element, remoteTags: Map<String, String>): Map<String, String> {
        val remote = original.copy(tags = remoteTags)
        val repo = mock<MapDataRepository> { every { get(any(), any()) } returns remote }
        return UpdateElementTagsAction(original, changes)
            .createUpdates(repo, ElementIdProvider(listOf())).modifications.single().tags
    }

    private fun <T> check(quest: OsmElementQuestType<T>, answer: T, isWay: Boolean, vararg t: Pair<String, String>) {
        val name = quest::class.simpleName!!
        val tags = mapOf(*t)
        val element = if (isWay) way(1, listOf(1, 2), tags) else node(1, tags = tags)
        val normal = answer(quest, answer, tags)
        val draft = TagEditorDraft(tags)
        draft.acceptQuestAnswer(tags, normal)
        val changes = draft.confirm(tags)!!

        assertTrue(changes.changes.containsAll(normal.changes), name)
        // more is only confirmed if the quest sets a check date for it, too
        for (change in changes.changes - normal.changes) {
            assertTrue(change is StringMapEntryModify && change.valueBefore == change.value, name)
            assertTrue(normal.changes.any { it.key == "check_date:${change.key}" }, name)
        }
        val confirmed = normal.changes.filter { it is StringMapEntryModify && it.valueBefore == it.value }.map { it.key }
        assertTrue(confirmed.isNotEmpty(), name)
        val result = tags.toMutableMap().also { changes.applyTo(it) }
        for (key in confirmed) {
            assertFailsWith<ConflictException>("$name $key changed") { upload(changes, element, tags + (key to "OTHER")) }
            assertFailsWith<ConflictException>("$name $key deleted") { upload(changes, element, tags - key) }
            // the other mapper surveyed it on the same day
            assertFailsWith<ConflictException>("$name $key changed today") { upload(changes, element, result + (key to "OTHER")) }
        }
        assertEquals(result + ("other" to "x"), upload(changes, element, tags + ("other" to "x")), name)
    }

    @Test fun `confirmed values are protected until upload`() {
        check(AddAirCompressor(), true, false, "amenity" to "fuel", "compressed_air" to "yes", cd("compressed_air"))
        check(AddBikeParkingCapacity(), 5, false, "amenity" to "bicycle_parking", "bicycle_parking" to "stands", "capacity" to "5", cd("capacity"))
        check(AddBikeRentalCapacity(), 5, false, "amenity" to "bicycle_rental", "bicycle_rental" to "docking_station", "capacity" to "5", cd("capacity"))
        check(AddMotorcycleParkingCapacity(), 5, false, "amenity" to "motorcycle_parking", "capacity" to "5", cd("capacity"))
        check(AddBicyclePump(), true, false, "shop" to "bicycle", "service:bicycle:pump" to "yes", cd("service:bicycle:pump"))
        check(AddBikeRepairAvailability(), true, false, "shop" to "bicycle", "service:bicycle:repair" to "yes", cd("service:bicycle:repair"))
        check(AddBenchStatusOnBusStop(), true, false, "highway" to "bus_stop", "bench" to "yes", cd("bench"))
        check(AddBinStatusOnBusStop(), true, false, "highway" to "bus_stop", "bin" to "yes", cd("bin"))
        check(AddBusStopLit(), true, false, "highway" to "bus_stop", "lit" to "yes", cd("lit"))
        check(AddCampDrinkingWater(), true, false, "tourism" to "camp_site", "drinking_water" to "yes", cd("drinking_water"))
        check(AddCampPower(), true, false, "tourism" to "camp_site", "power_supply" to "yes", cd("power_supply"))
        check(AddCampShower(), true, false, "tourism" to "camp_site", "shower" to "yes", cd("shower"))
        check(AddVegetarian(), DietAvailability.YES, false, "amenity" to "restaurant", "name" to "N", "diet:vegetarian" to "yes", cd("diet:vegetarian"))
        check(AddHalal(), DietAvailability.YES, false, "amenity" to "restaurant", "name" to "N", "diet:halal" to "yes", cd("diet:halal"))
        check(AddHandrail(), true, true, "highway" to "steps", "handrail" to "yes", cd("handrail"))
        check(AddInternetAccess(), setOf(InternetAccess.WIFI), false, "amenity" to "library", "internet_access" to "wlan", cd("internet_access"))
        check(AddKerbHeight(), KerbHeight.RAISED, false, "barrier" to "kerb", "kerb" to "raised", cd("kerb"))
        check(AddTactilePavingKerb(), true, false, "barrier" to "kerb", "kerb" to "lowered", "tactile_paving" to "yes", cd("tactile_paving"))
        check(AddTactilePavingBusStop(), true, false, "highway" to "bus_stop", "tactile_paving" to "yes", cd("tactile_paving"))
        check(AddAcceptsCards(), CardAcceptance.DEBIT_AND_CREDIT, false, "amenity" to "restaurant", "name" to "N", "payment:debit_cards" to "yes", "payment:credit_cards" to "yes", cd("payment:debit_cards"), cd("payment:credit_cards"))
        check(AddAcceptsCash(), true, false, "amenity" to "restaurant", "name" to "N", "payment:cash" to "yes", cd("payment:cash"))
        check(AddIsPharmacyDispensing(), true, false, "amenity" to "pharmacy", "dispensing" to "yes", cd("dispensing"))
        check(AddPitchLit(), true, true, "leisure" to "pitch", "lit" to "yes", cd("lit"))
        check(AddRailwayCrossingBarrier(), RailwayCrossingBarrier.HALF, false, "railway" to "level_crossing", "crossing:barrier" to "half", cd("crossing:barrier"))
        check(AddSmoking(), SmokingAllowed.NO, false, "amenity" to "pub", "smoking" to "no", cd("smoking"))
        check(AddRoadSmoothness(), SmoothnessValueAnswer(Smoothness.GOOD), true, "highway" to "residential", "surface" to "asphalt", "smoothness" to "good", cd("smoothness"))
        check(AddSummitRegister(), true, false, "natural" to "peak", "name" to "N", "summit:register" to "yes", cd("summit:register"))
        check(AddSummitCross(), true, false, "natural" to "peak", "name" to "N", "summit:cross" to "yes", cd("summit:cross"))
        check(AddRoadSurface(), SurfaceTracktypeResolution.MaterialOnly(Surface.ASPHALT), true, "highway" to "residential", "surface" to "asphalt", cd("surface"))
        check(AddPathSurface(), SurfaceAnswer(Surface.ASPHALT), true, "highway" to "path", "surface" to "asphalt", cd("surface"))
        check(AddPitchSurface(), Surface.ASPHALT, true, "leisure" to "pitch", "sport" to "tennis", "surface" to "asphalt", cd("surface"))
        check(AddFootwayPartSurface(), Surface.ASPHALT, true, "highway" to "footway", "segregated" to "yes", "footway:surface" to "asphalt", cd("footway:surface"))
        check(AddTracktype(), SurfaceTracktypeResolution.TracktypeOnly("grade2"), true, "highway" to "track", "tracktype" to "grade2", cd("tracktype"))
        check(AddTrafficSignalsSound(), true, false, "highway" to "crossing", "crossing" to "traffic_signals", "traffic_signals:sound" to "yes", cd("traffic_signals:sound"))
        check(AddTrafficSignalsVibration(), true, false, "highway" to "crossing", "crossing" to "traffic_signals", "traffic_signals:vibration" to "yes", cd("traffic_signals:vibration"))
        check(AddWayLit(), WayLit(LitStatus.YES), true, "highway" to "residential", "lit" to "yes", cd("lit"))
        check(AddWheelchairAccessToilets(), WheelchairAccess.YES, false, "amenity" to "toilets", "wheelchair" to "yes", cd("wheelchair"))
        check(AddWheelchairAccessPublicTransport(), WheelchairAccess.YES, false, "amenity" to "bus_station", "wheelchair" to "yes", cd("wheelchair"))
        check(AddStileType(), StileType.LADDER, false, "barrier" to "stile", "stile" to "ladder", "check_date" to old)
        check(CheckOpeningHoursSigned { null }, false, false, "shop" to "tea", "name" to "N", "opening_hours:signed" to "no", "opening_hours" to "24/7", cd("opening_hours"))
    }

    private val trackTags = mapOf("highway" to "track", "tracktype" to "grade2", "check_date:tracktype" to old)
    private val trackAnswer = SurfaceTracktypeResolution.TracktypeOnly("grade2")
    private val confirmation = StringMapEntryModify("tracktype", "grade2", "grade2")
    private fun confirmedTrack() = TagEditorDraft(trackTags).also { it.acceptQuestAnswer(trackTags, answer(AddTracktype(), trackAnswer, trackTags)) }
    private fun TagEditorDraft.edit(key: String, value: String) = setValue(rows.single { it.key == key }.id, value)

    @Test fun `confirmation is replaced by a later manual edit of the value`() {
        val draft = confirmedTrack()
        draft.edit("tracktype", "grade3")
        assertEquals(StringMapEntryModify("tracktype", "grade2", "grade3"), draft.confirm(trackTags)!!.changes.single { it.key == "tracktype" })
        draft.edit("tracktype", "grade2")
        assertTrue(confirmation in draft.confirm(trackTags)!!.changes)
    }

    @Test fun `undoing the new check date undoes the answer`() {
        val draft = confirmedTrack()
        draft.edit("check_date:tracktype", old)
        assertTrue(draft.confirm(trackTags)!!.isEmpty())
    }

    @Test fun `several answers are all confirmed`() {
        val tags = trackTags + mapOf("lit" to "yes", cd("lit"))
        val draft = TagEditorDraft(tags)
        draft.acceptQuestAnswer(tags, answer(AddTracktype(), trackAnswer, tags))
        val shown = draft.tags!!
        draft.acceptQuestAnswer(shown, answer(AddWayLit(), WayLit(LitStatus.YES), shown))
        val changes = draft.confirm(tags)!!
        assertTrue(changes.changes.containsAll(listOf(confirmation, StringMapEntryModify("lit", "yes", "yes"))))
    }

    @Test fun `manual or recognized new check date confirms the value, a deleted one does not`() {
        val draft = TagEditorDraft(trackTags)
        draft.edit("check_date:tracktype", "2026-01-01")
        assertTrue(confirmation in draft.confirm(trackTags)!!.changes)
        draft.accept(trackTags, trackTags + ("check_date:tracktype" to "2026-02-02"))
        assertTrue(confirmation in draft.confirm(trackTags)!!.changes)
        draft.remove(draft.rows.single { it.key == "check_date:tracktype" }.id)
        assertEquals(listOf("check_date:tracktype"), draft.confirm(trackTags)!!.changes.map { it.key })
    }

    @Test fun `value confirmed here but changed in OSM while editing is a conflict`() {
        val draft = confirmedTrack()
        val fresh = trackTags + ("tracktype" to "grade5")
        draft.rebase(fresh)
        assertEquals(mapOf<String, String?>("tracktype" to "grade5"), draft.osConflicts)
        assertEquals(null, draft.confirm(fresh))
        draft.useCurrent("tracktype")
        assertEquals<Map<String, String>?>(fresh, draft.tags)
        assertTrue(draft.confirm(fresh)!!.isEmpty())
    }

    //region undone and rejected answers

    private val today = nowAsCheckDateString()
    private fun <T> TagEditorDraft.answerQuest(quest: OsmElementQuestType<T>, answer: T) {
        val shown = tags!!
        acceptQuestAnswer(shown, answer(quest, answer, shown))
    }
    private fun TagEditorDraft.delete(key: String) = remove(rows.single { it.key == key }.id)
    private fun TagEditorDraft.add(key: String, value: String) {
        addRow()
        val id = rows.last().id
        setKey(id, key)
        setValue(id, value)
    }
    private fun TagEditorDraft.changes() = confirm(base!!)?.changes?.toSet()
    private fun TagEditorDraft.saveAndRestore() =
        TagEditorDraft.saver.restore(with(TagEditorDraft.saver) { SaverScope { true }.save(this@saveAndRestore) }!!)!!
    private val name = StringMapEntryAdd("name", "mine")
    /** what someone else changes afterwards must not discard the only remaining edit */
    private fun TagEditorDraft.assertOnlyNameIsUploaded() {
        val osTags = base!!
        assertEquals(setOf<StringMapEntryChange>(name), changes())
        val later = osTags.mapValues { "OTHER" }
        assertEquals(later + ("name" to "mine"), upload(confirm(osTags)!!, node(1, tags = osTags), later))
    }

    private fun <T> checkRejected(quest: OsmElementQuestType<T>, answer: T, rejected: String, theirs: String?, vararg t: Pair<String, String>) {
        val tags = mapOf(*t)
        for (restore in listOf(false, true)) {
            var draft = TagEditorDraft(tags)
            draft.answerQuest(quest, answer)
            draft.add("name", "mine")
            if (restore) draft = draft.saveAndRestore()
            val fresh = if (theirs != null) tags + (rejected to theirs) else tags - rejected
            draft.rebase(fresh)
            assertEquals(mapOf(rejected to theirs), draft.osConflicts)
            if (restore) draft = draft.saveAndRestore()
            draft.useCurrent(rejected)
            if (restore) draft = draft.saveAndRestore()
            assertEquals(fresh + ("name" to "mine"), draft.tags)
            draft.assertOnlyNameIsUploaded()
        }
    }

    @Test fun `using current data instead of any confirmed value resets the check dates of the answer`() {
        checkRejected(CheckOpeningHoursSigned { null }, false, "opening_hours:signed", null, "shop" to "tea", "opening_hours" to "24/7", "opening_hours:signed" to "no", cd("opening_hours"))
        checkRejected(CheckOpeningHoursSigned { null }, false, "opening_hours", "Mo 10:00-12:00", "shop" to "tea", "opening_hours" to "24/7", "opening_hours:signed" to "no", cd("opening_hours"))
        checkRejected(AddKerbHeight(), KerbHeight.RAISED, "barrier", "bollard", "barrier" to "kerb", "kerb" to "raised", cd("kerb"))
        checkRejected(AddKerbHeight(), KerbHeight.RAISED, "kerb", "flush", "barrier" to "kerb", "kerb" to "raised", cd("kerb"))
        checkRejected(AddTactilePavingKerb(), true, "barrier", null, "barrier" to "kerb", "kerb" to "lowered", "tactile_paving" to "yes", cd("tactile_paving"))
        checkRejected(AddStileType(), StileType.LADDER, "stile", "stepover", "barrier" to "stile", "stile" to "ladder", "check_date" to old)
        // the general check date is updated, too, and a less preferred one replaced
        checkRejected(AddTracktype(), trackAnswer, "tracktype", "grade5", *trackTags.toList().toTypedArray(), "check_date" to old)
        checkRejected(AddTracktype(), trackAnswer, "tracktype", "grade5", "highway" to "track", "tracktype" to "grade2", "tracktype:lastcheck" to old)
        checkRejected(AddRoadSmoothness(), SmoothnessValueAnswer(Smoothness.GOOD), "surface", "gravel", "highway" to "residential", "surface" to "asphalt", "smoothness" to "good", cd("smoothness"))
    }

    @Test fun `keeping the confirmed value keeps the answer`() {
        val draft = confirmedTrack()
        val fresh = trackTags + ("tracktype" to "grade5")
        draft.rebase(fresh)
        draft.keepOwn("tracktype")
        assertEquals(
            setOf<StringMapEntryChange>(StringMapEntryModify("tracktype", "grade5", "grade2"), StringMapEntryModify("check_date:tracktype", old, today)),
            draft.changes()
        )
        // ... until it is changed once more
        draft.rebase(fresh + ("tracktype" to "grade4"))
        draft.useCurrent("tracktype")
        assertEquals(emptySet(), draft.changes())
    }

    @Test fun `undoing an answer removes its confirmations`() {
        val undo = listOf<TagEditorDraft.() -> Unit>(
            { edit("check_date:tracktype", old) },
            { delete("check_date:tracktype"); add("check_date:tracktype", old) },
            { delete("tracktype"); add("tracktype", "grade2") },
            { setKey(rows.single { it.key == "tracktype" }.id, "x"); setKey(rows.single { it.key == "x" }.id, "tracktype") },
            { rebase(trackTags + ("check_date:tracktype" to "2020-01-01")); useCurrent("check_date:tracktype") },
        )
        for (block in undo) for (restore in listOf(false, true)) {
            var draft = confirmedTrack()
            draft.block()
            if (restore) draft = draft.saveAndRestore()
            draft.add("name", "mine")
            draft.assertOnlyNameIsUploaded()
        }
        // same for kerb, where the confirmed barrier is not mentioned by any check date
        val kerb = TagEditorDraft(mapOf("barrier" to "kerb", "kerb" to "raised", cd("kerb")))
        kerb.answerQuest(AddKerbHeight(), KerbHeight.RAISED)
        kerb.edit("check_date:kerb", old)
        kerb.add("name", "mine")
        kerb.assertOnlyNameIsUploaded()
    }

    @Test fun `deleting the confirmed value or its check date only leaves that deletion`() {
        confirmedTrack().run {
            delete("tracktype")
            assertEquals(setOf<StringMapEntryChange>(StringMapEntryDelete("tracktype", "grade2")), changes())
        }
        confirmedTrack().run {
            delete("check_date:tracktype")
            assertEquals(setOf<StringMapEntryChange>(StringMapEntryDelete("check_date:tracktype", old)), changes())
        }
    }

    @Test fun `typing the current value is not a new survey`() {
        for (decideFirst in listOf(false, true)) {
            val draft = confirmedTrack()
            draft.add("name", "mine")
            draft.rebase(trackTags + ("tracktype" to "grade5"))
            if (decideFirst) draft.keepOwn("tracktype")
            draft.edit("tracktype", "grade5")
            draft.assertOnlyNameIsUploaded()
        }
        // or if the other mapper changes it to what was entered here
        val draft = confirmedTrack()
        draft.add("name", "mine")
        draft.edit("tracktype", "grade3")
        draft.rebase(trackTags + ("tracktype" to "grade3"))
        draft.assertOnlyNameIsUploaded()
    }

    @Test fun `answer that changed the value is undone by restoring the value`() {
        val draft = TagEditorDraft(trackTags)
        draft.answerQuest(AddTracktype(), SurfaceTracktypeResolution.TracktypeOnly("grade4"))
        draft.add("name", "mine")
        draft.edit("tracktype", "grade2")
        draft.assertOnlyNameIsUploaded()
    }

    @Test fun `rejecting one of several answers keeps the others`() {
        val tags = trackTags + mapOf("lit" to "yes", cd("lit"), "check_date" to old)
        for (litFirst in listOf(false, true)) {
            val draft = TagEditorDraft(tags)
            if (litFirst) draft.answerQuest(AddWayLit(), WayLit(LitStatus.YES))
            draft.answerQuest(AddTracktype(), trackAnswer)
            if (!litFirst) draft.answerQuest(AddWayLit(), WayLit(LitStatus.YES))
            draft.rebase(tags + ("tracktype" to "grade5"))
            draft.useCurrent("tracktype")
            // the general check date is still up to date because of the other answer
            val lit = setOf<StringMapEntryChange>(
                StringMapEntryModify("lit", "yes", "yes"), StringMapEntryModify("check_date:lit", old, today), StringMapEntryModify("check_date", old, today)
            )
            assertEquals(lit, draft.changes())
            draft.edit("check_date:lit", old)
            assertEquals(emptySet(), draft.changes())
        }
    }

    @Test fun `repeated answer is undone completely`() {
        val draft = confirmedTrack()
        draft.answerQuest(AddTracktype(), trackAnswer)
        draft.add("name", "mine")
        draft.rebase(trackTags + ("tracktype" to "grade5"))
        draft.useCurrent("tracktype")
        draft.assertOnlyNameIsUploaded()

        // different answer the second time: going back to the first one keeps the first one
        val other = confirmedTrack()
        other.answerQuest(AddTracktype(), SurfaceTracktypeResolution.TracktypeOnly("grade4"))
        other.edit("tracktype", "grade2")
        assertEquals(setOf(confirmation, StringMapEntryModify("check_date:tracktype", old, today)), other.changes())
    }

    @Test fun `manually edited check date of a quest is kept`() {
        val draft = confirmedTrack()
        draft.edit("check_date:tracktype", "2026-05-05")
        draft.add("name", "mine")
        val date = StringMapEntryModify("check_date:tracktype", old, "2026-05-05")
        assertEquals(setOf(name, confirmation, date), draft.changes())
        draft.rebase(trackTags + ("highway" to "path"))
        assertEquals(setOf(name, confirmation, date), draft.changes())
        draft.rebase(trackTags + ("tracktype" to "grade5"))
        draft.useCurrent("tracktype")
        assertEquals("2026-05-05", draft.tags!!["check_date:tracktype"])
    }

    private fun TagEditorDraft.rename(from: String, to: String) {
        val id = rows.single { it.key == from }.id
        // like when typing: first delete, then enter the characters one by one
        from.indices.reversed().forEach { setKey(id, from.take(it)) }
        to.indices.forEach { setKey(id, to.take(it + 1)) }
    }

    /** [confirmed] is every tag the answer (or check date) is a statement about */
    private fun assertProtected(createDraft: () -> TagEditorDraft, confirmed: List<String>, dateKey: String) {
        val tags = createDraft().base!!
        for (restore in listOf(false, true)) {
            fun draft() = createDraft().let { if (restore) it.saveAndRestore() else it }
            val changes = draft().confirm(tags)!!
            val element = node(1, tags = tags)
            val unrelated = upload(changes, element, tags + ("other" to "x"))
            assertEquals("x", unrelated["other"], dateKey)
            assertEquals(today, unrelated[dateKey], dateKey)
            for (key in confirmed) for (fresh in listOf(tags + (key to "OTHER"), tags - key)) {
                assertFailsWith<ConflictException>("$dateKey, $key") { upload(changes, element, fresh) }
                val rebased = draft()
                rebased.rebase(fresh)
                assertEquals(mapOf(key to fresh[key]), rebased.osConflicts, dateKey)
                assertEquals(null, rebased.confirm(fresh), dateKey)
            }
        }
    }

    @Test fun `renaming the check date of a quest to any alias keeps the protection`() {
        for (key in getLastCheckDateKeys("tracktype")) {
            assertProtected({ confirmedTrack().apply { if (key != "check_date:tracktype") rename("check_date:tracktype", key) } }, listOf("tracktype"), key)
        }
        // also of values not mentioned by the check date
        val tags = mapOf("shop" to "tea", "opening_hours" to "24/7", "opening_hours:signed" to "no", cd("opening_hours"))
        for (key in getLastCheckDateKeys("opening_hours") - "check_date:opening_hours") {
            assertProtected({
                TagEditorDraft(tags).apply {
                    answerQuest(CheckOpeningHoursSigned { null }, false)
                    rename("check_date:opening_hours", key)
                }
            }, listOf("opening_hours", "opening_hours:signed"), key)
        }
    }

    /** answer, rename the date, someone else changes [rejected] to [theirs], use that, upload */
    private fun <T> checkRenamedAndRejected(quest: OsmElementQuestType<T>, answer: T, dateKey: String, rejected: String, theirs: String?, tags: Map<String, String>) {
        val fresh = if (theirs != null) tags + (rejected to theirs) else tags - rejected
        val aliases = getLastCheckDateKeys(getKeyOfLastCheckDateKey(dateKey)!!) - dateKey
        for (alias in aliases) for (restore in listOf(false, true)) for (times in 1..2) {
            fun rejected(edit: TagEditorDraft.() -> Unit): TagEditorDraft {
                var draft = TagEditorDraft(tags)
                repeat(times) { draft.answerQuest(quest, answer) }
                draft.rename(dateKey, alias)
                draft.add("name", "mine")
                draft.edit()
                if (restore) draft = draft.saveAndRestore()
                draft.rebase(fresh)
                assertEquals(mapOf(rejected to theirs), draft.osConflicts, alias)
                draft.useCurrent(rejected)
                return if (restore) draft.saveAndRestore() else draft
            }
            // this also uploads it
            rejected {}.run {
                assertEquals(fresh + ("name" to "mine"), this.tags, alias)
                assertOnlyNameIsUploaded()
            }
            // answered once more after renaming
            rejected { answerQuest(quest, answer); rename(dateKey, alias) }.assertOnlyNameIsUploaded()
            rejected { answerQuest(quest, answer) }.assertOnlyNameIsUploaded()
            // renamed several times
            rejected { rename(alias, dateKey); rename(dateKey, alias) }.assertOnlyNameIsUploaded()
            // an edited date is the one of the user
            val edited = rejected { edit(alias, "2026-05-05") }
            assertEquals(fresh - dateKey + mapOf("name" to "mine", alias to "2026-05-05"), edited.tags, alias)
        }
    }

    @Test fun `using current data also resets the renamed check date of the answer`() {
        checkRenamedAndRejected(AddTracktype(), trackAnswer, "check_date:tracktype", "tracktype", "grade5", trackTags)
    }

    @Test fun `using current data for a value not mentioned by the renamed check date resets it, too`() {
        val tags = mapOf("shop" to "tea", "opening_hours" to "24/7", "opening_hours:signed" to "no", cd("opening_hours"))
        checkRenamedAndRejected(CheckOpeningHoursSigned { null }, false, "check_date:opening_hours", "opening_hours:signed", null, tags)
    }

    @Test fun `manually entered check date with any alias protects the value`() {
        for (tag in listOf("tracktype", "opening_hours:signed", "cycleway:both:surface")) for (key in getLastCheckDateKeys(tag)) {
            assertProtected({ TagEditorDraft(mapOf("highway" to "track", tag to "a")).apply { add(key, today) } }, listOf(tag), key)
        }
    }

    @Test fun `deleting the renamed check date undoes the answer`() {
        val draft = confirmedTrack()
        draft.rename("check_date:tracktype", "tracktype:lastcheck")
        draft.delete("tracktype:lastcheck")
        assertEquals(setOf<StringMapEntryChange>(StringMapEntryDelete("check_date:tracktype", old)), draft.changes())
    }

    @Test fun `accepting recognized tags after an answer`() {
        // unrelated ones keep it
        val draft = confirmedTrack()
        val shown = draft.tags!!
        draft.accept(emptyMap(), shown + ("name" to "mine"))
        assertEquals(setOf(name, confirmation, StringMapEntryModify("check_date:tracktype", old, today)), draft.changes())
        // restoring the date does not
        draft.accept(shown, shown + ("check_date:tracktype" to old))
        draft.assertOnlyNameIsUploaded()
    }

    @Test fun `starting over with other tags removes confirmations`() {
        val draft = confirmedTrack()
        draft.replaceAll(trackTags + ("name" to "mine"))
        draft.assertOnlyNameIsUploaded()
    }

    //endregion
}
