import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.gradle.api.DefaultTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.net.URI

/** Builds [targetFile] from NSI `featureCollection.json`: supplemental ISO regions not present in the
 *  main JOSM [boundariesPath], without changing quest country detection in the shared boundaries file. */
open class UpdateNsiRegionBoundariesTask : DefaultTask() {
    @get:Input lateinit var version: String

    @get:Input
    var boundariesPath: String = "app/src/commonMain/composeResources/files/boundaries.ser"

    @get:OutputFile
    lateinit var targetFile: File

    @get:OutputFile
    lateinit var manifestFile: File

    @TaskAction
    fun run() {
        val repoRoot = project.rootProject.projectDir
        val mainBoundaryIds = NsiRegionGeometry.loadMainBoundaryIds(
            repoRoot.resolve(boundariesPath).path,
        )

        val featureCollectionUrl =
            URI("https://cdn.jsdelivr.net/npm/name-suggestion-index@$version/dist/json/featureCollection.json").toURL()
        val featureCollectionText = featureCollectionUrl.readText()
        NsiRegionGeometry.verifyPinnedDigest(featureCollectionText)

        val supplementalFeatures = NsiRegionGeometry.buildSupplementalGeoJson(mainBoundaryIds, featureCollectionText)
        targetFile.parentFile.mkdirs()
        NsiRegionGeometry.writeSupplementalGeoJson(supplementalFeatures, targetFile)

        val regionIds = NsiRegionGeometry.readSupplementalRegionIds(targetFile.path).sorted()
        manifestFile.parentFile.mkdirs()
        manifestFile.writeText(regionIds.joinToString("\n") + "\n")
        println("NSI supplemental region features (not in main boundaries.ser): ${regionIds.size}")

        println("DE-HE absent from main boundaries.ser (expected): ${"DE-HE" !in mainBoundaryIds}")
        println("Supplemental ISO subdivisions: ${regionIds.size} (DE-HE=${"DE-HE" in regionIds})")
    }
}