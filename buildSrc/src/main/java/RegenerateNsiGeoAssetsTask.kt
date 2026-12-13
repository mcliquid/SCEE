import org.gradle.api.DefaultTask
import org.gradle.api.tasks.TaskAction

/** Regenerates supplemental GeoJSON and NSI brand shards (`./gradlew :app:regenerateNsiGeoAssets`). */
open class RegenerateNsiGeoAssetsTask : DefaultTask() {
    @TaskAction
    fun run() {
        regenerateNsiGeoAssets(project.rootProject.projectDir)
    }
}