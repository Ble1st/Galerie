package de.ble1st.galerie.data

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File

/**
 * Entfernt GPS-Standort-Tags aus dem EXIF-Header eines Bildes, bevor es hochgeladen wird –
 * an GrapheneOS' Camera-App angelehnt, deren Standardeinstellung ebenfalls keine Geo-Tags in
 * geteilten/gesicherten Fotos belässt. Wirkt nur bei Formaten mit EXIF-Unterstützung
 * (JPEG/HEIF/PNG mit EXIF-Chunk, siehe [ExifInterface]) – Videos werden bewusst nicht angefasst,
 * eine GPS-Bereinigung von Video-Metadaten bräuchte ein eigenes Remuxing und ist hier nicht im
 * Umfang.
 */
object LocationStripper {

    private val GPS_TAGS = arrayOf(
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_PROCESSING_METHOD,
        ExifInterface.TAG_GPS_AREA_INFORMATION,
        ExifInterface.TAG_GPS_DEST_LATITUDE,
        ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
        ExifInterface.TAG_GPS_DEST_LONGITUDE,
        ExifInterface.TAG_GPS_DEST_LONGITUDE_REF,
        ExifInterface.TAG_GPS_DEST_BEARING,
        ExifInterface.TAG_GPS_DEST_BEARING_REF,
    )

    /**
     * Kopiert [source] in eine neue Datei unter [cacheDir] und entfernt dabei alle GPS-Tags.
     * `null`, wenn [mimeType] kein Bildformat ist oder die Datei nicht gelesen/geschrieben werden
     * konnte – der Aufrufer soll dann auf den unveränderten Original-Stream zurückfallen statt den
     * Upload ganz abzubrechen. Die zurückgegebene Datei muss der Aufrufer selbst löschen.
     */
    fun stripToTempFile(context: Context, source: Uri, mimeType: String, cacheDir: File): File? {
        if (!mimeType.startsWith("image/")) return null
        val temp = File(cacheDir, "upload-strip-${System.nanoTime()}.tmp")
        return try {
            context.contentResolver.openInputStream(source)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            } ?: return null

            val exif = ExifInterface(temp.absolutePath)
            var changed = false
            for (tag in GPS_TAGS) {
                if (exif.getAttribute(tag) != null) {
                    exif.setAttribute(tag, null)
                    changed = true
                }
            }
            if (changed) exif.saveAttributes()
            temp
        } catch (e: Exception) {
            temp.delete()
            null
        }
    }
}
