package de.ble1st.galerie.ui.gallery

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import de.ble1st.galerie.R
import de.ble1st.galerie.data.LocationStripper
import de.ble1st.galerie.data.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/** Unterverzeichnis im Cache, das der FileProvider freigibt (res/xml/file_paths.xml) – bewusst
 * nicht der ganze Cache, in dem auch Coils Bild-Cache und andere Zwischendateien liegen. */
private const val SHARE_DIR = "shared"

/** Geteilte Kopien bleiben so lange liegen, dass die Ziel-App sie sicher gelesen hat. */
private val SHARE_MAX_AGE_MILLIS = TimeUnit.HOURS.toMillis(24)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareBottomSheet(
    items: List<MediaItem>,
    onDismiss: () -> Unit
) {
    var stripLocation by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isSharing by remember { mutableStateOf(false) }
    val chooserTitle = stringResource(R.string.action_share)
    val stripFailedMessage = stringResource(R.string.share_strip_failed)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(16.dp).fillMaxWidth()) {
            Text(
                pluralStringResource(R.plurals.share_title, items.size, items.size),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(16.dp))
            // Ganze Zeile als ein umschaltbares Element – größere Trefferfläche, und TalkBack liest
            // Kästchen und Beschriftung zusammen vor.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = stripLocation, role = Role.Checkbox, onValueChange = { stripLocation = it }),
            ) {
                Checkbox(checked = stripLocation, onCheckedChange = null)
                Text(stringResource(R.string.share_strip_location), modifier = Modifier.padding(start = 8.dp))
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    isSharing = true
                    coroutineScope.launch {
                        val uris = withContext(Dispatchers.IO) { prepareShareUris(context, items, stripLocation) }
                        // UI-Zustand und startActivity gehören auf den Main-Thread.
                        isSharing = false
                        if (uris == null) {
                            Toast.makeText(context, stripFailedMessage, Toast.LENGTH_LONG).show()
                            return@launch
                        }
                        val intent = Intent().apply {
                            action = if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE
                            if (uris.size == 1) {
                                putExtra(Intent.EXTRA_STREAM, uris.first())
                                type = items.first().mimeType
                            } else {
                                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                                type = "*/*"
                            }
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, chooserTitle))
                        onDismiss()
                    }
                },
                enabled = !isSharing,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(if (isSharing) R.string.share_preparing else R.string.action_share))
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

/**
 * Liefert die zu teilenden URIs, oder `null`, wenn bei aktivierter Standortentfernung ein Bild
 * nicht bereinigt werden konnte. Früher wurde in diesem Fall stillschweigend das ORIGINAL mit
 * GPS-Daten geteilt – genau das, was der Nutzer mit dem Häkchen ausschließen wollte. Videos
 * ([LocationStripper.StripOutcome.NotApplicable]) gehen unverändert raus; deren Container-
 * Metadaten kann der Stripper nicht bearbeiten.
 */
private fun prepareShareUris(context: Context, items: List<MediaItem>, stripLocation: Boolean): List<Uri>? {
    if (!stripLocation) return items.map { it.uri }
    val shareDir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
    cleanupOldShares(shareDir)
    val prepared = mutableListOf<File>()
    val uris = mutableListOf<Uri>()
    for (item in items) {
        when (val outcome = LocationStripper.stripToTempFile(context, item.uri, item.mimeType, shareDir)) {
            is LocationStripper.StripOutcome.Stripped -> {
                val named = namedCopy(shareDir, outcome.file, item.displayName)
                prepared += named
                uris += FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", named)
            }
            LocationStripper.StripOutcome.NotApplicable -> uris += item.uri
            LocationStripper.StripOutcome.Failed -> {
                prepared.forEach { it.parentFile?.deleteRecursively() }
                return null
            }
        }
    }
    return uris
}

/** Benennt die bereinigte Kopie nach dem Originalnamen (die Ziel-App zeigt sonst „upload-strip-….tmp“
 * an und erkennt ggf. den Dateityp nicht). Eigener Unterordner je Datei, damit gleiche Namen sich
 * nicht überschreiben; nur der letzte Pfadteil des Anzeigenamens zählt. */
private fun namedCopy(shareDir: File, stripped: File, displayName: String): File {
    val safeName = File(displayName).name.ifBlank { stripped.name }
    val dir = File(shareDir, System.nanoTime().toString()).apply { mkdirs() }
    val target = File(dir, safeName)
    return if (stripped.renameTo(target)) target else stripped
}

private fun cleanupOldShares(shareDir: File) {
    val cutoff = System.currentTimeMillis() - SHARE_MAX_AGE_MILLIS
    shareDir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.deleteRecursively() }
}
