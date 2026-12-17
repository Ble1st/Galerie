package de.ble1st.galerie.ui.viewer

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import de.ble1st.galerie.R
import de.ble1st.galerie.data.MediaItem
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ergebnis des EXIF-Lesens: entweder Label/Wert-Zeilen oder ein einzelner Hinweistext. */
private sealed interface ExifState {
    data object Loading : ExifState
    data class Message(val text: String) : ExifState
    data class Rows(val rows: List<Pair<String, String>>) : ExifState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExifBottomSheet(item: MediaItem, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var exif by remember { mutableStateOf<ExifState>(ExifState.Loading) }

    LaunchedEffect(item.uri) {
        exif = withContext(Dispatchers.IO) { readExif(context, item) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(stringResource(R.string.exif_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            ExifContent(exif)
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun ExifContent(state: ExifState) {
    when (state) {
        ExifState.Loading -> Text(stringResource(R.string.exif_loading), style = MaterialTheme.typography.bodyMedium)
        is ExifState.Message -> Text(state.text, style = MaterialTheme.typography.bodyMedium)
        is ExifState.Rows -> state.rows.forEach { (label, value) ->
            // Label und Wert als eine TalkBack-Einheit („Kamera, Pixel 9“).
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics(mergeDescendants = true) {}) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(140.dp),
                )
                Text(value, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun readExif(context: Context, item: MediaItem): ExifState = try {
    if (!item.mimeType.startsWith("image/")) {
        ExifState.Message(context.getString(R.string.exif_not_applicable))
    } else {
        context.contentResolver.openInputStream(item.uri)?.use { stream ->
            val exif = ExifInterface(stream)
            val unknown = context.getString(R.string.exif_unknown)
            fun tag(name: String) = exif.getAttribute(name)?.takeIf { it.isNotBlank() }
            val camera = listOfNotNull(tag(ExifInterface.TAG_MAKE), tag(ExifInterface.TAG_MODEL))
                .joinToString(" ").ifBlank { unknown }
            val width = tag(ExifInterface.TAG_IMAGE_WIDTH)
            val length = tag(ExifInterface.TAG_IMAGE_LENGTH)
            ExifState.Rows(
                listOf(
                    context.getString(R.string.exif_date) to (tag(ExifInterface.TAG_DATETIME) ?: unknown),
                    context.getString(R.string.exif_camera) to camera,
                    context.getString(R.string.exif_resolution) to
                        if (width != null && length != null) "$width × $length" else unknown,
                    context.getString(R.string.exif_focal_length) to (tag(ExifInterface.TAG_FOCAL_LENGTH)?.let { "$it mm" } ?: unknown),
                    context.getString(R.string.exif_iso) to (tag(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY) ?: unknown),
                    context.getString(R.string.exif_aperture) to (tag(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" } ?: unknown),
                    context.getString(R.string.exif_exposure) to (tag(ExifInterface.TAG_EXPOSURE_TIME)?.let { "$it s" } ?: unknown),
                )
            )
        } ?: ExifState.Message(context.getString(R.string.exif_unreadable))
    }
} catch (e: IOException) {
    ExifState.Message(context.getString(R.string.exif_error, e.message ?: e.javaClass.simpleName))
} catch (e: IllegalArgumentException) {
    ExifState.Message(context.getString(R.string.exif_error, e.message ?: e.javaClass.simpleName))
}

@Preview(showBackground = true)
@Composable
private fun ExifContentPreview() {
    de.ble1st.galerie.ui.theme.GalerieTheme {
        Column(Modifier.padding(16.dp)) {
            ExifContent(ExifState.Rows(listOf("Kamera" to "Pixel 9", "Blende" to "f/1.8", "ISO" to "100")))
        }
    }
}
