package de.ble1st.galerie.ui.remote

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.ble1st.galerie.R
import de.ble1st.galerie.GalerieApp
import de.ble1st.galerie.data.WebDavClient
import de.ble1st.galerie.data.WebDavEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RemoteUiState(
    val path: String = "/",
    val entries: List<WebDavEntry> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val configured: Boolean = true,
)

class RemoteViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<GalerieApp>()
    private val _uiState = MutableStateFlow(RemoteUiState())
    val uiState: StateFlow<RemoteUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val config = app.credentialsStore.config.first()
            if (!config.isConfigured) {
                _uiState.update { it.copy(configured = false) }
            } else {
                navigateTo(config.remoteFolder.ifBlank { "/" })
            }
        }
    }

    fun navigateTo(path: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null, path = path) }
            val config = app.credentialsStore.config.first()
            val result = runCatching { WebDavClient(config) }
                .fold(onSuccess = { it.list(path) }, onFailure = { Result.failure(it) })
            result.fold(
                onSuccess = { entries ->
                    val sorted = entries.sortedWith(compareByDescending<WebDavEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
                    _uiState.update { it.copy(loading = false, entries = sorted) }
                },
                onFailure = { error -> _uiState.update { it.copy(loading = false, error = error.message ?: getApplication<Application>().getString(R.string.error_unknown)) } },
            )
        }
    }

    /** @return true, wenn tatsächlich eine Ebene nach oben navigiert wurde (sonst ist man schon
     * an der Wurzel, und die aufrufende Screen sollte stattdessen zurück navigieren). */
    fun navigateUp(): Boolean {
        val current = _uiState.value.path.trim('/')
        if (current.isEmpty()) return false
        val parent = current.substringBeforeLast('/', "")
        navigateTo(if (parent.isEmpty()) "/" else "/$parent")
        return true
    }
}
