package de.ble1st.galerie.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Liest Fotos/Videos direkt über den MediaStore statt über SAF-Baumzugriffe – die App braucht
 * dafür nur die granularen READ_MEDIA_*-Rechte, keinen MANAGE_EXTERNAL_STORAGE-Vollzugriff wie
 * der Dateimanager (der auch schreiben/verwalten muss; eine Galerie-App liest nur). */
class MediaRepository(private val context: Context) {

    /** Metadaten für genau ein Element – vom [UploadWorker] genutzt, der aus WorkManager-Data nur
     * die URI-Zeichenkette bekommt (Datenmenge dort ist begrenzt, siehe [UploadWorker.enqueueAll]). */
    suspend fun loadMetadata(uri: Uri): MediaItem? = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED,
        )
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@withContext null
            val mimeType = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE))
                ?: "application/octet-stream"
            MediaItem(
                id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)),
                uri = uri,
                displayName = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME))
                    ?: uri.lastPathSegment.orEmpty(),
                mimeType = mimeType,
                sizeBytes = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)),
                dateAddedSeconds = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)),
                isVideo = mimeType.startsWith("video/"),
            )
        }
    }

    suspend fun loadAll(): List<MediaItem> = withContext(Dispatchers.IO) {
        (queryCollection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, isVideo = false) +
            queryCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, isVideo = true))
            .sortedByDescending { it.dateAddedSeconds }
    }

    private fun queryCollection(collection: android.net.Uri, isVideo: Boolean): List<MediaItem> {
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_ADDED)
            if (isVideo) add(MediaStore.Video.Media.DURATION)
        }.toTypedArray()

        val items = mutableListOf<MediaItem>()
        context.contentResolver.query(
            collection,
            projection,
            null,
            null,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val durationCol = if (isVideo) cursor.getColumnIndex(MediaStore.Video.Media.DURATION) else -1

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                items += MediaItem(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    displayName = cursor.getString(nameCol) ?: id.toString(),
                    mimeType = cursor.getString(mimeCol) ?: if (isVideo) "video/*" else "image/*",
                    sizeBytes = cursor.getLong(sizeCol),
                    dateAddedSeconds = cursor.getLong(dateCol),
                    isVideo = isVideo,
                    durationMillis = if (durationCol >= 0) cursor.getLong(durationCol) else 0L,
                )
            }
        }
        return items
    }
}
