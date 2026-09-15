package de.ble1st.galerie.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.uploadRecordDataStore by preferencesDataStore(name = "upload_records")

/** Merkt sich, welche [MediaItem]s (per [MediaItem.dedupeKey]) schon hochgeladen wurden, damit ein
 * erneuter "Alle hochladen"-Lauf nicht ständig dieselben Dateien nochmal überträgt. Bewusst ein
 * einzelnes JSON-Objekt in DataStore statt Room – die Datenmenge (eine private Fotogalerie) ist
 * klein genug, dass eine echte Datenbank hier nur zusätzliche Komplexität wäre. */
class UploadRecordStore(private val context: Context) {

    private val key = stringPreferencesKey("uploaded_json")

    val uploadedKeys: Flow<Set<String>> = context.uploadRecordDataStore.data.map { prefs ->
        parse(prefs[key]).keys
    }

    suspend fun isUploaded(dedupeKey: String): Boolean =
        parse(context.uploadRecordDataStore.data.map { it[key] }.first()).containsKey(dedupeKey)

    suspend fun markUploaded(dedupeKey: String, remotePath: String) {
        context.uploadRecordDataStore.edit { prefs ->
            val current = parse(prefs[key])
            current[dedupeKey] = remotePath
            prefs[key] = JSONObject(current).toString()
        }
    }

    suspend fun clear() {
        context.uploadRecordDataStore.edit { it.clear() }
    }

    private fun parse(raw: String?): MutableMap<String, String> {
        if (raw.isNullOrBlank()) return mutableMapOf()
        val json = JSONObject(raw)
        val map = mutableMapOf<String, String>()
        json.keys().forEach { k -> map[k] = json.getString(k) }
        return map
    }
}
