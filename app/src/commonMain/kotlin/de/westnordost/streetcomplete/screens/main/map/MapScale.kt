package de.westnordost.streetcomplete.screens.main.map

import org.maplibre.compose.map.MapState

/** Map scale in meters per dp when the viewport reports a positive, finite value; null otherwise. */
fun validMapMetersPerDp(metersPerDp: Double?): Double? =
    metersPerDp?.takeIf { it.isFinite() && it > 0.0 }

/** Meters per dp at the map center, or null while the viewport or scale is unavailable. */
fun MapState.metersPerDpAtCenterOrNull(): Double? =
    validMapMetersPerDp(viewport?.metersPerDpAtCenter)