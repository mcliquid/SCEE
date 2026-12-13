import de.westnordost.countryboundaries.CountryBoundaries
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.security.MessageDigest

object NsiRegionGeometry {
    /** SHA-256 of NSI 9.0.20261121 `dist/json/featureCollection.json` from jsDelivr. */
    const val PINNED_FEATURE_COLLECTION_SHA256 =
        "1f15d3c0efb22399e4402fb1593fdb31469a03ec94650af79487e6c16aecb0f3"

    /** Must match [de.westnordost.streetcomplete.data.meta.OSM_FEATURES_ISO_SUBDIVISION]. */
    val OSM_FEATURES_ISO_SUBDIVISION = Regex("^[A-Z]{2}-[A-Z0-9]{1,3}$")

    fun nsiRegionFileIdToIso(regionFileId: String): String {
        val base = regionFileId.removeSuffix(".geojson")
        if (base.matches(Regex("[0-9]{3}"))) return base
        return base.split('-').joinToString("-") { it.uppercase() }
    }

    fun loadMainBoundaryIds(boundariesPath: String): Set<String> =
        SystemFileSystem.source(Path(boundariesPath)).buffered().use { source ->
            @Suppress("UNCHECKED_CAST")
            val geometrySizes = CountryBoundaries::class.java
                .getDeclaredMethod("getGeometrySizes\$library")
                .invoke(CountryBoundaries.deserializeFrom(source)) as Map<String, Double>
            geometrySizes.keys.map { it.uppercase() }.toSet()
        }

    fun verifyPinnedDigest(featureCollectionText: String) {
        val digest = MessageDigest.getInstance("SHA-256").digest(featureCollectionText.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        require(hex == PINNED_FEATURE_COLLECTION_SHA256) {
            "featureCollection.json SHA-256 mismatch (expected pinned digest). Got $hex"
        }
    }

    fun buildSupplementalGeoJson(mainBoundaryIds: Set<String>, featureCollectionText: String): JsonObject {
        val json = Json { ignoreUnknownKeys = true }
        val root = json.parseToJsonElement(featureCollectionText).jsonObject
        val features = root["features"] as? JsonArray ?: error("featureCollection missing features")
        val supplemental = buildJsonArray {
            for (element in features) {
                val feature = element.jsonObject
                val regionFileId = feature.regionFileId() ?: continue
                val isoCode = nsiRegionFileIdToIso(regionFileId)
                if (!OSM_FEATURES_ISO_SUBDIVISION.matches(isoCode)) continue
                if (isoCode in mainBoundaryIds) continue
                add(
                    buildJsonObject {
                        put("type", JsonPrimitive("Feature"))
                        put("properties", buildJsonObject { put("id", JsonPrimitive(isoCode)) })
                        feature["geometry"]?.let { put("geometry", it) }
                    },
                )
            }
        }
        return buildJsonObject {
            put("type", JsonPrimitive("FeatureCollection"))
            put("features", supplemental)
        }
    }

    fun writeSupplementalGeoJson(supplementalGeoJson: JsonObject, file: File) {
        file.parentFile.mkdirs()
        file.writeText(Json.encodeToString(JsonObject.serializer(), supplementalGeoJson))
    }

    fun readSupplementalRegionIds(geoJsonPath: String): List<String> {
        val file = File(geoJsonPath)
        if (!file.isFile) return emptyList()
        val root = Json.parseToJsonElement(file.readText()).jsonObject
        val features = root["features"] as? JsonArray ?: return emptyList()
        return features.mapNotNull { feature ->
            feature.jsonObject["properties"]?.jsonObject?.get("id")?.jsonPrimitive?.content
        }.filter { OSM_FEATURES_ISO_SUBDIVISION.matches(it) }
    }

    private fun JsonObject.regionFileId(): String? {
        get("id")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }?.let { return it }
        return get("properties")?.jsonObject?.get("id")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
    }
}