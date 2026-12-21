package de.westnordost.streetcomplete.data.poi_photo_ai

import de.westnordost.streetcomplete.util.locale.NumberFormatter

internal fun formatOpenRouterUsd(usd: Double): String {
    val n = NumberFormatter(minFractionDigits = 2, maxFractionDigits = 2)
    return "$${n.format(usd)}"
}

internal fun formatOpenRouterEurApprox(eur: Double): String {
    val n = NumberFormatter(minFractionDigits = 2, maxFractionDigits = 2)
    return "≈${n.format(eur)} €"
}

internal fun formatUsageCostLine(usd: Double?, usdPerEur: Double?): String? {
    val amount = usd ?: return null
    return if (usdPerEur != null) {
        "${formatOpenRouterEurApprox(amount / usdPerEur)} (${formatOpenRouterUsd(amount)})"
    } else {
        formatOpenRouterUsd(amount)
    }
}