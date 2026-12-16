package de.westnordost.streetcomplete.screens.main

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.routing.PedestrianRoute
import de.westnordost.streetcomplete.data.routing.RoutingError
import de.westnordost.streetcomplete.data.routing.RoutingException
import de.westnordost.streetcomplete.data.routing.RoutingProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The points the user picked for a route, independent of the calculated line geometry.
 *  [startFromLocation] marks a start taken from the GPS position rather than from the map. */
data class RouteWaypoints(
    val start: LatLon,
    val stops: List<LatLon>,
    val destination: LatLon,
    val startFromLocation: Boolean,
) {
    val positions: List<LatLon> get() = listOf(start) + stops + destination
}

data class PedestrianRouteUiState(
    val routes: List<PedestrianRoute> = emptyList(),
    val selectedIndex: Int = 0,
    val loading: Boolean = false,
    val error: RoutingError? = null,
    /** Waypoints of [routes], i.e. of the last successful calculation. */
    val waypoints: RouteWaypoints? = null,
    /** Waypoints currently shown and edited: those being calculated, otherwise [waypoints]. */
    val planned: RouteWaypoints? = null,
    /** A start picked on the map while no destination has been chosen yet. */
    val pendingStart: LatLon? = null,
    val profile: RoutingProfile = RoutingProfile.Foot,
    /** Target profile while [loading]; committed together with a successful route. */
    val pendingProfile: RoutingProfile? = null,
) {
    val route: PedestrianRoute? get() = routes.getOrNull(selectedIndex)

    /** A start chosen on the map that "route here" continues from instead of the GPS position. */
    val manualStart: LatLon? get() = pendingStart ?: planned?.takeIf { !it.startFromLocation }?.start
}

/** Owned by the navigation host's ViewModel scope; survives a settings/preset round trip. */
class PedestrianRouteState(
    private val scope: CoroutineScope,
    private val request: suspend (List<LatLon>, RoutingProfile) -> List<PedestrianRoute>,
) {
    private val mutableState = MutableStateFlow(PedestrianRouteUiState())
    val state = mutableState.asStateFlow()
    private var job: Job? = null
    private var generation = 0

    /** A new route from the GPS [start] to [destination], replacing any previous waypoints. */
    fun start(start: LatLon, destination: LatLon) =
        plan(RouteWaypoints(start, emptyList(), destination, startFromLocation = true), RoutingProfile.Foot)

    fun setProfile(profile: RoutingProfile) {
        val current = mutableState.value
        if (!current.loading && profile == current.profile) return
        if (current.loading && profile == current.pendingProfile) return
        if (current.loading && profile == current.profile && current.pendingProfile == null) return
        val waypoints = current.planned ?: current.waypoints ?: return
        plan(waypoints, profile)
    }

    /** "Route from here": replaces the start of an active route, otherwise only remembers it. */
    fun setStart(position: LatLon) {
        val planned = mutableState.value.planned
        if (planned != null) {
            plan(planned.copy(start = position, startFromLocation = false))
        } else {
            mutableState.value = mutableState.value.copy(pendingStart = position)
        }
    }

    /** "Route here": replaces the destination and keeps start and stops. [currentLocation] is
     *  only used, and then required, when no start was picked on the map. Returns false if it was
     *  needed but missing. */
    fun routeTo(destination: LatLon, currentLocation: LatLon?): Boolean {
        val current = mutableState.value
        val manualStart = current.manualStart
        val start = manualStart ?: currentLocation ?: return false
        val stops = current.planned?.stops.orEmpty()
        plan(RouteWaypoints(start, stops, destination, startFromLocation = manualStart == null))
        return true
    }

    /** "Add stop": appends [position] to the stops, directly before the destination. */
    fun addStop(position: LatLon) {
        val planned = mutableState.value.planned ?: return
        plan(planned.copy(stops = planned.stops + position))
    }

    /** Applies an edited stop list (from "manage route") with a single recalculation. */
    fun setStops(stops: List<LatLon>) {
        val planned = mutableState.value.planned ?: return
        if (planned.stops == stops) return
        plan(planned.copy(stops = stops))
    }

    private fun plan(waypoints: RouteWaypoints, profile: RoutingProfile = mutableState.value.profile) {
        job?.cancel()
        val current = ++generation
        mutableState.value = mutableState.value.copy(
            loading = true, error = null, planned = waypoints, pendingProfile = profile,
        )
        job = scope.launch {
            try {
                val routes = request(waypoints.positions, profile)
                require(routes.isNotEmpty())
                ensureActive()
                if (generation == current) {
                    mutableState.value = PedestrianRouteUiState(
                        routes, waypoints = waypoints, planned = waypoints, profile = profile,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Keep the last successful route together with its markers and profile.
                if (generation == current) mutableState.value = mutableState.value.copy(
                    loading = false,
                    error = (e as? RoutingException)?.error ?: RoutingError.Network,
                    planned = mutableState.value.waypoints,
                    pendingProfile = null,
                )
            }
        }
    }

    fun select(index: Int) {
        if (index in mutableState.value.routes.indices) mutableState.value = mutableState.value.copy(selectedIndex = index)
    }

    /** Removes routes, waypoints and a start picked on the map. */
    fun clear() {
        ++generation
        job?.cancel()
        job = null
        mutableState.value = PedestrianRouteUiState()
    }

    fun dismissError() { mutableState.value = mutableState.value.copy(error = null) }
}
