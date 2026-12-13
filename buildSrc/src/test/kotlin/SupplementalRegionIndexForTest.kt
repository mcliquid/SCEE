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

/** Copy of app NsiSupplementalRegionIndex (holes + smallest-area order); keep in sync on change. */
class SupplementalRegionIndex private constructor(regions: List<Region>) {
    private val regionsBySmallestArea = regions.sortedBy { it.approximateArea }

    fun getIds(lat: Double, lon: Double): List<String> =
        regionsBySmallestArea.filter { it.contains(lat, lon) }.map { it.id }

    private data class PolygonWithHoles(val outer: List<Point>, val holes: List<List<Point>>)

    private data class Region(
        val id: String,
        val approximateArea: Double,
        private val polygons: List<PolygonWithHoles>,
    ) {
        fun contains(lat: Double, lon: Double): Boolean {
            if (!boundingBox.contains(lat, lon)) return false
            return polygons.any { poly ->
                poly.outer.contains(lat, lon) && poly.holes.none { hole -> hole.contains(lat, lon) }
            }
        }

        private val boundingBox: BoundingBox by lazy {
            var minLat = Double.POSITIVE_INFINITY
            var maxLat = Double.NEGATIVE_INFINITY
            var minLon = Double.POSITIVE_INFINITY
            var maxLon = Double.NEGATIVE_INFINITY
            for (poly in polygons) {
                for (p in poly.outer) {
                    minLat = min(minLat, p.lat)
                    maxLat = max(maxLat, p.lat)
                    minLon = min(minLon, p.lon)
                    maxLon = max(maxLon, p.lon)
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
            fun contains(lat: Double, lon: Double): Boolean =
                lat in minLat..maxLat && lon in minLon..maxLon
        }
    }

    private data class Point(val lat: Double, val lon: Double)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun fromGeoJson(text: String): SupplementalRegionIndex {
            val root = json.parseToJsonElement(text).jsonObject
            val features = root["features"]?.jsonArray ?: return SupplementalRegionIndex(emptyList())
            val regions = features.mapNotNull { it.parseRegion() }
            return SupplementalRegionIndex(regions)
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

        private fun JsonArray.ringAt(index: Int): List<Point>? {
            val ring = getOrNull(index)?.jsonArray ?: return null
            return ring.mapNotNull { coord ->
                val arr = coord.jsonArray
                val lon = arr.getOrNull(0)?.jsonPrimitive?.double ?: return@mapNotNull null
                val lat = arr.getOrNull(1)?.jsonPrimitive?.double ?: return@mapNotNull null
                Point(lat, lon)
            }.takeIf { it.size >= 3 }
        }

        private fun List<Point>.boundingBoxArea(): Double {
            var minLat = Double.POSITIVE_INFINITY
            var maxLat = Double.NEGATIVE_INFINITY
            var minLon = Double.POSITIVE_INFINITY
            var maxLon = Double.NEGATIVE_INFINITY
            for (p in this) {
                minLat = min(minLat, p.lat)
                maxLat = max(maxLat, p.lat)
                minLon = min(minLon, p.lon)
                maxLon = max(maxLon, p.lon)
            }
            return max(0.0, maxLat - minLat) * max(0.0, maxLon - minLon)
        }

        private fun List<Point>.contains(lat: Double, lon: Double): Boolean {
            var inside = false
            var j = lastIndex
            for (i in indices) {
                val pi = this[i]
                val pj = this[j]
                val intersects = ((pi.lat > lat) != (pj.lat > lat)) &&
                    (lon < (pj.lon - pi.lon) * (lat - pi.lat) / (pj.lat - pi.lat + 1e-18) + pi.lon)
                if (intersects) inside = !inside
                j = i
            }
            return inside
        }
    }
}