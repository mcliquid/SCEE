package de.westnordost.streetcomplete.util.countryboundaries

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.max
import kotlin.math.min

/** Point-in-polygon lookup for NSI-only subdivisions (e.g. DE-HE) without changing [boundaries.ser]. */
class NsiSupplementalRegionIndex private constructor(regions: List<Region>) {
    private val regionsBySmallestArea = regions.sortedBy { it.approximateArea }

    fun getIds(position: LatLon): List<String> =
        regionsBySmallestArea
            .filter { it.contains(position) }
            .map { it.id }

    private data class PolygonWithHoles(val outer: List<LatLon>, val holes: List<List<LatLon>>)

    private data class Region(
        val id: String,
        val approximateArea: Double,
        private val polygons: List<PolygonWithHoles>,
    ) {
        fun contains(position: LatLon): Boolean {
            if (!boundingBox.contains(position)) return false
            return polygons.any { poly ->
                poly.outer.containsPoint(position) && poly.holes.none { hole -> hole.containsPoint(position) }
            }
        }

        private val boundingBox: BoundingBox by lazy {
            var minLat = Double.POSITIVE_INFINITY
            var maxLat = Double.NEGATIVE_INFINITY
            var minLon = Double.POSITIVE_INFINITY
            var maxLon = Double.NEGATIVE_INFINITY
            for (poly in polygons) {
                for (p in poly.outer) {
                    minLat = min(minLat, p.latitude)
                    maxLat = max(maxLat, p.latitude)
                    minLon = min(minLon, p.longitude)
                    maxLon = max(maxLon, p.longitude)
                }
            }
            BoundingBox(minLat, maxLat, minLon, maxLon)
        }

        private data class BoundingBox(
            val minLat: Double,
            val maxLat: Double,
            val minLon: Double,
            val maxLon: Double,
        ) {
            fun contains(p: LatLon): Boolean =
                p.latitude in minLat..maxLat && p.longitude in minLon..maxLon
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** NSI GeoJSON sometimes uses longitudes outside ±180°; OSM [LatLon] requires normalization. */
        private fun normalizeLongitude(lon: Double): Double {
            var x = lon
            while (x > 180.0) x -= 360.0
            while (x < -180.0) x += 360.0
            return x
        }

        fun fromGeoJson(text: String): NsiSupplementalRegionIndex {
            val root = json.parseToJsonElement(text).jsonObject
            val features = root["features"]?.jsonArray ?: return NsiSupplementalRegionIndex(emptyList())
            val regions = features.mapNotNull { it.parseRegion() }
            return NsiSupplementalRegionIndex(regions)
        }

        private fun JsonElement.parseRegion(): Region? {
            val feature = jsonObject
            val id = feature["properties"]?.jsonObject?.get("id")?.jsonPrimitive?.content ?: return null
            val geometry = feature["geometry"]?.jsonObject ?: return null
            val polygons = geometry.toPolygonsWithHoles()
            if (polygons.isEmpty()) return null
            val area = polygons.sumOf { it.outer.boundingBoxArea() }
            return Region(id = id, approximateArea = area, polygons = polygons)
        }

        private fun JsonObject.toPolygonsWithHoles(): List<PolygonWithHoles> = when (get("type")?.jsonPrimitive?.content) {
            "Polygon" -> listOfNotNull(get("coordinates")?.jsonArray?.toPolygonWithHoles())
            "MultiPolygon" -> get("coordinates")?.jsonArray?.mapNotNull { it.jsonArray.toPolygonWithHoles() }.orEmpty()
            else -> emptyList()
        }

        private fun JsonArray.toPolygonWithHoles(): PolygonWithHoles? {
            val outer = ringAt(0) ?: return null
            val holes = (1 until size).mapNotNull { ringAt(it) }
            return PolygonWithHoles(outer, holes)
        }

        private fun JsonArray.ringAt(index: Int): List<LatLon>? {
            val ring = getOrNull(index)?.jsonArray ?: return null
            return ring.mapNotNull { coord ->
                val arr = coord.jsonArray
                val lon = arr.getOrNull(0)?.jsonPrimitive?.double ?: return@mapNotNull null
                val lat = arr.getOrNull(1)?.jsonPrimitive?.double ?: return@mapNotNull null
                LatLon(lat, normalizeLongitude(lon))
            }.takeIf { it.size >= 3 }
        }

        private fun List<LatLon>.boundingBoxArea(): Double {
            var minLat = Double.POSITIVE_INFINITY
            var maxLat = Double.NEGATIVE_INFINITY
            var minLon = Double.POSITIVE_INFINITY
            var maxLon = Double.NEGATIVE_INFINITY
            for (p in this) {
                minLat = min(minLat, p.latitude)
                maxLat = max(maxLat, p.latitude)
                minLon = min(minLon, p.longitude)
                maxLon = max(maxLon, p.longitude)
            }
            return max(0.0, maxLat - minLat) * max(0.0, maxLon - minLon)
        }

        /** Ray casting; rings are not required to be closed. */
        private fun List<LatLon>.containsPoint(point: LatLon): Boolean {
            var inside = false
            var j = lastIndex
            for (i in indices) {
                val pi = this[i]
                val pj = this[j]
                val intersects = ((pi.latitude > point.latitude) != (pj.latitude > point.latitude)) &&
                    (point.longitude <
                        (pj.longitude - pi.longitude) * (point.latitude - pi.latitude) /
                            (pj.latitude - pi.latitude + 1e-18) + pi.longitude)
                if (intersects) inside = !inside
                j = i
            }
            return inside
        }
    }
}