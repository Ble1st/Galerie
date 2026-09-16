package de.ble1st.galerie.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "webdav_credentials")

data class WebDavConfig(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val remoteFolder: String = "/Galerie",
    /** Nutzer hat der Warnung "unverschlüsseltes HTTP" ausdrücklich zugestimmt – ohne das lehnt
     * [de.ble1st.galerie.data.WebDavClient] jede http://-Verbindung ab. */
    val cleartextConfirmed: Boolean = false,
    /** GrapheneOS-Camera-inspiriert: GPS-Standort-Tags werden vor dem Hochladen aus dem EXIF-Header
     * entfernt (nur Bilder, siehe [UploadWorker]) – der Server soll keine Standortdaten bekommen,
     * die beim eigentlichen Fotografieren nie zum Teilen gedacht waren. */
    val stripLocationOnUpload: Boolean = true,
) {
    val isConfigured: Boolean get() = serverUrl.isNotBlank()
}

/** Speichert die WebDAV-Zugangsdaten in DataStore Preferences; das Passwort liegt darin nie im
 * Klartext, sondern nur als Keystore-verschlüsseltes Chiffrat (siehe [CryptoBox]). */
class WebDavCredentialsStore(private val context: Context) {

    private object Keys {
        val SERVER_URL = stringPreferencesKey("server_url")
        val USERNAME = stringPreferencesKey("username")
        val PASSWORD_ENCRYPTED = stringPreferencesKey("password_encrypted")
        val REMOTE_FOLDER = stringPreferencesKey("remote_folder")
        val CLEARTEXT_CONFIRMED = booleanPreferencesKey("cleartext_confirmed")
        val STRIP_LOCATION = booleanPreferencesKey("strip_location_on_upload")
    }

    val config: Flow<WebDavConfig> = context.dataStore.data.map { prefs ->
        val encryptedPassword = prefs[Keys.PASSWORD_ENCRYPTED]
        val password = encryptedPassword?.let {
            runCatching { CryptoBox.decrypt(it) }.getOrDefault("")
        } ?: ""
        WebDavConfig(
            serverUrl = prefs[Keys.SERVER_URL] ?: "",
            username = prefs[Keys.USERNAME] ?: "",
            password = password,
            remoteFolder = prefs[Keys.REMOTE_FOLDER] ?: "/Galerie",
            cleartextConfirmed = prefs[Keys.CLEARTEXT_CONFIRMED] ?: false,
            stripLocationOnUpload = prefs[Keys.STRIP_LOCATION] ?: true,
        )
    }

    suspend fun save(config: WebDavConfig) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SERVER_URL] = config.serverUrl.trim()
            prefs[Keys.USERNAME] = config.username
            prefs[Keys.PASSWORD_ENCRYPTED] = CryptoBox.encrypt(config.password)
            prefs[Keys.REMOTE_FOLDER] = config.remoteFolder.ifBlank { "/Galerie" }
            prefs[Keys.CLEARTEXT_CONFIRMED] = config.cleartextConfirmed
            prefs[Keys.STRIP_LOCATION] = config.stripLocationOnUpload
        }
    }

    suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }
}
