package de.ble1st.galerie.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.ble1st.galerie.R
import de.ble1st.galerie.GalerieApp
import de.ble1st.galerie.data.WebDavClient
import de.ble1st.galerie.data.WebDavConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WebDavSettingsUiState(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val remoteFolder: String = "/Galerie",
    val cleartextConfirmed: Boolean = false,
    val stripLocationOnUpload: Boolean = true,
    val testing: Boolean = false,
    val testResult: String? = null,
    val saved: Boolean = false,
) {
    val isCleartext: Boolean get() = serverUrl.trim().startsWith("http://", ignoreCase = true)
}

class WebDavSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app get() = getApplication<GalerieApp>()
    private val _uiState = MutableStateFlow(WebDavSettingsUiState())
    val uiState: StateFlow<WebDavSettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val config = app.credentialsStore.config.first()
            _uiState.update {
                it.copy(
                    serverUrl = config.serverUrl,
                    username = config.username,
                    password = config.password,
                    remoteFolder = config.remoteFolder,
                    cleartextConfirmed = config.cleartextConfirmed,
                    stripLocationOnUpload = config.stripLocationOnUpload,
                )
            }
        }
    }

    fun updateServerUrl(value: String) = _uiState.update { it.copy(serverUrl = value, saved = false, testResult = null) }
    fun updateUsername(value: String) = _uiState.update { it.copy(username = value, saved = false) }
    fun updatePassword(value: String) = _uiState.update { it.copy(password = value, saved = false) }
    fun updateRemoteFolder(value: String) = _uiState.update { it.copy(remoteFolder = value, saved = false) }
    fun confirmCleartext() = _uiState.update { it.copy(cleartextConfirmed = true) }
    fun updateStripLocation(value: Boolean) = _uiState.update { it.copy(stripLocationOnUpload = value, saved = false) }

    private fun currentConfig(): WebDavConfig {
        val state = _uiState.value
        return WebDavConfig(
            serverUrl = state.serverUrl.trim(),
            username = state.username,
            password = state.password,
            remoteFolder = state.remoteFolder,
            cleartextConfirmed = state.cleartextConfirmed,
            stripLocationOnUpload = state.stripLocationOnUpload,
        )
    }

    fun testConnection() {
        viewModelScope.launch {
            _uiState.update { it.copy(testing = true, testResult = null) }
            val result = runCatching { WebDavClient(currentConfig()) }
                .fold(onSuccess = { it.testConnection() }, onFailure = { Result.failure(it) })
            _uiState.update {
                it.copy(
                    testing = false,
                    testResult = result.fold(
                        { getApplication<Application>().getString(R.string.settings_test_success) },
                        { error -> getApplication<Application>().getString(R.string.error_prefix, error.message ?: getApplication<Application>().getString(R.string.error_unknown)) },
                    ),
                )
            }
        }
    }

    fun save() {
        viewModelScope.launch {
            app.credentialsStore.save(currentConfig())
            _uiState.update { it.copy(saved = true) }
        }
    }
}
