import java.io.File
import java.net.URI

fun main(args: Array<String>) {
    val repoRoot = args.firstOrNull()?.let(::File)?.canonicalFile
        ?: File(".").canonicalFile.let { dir ->
            generateSequence(dir) { it.parentFile }.first { File(it, "app/build.gradle.kts").isFile }
        }
    regenerateNsiGeoAssets(repoRoot)
}

fun regenerateNsiGeoAssets(repoRoot: File) {
    val version = "9.0.20261121"
    val boundariesPath = repoRoot.resolve("app/src/commonMain/composeResources/files/boundaries.ser").path
    val geoJsonFile = repoRoot.resolve("app/src/commonMain/composeResources/files/nsi-supplemental-regions.geojson")
    val manifestFile = repoRoot.resolve("build/nsi-region-boundary-ids.txt")

    val mainBoundaryIds = NsiRegionGeometry.loadMainBoundaryIds(boundariesPath)
    val featureCollectionText =
        URI("https://cdn.jsdelivr.net/npm/name-suggestion-index@$version/dist/json/featureCollection.json")
            .toURL().readText()
    NsiRegionGeometry.verifyPinnedDigest(featureCollectionText)
    val supplemental = NsiRegionGeometry.buildSupplementalGeoJson(mainBoundaryIds, featureCollectionText)
    NsiRegionGeometry.writeSupplementalGeoJson(supplemental, geoJsonFile)
    val regionIds = NsiRegionGeometry.readSupplementalRegionIds(geoJsonFile.path).sorted()
    manifestFile.parentFile.mkdirs()
    manifestFile.writeText(regionIds.joinToString("\n") + "\n")
    println("Wrote ${geoJsonFile.relativeTo(repoRoot)} (${regionIds.size} ISO subdivisions)")

    updateNsiBrandPresets(
        targetDir = repoRoot.resolve("app/src/commonMain/composeResources/files/osmfeatures/brands"),
        version = version,
        boundariesSer = repoRoot.resolve("app/src/commonMain/composeResources/files/boundaries.ser"),
        nsiSupplementalRegionsGeoJson = geoJsonFile,
    )
}