package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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

private fun decodeCollageSampledBitmap(context: Context, uri: Uri, maxDim: Int = 1400): Bitmap? {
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
    bitmaps: List<Bitmap>,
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

    val slots: List<Rect> = when (layout) {
        CollageLayoutMode.TWO_VERTICAL -> {
            val slotW = pageW - outerMargin * 2
            val slotH = (pageH - outerMargin * 2 - gap) / 2
            listOf(
                Rect(outerMargin, outerMargin, outerMargin + slotW, outerMargin + slotH),
                Rect(outerMargin, outerMargin + slotH + gap, outerMargin + slotW, outerMargin + slotH * 2 + gap)
            )
        }
        CollageLayoutMode.TWO_HORIZONTAL -> {
            val slotW = (pageW - outerMargin * 2 - gap) / 2
            val slotH = pageH - outerMargin * 2
            listOf(
                Rect(outerMargin, outerMargin, outerMargin + slotW, outerMargin + slotH),
                Rect(outerMargin + slotW + gap, outerMargin, outerMargin + slotW * 2 + gap, outerMargin + slotH)
            )
        }
        CollageLayoutMode.FOUR_GRID -> {
            val slotW = (pageW - outerMargin * 2 - gap) / 2
            val slotH = (pageH - outerMargin * 2 - gap) / 2
            listOf(
                Rect(outerMargin, outerMargin, outerMargin + slotW, outerMargin + slotH),
                Rect(outerMargin + slotW + gap, outerMargin, outerMargin + slotW * 2 + gap, outerMargin + slotH),
                Rect(outerMargin, outerMargin + slotH + gap, outerMargin + slotW, outerMargin + slotH * 2 + gap),
                Rect(outerMargin + slotW + gap, outerMargin + slotH + gap, outerMargin + slotW * 2 + gap, outerMargin + slotH * 2 + gap)
            )
        }
    }

    slots.forEachIndexed { idx, slot ->
        val bmp = bitmaps.getOrNull(idx) ?: return@forEachIndexed
        val pad = 12
        val availW = (slot.width() - pad * 2).coerceAtLeast(1)
        val availH = (slot.height() - pad * 2).coerceAtLeast(1)
        val scale = min(availW.toFloat() / bmp.width.coerceAtLeast(1), availH.toFloat() / bmp.height.coerceAtLeast(1))
        val dw = (bmp.width * scale).toInt()
        val dh = (bmp.height * scale).toInt()
        val left = slot.left + pad + (availW - dw) / 2
        val top = slot.top + pad + (availH - dh) / 2
        canvas.drawBitmap(bmp, null, Rect(left, top, left + dw, top + dh), paint)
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
    onNavigateToDocPreview: (ScannedDocument) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val selectedBitmaps = remember { mutableStateListOf<Bitmap>() }
    var layoutMode by remember { mutableStateOf(CollageLayoutMode.TWO_VERTICAL) }
    var drawBorders by remember { mutableStateOf(true) }
    var isBuilding by remember { mutableStateOf(false) }

    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                val decoded = uris.take(4).mapNotNull { decodeCollageSampledBitmap(context, it) }
                withContext(Dispatchers.Main) {
                    decoded.forEach { bmp ->
                        if (selectedBitmaps.size < 4) selectedBitmaps.add(bmp)
                    }
                    if (selectedBitmaps.size > 2) layoutMode = CollageLayoutMode.FOUR_GRID
                }
            }
        }
    }

    val cameraPicker = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null && selectedBitmaps.size < 4) {
            selectedBitmaps.add(bmp)
            if (selectedBitmaps.size > 2) layoutMode = CollageLayoutMode.FOUR_GRID
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        ToolHeader(
            title = "Document Collage",
            description = "Combine 2–4 scans or cards onto one A4 PDF page",
            icon = Icons.Default.GridView,
            iconColor = Color(0xFF06B6D4),
            onBackClicked = onBackClicked
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Add Images Row
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { galleryPicker.launch("image/*") },
                    enabled = selectedBitmaps.size < 4,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pick Photos", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = { cameraPicker.launch(null) },
                    enabled = selectedBitmaps.size < 4,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Snap Photo", fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Collage Layout", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(8.dp))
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

                    Spacer(modifier = Modifier.height(8.dp))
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

            // Live A4 Collage Preview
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
                    when (layoutMode) {
                        CollageLayoutMode.TWO_VERTICAL -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CollagePreviewSlot(selectedBitmaps.getOrNull(0), 0, drawBorders, Modifier.weight(1f).fillMaxWidth()) {
                                    if (selectedBitmaps.isNotEmpty()) selectedBitmaps.removeAt(0)
                                }
                                CollagePreviewSlot(selectedBitmaps.getOrNull(1), 1, drawBorders, Modifier.weight(1f).fillMaxWidth()) {
                                    if (selectedBitmaps.size > 1) selectedBitmaps.removeAt(1)
                                }
                            }
                        }

                        CollageLayoutMode.TWO_HORIZONTAL -> {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CollagePreviewSlot(selectedBitmaps.getOrNull(0), 0, drawBorders, Modifier.weight(1f).fillMaxHeight()) {
                                    if (selectedBitmaps.isNotEmpty()) selectedBitmaps.removeAt(0)
                                }
                                CollagePreviewSlot(selectedBitmaps.getOrNull(1), 1, drawBorders, Modifier.weight(1f).fillMaxHeight()) {
                                    if (selectedBitmaps.size > 1) selectedBitmaps.removeAt(1)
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
                                    CollagePreviewSlot(selectedBitmaps.getOrNull(0), 0, drawBorders, Modifier.weight(1f).fillMaxHeight()) {
                                        if (selectedBitmaps.isNotEmpty()) selectedBitmaps.removeAt(0)
                                    }
                                    CollagePreviewSlot(selectedBitmaps.getOrNull(1), 1, drawBorders, Modifier.weight(1f).fillMaxHeight()) {
                                        if (selectedBitmaps.size > 1) selectedBitmaps.removeAt(1)
                                    }
                                }
                                Row(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CollagePreviewSlot(selectedBitmaps.getOrNull(2), 2, drawBorders, Modifier.weight(1f).fillMaxHeight()) {
                                        if (selectedBitmaps.size > 2) selectedBitmaps.removeAt(2)
                                    }
                                    CollagePreviewSlot(selectedBitmaps.getOrNull(3), 3, drawBorders, Modifier.weight(1f).fillMaxHeight()) {
                                        if (selectedBitmaps.size > 3) selectedBitmaps.removeAt(3)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    if (selectedBitmaps.isEmpty()) {
                        Toast.makeText(context, "Add at least 1 photo to create collage", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isBuilding = true
                    val snapshot = selectedBitmaps.toList()
                    scope.launch(Dispatchers.IO) {
                        val a4 = renderCollageA4Bitmap(snapshot, layoutMode, drawBorders)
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
                            Toast.makeText(context, "Collage PDF saved to Vault!", Toast.LENGTH_SHORT).show()
                            onNavigateToDocPreview(doc)
                        }
                    }
                },
                enabled = !isBuilding && selectedBitmaps.isNotEmpty(),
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
        }
    }
}

@Composable
private fun CollagePreviewSlot(
    bmp: Bitmap?,
    index: Int,
    drawBorder: Boolean,
    modifier: Modifier,
    onRemove: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFFF8FAFC))
            .then(
                if (drawBorder) Modifier.border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(6.dp))
                else Modifier
            ),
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
        } else {
            Text("Slot ${index + 1}", fontSize = 11.sp, color = Color(0xFF94A3B8), fontWeight = FontWeight.Medium)
        }
    }
}
