package de.ble1st.galerie.ui.viewer

import android.widget.MediaController
import androidx.compose.material.icons.filled.Share
import de.ble1st.galerie.ui.gallery.ShareBottomSheet
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures

import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import de.ble1st.galerie.R
import de.ble1st.galerie.GalerieApp
import de.ble1st.galerie.data.MediaItem
import de.ble1st.galerie.ui.gallery.GalleryViewModel
import de.ble1st.galerie.ui.rememberTrashLauncher

/**
 * Einstieg des Betrachters. Lädt die Liste bei Bedarf selbst (z. B. nach einem Prozess-Tod, wenn
 * die Galerie-Ansicht nie angezeigt wurde) und fällt auf das einzelne Element per MediaStore-ID
 * zurück, falls es nicht in der Liste steht.
 */
@Composable
fun MediaViewerRoute(
    galleryViewModel: GalleryViewModel,
    startId: Long,
    onBack: () -> Unit,
    onEdit: (MediaItem) -> Unit,
) {
    val state by galleryViewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { galleryViewModel.ensureLoaded() }

    // Die zuletzt angezeigte ID überlebt Konfigurationswechsel und Prozess-Tod.
    var currentId by rememberSaveable { mutableStateOf(startId) }
    // null = noch nicht entschieden, true = Blättern in der Liste, false = Einzelelement.
    var pagerMode by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var singleItem by remember { mutableStateOf<MediaItem?>(null) }
    var singleLookupDone by remember { mutableStateOf(false) }

    if (state.loaded && pagerMode == null) {
        pagerMode = state.items.any { it.id == currentId }
    }

    val app = LocalContext.current.applicationContext as GalerieApp
    LaunchedEffect(pagerMode) {
        if (pagerMode == false && !singleLookupDone) {
            singleItem = app.mediaRepository.loadById(currentId)
            singleLookupDone = true
        }
    }

    val trash = rememberTrashLauncher(onTrashed = {
        galleryViewModel.loadMedia()
        if (pagerMode == false) onBack()
    })

    when (pagerMode) {
        null -> CenteredMessage(onBack) { CircularProgressIndicator() }
        true -> {
            if (state.items.isEmpty()) {
                LaunchedEffect(Unit) { onBack() }
                return
            }
            MediaViewerScreen(
                items = state.items,
                currentId = currentId,
                onCurrentIdChange = { currentId = it },
                onBack = onBack,
                onEdit = onEdit,
                onTrash = trash?.let { launch -> { item: MediaItem -> launch(listOf(item.uri)) } },
            )
        }
        false -> {
            val item = singleItem
            when {
                item != null -> MediaViewerScreen(
                    items = listOf(item),
                    currentId = item.id,
                    onCurrentIdChange = {},
                    onBack = onBack,
                    onEdit = onEdit,
                    onTrash = trash?.let { launch -> { i: MediaItem -> launch(listOf(i.uri)) } },
                )
                singleLookupDone -> CenteredMessage(onBack) { Text(stringResource(R.string.viewer_item_missing), color = Color.White) }
                else -> CenteredMessage(onBack) { CircularProgressIndicator() }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CenteredMessage(onBack: () -> Unit, content: @Composable () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black, navigationIconContentColor = Color.White),
            )
        },
        containerColor = Color.Black,
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaViewerScreen(
    items: List<MediaItem>,
    currentId: Long,
    onCurrentIdChange: (Long) -> Unit,
    onBack: () -> Unit,
    onEdit: (MediaItem) -> Unit = {},
    onTrash: ((MediaItem) -> Unit)? = null,
) {
    val initialIndex = remember { items.indexOfFirst { it.id == currentId }.coerceAtLeast(0) }
    val pagerState = rememberPagerState(initialPage = initialIndex) { items.size }
    val latestCurrentId by rememberUpdatedState(currentId)
    var showShareSheet by remember { mutableStateOf(false) }
    var showExifSheet by remember { mutableStateOf(false) }

    // Ändert sich die Liste (neues Foto, gelöschtes Element), bleibt das angezeigte Element stehen.
    // Ist es verschwunden, zeigt der Pager an derselben Position das nächste Element.
    LaunchedEffect(items) {
        val index = items.indexOfFirst { it.id == latestCurrentId }
        if (index >= 0) {
            if (index != pagerState.currentPage) pagerState.scrollToPage(index)
        } else {
            items.getOrNull(pagerState.currentPage.coerceAtMost(items.lastIndex))?.let { onCurrentIdChange(it.id) }
        }
    }
    LaunchedEffect(pagerState.settledPage) {
        items.getOrNull(pagerState.settledPage)?.let { if (it.id != latestCurrentId) onCurrentIdChange(it.id) }
    }

    val current = items.getOrNull(pagerState.currentPage)

    if (showShareSheet && current != null) {
        ShareBottomSheet(items = listOf(current), onDismiss = { showShareSheet = false })
    }
    if (showExifSheet && current != null) {
        ExifBottomSheet(item = current, onDismiss = { showExifSheet = false })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(current?.displayName.orEmpty(), maxLines = 1) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back)) } },
                actions = {
                    if (current != null) {
                        IconButton(onClick = { showShareSheet = true }) { Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.action_share)) }
                    }
                    if (current != null && !current.isVideo) {
                        IconButton(onClick = { onEdit(current) }) { Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit)) }
                    }
                    if (current != null && onTrash != null) {
                        IconButton(onClick = { onTrash(current) }) { Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_trash)) }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.6f),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
            )
        },
        containerColor = Color.Black,
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            key = { items[it].id },
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) { page ->
            val item = items[page]
            if (item.isVideo) {
                VideoPage(
                    item = item,
                    isActive = page == pagerState.settledPage,
                    onSwipeDown = onBack,
                    onSwipeUp = { showExifSheet = true }
                )
            } else {
                ZoomableImagePage(
                    item = item,
                    onSwipeDown = onBack,
                    onSwipeUp = { showExifSheet = true }
                )
            }
        }
    }
}


@Composable
private fun ZoomableImagePage(item: MediaItem, onSwipeDown: () -> Unit, onSwipeUp: () -> Unit) {
    var scale by remember(item.id) { mutableStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }
    var swipeOffsetY by remember(item.id) { mutableStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(item.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, 8f)
                    scale = newScale
                    if (scale == 1f) {
                        swipeOffsetY += pan.y
                    } else {
                        offset += pan
                        swipeOffsetY = 0f
                    }
                }
            }
            .pointerInput(item.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                    } while (event.changes.any { it.pressed })
                    if (swipeOffsetY > 300f) {
                        onSwipeDown()
                    } else if (swipeOffsetY < -300f) {
                        onSwipeUp()
                    }
                    swipeOffsetY = 0f
                }
            }
            .pointerInput(item.id) {
                detectTapGestures(onDoubleTap = { scale = 1f; offset = Offset.Zero })
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = item.uri,
            contentDescription = item.displayName,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = if (scale == 1f) swipeOffsetY else offset.y
                ),
        )
    }
}


/** Spielt nur ab, solange die Seite die sichtbare Pager-Seite ist; vorgeladene Nachbarseiten
 * und die App im Hintergrund bleiben pausiert. */
@Composable
private fun VideoPage(item: MediaItem, isActive: Boolean, onSwipeDown: () -> Unit, onSwipeUp: () -> Unit) {
    val videoViewHolder = remember(item.id) { arrayOfNulls<VideoView>(1) }
    val active by rememberUpdatedState(isActive)
    var prepared by remember(item.id) { mutableStateOf(false) }
    var swipeOffsetY by remember(item.id) { mutableStateOf(0f) }

    DisposableEffect(item.id) {
        onDispose { videoViewHolder[0]?.stopPlayback() }
    }
    LaunchedEffect(isActive, prepared) {
        val view = videoViewHolder[0] ?: return@LaunchedEffect
        if (!prepared) return@LaunchedEffect
        if (isActive) view.start() else if (view.isPlaying) view.pause()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        videoViewHolder[0]?.let { if (it.isPlaying) it.pause() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(item.id) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (swipeOffsetY > 300f) onSwipeDown()
                        else if (swipeOffsetY < -300f) onSwipeUp()
                        swipeOffsetY = 0f
                    }
                ) { _, dragAmount ->
                    swipeOffsetY += dragAmount
                }
            }
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize().graphicsLayer(translationY = swipeOffsetY),
            factory = { context ->
                VideoView(context).apply {
                    videoViewHolder[0] = this
                    val controller = MediaController(context)
                    controller.setAnchorView(this)
                    setMediaController(controller)
                    setVideoURI(item.uri)
                    setOnPreparedListener { player ->
                        player.isLooping = false
                        prepared = true
                        if (active) start()
                    }
                }
            },
        )
    }
}
