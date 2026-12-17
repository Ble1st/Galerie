package de.ble1st.galerie.ui.edit

import android.app.Application
import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.ble1st.galerie.R
import de.ble1st.galerie.GalerieApp
import de.ble1st.galerie.data.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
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
    /** > 1, wenn das Original nicht in voller Auflösung in den Speicher passte und die Kopie mit
     * entsprechend verkleinerter Kantenlänge gespeichert wurde. */
    val savedSampleSize: Int = 1,
    val error: String? = null,
    // Das Anlegen NEUER MediaStore-Einträge ohne WRITE_EXTERNAL_STORAGE-Laufzeitberechtigung
    // funktioniert erst mit Scoped Storage (Android 10 / API 29). Für die seltenen API-26..28-
    // Geräte unterhalb von Galeries minSdk wird "Bearbeiten" bewusst nicht angeboten, statt dafür
    // eine zusätzliche Legacy-Berechtigung einzuführen (Weniger-Funktionen-Prinzip).
    val supported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
)

/**
 * Einfacher, selbst gebauter Bild-Editor (Drehen + Zuschneiden) – bewusst ohne Dritt-Bibliothek.
 * Speichert IMMER als neue Kopie in den MediaStore statt das Original zu überschreiben – so ist nie
 * eine `RecoverableSecurityException`/`MediaStore.createWriteRequest()`-Behandlung für fremde
 * MediaStore-Einträge nötig, die App legt nur einen eigenen neuen Eintrag an.
 *
 * Die Anzeige nutzt eine verkleinerte Vorschau; gespeichert wird aus dem neu dekodierten Original.
 */
class EditViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(EditUiState())
    val uiState: StateFlow<EditUiState> = _uiState.asStateFlow()

    private var sourceItem: MediaItem? = null
    private var loadedId: Long? = null

    /** Lädt das Element selbst per MediaStore-ID, damit der Editor auch nach einem Prozess-Tod
     * (Wiederherstellung direkt auf dieser Route) funktioniert. */
    fun load(id: Long) {
        if (loadedId == id) return
        loadedId = id
        sourceItem = null
        _uiState.value = EditUiState()
        viewModelScope.launch {
            val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
            val item = getApplication<GalerieApp>().mediaRepository.loadMetadata(uri)
            if (item == null) {
                _uiState.update { it.copy(loading = false, error = getApplication<Application>().getString(R.string.edit_item_missing)) }
                return@launch
            }
            sourceItem = item
            val bitmap = withContext(Dispatchers.IO) {
                try {
                    decode(item.uri, previewSampleSize(item.uri))
                } catch (e: OutOfMemoryError) {
                    null
                }
            }
            _uiState.update {
                it.copy(loading = false, bitmap = bitmap, error = if (bitmap == null) getApplication<Application>().getString(R.string.edit_load_failed) else null)
            }
        }
    }

    private fun previewSampleSize(uri: Uri): Int {
        val bounds = readBounds(uri) ?: return 1
        var sample = 1
        while (bounds.first / sample > PREVIEW_MAX_DIMENSION || bounds.second / sample > PREVIEW_MAX_DIMENSION) sample *= 2
        return sample
    }

    private fun readBounds(uri: Uri): Pair<Int, Int>? {
        val resolver = getApplication<Application>().contentResolver
        // BitmapFactory.decodeStream() gibt im inJustDecodeBounds-Modus IMMER null zurück (die
        // Maße landen als Seiteneffekt in `bounds`) – das darf nicht als Ladefehler gelten.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        return bounds.outWidth to bounds.outHeight
    }

    /** Dekodiert mit [sampleSize] und wendet die EXIF-Orientation an, die BitmapFactory ignoriert. */
    private fun decode(uri: Uri, sampleSize: Int): Bitmap? {
        val resolver = getApplication<Application>().contentResolver
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        return transform(decoded, orientationMatrix(readOrientation(uri)))
    }

    private fun readOrientation(uri: Uri): Int = try {
        getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
            ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (e: IOException) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private fun orientationMatrix(orientation: Int): Matrix = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                postRotate(90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                postRotate(270f)
                postScale(-1f, 1f)
            }
        }
    }

    /** Wendet [matrix] an und gibt die Quelle frei, sobald eine neue Bitmap entstanden ist. */
    private fun transform(bitmap: Bitmap, matrix: Matrix): Bitmap {
        if (matrix.isIdentity) return bitmap
        val result = try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (e: OutOfMemoryError) {
            bitmap.recycle()
            throw e
        }
        if (result !== bitmap) bitmap.recycle()
        return result
    }

    fun rotateLeft() = _uiState.update { it.copy(rotationDegrees = (it.rotationDegrees + 270) % 360, cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f) }
    fun rotateRight() = _uiState.update { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360, cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f) }

    fun updateCrop(left: Float, top: Float, right: Float, bottom: Float) {
        _uiState.update { it.copy(cropLeft = left, cropTop = top, cropRight = right, cropBottom = bottom) }
    }

    fun resetCrop() = _uiState.update { it.copy(cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f) }

    fun saveAsCopy() {
        val item = sourceItem ?: return
        val state = _uiState.value
        if (!state.supported || state.bitmap == null || state.saving) return
        _uiState.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { renderAndInsert(item, state) } }
            result.onSuccess { sample -> _uiState.update { it.copy(saving = false, saved = true, savedSampleSize = sample) } }
            result.onFailure { e -> _uiState.update { it.copy(saving = false, error = e.message ?: getApplication<Application>().getString(R.string.edit_save_failed)) } }
        }
    }

    /** Rendert aus dem Original und legt die Kopie an. Liefert die verwendete Downsampling-Stufe. */
    private fun renderAndInsert(item: MediaItem, state: EditUiState): Int {
        val app = getApplication<Application>()
        val temp = File(app.cacheDir, "edit-save-${System.nanoTime()}.jpg")
        try {
            val sample = renderToFile(item.uri, state, temp)
            copyExif(item.uri, temp)
            insertIntoMediaStore(item, temp)
            return sample
        } finally {
            temp.delete()
        }
    }

    private fun renderToFile(uri: Uri, state: EditUiState, target: File): Int {
        var lastError: OutOfMemoryError? = null
        for (sample in CropMath.SAVE_SAMPLE_SIZES) {
            try {
                renderOnce(uri, sample, state, target)
                return sample
            } catch (e: OutOfMemoryError) {
                lastError = e
                Log.w(TAG, "Zu wenig Speicher bei inSampleSize=$sample, versuche kleinere Stufe")
            }
        }
        throw IOException("Nicht genug Arbeitsspeicher, um das Bild zu speichern", lastError)
    }

    private fun renderOnce(uri: Uri, sample: Int, state: EditUiState, target: File) {
        val oriented = decode(uri, sample) ?: throw IOException("Original konnte nicht gelesen werden")
        val rotated = transform(oriented, Matrix().apply { postRotate(state.rotationDegrees.toFloat()) })
        var output: Bitmap = rotated
        try {
            val rect = CropMath.pixelRect(rotated.width, rotated.height, state.cropLeft, state.cropTop, state.cropRight, state.cropBottom)
            if (rect.x != 0 || rect.y != 0 || rect.width != rotated.width || rect.height != rotated.height) {
                output = Bitmap.createBitmap(rotated, rect.x, rect.y, rect.width, rect.height)
                if (output !== rotated) rotated.recycle()
            }
            target.outputStream().use { stream ->
                if (!output.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)) {
                    throw IOException("Bild konnte nicht kodiert werden")
                }
            }
        } finally {
            if (!rotated.isRecycled) rotated.recycle()
            if (!output.isRecycled) output.recycle()
        }
    }

    /** Überträgt unkritische Aufnahme-Metadaten (siehe [ExifCopy.SAFE_TAGS]) auf die Kopie. Ein
     * Fehlschlag hier bricht das Speichern nicht ab – die Kopie hat dann nur keine Metadaten. */
    private fun copyExif(source: Uri, target: File) {
        try {
            val sourceExif = getApplication<Application>().contentResolver.openInputStream(source)?.use { ExifInterface(it) } ?: return
            val targetExif = ExifInterface(target.absolutePath)
            ExifCopy.safeAttributes { sourceExif.getAttribute(it) }.forEach { (tag, value) -> targetExif.setAttribute(tag, value) }
            // Pixel sind bereits korrekt ausgerichtet.
            targetExif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            targetExif.saveAttributes()
        } catch (e: IOException) {
            Log.w(TAG, "EXIF-Daten konnten nicht übernommen werden", e)
        }
    }

    // Die beiden Ausnahmen unten raeumen nur den Pending-Eintrag auf und werfen weiter bzw.
    // protokollieren das Aufraeumen; jede andere Ausnahme muss unveraendert zum Aufrufer.
    @Suppress("TooGenericExceptionCaught")
    private fun insertIntoMediaStore(item: MediaItem, file: File) {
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
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("Konnte nicht schreiben")
            output.use { out -> file.inputStream().use { it.copyTo(out) } }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            // Sonst bliebe ein unsichtbarer, leerer Pending-Eintrag zurück.
            try {
                resolver.delete(uri, null, null)
            } catch (cleanup: Exception) {
                Log.w(TAG, "Pending-Eintrag konnte nicht entfernt werden", cleanup)
            }
            throw e
        }
    }

    fun consumeSaved() = _uiState.update { it.copy(saved = false) }

    private companion object {
        const val TAG = "EditViewModel"
        const val PREVIEW_MAX_DIMENSION = 2048
        const val JPEG_QUALITY = 92
    }
}
