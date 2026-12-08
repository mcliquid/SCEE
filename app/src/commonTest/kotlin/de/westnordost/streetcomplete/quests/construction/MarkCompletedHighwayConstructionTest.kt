package de.westnordost.streetcomplete.quests.construction

import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChanges
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapChangesBuilder
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryAdd
import de.westnordost.streetcomplete.data.osm.edits.update_tags.StringMapEntryModify
import de.westnordost.streetcomplete.data.osm.geometry.ElementPointGeometry
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.osm.SURVEY_MARK_KEY
import de.westnordost.streetcomplete.osm.nowAsCheckDateString
import de.westnordost.streetcomplete.quests.answerAppliedTo
import de.westnordost.streetcomplete.testutils.mockPrefs3
import de.westnordost.streetcomplete.testutils.way
import de.westnordost.streetcomplete.util.ktx.nowAsEpochMilliseconds
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MarkCompletedHighwayConstructionTest {
    private lateinit var questType: MarkCompletedHighwayConstruction

    @BeforeTest fun setUp() {
        Prefs.preferences = mockPrefs3()
        questType = MarkCompletedHighwayConstruction()
    }

    private val oldTimestamp = nowAsEpochMilliseconds() - 30L * 24 * 60 * 60 * 1000

    private fun isApplicable(tags: Map<String, String>, timestamp: Long = oldTimestamp) =
        questType.isApplicableTo(way(tags = tags, timestamp = timestamp))

    /** Applies the [answer] to [tags] and returns the changes in one edit */
    private fun changes(answer: CompletedConstructionAnswer, tags: Map<String, String>): StringMapChanges {
        val builder = StringMapChangesBuilder(tags)
        questType.applyAnswerTo(answer, builder, ElementPointGeometry(LatLon(0.0, 0.0)), 0)
        return builder.create()
    }

    private fun result(answer: CompletedConstructionAnswer, tags: Map<String, String>): Map<String, String> {
        val map = tags.toMutableMap()
        changes(answer, tags).applyTo(map)
        return map
    }

    private fun completed(vararg removed: Pair<String, String>) = ConstructionState(true, mapOf(*removed))

    //region filter

    @Test fun `applicable to road construction with access=no`() {
        assertTrue(isApplicable(mapOf("highway" to "construction", "construction" to "residential", "access" to "no")))
    }

    @Test fun `applicable to road construction with access=private`() {
        assertTrue(isApplicable(mapOf("highway" to "construction", "construction" to "service", "access" to "private")))
    }

    @Test fun `applicable to road construction with other access tags`() {
        assertTrue(isApplicable(mapOf("highway" to "construction", "access" to "destination")))
        assertTrue(isApplicable(mapOf("highway" to "construction", "motor_vehicle" to "no", "psv" to "designated")))
        assertTrue(isApplicable(mapOf("highway" to "construction", "access:conditional" to "no @ (Mo-Fr 08:00-17:00)")))
    }

    @Test fun `applicable to road construction without access tags`() {
        assertTrue(isApplicable(mapOf("highway" to "construction", "construction" to "cycleway")))
        assertTrue(isApplicable(mapOf("highway" to "construction")))
    }

    @Test fun `applicable to minor construction, also with access tags`() {
        assertTrue(isApplicable(mapOf("highway" to "residential", "construction" to "minor")))
        assertTrue(isApplicable(mapOf("highway" to "residential", "construction" to "minor", "access" to "no")))
    }

    @Test fun `not applicable to roads without construction or with other construction values`() {
        assertFalse(isApplicable(mapOf("highway" to "residential")))
        assertFalse(isApplicable(mapOf("highway" to "residential", "construction" to "major")))
        assertFalse(isApplicable(mapOf("highway" to "residential", "access" to "no")))
        assertFalse(isApplicable(mapOf("construction" to "minor")))
        assertFalse(isApplicable(mapOf("building" to "construction")))
    }

    @Test fun `not applicable when recently edited`() {
        assertFalse(isApplicable(mapOf("highway" to "construction", "access" to "no"), nowAsEpochMilliseconds()))
        assertFalse(isApplicable(mapOf("highway" to "construction"), nowAsEpochMilliseconds()))
    }

    @Test fun `not applicable with future opening date`() {
        assertFalse(isApplicable(mapOf("highway" to "construction", "opening_date" to "2099-01-01")))
        assertFalse(isApplicable(mapOf("highway" to "construction", "opening_date" to "2099-01-01", "access" to "no")))
    }

    @Test fun `applicable with past opening date`() {
        assertTrue(isApplicable(mapOf("highway" to "construction", "opening_date" to "2000-01-01", "access" to "private")))
    }

    //endregion

    //region answer - examples from the task / #7420

    @Test fun `A - temporary closure is removed`() {
        assertEquals(
            mapOf("highway" to "residential"),
            result(completed("access" to "no"), mapOf(
                "highway" to "construction", "construction" to "residential", "access" to "no"
            ))
        )
    }

    @Test fun `B - permanent bus road is kept`() {
        assertEquals(
            mapOf("highway" to "service", "access" to "no", "psv" to "designated"),
            result(completed(), mapOf(
                "highway" to "construction", "construction" to "service",
                "access" to "no", "psv" to "designated"
            ))
        )
    }

    @Test fun `C - mixed access hierarchy, only general access removed`() {
        assertEquals(
            mapOf(
                "highway" to "residential", "motor_vehicle" to "destination",
                "bicycle" to "yes", "foot" to "yes"
            ),
            result(completed("access" to "no"), mapOf(
                "highway" to "construction", "construction" to "residential", "access" to "no",
                "motor_vehicle" to "destination", "bicycle" to "yes", "foot" to "yes"
            ))
        )
    }

    @Test fun `D - conditional access is kept when only access=private removed`() {
        assertEquals(
            mapOf(
                "highway" to "service",
                "motor_vehicle:conditional" to "no @ (Mo-Fr 08:00-17:00)", "bicycle" to "yes"
            ),
            result(completed("access" to "private"), mapOf(
                "highway" to "construction", "construction" to "service", "access" to "private",
                "motor_vehicle:conditional" to "no @ (Mo-Fr 08:00-17:00)", "bicycle" to "yes"
            ))
        )
    }

    @Test fun `E - minor construction keeps highway and kept access`() {
        assertEquals(
            mapOf("highway" to "residential", "access" to "destination"),
            result(completed(), mapOf(
                "highway" to "residential", "construction" to "minor", "access" to "destination"
            ))
        )
    }

    @Test fun `E - minor construction with removed access`() {
        assertEquals(
            mapOf("highway" to "residential"),
            result(completed("access" to "destination"), mapOf(
                "highway" to "residential", "construction" to "minor", "access" to "destination"
            ))
        )
    }

    @Test fun `F - no access tags`() {
        assertEquals(
            mapOf("highway" to "cycleway"),
            result(ConstructionState(true), mapOf("highway" to "construction", "construction" to "cycleway"))
        )
    }

    //endregion

    //region answer - further cases

    @Test fun `all access tags removed`() {
        assertEquals(
            mapOf("highway" to "service"),
            result(
                completed("access" to "no", "psv" to "designated", "bicycle:conditional" to "no @ (wet)"),
                mapOf(
                    "highway" to "construction", "construction" to "service", "access" to "no",
                    "psv" to "designated", "bicycle:conditional" to "no @ (wet)"
                )
            )
        )
    }

    @Test fun `directional and conditional access tags removed individually`() {
        assertEquals(
            mapOf(
                "highway" to "tertiary", "motor_vehicle:backward" to "no",
                "access:lanes" to "yes|no",
            ),
            result(
                completed("motor_vehicle:forward:conditional" to "no @ (Mo-Fr)", "access:forward" to "no"),
                mapOf(
                    "highway" to "construction", "construction" to "tertiary",
                    "motor_vehicle:forward:conditional" to "no @ (Mo-Fr)",
                    "motor_vehicle:backward" to "no",
                    "access:forward" to "no",
                    "access:lanes" to "yes|no",
                )
            )
        )
    }

    @Test fun `missing construction value falls back to road`() {
        assertEquals(
            mapOf("highway" to "road", "foot" to "yes"),
            result(completed("access" to "no"), mapOf("highway" to "construction", "access" to "no", "foot" to "yes"))
        )
    }

    @Test fun `other tags are untouched and construction tags removed as before`() {
        assertEquals(
            mapOf(
                "highway" to "residential", "oneway" to "yes", "oneway:bicycle" to "no",
                "maxspeed" to "30", "surface" to "asphalt", "name" to "Foo", "source:access" to "survey"
            ),
            result(
                completed("access" to "no"),
                mapOf(
                    "highway" to "construction", "construction" to "residential", "access" to "no",
                    "oneway" to "yes", "oneway:bicycle" to "no", "maxspeed" to "30",
                    "surface" to "asphalt", "name" to "Foo", "source:access" to "survey",
                    "opening_date" to "2020-01-01", "source:construction" to "survey",
                    SURVEY_MARK_KEY to "2020-01-01",
                )
            )
        )
    }

    @Test fun `access tags not listed in removedAccessTags are kept`() {
        assertEquals(
            mapOf("highway" to "residential", "foot" to "yes", "motor_vehicle" to "no"),
            result(completed("access" to "no"), mapOf(
                "highway" to "construction", "construction" to "residential",
                "access" to "no", "foot" to "yes", "motor_vehicle" to "no"
            ))
        )
    }

    @Test fun `access tag added on element after selection is not removed`() {
        assertEquals(
            mapOf("highway" to "residential", "horse" to "no"),
            result(completed("access" to "no"), mapOf(
                "highway" to "construction", "construction" to "residential",
                "access" to "no", "horse" to "no",
            ))
        )
    }

    @Test fun `stale selection does not remove changed access tag`() {
        // mapper saw access=no, but meanwhile the element has access=destination
        assertEquals(
            mapOf("highway" to "residential", "access" to "destination"),
            result(completed("access" to "no"), mapOf(
                "highway" to "construction", "construction" to "residential", "access" to "destination"
            ))
        )
    }

    @Test fun `removal of access tag conflicts with a meanwhile changed element on upload`() {
        val original = mapOf("highway" to "construction", "construction" to "residential", "access" to "no")
        val changes = changes(completed("access" to "no"), original)
        assertFalse(changes.hasConflictsTo(original))
        assertTrue(changes.hasConflictsTo(original + ("access" to "destination")))
    }

    @Test fun `completion and access removal is one set of changes that can be fully reverted`() {
        val original = mapOf(
            "highway" to "construction", "construction" to "service", "access" to "no",
            "psv" to "designated", "opening_date" to "2020-01-01"
        )
        val changes = changes(completed("access" to "no", "psv" to "designated"), original)
        val edited = original.toMutableMap().also { changes.applyTo(it) }
        assertEquals(mapOf("highway" to "service"), edited)
        changes.reversed().applyTo(edited)
        assertEquals(original, edited)
    }

    @Test fun `osm way 851787155 completion keeps undeleted access and removes only deselected temporary access`() {
        val temporaryAccess = "no @ (2026 Apr 01 - 2027 Apr 01)"
        val tags = mapOf(
            "highway" to "construction",
            "construction" to "residential",
            "access" to "no",
            "bicycle" to "yes",
            "foot" to "yes",
            "motor_vehicle" to "no",
            "temporary:access" to temporaryAccess,
        )
        assertEquals(
            mapOf(
                "highway" to "residential",
                "access" to "no",
                "bicycle" to "yes",
                "foot" to "yes",
                "motor_vehicle" to "no",
            ),
            result(completed("temporary:access" to temporaryAccess), tags)
        )
    }

    @Test fun `temporary access removal with completion can be fully reverted`() {
        val temporaryAccess = "no @ (2026 Apr 01 - 2027 Apr 01)"
        val original = mapOf(
            "highway" to "construction",
            "construction" to "residential",
            "access" to "no",
            "temporary:access" to temporaryAccess,
        )
        val changes = changes(completed("temporary:access" to temporaryAccess), original)
        val edited = original.toMutableMap().also { changes.applyTo(it) }
        assertEquals(mapOf("highway" to "residential", "access" to "no"), edited)
        changes.reversed().applyTo(edited)
        assertEquals(original, edited)
    }

    @Test fun `not completed is unchanged and ignores access tags`() {
        val tags = mapOf("highway" to "construction", "access" to "no")
        assertEquals(
            setOf(StringMapEntryAdd(SURVEY_MARK_KEY, nowAsCheckDateString())),
            questType.answerAppliedTo(ConstructionState(false), tags)
        )
        // even a nonsensical selection is ignored when not completed
        assertEquals(
            setOf(StringMapEntryAdd(SURVEY_MARK_KEY, nowAsCheckDateString())),
            questType.answerAppliedTo(ConstructionState(false, mapOf("access" to "no")), tags)
        )
    }

    @Test fun `opening date is unchanged and ignores access tags`() {
        assertEquals(
            setOf(StringMapEntryModify("opening_date", "2020-01-01", "2030-05-01")),
            questType.answerAppliedTo(
                OpeningDate(LocalDate(2030, 5, 1)),
                mapOf("highway" to "construction", "access" to "no", "opening_date" to "2020-01-01")
            )
        )
    }

    //endregion
}
