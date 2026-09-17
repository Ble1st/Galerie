package de.ble1st.galerie.ui.edit

import androidx.exifinterface.media.ExifInterface

data class PixelRect(val x: Int, val y: Int, val width: Int, val height: Int)

object CropMath {

    /** Rechnet einen Zuschnitt in Anteilen [0,1] auf konkrete Pixel um. Weil der Editor mit Anteilen
     * arbeitet, ergibt dieselbe Auswahl auf der kleinen Vorschau und auf dem Original in voller
     * Auflösung denselben Bildausschnitt. */
    fun pixelRect(width: Int, height: Int, left: Float, top: Float, right: Float, bottom: Float): PixelRect {
        val x = (left * width).toInt().coerceIn(0, width - 1)
        val y = (top * height).toInt().coerceIn(0, height - 1)
        val w = ((right - left) * width).toInt().coerceAtLeast(1).coerceAtMost(width - x)
        val h = ((bottom - top) * height).toInt().coerceAtLeast(1).coerceAtMost(height - y)
        return PixelRect(x, y, w, h)
    }

    /** Reihenfolge der Downsampling-Stufen, falls das Original in voller Auflösung nicht in den Speicher passt. */
    val SAVE_SAMPLE_SIZES = listOf(1, 2, 4, 8)
}

object ExifCopy {

    /** Positivliste der Felder, die beim Speichern einer bearbeiteten Kopie übernommen werden.
     * Bewusst Positiv- statt Negativliste: GPS, XMP, MakerNotes, Thumbnail, Bildmaße und
     * Orientation können so nie versehentlich mitkommen. */
    val SAFE_TAGS: List<String> = listOf(
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_OFFSET_TIME,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_LENS_MAKE,
        ExifInterface.TAG_LENS_MODEL,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_APERTURE_VALUE,
        ExifInterface.TAG_SHUTTER_SPEED_VALUE,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_EXPOSURE_PROGRAM,
        ExifInterface.TAG_METERING_MODE,
        ExifInterface.TAG_FLASH,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_ARTIST,
        ExifInterface.TAG_COPYRIGHT,
    )

    fun safeAttributes(read: (String) -> String?): Map<String, String> =
        SAFE_TAGS.mapNotNull { tag -> read(tag)?.let { tag to it } }.toMap()
}
