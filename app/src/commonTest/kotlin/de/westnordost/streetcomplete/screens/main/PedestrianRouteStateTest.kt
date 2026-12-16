package de.westnordost.streetcomplete.screens.main

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.data.routing.PedestrianRoute
import de.westnordost.streetcomplete.data.routing.RoutingError
import de.westnordost.streetcomplete.data.routing.RoutingException
import de.westnordost.streetcomplete.data.routing.RoutingProfile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PedestrianRouteStateTest {
    private val start = LatLon(52.5, 13.3)
    private val end = LatLon(52.6, 13.4)
    private val route = PedestrianRoute(listOf(start, end), 100.0, 80.0)

    @Test fun `selection preserves alternative metadata colors and needs no new request`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val other = route.copy(points = listOf(start, LatLon(52.55, 13.3), end), distanceMeters = 110.0, durationSeconds = 95.0)
        var calls = 0
        val state = PedestrianRouteState(scope) { _, _ ->
            if (++calls == 1) listOf(route, other) else throw RoutingException(RoutingError.Network)
        }
        try {
            state.start(start, end)
            val color = de.westnordost.streetcomplete.screens.main.map.layers.pedestrianRouteColor(1)
            state.select(1)
            assertEquals(other, state.state.value.route)
            assertEquals(110.0, state.state.value.route!!.distanceMeters)
            assertEquals(95.0, state.state.value.route!!.durationSeconds)
            assertEquals(color, de.westnordost.streetcomplete.screens.main.map.layers.pedestrianRouteColor(state.state.value.selectedIndex))
            assertTrue(color != de.westnordost.streetcomplete.screens.main.map.layers.pedestrianRouteColor(0))
            assertEquals(1, calls)
            state.select(9)
            assertEquals(1, state.state.value.selectedIndex)
            state.start(start, end)
            assertEquals(listOf(route, other), state.state.value.routes)
            assertEquals(1, state.state.value.selectedIndex)
            assertEquals(RoutingError.Network, state.state.value.error)
            state.clear()
            assertTrue(state.state.value.routes.isEmpty())
        } finally { scope.cancel() }
    }

    @Test fun `new request wins and removal cancels pending result`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val pending = mutableListOf<CompletableDeferred<PedestrianRoute>>()
        val state = PedestrianRouteState(scope) { points, _ ->
            assertEquals(listOf(start, end), points)
            listOf(CompletableDeferred<PedestrianRoute>().also { pending.add(it) }.await())
        }
        try {
            state.start(start, end)
            assertTrue(state.state.value.loading)
            state.start(start, end)
            pending[1].complete(route)
            pending[0].complete(route.copy(distanceMeters = 999.0))
            assertEquals(route, state.state.value.route)
            state.start(start, end)
            state.clear()
            pending[2].complete(route)
            assertEquals(PedestrianRouteUiState(), state.state.value)
        } finally { scope.cancel() }
    }

    @Test fun `failure preserves previous route and screen disposal cancels request`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var calls = 0
        val pending = CompletableDeferred<PedestrianRoute>()
        val state = PedestrianRouteState(scope) { _, _ ->
            when (++calls) {
                1 -> listOf(route)
                2 -> throw RoutingException(RoutingError.Network)
                else -> listOf(pending.await())
            }
        }
        state.start(start, end)
        state.start(start, end)
        assertEquals(route, state.state.value.route)
        assertEquals(RoutingError.Network, state.state.value.error)
        state.dismissError()
        assertNull(state.state.value.error)
        state.start(start, end)
        scope.cancel()
        pending.complete(route.copy(distanceMeters = 999.0))
        assertEquals(route, state.state.value.route)
    }

    private val a = LatLon(52.51, 13.31)
    private val b = LatLon(52.52, 13.32)
    private val c = LatLon(52.53, 13.33)

    private fun routeThrough(points: List<LatLon>) = PedestrianRoute(points, 100.0 * points.size, 80.0 * points.size)

    @Test fun `route here without map start needs a location and starts there`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val requests = mutableListOf<List<LatLon>>()
        val state = PedestrianRouteState(scope) { it, _ -> requests.add(it); listOf(routeThrough(it)) }
        try {
            assertFalse(state.routeTo(end, currentLocation = null))
            assertTrue(requests.isEmpty())
            assertNull(state.state.value.planned)

            assertTrue(state.routeTo(end, currentLocation = start))
            assertEquals(listOf(listOf(start, end)), requests)
            assertEquals(RouteWaypoints(start, emptyList(), end, startFromLocation = true), state.state.value.waypoints)
            assertNull(state.state.value.manualStart)

            // a new destination with a GPS start uses the fresh position
            assertTrue(state.routeTo(c, currentLocation = a))
            assertEquals(listOf(a, c), requests.last())
        } finally { scope.cancel() }
    }

    @Test fun `route from here marks start without request and works without location`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val requests = mutableListOf<List<LatLon>>()
        val state = PedestrianRouteState(scope) { it, _ -> requests.add(it); listOf(routeThrough(it)) }
        try {
            state.setStart(start)
            assertTrue(requests.isEmpty())
            assertEquals(start, state.state.value.pendingStart)
            assertEquals(start, state.state.value.manualStart)
            assertFalse(state.state.value.loading)

            assertTrue(state.routeTo(end, currentLocation = null))
            assertEquals(listOf(listOf(start, end)), requests)
            assertNull(state.state.value.pendingStart)
            assertEquals(RouteWaypoints(start, emptyList(), end, startFromLocation = false), state.state.value.waypoints)

            // the manual start is kept for another destination, even if a GPS position exists
            assertTrue(state.routeTo(c, currentLocation = a))
            assertEquals(listOf(start, c), requests.last())

            // with an active route, a new start recalculates and keeps stops and destination
            state.addStop(b)
            state.setStart(a)
            assertEquals(listOf(a, b, c), requests.last())
        } finally { scope.cancel() }
    }

    @Test fun `stops are appended before the destination, removed and reordered with one request`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val requests = mutableListOf<List<LatLon>>()
        val state = PedestrianRouteState(scope) { it, _ -> requests.add(it); listOf(routeThrough(it)) }
        try {
            state.addStop(a)
            assertTrue(requests.isEmpty(), "no stop without an active route")

            state.start(start, end)
            state.addStop(a)
            state.addStop(b)
            assertEquals(listOf(start, a, b, end), requests.last())
            assertEquals(listOf(a, b), state.state.value.waypoints!!.stops)
            assertEquals(routeThrough(listOf(start, a, b, end)), state.state.value.route)

            val count = requests.size
            state.setStops(listOf(a, b))
            assertEquals(count, requests.size, "unchanged list is not recalculated")

            state.setStops(listOf(a, b).movedBy(0, 1))
            assertEquals(count + 1, requests.size)
            assertEquals(listOf(start, b, a, end), requests.last())

            state.setStops(listOf(a))
            assertEquals(listOf(start, a, end), requests.last())
            assertEquals(listOf(a), state.state.value.planned!!.stops)

            // a new destination keeps the stops
            state.routeTo(c, currentLocation = start)
            assertEquals(listOf(start, a, c), requests.last())
        } finally { scope.cancel() }
    }

    @Test fun `failed waypoint change keeps last route with its markers`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var fail = false
        val state = PedestrianRouteState(scope) { points, _ ->
            if (fail) throw RoutingException(RoutingError.NoRoute) else listOf(routeThrough(points))
        }
        try {
            state.setStart(start)
            state.routeTo(end, null)
            state.addStop(a)
            val before = state.state.value
            fail = true
            state.addStop(b)
            val after = state.state.value
            assertEquals(RoutingError.NoRoute, after.error)
            assertEquals(before.routes, after.routes)
            assertEquals(before.waypoints, after.waypoints)
            assertEquals(after.waypoints, after.planned, "markers revert to the shown route")
            assertFalse(after.loading)

            // a failing first route keeps the start picked on the map
            state.clear()
            state.setStart(c)
            state.routeTo(end, null)
            assertEquals(c, state.state.value.pendingStart)
            assertNull(state.state.value.planned)
        } finally { scope.cancel() }
    }

    @Test fun `late response does not overwrite newer waypoints and clear removes pending start`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val pending = mutableListOf<Pair<List<LatLon>, CompletableDeferred<Unit>>>()
        val state = PedestrianRouteState(scope) { points, _ ->
            val gate = CompletableDeferred<Unit>()
            pending.add(points to gate)
            gate.await()
            listOf(routeThrough(points))
        }
        try {
            state.start(start, end)
            pending[0].second.complete(Unit)
            state.addStop(a)
            // a second edit while the first is calculating builds on the pending waypoints
            state.addStop(b)
            assertEquals(listOf(start, a, b, end), pending[2].first)
            pending[2].second.complete(Unit)
            pending[1].second.complete(Unit)
            assertEquals(listOf(a, b), state.state.value.waypoints!!.stops)
            assertEquals(routeThrough(listOf(start, a, b, end)), state.state.value.route)

            state.clear()
            state.setStart(c)
            assertEquals(c, state.state.value.pendingStart)
            state.clear()
            assertEquals(PedestrianRouteUiState(), state.state.value)
        } finally { scope.cancel() }
    }

    @Test fun `profile change recalculates waypoints and errors keep route and profile`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val requests = mutableListOf<Pair<List<LatLon>, RoutingProfile>>()
        var failNext = false
        val state = PedestrianRouteState(scope) { points, profile ->
            requests.add(points to profile)
            if (failNext) throw RoutingException(RoutingError.Network)
            listOf(routeThrough(points).copy(distanceMeters = profile.ordinal * 100.0 + points.size))
        }
        try {
            state.start(start, end)
            assertEquals(RoutingProfile.Foot, state.state.value.profile)
            state.addStop(a)
            val waypoints = state.state.value.waypoints!!.positions
            state.setProfile(RoutingProfile.Bicycle)
            assertEquals(waypoints to RoutingProfile.Bicycle, requests.last())
            assertEquals(RoutingProfile.Bicycle, state.state.value.profile)

            val callsAfterBike = requests.size
            state.setProfile(RoutingProfile.Bicycle)
            assertEquals(callsAfterBike, requests.size, "re-tap active profile does not request again")

            failNext = true
            state.setProfile(RoutingProfile.Car)
            val before = state.state.value
            assertEquals(RoutingError.Network, state.state.value.error)
            assertEquals(before.routes, state.state.value.routes)
            assertEquals(RoutingProfile.Bicycle, state.state.value.profile)

            failNext = false
            state.start(start, end)
            assertEquals(RoutingProfile.Foot, state.state.value.profile)
        } finally { scope.cancel() }
    }

    @Test fun `movedBy ignores moves past the ends`() {
        val list = listOf(a, b, c)
        assertEquals(listOf(b, a, c), list.movedBy(1, -1))
        assertEquals(listOf(a, c, b), list.movedBy(1, 1))
        assertEquals(list, list.movedBy(0, -1))
        assertEquals(list, list.movedBy(2, 1))
    }
}
