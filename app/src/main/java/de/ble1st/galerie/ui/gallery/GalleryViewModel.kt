package de.ble1st.galerie.ui.gallery

import android.app.Application
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import de.ble1st.galerie.GalerieApp
import de.ble1st.galerie.data.MediaItem
import de.ble1st.galerie.data.UploadWorker
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MediaPermissionState { UNKNOWN, DENIED, PARTIAL, FULL }

data class GalleryUiState(
    val permissionState: MediaPermissionState = MediaPermissionState.UNKNOWN,
    val items: List<MediaItem> = emptyList(),
    /** true, sobald die Liste mindestens einmal aus dem MediaStore geladen wurde. */
    val loaded: Boolean = false,
    val selection: Set<Long> = emptySet(),
    val uploadedKeys: Set<String> = emptySet(),
    val webdavConfigured: Boolean = false,
    /** done/total, solange ein Upload-Batch läuft; null wenn keiner aktiv ist. */
    val uploadProgress: Pair<Int, Int>? = null,
    val showOnlyVideos: Boolean = false,
    val showNotBackedUp: Boolean = false,
) {
    val selectedItems: List<MediaItem> get() = items.filter { it.id in selection }
    val filteredItems: List<MediaItem> get() = items.filter { item ->
        (!showOnlyVideos || item.isVideo) &&
        (!showNotBackedUp || item.dedupeKey !in uploadedKeys)
    }
}

class GalleryViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<GalerieApp>()
    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    // Kamera-Apps und andere Galerien schreiben oft mehrere Änderungen kurz hintereinander –
    // deshalb gebündelt nachladen statt pro Benachrichtigung.
    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            if (_uiState.value.loaded) loadMedia(debounceMillis = RELOAD_DEBOUNCE_MILLIS)
        }
    }

    init {
        val resolver = app.contentResolver
        resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, mediaObserver)
        resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, mediaObserver)

        viewModelScope.launch {
            app.uploadRecordStore.uploadedKeys.collect { keys ->
                _uiState.update { it.copy(uploadedKeys = keys) }
            }
        }
        viewModelScope.launch {
            app.credentialsStore.config.collect { config ->
                _uiState.update { it.copy(webdavConfigured = config.isConfigured) }
            }
        }
        viewModelScope.launch {
            WorkManager.getInstance(app)
                .getWorkInfosForUniqueWorkFlow(UploadWorker.UNIQUE_WORK_NAME)
                .collect { infos ->
                    val running = infos.firstOrNull { !it.state.isFinished }
                    val progress = running?.progress?.let { data ->
                        val done = data.getInt(UploadWorker.KEY_PROGRESS_DONE, -1)
                        val total = data.getInt(UploadWorker.KEY_PROGRESS_TOTAL, -1)
                        if (done >= 0 && total > 0) done to total else null
                    }
                    _uiState.update { it.copy(uploadProgress = progress) }
                }
        }
    }

    fun onPermissionState(state: MediaPermissionState) {
        _uiState.update { it.copy(permissionState = state) }
        if (state != MediaPermissionState.DENIED && state != MediaPermissionState.UNKNOWN) {
            loadMedia()
        }
    }

    /** Für Bildschirme, die ohne vorherige Galerie-Ansicht wiederhergestellt werden (Prozess-Tod). */
    fun ensureLoaded() {
        if (!_uiState.value.loaded && loadJob?.isActive != true) loadMedia()
    }

    fun loadMedia(debounceMillis: Long = 0) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (debounceMillis > 0) delay(debounceMillis)
            val items = app.mediaRepository.loadAll()
            val ids = items.mapTo(HashSet()) { it.id }
            _uiState.update { state ->
                state.copy(items = items, loaded = true, selection = state.selection.filterTo(HashSet()) { it in ids })
            }
        }
    }

    fun toggleSelection(id: Long) {
        _uiState.update {
            val selection = it.selection.toMutableSet()
            if (!selection.add(id)) selection.remove(id)
            it.copy(selection = selection)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selection = emptySet()) }
    }

    fun toggleOnlyVideos() {
        _uiState.update { it.copy(showOnlyVideos = !it.showOnlyVideos) }
    }

    fun toggleNotBackedUp() {
        _uiState.update { it.copy(showNotBackedUp = !it.showNotBackedUp) }
    }

    fun onSelectionTrashed() {
        clearSelection()
        loadMedia()
    }

    fun uploadSelection() {
        val uris = _uiState.value.selectedItems.map { it.uri }
        if (uris.isEmpty()) return
        UploadWorker.enqueueSelected(app, uris)
        clearSelection()
    }

    fun uploadAll() {
        UploadWorker.enqueueAll(app)
    }

    override fun onCleared() {
        app.contentResolver.unregisterContentObserver(mediaObserver)
    }

    private companion object {
        const val RELOAD_DEBOUNCE_MILLIS = 500L
    }
}
