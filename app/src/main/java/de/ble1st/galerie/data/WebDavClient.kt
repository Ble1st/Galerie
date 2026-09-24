package de.ble1st.galerie.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import java.io.InputStream
import java.util.concurrent.TimeUnit

data class WebDavEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: String?,
)

class WebDavAuthException(message: String) : Exception(message)
class WebDavCleartextBlockedException :
    Exception("Unverschlüsseltes HTTP ist nicht bestätigt – WebDavConfig.cleartextConfirmed ist false.")

/**
 * WebDAV-Client für den Upload zu einem beliebigen WebDAV-Server (z. B. dem selbstgebauten Server
 * aus dem Dateimanager-Projekt oder Nextcloud). Die Transportschicht (TLS/Zertifikatsprüfung)
 * kommt bewusst von OkHttp/der Plattform statt einer eigenen Implementierung – TLS selbst zu
 * bauen ("roll your own crypto/TLS") ist genau die Fehlerklasse, die die meisten unsicheren
 * WebDAV-/Sync-Clients verursacht (kaputte TrustManager, übersprungene Hostname-Prüfung). Es gibt
 * hier keinen eigenen TrustManager – der Standard-Vertrauensspeicher entscheidet.
 *
 * HTTP (statt HTTPS) wird nur akzeptiert, wenn [WebDavConfig.cleartextConfirmed] gesetzt ist –
 * das erzwingt in der UI eine explizite Warnung, bevor Zugangsdaten im Klartext übers Netz gehen.
 */
class WebDavClient(private val config: WebDavConfig) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        // Keine Weiterleitung von https:// auf http:// folgen: Klartext ist per Network-Security-
        // Config global erlaubt (selbstgehostete Server), eine Umleitung würde Fotos sonst
        // unbemerkt unverschlüsselt hochladen, obwohl der Nutzer https:// eingetragen hat.
        // (Den Authorization-Header entfernt OkHttp bei so einem Wechsel ohnehin.)
        .followSslRedirects(false)
        .build()

    private val baseUrl = run {
        val normalized = if (config.serverUrl.endsWith("/")) config.serverUrl else "${config.serverUrl}/"
        normalized.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Ungültige WebDAV-Server-Adresse: ${config.serverUrl}")
    }

    init {
        if (baseUrl.scheme == "http" && !config.cleartextConfirmed) {
            throw WebDavCleartextBlockedException()
        }
    }

    private fun urlFor(path: String): okhttp3.HttpUrl {
        val segments = path.trim('/').split('/').filter { it.isNotEmpty() }
        val builder = baseUrl.newBuilder()
        segments.forEach { builder.addPathSegment(it) }
        return builder.build()
    }

    private fun requestBuilder(path: String): Request.Builder =
        Request.Builder()
            .url(urlFor(path))
            .header("Authorization", Credentials.basic(config.username, config.password))

    suspend fun testConnection(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val request = requestBuilder("")
                .method("PROPFIND", propfindBody())
                .header("Depth", "0")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401) throw WebDavAuthException("Anmeldung abgelehnt (401)")
                if (!response.isSuccessful && response.code != 207) {
                    throw java.io.IOException("Server antwortete mit HTTP ${response.code}")
                }
            }
        }
    }

    /** Legt [path] rekursiv an (jede Zwischenebene per MKCOL) – 405/409 für bereits existierende
     * Ordner werden bewusst ignoriert, das ist bei WebDAV der Normalfall bei wiederholten Uploads. */
    suspend fun ensureDirectory(path: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val segments = path.trim('/').split('/').filter { it.isNotEmpty() }
            var current = ""
            for (segment in segments) {
                current = "$current/$segment"
                val request = requestBuilder(current)
                    .method("MKCOL", "".toRequestBody(null))
                    .build()
                client.newCall(request).execute().use { response ->
                    val ok = response.isSuccessful || response.code == 405 || response.code == 409
                    if (!ok) throw java.io.IOException("MKCOL $current fehlgeschlagen: HTTP ${response.code}")
                }
            }
        }
    }

    suspend fun upload(
        path: String,
        mimeType: String,
        length: Long,
        openStream: () -> InputStream,
        onProgress: (bytesSent: Long, totalBytes: Long) -> Unit,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = StreamingRequestBody(mimeType, length, openStream, onProgress)
            val request = requestBuilder(path).put(body).build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401) throw WebDavAuthException("Anmeldung abgelehnt (401)")
                if (!response.isSuccessful) throw java.io.IOException("Upload fehlgeschlagen: HTTP ${response.code}")
            }
        }
    }

    suspend fun list(path: String): Result<List<WebDavEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val request = requestBuilder(path)
                .method("PROPFIND", propfindBody())
                .header("Depth", "1")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401) throw WebDavAuthException("Anmeldung abgelehnt (401)")
                if (response.code != 207) throw java.io.IOException("Auflisten fehlgeschlagen: HTTP ${response.code}")
                WebDavXml.parseMultistatus(response.body?.string().orEmpty())
            }
        }
    }

    private fun propfindBody(): RequestBody = """
        <?xml version="1.0" encoding="utf-8" ?>
        <D:propfind xmlns:D="DAV:">
          <D:prop>
            <D:resourcetype/>
            <D:getcontentlength/>
            <D:getlastmodified/>
          </D:prop>
        </D:propfind>
    """.trimIndent().toRequestBody("application/xml; charset=utf-8".toMediaTypeOrNull())

    /** Streamt [openStream] direkt in den Request-Body statt die ganze Datei vorher in den
     * Speicher zu laden – wichtig, weil Fotos/Videos aus dem MediaStore mehrere hundert MB groß
     * sein können. Meldet den Fortschritt in 64-KB-Schritten an [onProgress]. */
    private class StreamingRequestBody(
        private val mimeType: String,
        private val length: Long,
        private val openStream: () -> InputStream,
        private val onProgress: (Long, Long) -> Unit,
    ) : RequestBody() {
        override fun contentType() = mimeType.toMediaTypeOrNull()
        override fun contentLength() = length

        override fun writeTo(sink: BufferedSink) {
            openStream().source().use { source ->
                var totalWritten = 0L
                val buffer = okio.Buffer()
                var read: Long
                while (source.read(buffer, 64 * 1024).also { read = it } != -1L) {
                    sink.write(buffer, read)
                    totalWritten += read
                    onProgress(totalWritten, length)
                }
            }
        }
    }
}
