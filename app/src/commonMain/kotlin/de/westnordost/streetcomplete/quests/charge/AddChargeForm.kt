package de.westnordost.streetcomplete.quests.charge

import androidx.compose.material.MaterialTheme
import androidx.compose.material.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import de.westnordost.streetcomplete.data.meta.CountryInfo
import de.westnordost.streetcomplete.data.osm.osmquests.Answer
import de.westnordost.streetcomplete.data.osm.osmquests.QuestAction
import de.westnordost.streetcomplete.osm.charge.parseOsmCharge
import de.westnordost.streetcomplete.resources.*
import de.westnordost.streetcomplete.ui.common.ChargeInput
import de.westnordost.streetcomplete.ui.common.dialogs.AreYouSureDialog
import de.westnordost.streetcomplete.ui.common.quest.AnswerItem
import de.westnordost.streetcomplete.ui.common.quest.QuestForm
import de.westnordost.streetcomplete.ui.theme.extraLargeInput
import de.westnordost.streetcomplete.ui.util.rememberSerializable
import de.westnordost.streetcomplete.util.ktx.formatPadded
import de.westnordost.streetcomplete.util.locale.CurrencyFormatElements
import de.westnordost.streetcomplete.util.locale.CurrencyFormatter
import org.jetbrains.compose.resources.stringResource

@Composable
fun AddChargeForm(
    on: (QuestAction<ChargeAnswer>) -> Unit,
    countryInfo: CountryInfo,
    chargeTag: String? = null,
) {
    val initial = remember(chargeTag) { chargeFormInitialState(chargeTag) }
    val parsed = remember(chargeTag) { chargeTag?.let(::parseOsmCharge) }
    val showTimeUnit = initial.showTimeUnit
    var amount by rememberSerializable(chargeTag) { mutableStateOf(initial.amount) }
    var durationUnit by rememberSerializable(chargeTag) { mutableStateOf(initial.durationUnit) }
    var confirmNoFee by remember { mutableStateOf(false) }

    val currencyFormatInfo = remember(countryInfo) {
        CurrencyFormatElements.of(countryInfo.userPreferredLocale)
    }
    val currencyCode = remember(chargeTag, parsed, countryInfo) {
        parsed?.currencyCode
            ?: CurrencyFormatter(countryInfo.userPreferredLocale).currencyCode
            ?: "???"
    }

    QuestForm(
        on = on,
        isComplete = initial.isComplete(amount, durationUnit),
        onClickOk = {
            val amount = amount!!
            on(Answer(Charge(
                amount.formatPadded(currencyFormatInfo.decimalDigits, true),
                currencyCode,
                if (showTimeUnit) durationUnit else null,
            )))
        },
        otherAnswers = { listOf(
            AnswerItem(stringResource(Res.string.quest_parking_charge_answer_no_fee)) { confirmNoFee = true }
        ) }
    ) {
        ProvideTextStyle(MaterialTheme.typography.extraLargeInput) {
            ChargeInput(
                amount = amount,
                onAmountChange = { amount = it },
                currencyFormatInfo = currencyFormatInfo,
                durationUnit = durationUnit,
                onDurationUnitChange = { durationUnit = it },
                perLabel = stringResource(Res.string.quest_parking_charge_time_unit_label),
                showTimeUnit = showTimeUnit,
            )
        }
    }

    if (confirmNoFee) {
        AreYouSureDialog(
            onDismissRequest = { confirmNoFee = false },
            onConfirmed = { on(Answer(ChargeAnswer.NoCharge)) }
        )
    }
}