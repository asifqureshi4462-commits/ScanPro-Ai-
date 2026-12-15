package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect as AndroidRect
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ScannedDocument
import com.example.ui.ScanProViewModel
import com.example.util.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

enum class CollageLayoutMode(val label: String, val maxSlots: Int) {
    TWO_VERTICAL("2-Up Vertical", 2),
    TWO_HORIZONTAL("2-Up Side-by-Side", 2),
    FOUR_GRID("4-Up Grid", 4)
}

private fun decodeCollageSampledBitmap(context: Context, uri: Uri, maxDim: Int = 1800): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    val longest = max(bounds.outWidth, bounds.outHeight)
    while (longest / sample > maxDim) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, opts)
    }
}

private fun renderCollageA4Bitmap(
    slotsBitmaps: List<Bitmap?>,
    layout: CollageLayoutMode,
    drawBorders: Boolean
): Bitmap {
    val pageW = 1240
    val pageH = 1754
    val out = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(AndroidColor.WHITE)

    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(203, 213, 225)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    val outerMargin = 60
    val gap = 36

    val slots: List<AndroidRect> = when (layout) {
        CollageLayoutMode.TWO_VERTICAL -> {
            val slotW = pageW - outerMargin * 2
            val slotH = (pageH - outerMargin * 2 - gap) / 2
            listOf(
                AndroidRect(outerMargin, outerMargin, outerMargin + slotW, outerMargin + slotH),
                AndroidRect(outerMargin, outerMargin + slotH + gap, outerMargin + slotW, outerMargin + slotH * 2 + gap)
            )
        }
        CollageLayoutMode.TWO_HORIZONTAL -> {
            val slotW = (pageW - outerMargin * 2 - gap) / 2
            val slotH = pageH - outerMargin * 2
            listOf(
                AndroidRect(outerMargin, outerMargin, outerMargin + slotW, outerMargin + slotH),
                AndroidRect(outerMargin + slotW + gap, outerMargin, outerMargin + slotW * 2 + gap, outerMargin + slotH)
            )
        }
        CollageLayoutMode.FOUR_GRID -> {
            val slotW = (pageW - outerMargin * 2 - gap) / 2
            val slotH = (pageH - outerMargin * 2 - gap) / 2
            listOf(
                AndroidRect(outerMargin, outerMargin, outerMargin + slotW, outerMargin + slotH),
                AndroidRect(outerMargin + slotW + gap, outerMargin, outerMargin + slotW * 2 + gap, outerMargin + slotH),
                AndroidRect(outerMargin, outerMargin + slotH + gap, outerMargin + slotW, outerMargin + slotH * 2 + gap),
                AndroidRect(outerMargin + slotW + gap, outerMargin + slotH + gap, outerMargin + slotW * 2 + gap, outerMargin + slotH * 2 + gap)
            )
        }
    }

    slots.forEachIndexed { idx, slot ->
        val bmp = slotsBitmaps.getOrNull(idx) ?: return@forEachIndexed
        val pad = 12
        val availW = (slot.width() - pad * 2).coerceAtLeast(1)
        val availH = (slot.height() - pad * 2).coerceAtLeast(1)
        val scale = min(availW.toFloat() / bmp.width.coerceAtLeast(1), availH.toFloat() / bmp.height.coerceAtLeast(1))
        val dw = (bmp.width * scale).toInt()
        val dh = (bmp.height * scale).toInt()
        val left = slot.left + pad + (availW - dw) / 2
        val top = slot.top + pad + (availH - dh) / 2
        canvas.drawBitmap(bmp, null, AndroidRect(left, top, left + dw, top + dh), paint)
        if (drawBorders) {
            canvas.drawRect(slot, borderPaint)
        }
    }

    return out
}

@Composable
fun CollageToolScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onNavigateToDocPreview: (ScannedDocument) -> Unit,
    onLaunchCollageEditor: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    val collageSlots by viewModel.collageSlots.collectAsState()
    val filledCount = collageSlots.count { it != null }

    var layoutMode by remember {
        mutableStateOf(
            if (collageSlots.getOrNull(2) != null || collageSlots.getOrNull(3) != null) {
                CollageLayoutMode.FOUR_GRID
            } else {
                CollageLayoutMode.TWO_VERTICAL
            }
        )
    }
    var drawBorders by remember { mutableStateOf(true) }
    var isBuilding by remember { mutableStateOf(false) }

    // Dialog states for slot tap
    var pickSourceForSlot by remember { mutableStateOf<Int?>(null) }
    var actionMenuForSlot by remember { mutableStateOf<Int?>(null) }

    // Drag & Drop state across slots
    val slotBoundsMap = remember { mutableStateMapOf<Int, ComposeRect>() }
    var draggingFromSlot by remember { mutableStateOf<Int?>(null) }
    var hoverTargetSlot by remember { mutableStateOf<Int?>(null) }
    var currentDragRootPos by remember { mutableStateOf(Offset.Zero) }

    fun sendToEditor(bitmaps: List<Bitmap>, targetSlot: Int?) {
        if (bitmaps.isEmpty()) return
        viewModel.pendingCollageTargetSlot = targetSlot
        viewModel.clearCapturedBitmaps()
        bitmaps.forEach { viewModel.addCapturedBitmap(it) }
        onLaunchCollageEditor()
    }

    val multiGalleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                val decoded = uris.take(4).mapNotNull { decodeCollageSampledBitmap(context, it) }
                withContext(Dispatchers.Main) {
                    if (decoded.isNotEmpty()) {
                        if (decoded.size > 2) layoutMode = CollageLayoutMode.FOUR_GRID
                        sendToEditor(decoded, targetSlot = null)
                    } else {
                        Toast.makeText(context, "Could not load selected image(s)", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    val singleSlotGalleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val slot = pickSourceForSlot ?: viewModel.pendingCollageTargetSlot
        pickSourceForSlot = null
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val bmp = decodeCollageSampledBitmap(context, uri)
                withContext(Dispatchers.Main) {
                    if (bmp != null) {
                        sendToEditor(listOf(bmp), targetSlot = slot)
                    }
                }
            }
        }
    }

    val cameraPicker = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        val slot = pickSourceForSlot ?: viewModel.pendingCollageTargetSlot
        pickSourceForSlot = null
        if (bmp != null) {
            sendToEditor(listOf(bmp), targetSlot = slot)
        }
    }

    // Empty / Replace Slot Source Picker Dialog
    pickSourceForSlot?.let { slotIdx ->
        AlertDialog(
            onDismissRequest = { pickSourceForSlot = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Add Photo to Slot ${slotIdx + 1}", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Choose photo source. You can crop & enhance it before placing it in Slot ${slotIdx + 1}.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.pendingCollageTargetSlot = slotIdx
                        cameraPicker.launch(null)
                    }
                ) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Camera", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row {
                    OutlinedButton(
                        onClick = {
                            viewModel.pendingCollageTargetSlot = slotIdx
                            singleSlotGalleryPicker.launch("image/*")
                        }
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Gallery")
                    }
                    TextButton(onClick = { pickSourceForSlot = null }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    // Filled Slot Tap Menu Dialog (Edit / Replace / Remove)
    actionMenuForSlot?.let { slotIdx ->
        val slotBmp = collageSlots.getOrNull(slotIdx)
        AlertDialog(
            onDismissRequest = { actionMenuForSlot = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Slot ${slotIdx + 1} Options", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (slotBmp != null) {
                        Button(
                            onClick = {
                                actionMenuForSlot = null
                                sendToEditor(listOf(slotBmp), targetSlot = slotIdx)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Edit (Crop, Rotate & Filter)", fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            actionMenuForSlot = null
                            pickSourceForSlot = slotIdx
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Replace Photo")
                    }

                    OutlinedButton(
                        onClick = {
                            actionMenuForSlot = null
                            viewModel.removeCollageSlot(slotIdx)
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Remove from Slot")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionMenuForSlot = null }) { Text("Close") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Compact Top Bar (MainScreen Scaffold already applies statusBarsPadding)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                IconButton(onClick = onBackClicked) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF06B6D4).copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.GridView, contentDescription = null, tint = Color(0xFF06B6D4), modifier = Modifier.size(20.dp))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Document Collage",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Crop/enhance photos & drag to arrange slots",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (filledCount > 0) {
                    TextButton(onClick = { viewModel.clearCollageSlots() }) {
                        Text("Clear", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState(), enabled = draggingFromSlot == null)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Quick Buttons
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        viewModel.pendingCollageTargetSlot = null
                        multiGalleryPicker.launch("image/*")
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pick Photos", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                OutlinedButton(
                    onClick = {
                        viewModel.pendingCollageTargetSlot = null
                        pickSourceForSlot = null
                        cameraPicker.launch(null)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Snap Photo", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }

            // Layout Selector
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("Collage Layout", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CollageLayoutMode.values().forEach { mode ->
                            FilterChip(
                                selected = layoutMode == mode,
                                onClick = { layoutMode = mode },
                                label = { Text(mode.label, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                )
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Show Slot Borders", fontSize = 13.sp)
                        Switch(checked = drawBorders, onCheckedChange = { drawBorders = it })
                    }
                }
            }

            // Tip label
            Text(
                text = if (draggingFromSlot != null) {
                    "Drop onto another slot to swap..."
                } else {
                    "Tap any slot to add/edit • Long-press & drag to swap slots"
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (draggingFromSlot != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Live Interactive A4 Collage Preview
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.707f)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                ) {
                    val slotModifierFor: (Int, Modifier) -> Modifier = { idx, base ->
                        val bmp = collageSlots.getOrNull(idx)
                        base
                            .onGloballyPositioned { coords ->
                                slotBoundsMap[idx] = coords.boundsInRoot()
                            }
                            .then(
                                if (bmp != null) {
                                    Modifier.pointerInput(idx, bmp, layoutMode) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { localStart ->
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                draggingFromSlot = idx
                                                val topLeft = slotBoundsMap[idx]?.topLeft ?: Offset.Zero
                                                currentDragRootPos = topLeft + localStart
                                                hoverTargetSlot = idx
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                currentDragRootPos += dragAmount
                                                val maxSlots = layoutMode.maxSlots
                                                val hit = (0 until maxSlots).firstOrNull { candidate ->
                                                    slotBoundsMap[candidate]?.contains(currentDragRootPos) == true
                                                }
                                                hoverTargetSlot = hit
                                            },
                                            onDragEnd = {
                                                val from = draggingFromSlot
                                                val to = hoverTargetSlot
                                                if (from != null && to != null && from != to) {
                                                    viewModel.swapCollageSlots(from, to)
                                                }
                                                draggingFromSlot = null
                                                hoverTargetSlot = null
                                            },
                                            onDragCancel = {
                                                draggingFromSlot = null
                                                hoverTargetSlot = null
                                            }
                                        )
                                    }
                                } else Modifier
                            )
                    }

                    when (layoutMode) {
                        CollageLayoutMode.TWO_VERTICAL -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                (0..1).forEach { idx ->
                                    CollagePreviewSlot(
                                        bmp = collageSlots.getOrNull(idx),
                                        index = idx,
                                        drawBorder = drawBorders,
                                        isDraggingThis = draggingFromSlot == idx,
                                        isDropTarget = draggingFromSlot != null && draggingFromSlot != idx && hoverTargetSlot == idx,
                                        modifier = slotModifierFor(idx, Modifier.weight(1f).fillMaxWidth()),
                                        onSlotClick = {
                                            if (collageSlots.getOrNull(idx) == null) pickSourceForSlot = idx
                                            else actionMenuForSlot = idx
                                        },
                                        onRemove = { viewModel.removeCollageSlot(idx) }
                                    )
                                }
                            }
                        }

                        CollageLayoutMode.TWO_HORIZONTAL -> {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                (0..1).forEach { idx ->
                                    CollagePreviewSlot(
                                        bmp = collageSlots.getOrNull(idx),
                                        index = idx,
                                        drawBorder = drawBorders,
                                        isDraggingThis = draggingFromSlot == idx,
                                        isDropTarget = draggingFromSlot != null && draggingFromSlot != idx && hoverTargetSlot == idx,
                                        modifier = slotModifierFor(idx, Modifier.weight(1f).fillMaxHeight()),
                                        onSlotClick = {
                                            if (collageSlots.getOrNull(idx) == null) pickSourceForSlot = idx
                                            else actionMenuForSlot = idx
                                        },
                                        onRemove = { viewModel.removeCollageSlot(idx) }
                                    )
                                }
                            }
                        }

                        CollageLayoutMode.FOUR_GRID -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    (0..1).forEach { idx ->
                                        CollagePreviewSlot(
                                            bmp = collageSlots.getOrNull(idx),
                                            index = idx,
                                            drawBorder = drawBorders,
                                            isDraggingThis = draggingFromSlot == idx,
                                            isDropTarget = draggingFromSlot != null && draggingFromSlot != idx && hoverTargetSlot == idx,
                                            modifier = slotModifierFor(idx, Modifier.weight(1f).fillMaxHeight()),
                                            onSlotClick = {
                                                if (collageSlots.getOrNull(idx) == null) pickSourceForSlot = idx
                                                else actionMenuForSlot = idx
                                            },
                                            onRemove = { viewModel.removeCollageSlot(idx) }
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    (2..3).forEach { idx ->
                                        CollagePreviewSlot(
                                            bmp = collageSlots.getOrNull(idx),
                                            index = idx,
                                            drawBorder = drawBorders,
                                            isDraggingThis = draggingFromSlot == idx,
                                            isDropTarget = draggingFromSlot != null && draggingFromSlot != idx && hoverTargetSlot == idx,
                                            modifier = slotModifierFor(idx, Modifier.weight(1f).fillMaxHeight()),
                                            onSlotClick = {
                                                if (collageSlots.getOrNull(idx) == null) pickSourceForSlot = idx
                                                else actionMenuForSlot = idx
                                            },
                                            onRemove = { viewModel.removeCollageSlot(idx) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val activeSlots = collageSlots.take(layoutMode.maxSlots)
                    if (activeSlots.all { it == null }) {
                        Toast.makeText(context, "Add at least 1 photo to create collage", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isBuilding = true
                    scope.launch(Dispatchers.IO) {
                        val a4 = renderCollageA4Bitmap(activeSlots, layoutMode, drawBorders)
                        val pdfFile = PdfEngine.createPdfFromBitmaps(
                            context,
                            listOf(a4),
                            "Collage_${System.currentTimeMillis()}.pdf"
                        )
                        a4.recycle()
                        val doc = ScannedDocument(
                            title = pdfFile.name,
                            filePath = pdfFile.absolutePath,
                            fileType = "PDF",
                            fileSizeBytes = pdfFile.length(),
                            pageCount = 1,
                            category = "Documents"
                        )
                        viewModel.addNewDocument(doc)
                        withContext(Dispatchers.Main) {
                            isBuilding = false
                            viewModel.clearCollageSlots()
                            Toast.makeText(context, "Collage PDF saved to Vault!", Toast.LENGTH_SHORT).show()
                            onNavigateToDocPreview(doc)
                        }
                    }
                },
                enabled = !isBuilding && collageSlots.take(layoutMode.maxSlots).any { it != null },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (isBuilding) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save Collage PDF", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun CollagePreviewSlot(
    bmp: Bitmap?,
    index: Int,
    drawBorder: Boolean,
    isDraggingThis: Boolean,
    isDropTarget: Boolean,
    modifier: Modifier,
    onSlotClick: () -> Unit,
    onRemove: () -> Unit
) {
    val borderMod = when {
        isDropTarget -> Modifier.border(2.5.dp, Color(0xFF06B6D4), RoundedCornerShape(6.dp))
        isDraggingThis -> Modifier.border(2.dp, Color(0xFFF59E0B), RoundedCornerShape(6.dp))
        drawBorder -> Modifier.border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(6.dp))
        else -> Modifier
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (isDropTarget) Color(0xFFE0F2FE) else Color(0xFFF8FAFC))
            .then(borderMod)
            .clickable(onClick = onSlotClick),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Slot ${index + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
                    .alpha(if (isDraggingThis) 0.45f else 1f)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(14.dp))
            }
            if (isDropTarget) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF06B6D4))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Swap Here", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Default.AddPhotoAlternate,
                    contentDescription = "Add to Slot ${index + 1}",
                    tint = if (isDropTarget) Color(0xFF06B6D4) else Color(0xFF94A3B8),
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (isDropTarget) "Drop Here" else "Tap to Add (Slot ${index + 1})",
                    fontSize = 11.sp,
                    color = if (isDropTarget) Color(0xFF0284C7) else Color(0xFF94A3B8),
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
