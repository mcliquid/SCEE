package de.westnordost.streetcomplete.ui.poi_photo_ai

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.westnordost.streetcomplete.data.poi_photo_ai.PhotoTagResponse
import de.westnordost.streetcomplete.ui.util.photo.PhotoCropRect
import de.westnordost.streetcomplete.ui.util.photo.preparePhotoForAi
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** State transitions run on the UI dispatcher. Only the exact preview bytes may be sent. */
class PhotoAnalysisSession {
    var selectedFile by mutableStateOf<PlatformFile?>(null)
        private set
    private var generation = 0
    val analysisToken: Int get() = generation
    private var request: Job? = null
    private var prepared: PhotoTagFingerprint? = null
    var jpeg by mutableStateOf<ByteArray?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var response by mutableStateOf<PhotoTagResponse?>(null)
        private set

    fun select(input: PlatformFile) {
        invalidate()
        selectedFile = input
    }

    fun invalidate() {
        cancel()
        clearPrepared()
        response = null
    }

    fun restoreResponse(value: PhotoTagResponse?) {
        response = value
    }

    fun clearPrepared() {
        jpeg = null
        prepared = null
    }

    fun hasPhoto() = selectedFile != null

    fun start(
        scope: CoroutineScope,
        input: PhotoTagFingerprint,
        analyze: suspend (ByteArray) -> PhotoTagResponse?,
        onSuccess: (PhotoTagResponse) -> Unit,
        onError: (Exception?) -> Unit,
        encode: suspend (PlatformFile, Int, PhotoCropRect?) -> ByteArray = ::preparePhotoForAi,
    ) {
        if (busy) return
        val file = selectedFile ?: return
        busy = true
        val token = ++generation
        request = scope.launch {
            try {
                if (prepared != input) {
                    clearPrepared()
                    val encoded = encode(file, input.rotation, input.crop)
                    currentCoroutineContext().ensureActive()
                    if (token != generation) return@launch
                    prepared = input
                    jpeg = encoded
                }
                val bytes = checkNotNull(jpeg)
                val result = analyze(bytes)
                currentCoroutineContext().ensureActive()
                if (token != generation) return@launch
                if (result == null) onError(null) else {
                    response = result
                    onSuccess(result)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token == generation) onError(e)
            } finally {
                if (token == generation) busy = false
            }
        }
    }

    fun cancel() {
        generation++
        request?.cancel()
        busy = false
    }
}
