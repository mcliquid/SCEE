package de.westnordost.streetcomplete.ui.util.photo

import java.io.File

/** Only this session can create or release its camera destination. Gallery URIs never enter here. */
class PhotoCameraSession(cache: File) : AutoCloseable {
    private val directory = File(cache, "poi_photo_ai")
    private var owned: File? = null

    fun start(): File {
        close()
        check(directory.mkdirs() || directory.isDirectory)
        return File.createTempFile("capture_", ".jpg", directory).also { owned = it }
    }

    override fun close() {
        owned?.delete()
        owned = null
    }

    companion object {
        /** Called once on app startup, before a new wizard can own a capture. */
        fun cleanAbandoned(cache: File) {
            File(cache, "poi_photo_ai").listFiles()?.forEach {
                if (it.isFile && it.name.startsWith("capture_") && it.extension == "jpg") it.delete()
            }
        }
    }
}
