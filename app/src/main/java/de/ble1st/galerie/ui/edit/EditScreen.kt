package de.ble1st.galerie.ui.edit

import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.ble1st.galerie.R
import android.graphics.Bitmap
import android.graphics.Matrix
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private enum class DragHandle { TOP_LEFT, BOTTOM_RIGHT, NONE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(viewModel: EditViewModel, itemId: Long, onBack: () -> Unit) {
    LaunchedEffect(itemId) { viewModel.load(itemId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val downscaledMessage = stringResource(R.string.edit_saved_downscaled, state.savedSampleSize)

    LaunchedEffect(state.saved) {
        if (state.saved) {
            if (state.savedSampleSize > 1) {
                Toast.makeText(
                    context,
                    downscaledMessage,
                    Toast.LENGTH_LONG,
                ).show()
            }
            viewModel.consumeSaved()
            onBack()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.edit_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back)) } },
                actions = {
                    IconButton(onClick = viewModel::rotateLeft) { Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = stringResource(R.string.edit_rotate_left)) }
                    IconButton(onClick = viewModel::rotateRight) { Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = stringResource(R.string.edit_rotate_right)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
            )
        },
        bottomBar = {
            Column(modifier = Modifier.background(Color.Black).navigationBarsPadding()) {
                state.error?.let {
                    Text(it, color = Color.Red, modifier = Modifier.background(Color.Black).fillMaxWidth().padding(8.dp))
                }
                if (!state.supported) {
                    Text(
                        stringResource(R.string.edit_requires_q),
                        color = Color.White,
                        modifier = Modifier.background(Color.Black).fillMaxWidth().padding(8.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().background(Color.Black).padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = viewModel::resetCrop) { Text(stringResource(R.string.edit_reset_crop), color = Color.White) }
                    TextButton(onClick = viewModel::saveAsCopy, enabled = !state.saving && state.supported && !state.loading) {
                        Text(stringResource(if (state.saving) R.string.edit_saving else R.string.edit_save_copy))
                    }
                }
            }
        },
        containerColor = Color.Black,
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
            when {
                state.loading -> CircularProgressIndicator()
                state.bitmap == null -> Text(state.error ?: stringResource(R.string.edit_load_failed), color = Color.White)
                else -> CropCanvas(
                    bitmap = state.bitmap!!,
                    rotationDegrees = state.rotationDegrees,
                    cropLeft = state.cropLeft,
                    cropTop = state.cropTop,
                    cropRight = state.cropRight,
                    cropBottom = state.cropBottom,
                    onCropChange = viewModel::updateCrop,
                )
            }
        }
    }
}

@Composable
private fun CropCanvas(
    bitmap: Bitmap,
    rotationDegrees: Int,
    cropLeft: Float,
    cropTop: Float,
    cropRight: Float,
    cropBottom: Float,
    onCropChange: (Float, Float, Float, Float) -> Unit,
) {
    val rotatedBitmap: Bitmap = remember(bitmap, rotationDegrees) {
        if (rotationDegrees == 0) {
            bitmap
        } else {
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }
    }
    // Jede Drehung erzeugt oben eine komplette neue Bitmap-Kopie. Ohne explizites Recyceln würde
    // schnelles mehrfaches Drehen mehrere volle Kopien gleichzeitig im Speicher halten, bis der
    // Garbage Collector irgendwann aufräumt. DisposableEffect feuert onDispose bereits, wenn der
    // Key (hier: die zuletzt erzeugte Bitmap) wechselt – nicht erst beim Verlassen des Bildschirms.
    // Die Basis-Bitmap (rotationDegrees == 0, identisch mit dem Originalbitmap aus dem ViewModel)
    // wird dabei nie recycelt, nur echte Rotationskopien.
    DisposableEffect(rotatedBitmap) {
        onDispose {
            if (rotatedBitmap !== bitmap) rotatedBitmap.recycle()
        }
    }
    val imageBitmap: ImageBitmap = remember(rotatedBitmap) { rotatedBitmap.asImageBitmap() }
    var activeHandle by remember { mutableStateOf(DragHandle.NONE) }
    // pointerInput() startet detectDragGestures() nur neu, wenn sich einer der Keys ändert – die
    // Zuschnitt-Werte gehören NICHT zu den Keys (sonst würde jede Änderung während des Ziehens
    // die laufende Geste abbrechen). Ohne rememberUpdatedState würde die Geste dauerhaft die
    // Werte vom ERSTEN Aufruf sehen, jede zweite Ziehbewegung also mit veralteten Koordinaten
    // rechnen.
    val currentCropLeft = rememberUpdatedState(cropLeft)
    val currentCropTop = rememberUpdatedState(cropTop)
    val currentCropRight = rememberUpdatedState(cropRight)
    val currentCropBottom = rememberUpdatedState(cropBottom)
    val currentOnCropChange = rememberUpdatedState(onCropChange)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val boxWidthPx = constraints.maxWidth.toFloat()
        val boxHeightPx = constraints.maxHeight.toFloat()
        val imageAspect = imageBitmap.width.toFloat() / imageBitmap.height.toFloat()
        val boxAspect = boxWidthPx / boxHeightPx
        val displayWidth: Float
        val displayHeight: Float
        if (imageAspect > boxAspect) {
            displayWidth = boxWidthPx
            displayHeight = boxWidthPx / imageAspect
        } else {
            displayHeight = boxHeightPx
            displayWidth = boxHeightPx * imageAspect
        }
        val offsetX = (boxWidthPx - displayWidth) / 2f
        val offsetY = (boxHeightPx - displayHeight) / 2f

        Box(modifier = Modifier.fillMaxSize()) {
            Image(
                bitmap = imageBitmap,
                contentDescription = stringResource(R.string.edit_image_description),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(displayWidth, displayHeight, offsetX, offsetY) {
                        val handleTouchRadius = 56f
                        detectDragGestures(
                            onDragStart = { pos ->
                                val left = offsetX + currentCropLeft.value * displayWidth
                                val top = offsetY + currentCropTop.value * displayHeight
                                val right = offsetX + currentCropRight.value * displayWidth
                                val bottom = offsetY + currentCropBottom.value * displayHeight
                                activeHandle = when {
                                    (pos - Offset(left, top)).getDistance() < handleTouchRadius -> DragHandle.TOP_LEFT
                                    (pos - Offset(right, bottom)).getDistance() < handleTouchRadius -> DragHandle.BOTTOM_RIGHT
                                    else -> DragHandle.NONE
                                }
                            },
                            onDragEnd = { activeHandle = DragHandle.NONE },
                            onDragCancel = { activeHandle = DragHandle.NONE },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                if (activeHandle == DragHandle.NONE) return@detectDragGestures
                                val dxFrac = dragAmount.x / displayWidth
                                val dyFrac = dragAmount.y / displayHeight
                                val left = currentCropLeft.value
                                val top = currentCropTop.value
                                val right = currentCropRight.value
                                val bottom = currentCropBottom.value
                                when (activeHandle) {
                                    DragHandle.TOP_LEFT -> currentOnCropChange.value(
                                        (left + dxFrac).coerceIn(0f, right - MIN_CROP_FRACTION),
                                        (top + dyFrac).coerceIn(0f, bottom - MIN_CROP_FRACTION),
                                        right,
                                        bottom,
                                    )
                                    DragHandle.BOTTOM_RIGHT -> currentOnCropChange.value(
                                        left,
                                        top,
                                        (right + dxFrac).coerceIn(left + MIN_CROP_FRACTION, 1f),
                                        (bottom + dyFrac).coerceIn(top + MIN_CROP_FRACTION, 1f),
                                    )
                                    DragHandle.NONE -> {}
                                }
                            },
                        )
                    },
            ) {
                val left = offsetX + cropLeft * displayWidth
                val top = offsetY + cropTop * displayHeight
                val right = offsetX + cropRight * displayWidth
                val bottom = offsetY + cropBottom * displayHeight
                val dim = Color.Black.copy(alpha = 0.55f)

                drawRect(color = dim, topLeft = Offset(0f, 0f), size = Size(size.width, top))
                drawRect(color = dim, topLeft = Offset(0f, bottom), size = Size(size.width, size.height - bottom))
                drawRect(color = dim, topLeft = Offset(0f, top), size = Size(left, bottom - top))
                drawRect(color = dim, topLeft = Offset(right, top), size = Size(size.width - right, bottom - top))

                drawRect(
                    color = Color.White,
                    topLeft = Offset(left, top),
                    size = Size(right - left, bottom - top),
                    style = Stroke(width = 3f),
                )
                drawCircle(color = Color.White, radius = 18f, center = Offset(left, top))
                drawCircle(color = Color.White, radius = 18f, center = Offset(right, bottom))
            }
        }
    }
}

private const val MIN_CROP_FRACTION = 0.1f
