package de.ble1st.galerie.data

import java.time.Instant
import java.time.ZoneId

/** Baut den Zielpfad auf dem WebDAV-Server: `<Wurzelordner>/<Jahr>/<Monat>/<Dateiname>`, angelehnt
 * an das übliche Kamera-Backup-Schema (z. B. Nextcloud Auto-Upload). Bewusst als reine Funktion
 * ohne Android-Abhängigkeit (kein [android.net.Uri]) gehalten, damit sie sich ohne Instrumentierung
 * testen lässt – siehe [de.ble1st.galerie.data.UploadWorker], das [MediaItem] hier entpackt. */
internal object UploadPathBuilder {
    fun remotePath(remoteFolder: String, displayName: String, dateAddedSeconds: Long): String {
        val zoned = Instant.ofEpochSecond(dateAddedSeconds).atZone(ZoneId.systemDefault())
        val year = zoned.year
        val month = "%02d".format(zoned.monthValue)
        val folder = remoteFolder.trim('/')
        val prefix = if (folder.isEmpty()) "" else "$folder/"
        return "$prefix$year/$month/$displayName"
    }
}
