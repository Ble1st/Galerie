package de.ble1st.galerie.ui.gallery

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import de.ble1st.galerie.GalerieApp
import de.ble1st.galerie.data.MediaItem
import de.ble1st.galerie.data.UploadWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MediaPermissionState { UNKNOWN, DENIED, PARTIAL, FULL }

data class GalleryUiState(
    val permissionState: MediaPermissionState = MediaPermissionState.UNKNOWN,
    val items: List<MediaItem> = emptyList(),
    val selection: Set<Long> = emptySet(),
    val uploadedKeys: Set<String> = emptySet(),
    val webdavConfigured: Boolean = false,
    /** done/total, solange ein Upload-Batch läuft; null wenn keiner aktiv ist. */
    val uploadProgress: Pair<Int, Int>? = null,
) {
    val selectedItems: List<MediaItem> get() = items.filter { it.id in selection }
}

class GalleryViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<GalerieApp>()
    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    init {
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

    fun loadMedia() {
        viewModelScope.launch {
            val items = app.mediaRepository.loadAll()
            _uiState.update { it.copy(items = items) }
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

    fun uploadSelection() {
        val uris = _uiState.value.selectedItems.map { it.uri }
        if (uris.isEmpty()) return
        UploadWorker.enqueueSelected(app, uris)
        clearSelection()
    }

    fun uploadAll() {
        UploadWorker.enqueueAll(app)
    }
}
