package de.ble1st.galerie.data

import android.net.Uri

/** Ein Foto oder Video aus dem MediaStore. Reiner Snapshot, wie [de.ble1st.galerie] es von
 * `ContentResolver.query()` bekommt – kein Live-Observer auf Änderungen. */
data class MediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dateAddedSeconds: Long,
    val isVideo: Boolean,
    val durationMillis: Long = 0,
) {
    /** Stabiler Schlüssel für den Upload-Verlauf (siehe [UploadRecordStore]) – die numerische
     * MediaStore-ID ist pro Gerät stabil, aber nicht global eindeutig, daher zusätzlich die
     * Dateigröße: ändert sich eine Datei unter derselben ID, wird sie erneut hochgeladen. */
    val dedupeKey: String get() = "$id:$sizeBytes"
}
