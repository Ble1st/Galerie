package de.ble1st.galerie.data

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Entfernt GPS-Standort-Tags aus dem EXIF-Header eines Bildes, bevor es hochgeladen wird –
 * an GrapheneOS' Camera-App angelehnt, deren Standardeinstellung ebenfalls keine Geo-Tags in
 * geteilten/gesicherten Fotos belässt. Wirkt nur bei Formaten mit EXIF-Unterstützung
 * (JPEG/HEIF/PNG mit EXIF-Chunk, siehe [ExifInterface]) – Videos werden bewusst nicht angefasst,
 * eine GPS-Bereinigung von Video-Metadaten bräuchte ein eigenes Remuxing und ist hier nicht im
 * Umfang.
 *
 * Neben den klassischen EXIF-GPS-Tags werden zusätzlich das XMP-Paket (kann z. B. von
 * Bearbeitungs-Software wie Lightroom redundante Standortangaben unabhängig vom EXIF-GPS-IFD
 * tragen) und das eingebettete Vorschaubild (Thumbnail) behandelt – Letzteres kann bei manchen
 * Kameras/Editoren eine ältere, unbearbeitete Bildversion samt eigener Metadaten enthalten.
 * Herstellerspezifische MakerNotes bleiben absichtlich unangetastet: ihr Aufbau ist proprietär
 * und lässt sich über die Standard-EXIF-API nicht zuverlässig parsen/bereinigen, ohne den Rest
 * der Datei zu riskieren.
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

    /** Ergebnis eines Strip-Versuchs. [Failed] MUSS von Aufrufern als Abbruch für diese Datei
     * behandelt werden – niemals als Signal, ersatzweise das unveränderte Original hochzuladen
     * (siehe [UploadWorker]), sonst könnten unbemerkt GPS-Daten übertragen werden. */
    sealed interface StripOutcome {
        data class Stripped(val file: File) : StripOutcome

        /** Kein EXIF-fähiges Bildformat (z. B. Video) – hier gibt es keine GPS-Tags zu entfernen,
         * der Aufrufer darf das Original unverändert verwenden. */
        data object NotApplicable : StripOutcome

        /** Bereinigung fehlgeschlagen (z. B. Lese-/Schreibfehler oder defektes EXIF) – der
         * Aufrufer darf diese Datei NICHT hochladen. */
        data object Failed : StripOutcome
    }

    /**
     * Kopiert [source] in eine neue Datei unter [cacheDir] und entfernt dabei alle GPS-Tags,
     * das XMP-Paket und ein eventuell vorhandenes Thumbnail. Die zurückgegebene Datei muss der
     * Aufrufer selbst löschen.
     */
    fun stripToTempFile(context: Context, source: Uri, mimeType: String, cacheDir: File): StripOutcome {
        if (!mimeType.startsWith("image/")) return StripOutcome.NotApplicable
        val temp = File(cacheDir, "upload-strip-${System.nanoTime()}.tmp")
        return try {
            val copied = context.contentResolver.openInputStream(source)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
                true
            } ?: false
            if (!copied) {
                temp.delete()
                return StripOutcome.Failed
            }

            val exif = ExifInterface(temp.absolutePath)
            var changed = false
            for (tag in GPS_TAGS) {
                if (exif.getAttribute(tag) != null) {
                    exif.setAttribute(tag, null)
                    changed = true
                }
            }
            // XMP ist ein vom klassischen EXIF-GPS-IFD unabhängiger Metadaten-Block und kann
            // redundante Standortangaben enthalten, die vom reinen GPS-Tag-Löschen oben nicht
            // erfasst würden.
            if (exif.getAttribute(ExifInterface.TAG_XMP) != null) {
                exif.setAttribute(ExifInterface.TAG_XMP, null)
                changed = true
            }
            if (changed) exif.saveAttributes()

            // Nach saveAttributes() neu einlesen: das Umschreiben des EXIF-Headers kann die
            // Byte-Position eines eingebetteten Thumbnails in der Datei verschieben.
            val exifForThumbnail = if (changed) ExifInterface(temp.absolutePath) else exif
            if (exifForThumbnail.hasThumbnail()) {
                val range = exifForThumbnail.thumbnailRange
                // androidx.exifinterface bietet keine API, um das Thumbnail sauber aus der Datei
                // zu entfernen oder GPS-frei neu zu erzeugen. Im Zweifel werden die Bilddaten des
                // Thumbnails stattdessen genullt: die Byte-Position/-Länge bleibt gleich (keine
                // Verschiebung nachfolgender Segmente), es lässt sich danach aber kein
                // (potenziell metadatenbehaftetes) Vorschaubild mehr daraus dekodieren.
                if (range != null && range.size == 2 && range[1] > 0) {
                    RandomAccessFile(temp, "rw").use { raf ->
                        raf.seek(range[0])
                        raf.write(ByteArray(range[1].toInt()))
                    }
                }
            }
            StripOutcome.Stripped(temp)
        } catch (e: IOException) {
            temp.delete()
            StripOutcome.Failed
        } catch (e: IllegalArgumentException) {
            temp.delete()
            StripOutcome.Failed
        } catch (e: SecurityException) {
            temp.delete()
            StripOutcome.Failed
        }
    }
}
