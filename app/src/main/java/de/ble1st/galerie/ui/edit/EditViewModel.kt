package de.ble1st.galerie.ui.edit

import android.app.Application
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.ble1st.galerie.data.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

data class EditUiState(
    val loading: Boolean = true,
    val bitmap: Bitmap? = null,
    val rotationDegrees: Int = 0,
    // Zuschnitt als Anteile [0,1] der (bereits rotierten) Bildfläche – unabhängig von der
    // tatsächlichen Pixelauflösung, damit sich derselbe Wert für Vorschau und Export nutzen lässt.
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val error: String? = null,
    // Das Anlegen NEUER MediaStore-Einträge ohne WRITE_EXTERNAL_STORAGE-Laufzeitberechtigung
    // funktioniert erst mit Scoped Storage (Android 10 / API 29). Für die seltenen API-26..28-
    // Geräte unterhalb von Galeries minSdk wird "Bearbeiten" bewusst nicht angeboten, statt dafür
    // eine zusätzliche Legacy-Berechtigung einzuführen (Weniger-Funktionen-Prinzip).
    val supported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
)

/**
 * Einfacher, selbst gebauter Bild-Editor (Drehen + Zuschneiden) – bewusst ohne Dritt-Bibliothek,
 * im selben Stil wie der Rest des Projekts (WebDAV-Client, WebDAV-Server, Archiv-Handling sind
 * ebenfalls eigenständig implementiert statt über eine Fremdkomponente). Speichert IMMER als neue
 * Kopie in den MediaStore statt das Original zu überschreiben – so ist nie eine
 * `RecoverableSecurityException`/`MediaStore.createWriteRequest()`-Behandlung für fremde/ältere
 * MediaStore-Einträge nötig, die App legt nur einen eigenen neuen Eintrag an.
 */
class EditViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(EditUiState())
    val uiState: StateFlow<EditUiState> = _uiState.asStateFlow()

    private var sourceItem: MediaItem? = null
    private var originalBitmap: Bitmap? = null

    fun load(item: MediaItem) {
        if (sourceItem?.id == item.id) return
        sourceItem = item
        _uiState.value = EditUiState()
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) { decodeDownsampled(item.uri) }
            originalBitmap = bitmap
            _uiState.update {
                it.copy(loading = false, bitmap = bitmap, error = if (bitmap == null) "Bild konnte nicht geladen werden" else null)
            }
        }
    }

    /** Lädt das Bild nur so groß wie für die Bearbeitung nötig – Fotos aus dem MediaStore können
     * mehrere zehn Megapixel groß sein, das würde als Bitmap unnötig viel Speicher belegen. */
    private fun decodeDownsampled(uri: Uri): Bitmap? {
        val resolver = getApplication<Application>().contentResolver
        // BitmapFactory.decodeStream() gibt im inJustDecodeBounds-Modus IMMER null zurück (die
        // Maße landen als Seiteneffekt in `bounds`) – das darf hier nicht mit einem echten
        // Ladefehler verwechselt werden, sonst schlägt jeder Aufruf fälschlich fehl.
        val opened = resolver.openInputStream(uri) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        opened.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / sample > MAX_DIMENSION || bounds.outHeight / sample > MAX_DIMENSION) sample *= 2
        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOptions) }
            ?: return null

        // BitmapFactory.decodeStream() ignoriert die EXIF-Orientation – ohne diese Korrektur
        // würden hochkant aufgenommene Fotos im Editor seitenverkehrt liegen und Drehen/Zuschneiden
        // träfe den falschen Bildausschnitt.
        val orientation = try {
            resolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: IOException) {
            ExifInterface.ORIENTATION_NORMAL
        }
        return applyExifOrientation(decoded, orientation)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    fun rotateLeft() = _uiState.update { it.copy(rotationDegrees = (it.rotationDegrees + 270) % 360, cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f) }
    fun rotateRight() = _uiState.update { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360, cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f) }

    fun updateCrop(left: Float, top: Float, right: Float, bottom: Float) {
        _uiState.update { it.copy(cropLeft = left, cropTop = top, cropRight = right, cropBottom = bottom) }
    }

    fun resetCrop() = _uiState.update { it.copy(cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f) }

    fun saveAsCopy() {
        val item = sourceItem ?: return
        val base = originalBitmap ?: return
        if (!_uiState.value.supported) return
        val state = _uiState.value
        _uiState.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { renderAndInsert(item, base, state) } }
            result.onSuccess { _uiState.update { it.copy(saving = false, saved = true) } }
            result.onFailure { e -> _uiState.update { it.copy(saving = false, error = e.message ?: "Speichern fehlgeschlagen") } }
        }
    }

    private fun renderAndInsert(item: MediaItem, base: Bitmap, state: EditUiState) {
        var bmp = base
        if (state.rotationDegrees != 0) {
            val matrix = Matrix().apply { postRotate(state.rotationDegrees.toFloat()) }
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
        }
        val cropX = (state.cropLeft * bmp.width).toInt().coerceIn(0, bmp.width - 1)
        val cropY = (state.cropTop * bmp.height).toInt().coerceIn(0, bmp.height - 1)
        val cropW = ((state.cropRight - state.cropLeft) * bmp.width).toInt().coerceAtLeast(1).coerceAtMost(bmp.width - cropX)
        val cropH = ((state.cropBottom - state.cropTop) * bmp.height).toInt().coerceAtLeast(1).coerceAtMost(bmp.height - cropY)
        val isCropped = cropX != 0 || cropY != 0 || cropW != bmp.width || cropH != bmp.height
        val finalBitmap = if (isCropped) Bitmap.createBitmap(bmp, cropX, cropY, cropW, cropH) else bmp

        val bytes = ByteArrayOutputStream().apply { finalBitmap.compress(Bitmap.CompressFormat.JPEG, 92, this) }.toByteArray()

        val resolver = getApplication<Application>().contentResolver
        val baseName = item.displayName.substringBeforeLast('.', item.displayName)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "${baseName}_bearbeitet_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Galerie")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("MediaStore hat keinen Eintrag angelegt")
        resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw IOException("Konnte nicht schreiben")
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    }

    fun consumeSaved() = _uiState.update { it.copy(saved = false) }

    companion object {
        private const val MAX_DIMENSION = 2048
    }
}
