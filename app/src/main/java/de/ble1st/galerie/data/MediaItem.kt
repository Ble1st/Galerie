package de.ble1st.galerie.data

import android.net.Uri

/** Ein Foto oder Video aus dem MediaStore, als Snapshot einer `ContentResolver.query()`. Änderungen
 * erkennt der [de.ble1st.galerie.ui.gallery.GalleryViewModel] über einen ContentObserver und lädt
 * dann neu. */
data class MediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dateAddedSeconds: Long,
    val isVideo: Boolean,
    val durationMillis: Long = 0,
    val dateTakenMillis: Long? = null,
) {
    /** Stabiler Schlüssel für den Upload-Verlauf (siehe [UploadRecordStore]) – die numerische
     * MediaStore-ID ist pro Gerät stabil, aber nicht global eindeutig, daher zusätzlich die
     * Dateigröße: ändert sich eine Datei unter derselben ID, wird sie erneut hochgeladen. */
    val dedupeKey: String get() = "$id:$sizeBytes"
}
