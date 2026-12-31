package de.westnordost.streetcomplete.quests.fuel_type

import de.westnordost.streetcomplete.quests.fuel_type.FuelType.*
import de.westnordost.streetcomplete.resources.*
import org.jetbrains.compose.resources.StringResource

/** Products as labelled at pumps in Germany and Austria, with the keys that label establishes.
 *
 *  Super Plus and the 100/102 products are sold with different ethanol contents, so only their
 *  octane rating is recorded. */
enum class FuelType(vararg val osmKeys: String) {
    SUPER_95_E5("fuel:octane_95", "fuel:e5"),
    SUPER_95_E10("fuel:octane_95", "fuel:e10"),
    /** Price signs often only state "Super" or "Super 95", which does not imply E5 */
    SUPER_95_UNKNOWN_ETHANOL("fuel:octane_95"),
    SUPER_PLUS_98("fuel:octane_98"),
    SUPER_100("fuel:octane_100"),
    SUPER_102("fuel:octane_102"),
    DIESEL("fuel:diesel"),
    HGV_DIESEL("fuel:HGV_diesel"),
    LPG("fuel:lpg"),
    CNG("fuel:cng"),
    ADBLUE("fuel:adblue"),
}

val FuelType.text: StringResource get() = when (this) {
    SUPER_95_E5 -> Res.string.quest_fuelTypes_super_95_e5
    SUPER_95_E10 -> Res.string.quest_fuelTypes_super_95_e10
    SUPER_95_UNKNOWN_ETHANOL -> Res.string.quest_fuelTypes_super_95_unknown_ethanol
    SUPER_PLUS_98 -> Res.string.quest_fuelTypes_super_plus_98
    SUPER_100 -> Res.string.quest_fuelTypes_super_100
    SUPER_102 -> Res.string.quest_fuelTypes_super_102
    DIESEL -> Res.string.quest_fuelTypes_diesel
    HGV_DIESEL -> Res.string.quest_fuelTypes_hgv_diesel
    LPG -> Res.string.quest_fuelTypes_lpg
    CNG -> Res.string.quest_fuelTypes_cng
    ADBLUE -> Res.string.quest_fuelTypes_adblue
}
