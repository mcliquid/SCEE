package de.westnordost.streetcomplete.quests.fuel_type

import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.AllEditTypes
import de.westnordost.streetcomplete.data.ConflictException
import de.westnordost.streetcomplete.data.osm.edits.ElementIdProvider
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryAdd
import de.westnordost.streetcomplete.data.osm.edits.update_tags.UpdateElementTagsAction
import de.westnordost.streetcomplete.data.osm.edits.update_tags.updateElementTagsActionOrNull
import de.westnordost.streetcomplete.data.osm.mapdata.Element
import de.westnordost.streetcomplete.data.osm.mapdata.ElementType
import de.westnordost.streetcomplete.data.osm.mapdata.MapDataRepository
import de.westnordost.streetcomplete.data.presets.EditTypePresetsSource
import de.westnordost.streetcomplete.data.quest.QuestTypeRegistry
import de.westnordost.streetcomplete.data.visiblequests.VisibleEditTypeController
import de.westnordost.streetcomplete.data.visiblequests.VisibleEditTypeDao
import de.westnordost.streetcomplete.quests.answerAppliedTo
import de.westnordost.streetcomplete.quests.contract.answeredTags
import de.westnordost.streetcomplete.quests.fuel_type.FuelType.*
import de.westnordost.streetcomplete.quests.getPrefixedFullElementSelectionPref
import de.westnordost.streetcomplete.testutils.TestMapDataWithGeometry
import de.westnordost.streetcomplete.testutils.inMemoryPrefs
import de.westnordost.streetcomplete.testutils.node
import de.westnordost.streetcomplete.testutils.pGeom
import de.westnordost.streetcomplete.testutils.rel
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.util.ktx.copy
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.matcher.any
import dev.mokkery.mock
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AddFuelTypesTest {

    private lateinit var quest: AddFuelTypes

    private val station = mapOf("amenity" to "fuel")

    @BeforeTest fun setUp() {
        Prefs.preferences = inMemoryPrefs()
        quest = AddFuelTypes()
    }

    /** checks both ways in which quests are created */
    private fun isApplicable(element: Element): Boolean {
        val applicable = quest.isApplicableTo(element)
        assertEquals(applicable, quest.getApplicableElements(TestMapDataWithGeometry(listOf(element))).any())
        return applicable
    }

    private fun isApplicable(vararg tags: Pair<String, String>) = isApplicable(node(tags = station + tags))

    private fun setElementFilter(filter: String) {
        Prefs.preferences.putString(quest.getPrefixedFullElementSelectionPref(Prefs.preferences), filter)
        quest = AddFuelTypes()
    }

    //region eligibility

    @Test fun `applicable to stations of any element type`() {
        assertTrue(isApplicable(node(tags = station)))
        assertTrue(isApplicable(way(tags = station)))
        assertTrue(isApplicable(rel(tags = station)))
    }

    @Test fun `not applicable to other things`() {
        assertFalse(isApplicable(node(tags = mapOf("shop" to "fuel"))))
        assertFalse(isApplicable(node(tags = mapOf("amenity" to "charging_station"))))
        assertFalse(isApplicable(node()))
    }

    @Test fun `not applicable to inaccessible stations`() {
        assertFalse(isApplicable("access" to "private"))
        assertFalse(isApplicable("access" to "no"))
        assertTrue(isApplicable("access" to "customers"))
        assertTrue(isApplicable("access" to "yes"))
    }

    @Test fun `not applicable with any fuel key regardless of its value`() {
        for (key in listOf(
            "fuel:diesel", "fuel:octane_95", "fuel:HGV_diesel", "fuel:adblue:canister", "fuel:octane_80",
            "fuel:unknown_product", "fuel:others", "fuel:discount", "fuel:"
        )) {
            for (value in listOf("yes", "no", "unknown", "only", "", "yes;no")) {
                assertFalse(isApplicable(key to value), "$key=$value")
            }
        }
    }

    @Test fun `applicable with keys that are not in the fuel namespace`() {
        assertTrue(isApplicable("disused:fuel:diesel" to "yes", "payment:fuel_card" to "yes", "fuel" to "yes"))
    }

    @Test fun `never asks again however old the survey is`() {
        assertFalse(isApplicable("fuel:diesel" to "yes", "check_date" to "2001-01-01"))
        assertFalse(quest.isApplicableTo(
            node(tags = station + ("fuel:diesel" to "yes"), timestamp = 0)
        ))
    }

    @Test fun `customized filter can neither lift the fuel key nor the station requirement`() {
        setElementFilter("nodes, ways, relations")
        assertTrue(isApplicable("access" to "private"))
        assertFalse(isApplicable("fuel:diesel" to "no"))
        assertFalse(isApplicable("fuel:others" to "no"))
        assertFalse(isApplicable(node(tags = mapOf("amenity" to "bench"))))
        assertFalse(isApplicable(node()))
    }

    @Test fun `customized filter can narrow the selection`() {
        setElementFilter("nodes with amenity = fuel and brand")
        assertFalse(isApplicable())
        assertTrue(isApplicable("brand" to "X"))
    }

    //endregion

    //region tags

    @Test fun `each product writes exactly the documented tags`() {
        val expected = mapOf(
            SUPER_95_E5 to setOf("fuel:octane_95", "fuel:e5"),
            SUPER_95_E10 to setOf("fuel:octane_95", "fuel:e10"),
            SUPER_95_UNKNOWN_ETHANOL to setOf("fuel:octane_95"),
            SUPER_PLUS_98 to setOf("fuel:octane_98"),
            SUPER_100 to setOf("fuel:octane_100"),
            SUPER_102 to setOf("fuel:octane_102"),
            DIESEL to setOf("fuel:diesel"),
            HGV_DIESEL to setOf("fuel:HGV_diesel"),
            LPG to setOf("fuel:lpg"),
            CNG to setOf("fuel:cng"),
            ADBLUE to setOf("fuel:adblue"),
        )
        assertEquals(FuelType.entries.toSet(), expected.keys)
        for ((fuel, keys) in expected) {
            assertEquals(
                keys.map { StringMapEntryAdd(it, "yes") }.toSet(),
                quest.answerAppliedTo(setOf(fuel), station),
            )
        }
    }

    @Test fun `keys shared by several selected products are written once`() {
        assertEquals(
            setOf(
                StringMapEntryAdd("fuel:octane_95", "yes"),
                StringMapEntryAdd("fuel:e5", "yes"),
                StringMapEntryAdd("fuel:e10", "yes"),
                StringMapEntryAdd("fuel:diesel", "yes"),
            ),
            quest.answerAppliedTo(setOf(SUPER_95_E5, SUPER_95_E10, SUPER_95_UNKNOWN_ETHANOL, DIESEL), station)
        )
    }

    @Test fun `only adds tags and keeps everything else, including survey dates`() {
        val before = station + mapOf(
            "name" to "Station", "brand" to "X", "opening_hours" to "24/7", "fuel" to "yes",
            "check_date" to "2020-01-01", "survey:date" to "2020-01-02", "lastcheck" to "2020-01-03",
            "check_date:opening_hours" to "2020-01-04",
        )
        assertEquals(before + ("fuel:lpg" to "yes"), quest.answeredTags(setOf(LPG), before))
        assertEquals(
            before + FuelType.entries.flatMap { it.osmKeys.asList() }.associateWith { "yes" },
            quest.answeredTags(FuelType.entries.toSet(), before)
        )
    }

    @Test fun `empty answer is no edit`() {
        val changes = StringMapChangesBuilder(station)
        quest.applyAnswerTo(emptySet(), changes, pGeom(), 0)
        assertNull(updateElementTagsActionOrNull(node(tags = station), changes.create()))
    }

    @Test fun `answer for an ineligible element is no edit, whatever the filter`() {
        for (filter in listOf(AddFuelTypes.DEFAULT_ELEMENT_FILTER, "nodes, ways, relations")) {
            setElementFilter(filter)
            for (tags in listOf(
                station + ("fuel:diesel" to "no"),
                station + ("fuel:diesel" to "yes"),
                station + ("fuel:others" to "no"),
                station + ("fuel:unknown_product" to "maybe"),
                mapOf("amenity" to "bench"),
            )) {
                assertEquals(emptySet(), quest.answerAppliedTo(setOf(DIESEL, LPG), tags))
            }
        }
    }

    //endregion

    //region conflicts and undo

    private val repository = mock<MapDataRepository>()
    private val idProvider = ElementIdProvider(emptyList())

    private fun answerAction(element: Element, answer: Set<FuelType>): UpdateElementTagsAction {
        val changes = StringMapChangesBuilder(element.tags)
        quest.applyAnswerTo(answer, changes, pGeom(), 0)
        return updateElementTagsActionOrNull(element, changes.create())!!
    }

    @Test fun `answer conflicts if the tags were changed in the meantime`() {
        val element = node(tags = station)
        val action = answerAction(element, setOf(DIESEL))
        for (tag in listOf(
            "fuel:diesel" to "no", "fuel:diesel" to "yes", "fuel:lpg" to "yes", "fuel:others" to "no",
            "fuel:unknown_product" to "maybe", "amenity" to "charging_station",
        )) {
            every { repository.get(ElementType.NODE, 1) } returns element.copy(tags = station + tag)
            assertFailsWith<ConflictException>("$tag") { action.createUpdates(repository, idProvider) }
        }
        every { repository.get(ElementType.NODE, 1) } returns null
        assertFailsWith<ConflictException> { action.createUpdates(repository, idProvider) }
    }

    @Test fun `undo restores the original tags and eligibility`() {
        val element = node(tags = station + mapOf("survey:date" to "2020-01-02", "name" to "Station"))
        val action = answerAction(element, setOf(SUPER_95_E5, SUPER_95_E10, DIESEL))

        every { repository.get(ElementType.NODE, 1) } returns element
        val answered = action.createUpdates(repository, idProvider).modifications.single()
        assertEquals("yes", answered.tags["fuel:e10"])
        assertFalse(isApplicable(answered))

        every { repository.get(ElementType.NODE, 1) } returns answered
        val reverted = action.createReverted(idProvider).createUpdates(repository, idProvider).modifications.single()
        assertEquals(element.tags, reverted.tags)
        assertTrue(isApplicable(reverted))
    }

    //endregion

    @Test fun `disabled by default but can be enabled`() {
        val visibilities = mutableMapOf<String, Boolean>()
        val dao = mock<VisibleEditTypeDao> { every { getAll(any()) } returns visibilities }
        val presets = mock<EditTypePresetsSource> {
            every { addListener(any()) } returns Unit
            every { selectedId } returns 0
        }
        fun isVisible() =
            VisibleEditTypeController(dao, presets, AllEditTypes(listOf(QuestTypeRegistry({ listOf(0 to quest) }))))
                .isVisible(quest)

        assertFalse(isVisible())
        visibilities[quest.name] = true
        assertTrue(isVisible())
    }
}
