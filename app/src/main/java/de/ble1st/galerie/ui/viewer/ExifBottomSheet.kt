package de.ble1st.galerie.ui.viewer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import de.ble1st.galerie.data.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExifBottomSheet(item: MediaItem, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var exifInfo by remember { mutableStateOf("Loading...") }

    LaunchedEffect(item.uri) {
        exifInfo = withContext(Dispatchers.IO) {
            try {
                if (!item.mimeType.startsWith("image/")) {
                    "No EXIF data for videos or non-image files."
                } else {
                    context.contentResolver.openInputStream(item.uri)?.use { stream ->
                        val exif = ExifInterface(stream)
                        val make = exif.getAttribute(ExifInterface.TAG_MAKE) ?: "Unknown Make"
                        val model = exif.getAttribute(ExifInterface.TAG_MODEL) ?: "Unknown Model"
                        val dateTime = exif.getAttribute(ExifInterface.TAG_DATETIME) ?: "Unknown Date"
                        val width = exif.getAttribute(ExifInterface.TAG_IMAGE_WIDTH) ?: "?"
                        val length = exif.getAttribute(ExifInterface.TAG_IMAGE_LENGTH) ?: "?"
                        val focal = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH) ?: "?"
                        val iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY) ?: "?"
                        val aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER) ?: "?"
                        val time = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME) ?: "?"

                        """
                            Date: $dateTime
                            Camera: $make $model
                            Resolution: $width x $length
                            Focal Length: $focal mm
                            ISO: $iso
                            Aperture: f/$aperture
                            Exposure Time: $time s
                        """.trimIndent()
                    } ?: "Could not read file."
                }
            } catch (e: Exception) {
                "Error reading EXIF data: ${e.message}"
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text("EXIF Metadata", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            Text(exifInfo, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(32.dp))
        }
    }
}
