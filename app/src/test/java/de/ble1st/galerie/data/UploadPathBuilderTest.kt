package de.ble1st.galerie.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class UploadPathBuilderTest {

    @Test
    fun `remotePath baut JahrMonatOrdner unter dem Wurzelordner`() {
        val seconds = ZonedDateTime.of(2026, 9, 15, 12, 0, 0, 0, ZoneId.systemDefault()).toEpochSecond()

        val path = UploadPathBuilder.remotePath("/Galerie", "foto.jpg", seconds)

        assertEquals("Galerie/2026/09/foto.jpg", path)
    }

    @Test
    fun `remotePath funktioniert ohne fuehrenden Schraegstrich im Wurzelordner`() {
        val seconds = ZonedDateTime.of(2025, 1, 3, 0, 0, 0, 0, ZoneId.systemDefault()).toEpochSecond()

        val path = UploadPathBuilder.remotePath("Backup", "video.mp4", seconds)

        assertEquals("Backup/2025/01/video.mp4", path)
    }

    @Test
    fun `remotePath ohne Wurzelordner beginnt direkt mit dem Jahr`() {
        val seconds = ZonedDateTime.of(2026, 3, 1, 0, 0, 0, 0, ZoneId.systemDefault()).toEpochSecond()

        val path = UploadPathBuilder.remotePath("", "bild.png", seconds)

        assertEquals("2026/03/bild.png", path)
    }

    @Test
    fun `remotePath ersetzt Schraegstriche im Dateinamen statt ein Pfadsegment einzuschleusen`() {
        val seconds = ZonedDateTime.of(2026, 3, 1, 0, 0, 0, 0, ZoneId.systemDefault()).toEpochSecond()

        val path = UploadPathBuilder.remotePath("Galerie", "../../etc/passwd", seconds)

        assertEquals("Galerie/2026/03/.._.._etc_passwd", path)
    }

    @Test
    fun `remotePath ersetzt einen reinen Traversal-Namen durch einen Platzhalter`() {
        val seconds = ZonedDateTime.of(2026, 3, 1, 0, 0, 0, 0, ZoneId.systemDefault()).toEpochSecond()

        val path = UploadPathBuilder.remotePath("Galerie", "..", seconds)

        assertEquals("Galerie/2026/03/datei", path)
    }
}
