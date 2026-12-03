package com.example.feature.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.media.MediaScannerConnection
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.core.storage.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class EditorTab { TRANSFORM, ADJUST, FILTERS, MARKUP }
enum class CropAspect(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    SQUARE("1:1", 1f),
    FOUR_THREE("4:3", 4f / 3f),
    SIXTEEN_NINE("16:9", 16f / 9f),
    THREE_FOUR("3:4", 3f / 4f)
}

enum class PhotoFilter(val label: String) {
    NONE("Original"),
    VIVID("Vivid"),
    MONO("Mono"),
    WARM("Warm Film"),
    COOL("Cool Slate"),
    DRAMATIC("Dramatic"),
    FADE("Soft Fade")
}

data class DrawStroke(
    val points: List<Pair<Float, Float>>, // normalized 0..1 coordinates
    val colorArgb: Int,
    val widthPx: Float
)

data class TextOverlaySpec(
    val text: String,
    val xNorm: Float,
    val yNorm: Float,
    val colorArgb: Int
)

data class EditState(
    val rotationDeg: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val cropAspect: CropAspect = CropAspect.ORIGINAL,
    val brightness: Float = 0f,      // -100..100
    val contrast: Float = 1f,        // 0.5..1.8
    val exposure: Float = 0f,        // -1..1
    val saturation: Float = 1f,      // 0..2
    val temperature: Float = 0f,     // -50..50
    val sharpness: Float = 0f,       // 0..1
    val highlights: Float = 0f,      // -50..50
    val shadows: Float = 0f,         // -50..50
    val blurRadius: Float = 0f,      // 0..15
    val filter: PhotoFilter = PhotoFilter.NONE,
    val strokes: List<DrawStroke> = emptyList(),
    val textOverlays: List<TextOverlaySpec> = emptyList()
)

@Composable
fun PhotoEditorScreen(
    mediaItem: MediaItem,
    onClose: () -> Unit,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var activeTab by remember { mutableStateOf(EditorTab.ADJUST) }
    var currentEdit by remember { mutableStateOf(EditState()) }
    val undoStack = remember { mutableStateListOf<EditState>() }
    val redoStack = remember { mutableStateListOf<EditState>() }
    var isSaving by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showReplaceConfirm by remember { mutableStateOf(false) }
    var showTextDialog by remember { mutableStateOf(false) }
    var selectedMarkupColor by remember { mutableStateOf(Color(0xFF38BDF8)) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var activeStrokePoints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }

    BackHandler { onClose() }

    fun pushEdit(next: EditState) {
        undoStack.add(currentEdit)
        redoStack.clear()
        currentEdit = next
    }

    LaunchedEffect(mediaItem.uri) {
        sourceBitmap = withContext(Dispatchers.IO) {
            loadSampledBitmap(context, mediaItem, 1800)
        }
    }

    LaunchedEffect(sourceBitmap, currentEdit) {
        val base = sourceBitmap ?: return@LaunchedEffect
        renderedBitmap = withContext(Dispatchers.Default) {
            renderEditedBitmap(base, currentEdit)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0D12))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text("Photo Editor", style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.weight(1f))
            IconButton(
                onClick = {
                    if (undoStack.isNotEmpty()) {
                        redoStack.add(currentEdit)
                        currentEdit = undoStack.removeAt(undoStack.lastIndex)
                    }
                },
                enabled = undoStack.isNotEmpty()
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo",
                    tint = if (undoStack.isNotEmpty()) Color.White else Color.Gray
                )
            }
            IconButton(
                onClick = {
                    if (redoStack.isNotEmpty()) {
                        undoStack.add(currentEdit)
                        currentEdit = redoStack.removeAt(redoStack.lastIndex)
                    }
                },
                enabled = redoStack.isNotEmpty()
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "Redo",
                    tint = if (redoStack.isNotEmpty()) Color.White else Color.Gray
                )
            }
            Button(
                onClick = { showSaveDialog = true },
                enabled = renderedBitmap != null && !isSaving,
                modifier = Modifier.padding(start = 4.dp)
            ) {
                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save")
            }
        }

        // Preview Canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = renderedBitmap
            if (bmp == null) {
                CircularProgressIndicator(color = Color.White)
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { canvasSize = it }
                        .then(
                            if (activeTab == EditorTab.MARKUP) {
                                Modifier.pointerInput(currentEdit, selectedMarkupColor) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            val nx = (offset.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            val ny = (offset.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            activeStrokePoints = listOf(nx to ny)
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val nx = (change.position.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            val ny = (change.position.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            activeStrokePoints = activeStrokePoints + (nx to ny)
                                        },
                                        onDragEnd = {
                                            if (activeStrokePoints.size > 1) {
                                                pushEdit(
                                                    currentEdit.copy(
                                                        strokes = currentEdit.strokes + DrawStroke(
                                                            points = activeStrokePoints,
                                                            colorArgb = selectedMarkupColor.toArgb(),
                                                            widthPx = 8f
                                                        )
                                                    )
                                                )
                                            }
                                            activeStrokePoints = emptyList()
                                        }
                                    )
                                }
                            } else Modifier
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Edited preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (activeStrokePoints.size > 1) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            for (i in 0 until activeStrokePoints.lastIndex) {
                                val p1 = activeStrokePoints[i]
                                val p2 = activeStrokePoints[i + 1]
                                drawLine(
                                    color = selectedMarkupColor,
                                    start = Offset(p1.first * size.width, p1.second * size.height),
                                    end = Offset(p2.first * size.width, p2.second * size.height),
                                    strokeWidth = 8f
                                )
                            }
                        }
                    }
                }
            }
        }

        // Control Panel
        Surface(
            color = Color(0xFF141923),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                when (activeTab) {
                    EditorTab.TRANSFORM -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            OutlinedButton(onClick = { pushEdit(currentEdit.copy(rotationDeg = (currentEdit.rotationDeg + 90) % 360)) }) {
                                Icon(Icons.Default.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Rotate 90°")
                            }
                            OutlinedButton(onClick = { pushEdit(currentEdit.copy(flipHorizontal = !currentEdit.flipHorizontal)) }) {
                                Icon(Icons.Default.Flip, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Flip H")
                            }
                            OutlinedButton(onClick = { pushEdit(currentEdit.copy(flipVertical = !currentEdit.flipVertical)) }) {
                                Text("Flip V")
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CropAspect.entries.forEach { aspect ->
                                val selected = currentEdit.cropAspect == aspect
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color(0xFF212938),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { pushEdit(currentEdit.copy(cropAspect = aspect)) }
                                ) {
                                    Text(
                                        text = aspect.label,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                    EditorTab.ADJUST -> {
                        val adjustOptions = listOf(
                            "Brightness" to Triple(currentEdit.brightness, -100f..100f) { v: Float -> currentEdit.copy(brightness = v) },
                            "Contrast" to Triple(currentEdit.contrast, 0.5f..1.8f) { v: Float -> currentEdit.copy(contrast = v) },
                            "Exposure" to Triple(currentEdit.exposure, -1f..1f) { v: Float -> currentEdit.copy(exposure = v) },
                            "Saturation" to Triple(currentEdit.saturation, 0f..2f) { v: Float -> currentEdit.copy(saturation = v) },
                            "Warmth" to Triple(currentEdit.temperature, -50f..50f) { v: Float -> currentEdit.copy(temperature = v) },
                            "Highlights" to Triple(currentEdit.highlights, -50f..50f) { v: Float -> currentEdit.copy(highlights = v) },
                            "Shadows" to Triple(currentEdit.shadows, -50f..50f) { v: Float -> currentEdit.copy(shadows = v) },
                            "Sharpness" to Triple(currentEdit.sharpness, 0f..1f) { v: Float -> currentEdit.copy(sharpness = v) },
                            "Blur" to Triple(currentEdit.blurRadius, 0f..15f) { v: Float -> currentEdit.copy(blurRadius = v) }
                        )
                        var selectedIdx by remember { mutableStateOf(0) }
                        val (label, spec) = adjustOptions[selectedIdx]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            adjustOptions.forEachIndexed { idx, pair ->
                                val active = idx == selectedIdx
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (active) MaterialTheme.colorScheme.primary else Color(0xFF212938),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { selectedIdx = idx }
                                ) {
                                    Text(
                                        text = pair.first,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(80.dp))
                            Slider(
                                value = spec.first,
                                onValueChange = { currentEdit = spec.third(it) },
                                onValueChangeFinished = { pushEdit(currentEdit) },
                                valueRange = spec.second,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    EditorTab.FILTERS -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PhotoFilter.entries.forEach { filter ->
                                val selected = currentEdit.filter == filter
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color(0xFF212938),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { pushEdit(currentEdit.copy(filter = filter)) }
                                ) {
                                    Text(
                                        text = filter.label,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                    EditorTab.MARKUP -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    Color(0xFF38BDF8),
                                    Color(0xFFF59E0B),
                                    Color(0xFFEF4444),
                                    Color(0xFF10B981),
                                    Color.White
                                ).forEach { color ->
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(color)
                                            .clickable { selectedMarkupColor = color }
                                    )
                                }
                            }
                            OutlinedButton(onClick = { showTextDialog = true }) {
                                Icon(Icons.Default.TextFields, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add Text")
                            }
                        }
                        Text(
                            text = "Draw directly on the image above with your finger.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    EditorTabButton(Icons.Default.Crop, "Transform", activeTab == EditorTab.TRANSFORM) { activeTab = EditorTab.TRANSFORM }
                    EditorTabButton(Icons.Default.Tune, "Adjust", activeTab == EditorTab.ADJUST) { activeTab = EditorTab.ADJUST }
                    EditorTabButton(Icons.Default.AutoAwesome, "Filters", activeTab == EditorTab.FILTERS) { activeTab = EditorTab.FILTERS }
                    EditorTabButton(Icons.Default.Brush, "Markup", activeTab == EditorTab.MARKUP) { activeTab = EditorTab.MARKUP }
                }
            }
        }
    }

    if (showTextDialog) {
        var textInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTextDialog = false },
            title = { Text("Add Text Overlay") },
            text = {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    label = { Text("Text") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (textInput.isNotBlank()) {
                            pushEdit(
                                currentEdit.copy(
                                    textOverlays = currentEdit.textOverlays + TextOverlaySpec(
                                        text = textInput.trim(),
                                        xNorm = 0.5f,
                                        yNorm = 0.5f,
                                        colorArgb = selectedMarkupColor.toArgb()
                                    )
                                )
                            )
                        }
                        showTextDialog = false
                    }
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showTextDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Save Edited Photo") },
            text = { Text("Choose how to save your changes. Saving as a copy preserves the original file untouched.") },
            confirmButton = {
                Button(onClick = {
                    showSaveDialog = false
                    isSaving = true
                    scope.launch {
                        val saved = saveEditedCopy(context, mediaItem, currentEdit)
                        isSaving = false
                        Toast.makeText(
                            context,
                            if (saved != null) "Saved copy: ${saved.name}" else "Save failed",
                            Toast.LENGTH_SHORT
                        ).show()
                        if (saved != null) onSaved()
                    }
                }) { Text("Save as Copy") }
            },
            dismissButton = {
                Row {
                    if (mediaItem.path.isNotBlank() && File(mediaItem.path).canWrite()) {
                        TextButton(onClick = {
                            showSaveDialog = false
                            showReplaceConfirm = true
                        }) { Text("Replace Original") }
                    }
                    TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") }
                }
            }
        )
    }

    if (showReplaceConfirm) {
        AlertDialog(
            onDismissRequest = { showReplaceConfirm = false },
            title = { Text("Overwrite Original Photo?") },
            text = { Text("This will permanently replace '${mediaItem.name}' on disk. This cannot be undone.") },
            confirmButton = {
                Button(onClick = {
                    showReplaceConfirm = false
                    isSaving = true
                    scope.launch {
                        val ok = replaceOriginalPhoto(context, mediaItem, currentEdit)
                        isSaving = false
                        Toast.makeText(
                            context,
                            if (ok) "Original updated" else "Could not overwrite original",
                            Toast.LENGTH_SHORT
                        ).show()
                        if (ok) onSaved()
                    }
                }) { Text("Confirm Replace") }
            },
            dismissButton = {
                TextButton(onClick = { showReplaceConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun EditorTabButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.7f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

private fun loadSampledBitmap(context: Context, item: MediaItem, maxDim: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(item.uri)?.use {
        BitmapFactory.decodeStream(it, null, opts)
    }
}

private fun renderEditedBitmap(source: Bitmap, edit: EditState): Bitmap {
    // 1. Transform (rotate & flip)
    val matrix = Matrix().apply {
        if (edit.rotationDeg != 0) postRotate(edit.rotationDeg.toFloat())
        postScale(if (edit.flipHorizontal) -1f else 1f, if (edit.flipVertical) -1f else 1f)
    }
    var working = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)

    // 2. Crop aspect
    edit.cropAspect.ratio?.let { targetRatio ->
        val curRatio = working.width.toFloat() / working.height.toFloat()
        val (cw, ch) = if (curRatio > targetRatio) {
            (working.height * targetRatio).roundToInt() to working.height
        } else {
            working.width to (working.width / targetRatio).roundToInt()
        }
        val x = ((working.width - cw) / 2).coerceAtLeast(0)
        val y = ((working.height - ch) / 2).coerceAtLeast(0)
        working = Bitmap.createBitmap(working, x, y, cw.coerceAtLeast(1), ch.coerceAtLeast(1))
    }

    // 3. Apply blur if requested (fast downscale-upscale box blur)
    if (edit.blurRadius > 0.5f) {
        val factor = (1f + edit.blurRadius * 0.6f).coerceAtLeast(1.2f)
        val sw = (working.width / factor).roundToInt().coerceAtLeast(1)
        val sh = (working.height / factor).roundToInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(working, sw, sh, true)
        working = Bitmap.createScaledBitmap(small, working.width, working.height, true)
    }

    // 4. ColorMatrix for brightness, contrast, exposure, saturation, warmth, highlights/shadows, filter
    val out = Bitmap.createBitmap(working.width, working.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)

    val cm = ColorMatrix()
    val satMatrix = ColorMatrix().apply { setSaturation(edit.saturation) }
    cm.postConcat(satMatrix)

    val exposureScale = Math.pow(2.0, edit.exposure.toDouble()).toFloat()
    val c = edit.contrast * exposureScale * (1f + edit.sharpness * 0.15f)
    val t = (1f - c) * 128f + edit.brightness + (edit.shadows * 0.35f) + (edit.highlights * 0.25f)
    val warmR = 1f + (edit.temperature / 250f)
    val warmB = 1f - (edit.temperature / 250f)

    val adjustMatrix = ColorMatrix(
        floatArrayOf(
            c * warmR, 0f, 0f, 0f, t,
            0f, c, 0f, 0f, t,
            0f, 0f, c * warmB, 0f, t,
            0f, 0f, 0f, 1f, 0f
        )
    )
    cm.postConcat(adjustMatrix)

    when (edit.filter) {
        PhotoFilter.NONE -> Unit
        PhotoFilter.VIVID -> cm.postConcat(ColorMatrix().apply { setSaturation(1.35f) })
        PhotoFilter.MONO -> cm.postConcat(ColorMatrix().apply { setSaturation(0f) })
        PhotoFilter.WARM -> cm.postConcat(
            ColorMatrix(
                floatArrayOf(
                    1.12f, 0f, 0f, 0f, 10f,
                    0f, 1.03f, 0f, 0f, 4f,
                    0f, 0f, 0.88f, 0f, -6f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        PhotoFilter.COOL -> cm.postConcat(
            ColorMatrix(
                floatArrayOf(
                    0.9f, 0f, 0f, 0f, -4f,
                    0f, 1.02f, 0f, 0f, 4f,
                    0f, 0f, 1.16f, 0f, 10f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        PhotoFilter.DRAMATIC -> cm.postConcat(
            ColorMatrix(
                floatArrayOf(
                    1.3f, 0f, 0f, 0f, -30f,
                    0f, 1.3f, 0f, 0f, -30f,
                    0f, 0f, 1.3f, 0f, -30f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        PhotoFilter.FADE -> cm.postConcat(
            ColorMatrix(
                floatArrayOf(
                    0.85f, 0f, 0f, 0f, 25f,
                    0f, 0.85f, 0f, 0f, 25f,
                    0f, 0f, 0.9f, 0f, 28f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }

    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(cm)
    }
    canvas.drawBitmap(working, 0f, 0f, paint)

    // 5. Markup strokes & text overlays
    edit.strokes.forEach { stroke ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = stroke.colorArgb
            style = Paint.Style.STROKE
            strokeWidth = max(4f, out.width * 0.008f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val path = Path()
        stroke.points.forEachIndexed { idx, pt ->
            val px = pt.first * out.width
            val py = pt.second * out.height
            if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        canvas.drawPath(path, p)
    }

    edit.textOverlays.forEach { txt ->
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = txt.colorArgb
            textSize = max(36f, min(out.width, out.height) * 0.07f)
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        canvas.drawText(txt.text, txt.xNorm * out.width, txt.yNorm * out.height, tp)
    }

    return out
}

private suspend fun saveEditedCopy(context: Context, item: MediaItem, edit: EditState): File? =
    withContext(Dispatchers.IO) {
        runCatching {
            val full = loadSampledBitmap(context, item, 4096) ?: return@withContext null
            val rendered = renderEditedBitmap(full, edit)
            val pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            val outDir = File(pictures, "RM Gallery").apply { mkdirs() }
            val outFile = File(outDir, "Edited_${System.currentTimeMillis()}_${item.name.substringBeforeLast('.')}.jpg")
            FileOutputStream(outFile).use { fos ->
                rendered.compress(Bitmap.CompressFormat.JPEG, 95, fos)
            }
            MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), null, null)
            outFile
        }.getOrNull()
    }

private suspend fun replaceOriginalPhoto(context: Context, item: MediaItem, edit: EditState): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val file = File(item.path)
            if (!file.exists() || !file.canWrite()) return@withContext false
            val full = loadSampledBitmap(context, item, 4096) ?: return@withContext false
            val rendered = renderEditedBitmap(full, edit)
            FileOutputStream(file).use { fos ->
                val format = if (file.extension.equals("png", true)) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                rendered.compress(format, 95, fos)
            }
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), null, null)
            true
        }.getOrDefault(false)
    }
