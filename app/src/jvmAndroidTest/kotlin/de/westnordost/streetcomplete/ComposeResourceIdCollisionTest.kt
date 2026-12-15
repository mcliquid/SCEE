package de.westnordost.streetcomplete

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Compose Multiplatform merges every values-qualifier XML file in a folder into one resource table.
 *  Duplicate IDs across files in the same folder crash at runtime (ResourceEnvironment). */
class ComposeResourceIdCollisionTest {

    private val projectDir: File = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
        .first { File(it, "app/src/commonMain/composeResources").exists() }

    private val resourceDirs = listOf(
        "app/src/commonMain/composeResources",
        "desktopApp/src/main/composeResources",
    ).map { File(projectDir, it) }.filter { it.exists() }

    private val idPatterns = listOf(
        Regex("""<string\s+name="([^"]+)""""),
        Regex("""<plurals\s+name="([^"]+)""""),
        Regex("""<string-array\s+name="([^"]+)""""),
    )

    @Test fun `compose value qualifiers have no duplicate string resource ids`() {
        val collisions = mutableListOf<String>()
        for (dir in resourceDirs) {
            val valueDirs = dir.listFiles { f -> f.isDirectory && f.name.startsWith("values") } ?: continue
            for (qualifierDir in valueDirs) {
                val xmlFiles = qualifierDir.listFiles { f -> f.isFile && f.extension == "xml" } ?: continue
                if (xmlFiles.size < 2) continue
                val idToFiles = linkedMapOf<String, MutableList<String>>()
                for (file in xmlFiles) {
                    val text = file.readText()
                    for (pattern in idPatterns) {
                        for (match in pattern.findAll(text)) {
                            val id = match.groupValues[1]
                            idToFiles.getOrPut(id) { mutableListOf() }.apply {
                                if (lastOrNull() != file.name) add(file.name)
                            }
                        }
                    }
                }
                for ((id, files) in idToFiles) {
                    if (files.size > 1) {
                        collisions += "${qualifierDir.name}/$id -> ${files.joinToString(", ")}"
                    }
                }
            }
        }
        assertTrue(collisions.isEmpty(), "duplicate compose resource IDs:\n" + collisions.sorted().joinToString("\n"))
    }
}