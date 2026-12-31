package de.westnordost.streetcomplete.data.upload

import de.westnordost.streetcomplete.data.osm.mapdata.LatLon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/** Counts the edits discarded during upload that the user has not been told about yet.
 *
 *  This is one total of all unseen discarded edits, not one per upload: They are added to [count]
 *  when any upload (attempt) finishes and stay there until the UI showed them. So, if another upload
 *  finishes in the meantime, the message is replaced by one with the new total. Only kept in memory. */
class DiscardedEdits : UploadProgressSource.Listener {
    private val discardedInUpload = MutableStateFlow(0)

    private val _count = MutableStateFlow(0)
    val count: StateFlow<Int> get() = _count

    override fun onDiscarded(editType: String, at: LatLon) {
        discardedInUpload.update { it + 1 }
    }

    override fun onFinished() {
        val discarded = discardedInUpload.getAndUpdate { 0 }
        _count.update { it + discarded }
    }

    /** The user has been told about [shownCount] discarded edits */
    fun onShown(shownCount: Int) {
        _count.update { it - shownCount }
    }
}
