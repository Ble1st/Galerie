package de.ble1st.galerie.ui.edit

import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditImageMathTest {

    @Test
    fun `voller Zuschnitt ergibt das ganze Bild`() {
        assertEquals(PixelRect(0, 0, 4000, 3000), CropMath.pixelRect(4000, 3000, 0f, 0f, 1f, 1f))
    }

    @Test
    fun `derselbe Anteil trifft auf Vorschau und Original denselben Ausschnitt`() {
        val preview = CropMath.pixelRect(2000, 1500, 0.25f, 0.2f, 0.75f, 0.8f)
        val full = CropMath.pixelRect(8000, 6000, 0.25f, 0.2f, 0.75f, 0.8f)

        assertEquals(PixelRect(500, 300, 1000, 900), preview)
        assertEquals(PixelRect(2000, 1200, 4000, 3600), full)
        assertEquals(preview.x * 4, full.x)
        assertEquals(preview.width * 4, full.width)
    }

    @Test
    fun `Zuschnitt bleibt innerhalb der Bildgrenzen`() {
        val rect = CropMath.pixelRect(100, 100, 0.95f, 0.95f, 1.2f, 1.2f)
        assertTrue(rect.x + rect.width <= 100)
        assertTrue(rect.y + rect.height <= 100)
        assertTrue(rect.width >= 1 && rect.height >= 1)
    }

    @Test
    fun `Downsampling beginnt bei voller Aufloesung und wird stufenweise kleiner`() {
        assertEquals(1, CropMath.SAVE_SAMPLE_SIZES.first())
        assertEquals(CropMath.SAVE_SAMPLE_SIZES.sorted(), CropMath.SAVE_SAMPLE_SIZES)
    }

    @Test
    fun `EXIF-Positivliste enthaelt keine Standort-, Vorschau-, Mass- oder Ausrichtungsfelder`() {
        val forbidden = setOf(
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_XMP,
            ExifInterface.TAG_MAKER_NOTE,
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.TAG_IMAGE_WIDTH,
            ExifInterface.TAG_IMAGE_LENGTH,
            ExifInterface.TAG_PIXEL_X_DIMENSION,
            ExifInterface.TAG_PIXEL_Y_DIMENSION,
            ExifInterface.TAG_THUMBNAIL_IMAGE_WIDTH,
            ExifInterface.TAG_THUMBNAIL_IMAGE_LENGTH,
            ExifInterface.TAG_JPEG_INTERCHANGE_FORMAT,
            ExifInterface.TAG_JPEG_INTERCHANGE_FORMAT_LENGTH,
        )
        for (tag in ExifCopy.SAFE_TAGS) {
            assertFalse("$tag darf nicht übernommen werden", tag in forbidden || tag.startsWith("GPS"))
        }
    }

    @Test
    fun `safeAttributes uebernimmt nur erlaubte und vorhandene Felder`() {
        val source = mapOf(
            ExifInterface.TAG_MODEL to "Pixel",
            ExifInterface.TAG_DATETIME_ORIGINAL to "2026:09:17 10:00:00",
            ExifInterface.TAG_GPS_LATITUDE to "52/1,31/1,0/1",
            ExifInterface.TAG_XMP to "<x:xmpmeta/>",
            ExifInterface.TAG_ORIENTATION to "6",
        )

        val result = ExifCopy.safeAttributes { source[it] }

        assertEquals(
            mapOf(
                ExifInterface.TAG_MODEL to "Pixel",
                ExifInterface.TAG_DATETIME_ORIGINAL to "2026:09:17 10:00:00",
            ),
            result,
        )
    }
}
