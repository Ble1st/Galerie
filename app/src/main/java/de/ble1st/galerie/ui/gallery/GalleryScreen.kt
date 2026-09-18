package de.ble1st.galerie.ui.gallery

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil3.compose.AsyncImage
import de.ble1st.galerie.R
import de.ble1st.galerie.data.MediaItem
import de.ble1st.galerie.ui.rememberTrashLauncher
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(
    viewModel: GalleryViewModel,
    onOpenSettings: () -> Unit,
    onOpenRemote: () -> Unit,
    onOpenViewer: (MediaItem) -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val permissions = remember { MediaPermissions.requiredPermissions(Build.VERSION.SDK_INT) }
    var showShareSheet by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        viewModel.onPermissionState(MediaPermissions.stateFrom(Build.VERSION.SDK_INT, granted))
    }

    fun currentPermissionState(): MediaPermissionState {
        val granted = permissions.associateWith {
            ContextCompat.checkSelfPermission(context, it) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        return MediaPermissions.stateFrom(Build.VERSION.SDK_INT, granted)
    }

    LaunchedEffect(Unit) {
        val current = currentPermissionState()
        if (current == MediaPermissionState.DENIED) {
            launcher.launch(permissions)
        } else {
            viewModel.onPermissionState(current)
        }
    }

    // Rechte oder die Teilauswahl können außerhalb der App geändert worden sein (Systemeinstellungen);
    // das meldet kein ContentObserver. Der erste Resume wird vom LaunchedEffect oben abgedeckt.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (viewModel.uiState.value.permissionState != MediaPermissionState.UNKNOWN) {
            viewModel.onPermissionState(currentPermissionState())
        }
    }

    val trash = rememberTrashLauncher(onTrashed = viewModel::onSelectionTrashed)

    BackHandler(enabled = state.selection.isNotEmpty()) { viewModel.clearSelection() }

    if (showShareSheet && state.selectedItems.isNotEmpty()) {
        ShareBottomSheet(items = state.selectedItems, onDismiss = { showShareSheet = false })
    }

    Scaffold(
        topBar = {
            if (state.selection.isNotEmpty()) {
                TopAppBar(
                    title = { Text("${state.selection.size} ausgewählt") },
                    navigationIcon = {
                        IconButton(onClick = viewModel::clearSelection) {
                            Icon(Icons.Filled.Close, contentDescription = "Auswahl beenden")
                        }
                    },
                    actions = {
                        IconButton(onClick = { showShareSheet = true }) {
                            Icon(Icons.Filled.Share, contentDescription = "Teilen")
                        }
                        if (trash != null) {
                            IconButton(onClick = { trash(state.selectedItems.map { it.uri }) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "In den Papierkorb")
                            }
                        }
                        IconButton(onClick = viewModel::uploadSelection, enabled = state.webdavConfigured) {
                            Icon(Icons.Filled.CloudUpload, contentDescription = "Hochladen")
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text(stringResource(R.string.app_name)) },
                    actions = {
                        IconButton(onClick = onOpenRemote) {
                            Icon(Icons.Filled.Cloud, contentDescription = "Cloud-Ansicht")
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Filled.Settings, contentDescription = "Einstellungen")
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            if (state.selection.isEmpty() && state.items.isNotEmpty() && state.webdavConfigured) {
                FloatingActionButton(onClick = viewModel::uploadAll) {
                    Icon(Icons.Filled.CloudUpload, contentDescription = "Alle hochladen")
                }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            state.uploadProgress?.let { (done, total) ->
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("Lade hoch: $done / $total", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(
                        progress = { if (total > 0) done.toFloat() / total else 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            when (state.permissionState) {
                MediaPermissionState.UNKNOWN -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                MediaPermissionState.DENIED -> PermissionGate { launcher.launch(permissions) }
                MediaPermissionState.PARTIAL, MediaPermissionState.FULL -> {
                    if (state.permissionState == MediaPermissionState.PARTIAL) {
                        PartialAccessBanner { launcher.launch(permissions) }
                    }
                    
                    Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        FilterChip(
                            selected = state.showOnlyVideos,
                            onClick = viewModel::toggleOnlyVideos,
                            label = { Text("Nur Videos") }
                        )
                        Spacer(Modifier.width(8.dp))
                        FilterChip(
                            selected = state.showNotBackedUp,
                            onClick = viewModel::toggleNotBackedUp,
                            label = { Text("Nicht hochgeladen") }
                        )
                    }

                    MediaGrid(
                        items = state.filteredItems,
                        selection = state.selection,
                        uploadedKeys = state.uploadedKeys,
                        onToggleSelect = viewModel::toggleSelection,
                        onOpen = onOpenViewer,
                        hasSelection = state.selection.isNotEmpty(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionGate(onRequestAccess: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Zugriff auf Fotos und Videos nötig", style = MaterialTheme.typography.titleMedium)
        Text(
            "Ohne diese Berechtigung kann die Galerie keine Medien anzeigen.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
        )
        androidx.compose.material3.Button(onClick = onRequestAccess) { Text("Zugriff erlauben") }
    }
}

@Composable
private fun PartialAccessBanner(onSelectMore: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(16.dp),
    ) {
        Text(
            "Nur ausgewählte Fotos sichtbar",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        androidx.compose.material3.TextButton(onClick = onSelectMore) { Text("Mehr auswählen") }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MediaGrid(
    items: List<MediaItem>,
    selection: Set<Long>,
    uploadedKeys: Set<String>,
    onToggleSelect: (Long) -> Unit,
    onOpen: (MediaItem) -> Unit,
    hasSelection: Boolean,
) {
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Keine Fotos oder Videos gefunden.") }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 96.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(items, key = { it.id }) { item ->
            val isSelected = item.id in selection
            val isUploaded = item.dedupeKey in uploadedKeys
            Box(
                modifier = Modifier
                    .aspectRatio(1f)
                    .padding(1.dp)
                    .combinedClickable(
                        onClick = { if (hasSelection) onToggleSelect(item.id) else onOpen(item) },
                        onLongClick = { onToggleSelect(item.id) },
                    ),
            ) {
                AsyncImage(
                    model = item.uri,
                    contentDescription = item.displayName,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (item.isVideo) {
                    Icon(
                        Icons.Filled.PlayCircle,
                        contentDescription = "Video",
                        tint = Color.White,
                        modifier = Modifier.align(Alignment.Center).size(28.dp),
                    )
                }
                if (isUploaded) {
                    Icon(
                        Icons.Filled.CloudDone,
                        contentDescription = "Hochgeladen",
                        tint = Color.White,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).size(18.dp),
                    )
                }
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    )
                }
            }
        }
    }
}
