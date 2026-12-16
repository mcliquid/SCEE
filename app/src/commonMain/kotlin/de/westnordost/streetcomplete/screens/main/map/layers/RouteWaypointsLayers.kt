package de.westnordost.streetcomplete.screens.main.map.layers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import de.westnordost.streetcomplete.resources.Res
import de.westnordost.streetcomplete.resources.route_destination_flag
import de.westnordost.streetcomplete.screens.main.map.toGeometry
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.compose.resources.painterResource
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.dsl.convertToString
import org.maplibre.compose.expressions.dsl.feature
import org.maplibre.compose.expressions.dsl.image
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.SymbolLayer
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.util.MaplibreComposable
import org.maplibre.spatialk.geojson.Feature
import org.maplibre.spatialk.geojson.FeatureCollection
import org.maplibre.spatialk.geojson.Geometry

val RouteStartColor = Color(0xff2196f3)
val RouteStopColor = Color(0xff2e6b30)

/** Markers at the waypoints the user picked (not at the ends of the calculated line), so that
 *  the map shows the same places as the "manage route" list. Stops are numbered in list order. */
@Composable @MaplibreComposable
fun RouteWaypointsLayers(start: LatLon?, stops: List<LatLon>, destination: LatLon?) {
    val startSource = rememberGeoJsonSource(GeoJsonData.Features(remember(start) { points(listOfNotNull(start)) }))
    val stopsSource = rememberGeoJsonSource(GeoJsonData.Features(remember(stops) { points(stops, numbered = true) }))
    val destinationSource = rememberGeoJsonSource(GeoJsonData.Features(remember(destination) { points(listOfNotNull(destination)) }))

    CircleLayer(id = "route-waypoint-start", source = startSource,
        color = const(RouteStartColor), radius = const(7.dp),
        strokeColor = const(Color.White), strokeWidth = const(2.5.dp))
    CircleLayer(id = "route-waypoint-stops", source = stopsSource,
        color = const(RouteStopColor), radius = const(10.dp),
        strokeColor = const(Color.White), strokeWidth = const(2.dp))
    SymbolLayer(id = "route-waypoint-stops-label", source = stopsSource,
        textField = feature["label"].convertToString(),
        textFont = const(listOf("Roboto Bold")),
        textColor = const(Color.White),
        textSize = const(13.sp),
        textAllowOverlap = const(true),
        textIgnorePlacement = const(true))
    SymbolLayer(id = "route-waypoint-destination", source = destinationSource,
        iconImage = image(painterResource(Res.drawable.route_destination_flag)),
        // put the foot of the flag pole onto the destination
        iconOffset = const(DpOffset(10.5.dp, (-17).dp)),
        iconAllowOverlap = const(true),
        iconIgnorePlacement = const(true))
}

private fun points(positions: List<LatLon>, numbered: Boolean = false) = FeatureCollection(
    positions.mapIndexed { index, position ->
        val properties = if (numbered) JsonObject(mapOf("label" to JsonPrimitive("${index + 1}"))) else JsonObject(emptyMap())
        Feature<Geometry, JsonObject>(position.toGeometry(), properties)
    }
)
