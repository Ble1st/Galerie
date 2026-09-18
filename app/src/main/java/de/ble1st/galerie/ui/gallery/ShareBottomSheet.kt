package de.ble1st.galerie.ui.gallery

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import de.ble1st.galerie.data.LocationStripper
import de.ble1st.galerie.data.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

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

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(16.dp).fillMaxWidth()) {
            Text("Share ${if (items.size == 1) "1 item" else "${items.size} items"}", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = stripLocation, onCheckedChange = { stripLocation = it })
                Text("Strip GPS/Location before sharing")
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    isSharing = true
                    coroutineScope.launch(Dispatchers.IO) {
                        val uris = items.map { item ->
                            if (stripLocation) {
                                val outcome = LocationStripper.stripToTempFile(
                                    context,
                                    item.uri,
                                    item.mimeType,
                                    context.cacheDir
                                )
                                if (outcome is LocationStripper.StripOutcome.Stripped) {
                                    FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        outcome.file
                                    )
                                } else {
                                    item.uri
                                }
                            } else {
                                item.uri
                            }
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
                        context.startActivity(Intent.createChooser(intent, "Share"))
                        isSharing = false
                        onDismiss()
                    }
                },
                enabled = !isSharing,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isSharing) "Preparing..." else "Share")
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}
