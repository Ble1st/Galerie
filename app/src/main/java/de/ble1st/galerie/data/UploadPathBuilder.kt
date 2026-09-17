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
        return "$prefix$year/$month/${sanitizeSegment(displayName)}"
    }

    /** [displayName] kommt aus `MediaStore.MediaColumns.DISPLAY_NAME` und landet hier direkt als
     * einzelnes Pfadsegment im WebDAV-Zielpfad. Ein präparierter Name aus einem fremden
     * Content-Provider (z. B. mit `/` oder `..`) darf kein zusätzliches Pfadsegment einschleusen –
     * Schrägstriche werden daher ersetzt, und ein Name, der nach dem Ersetzen nur noch aus Punkten
     * besteht (".", "..", …), würde als eigenständiges Traversal-Segment interpretiert und wird
     * deshalb durch einen Platzhalter ersetzt. */
    private fun sanitizeSegment(displayName: String): String {
        val withoutSeparators = displayName.replace('/', '_').replace('\\', '_')
        return if (withoutSeparators.isBlank() || withoutSeparators.all { it == '.' }) "datei" else withoutSeparators
    }
}
