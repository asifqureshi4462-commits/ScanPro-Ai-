package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Nightlight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ScannedDocument
import com.example.ui.ScanProViewModel
import com.example.util.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

data class NormalizedDrawingStroke(
    val points: List<Offset>, // Normalized 0f..1f relative to page box
    val color: Color,
    val strokeWidthRatio: Float, // Fraction of page width
    val isHighlight: Boolean = false
)

data class NormalizedTextAnnotation(
    val id: String = java.util.UUID.randomUUID().toString(),
    val text: String,
    val xFrac: Float, // 0f..1f
    val yFrac: Float, // 0f..1f
    val color: Color,
    val isWatermark: Boolean = false
)

@Composable
fun PdfViewerEditorScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeDocument by viewModel.activeDocument.collectAsState()
    val doc = activeDocument ?: return

    var currentPageIndex by remember { mutableIntStateOf(0) }
    var totalPages by remember { mutableIntStateOf(1) }
    var isNightMode by remember { mutableStateOf(false) }

    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoadingPage by remember { mutableStateOf(true) }
    var isSavingPdf by remember { mutableStateOf(false) }

    var selectedToolMode by remember { mutableStateOf("VIEW") } // VIEW, DRAW, TEXT, HIGHLIGHT, STRIKE
    var activeInkColor by remember { mutableStateOf(Color(0xFF2563EB)) }
    var strokeThickness by remember { mutableFloatStateOf(5f) }

    // Per-page annotations keyed by pageIndex
    val strokesByPage = remember { mutableStateMapOf<Int, MutableList<NormalizedDrawingStroke>>() }
    val annotationsByPage = remember { mutableStateMapOf<Int, MutableList<NormalizedTextAnnotation>>() }
    var annotationTick by remember { mutableIntStateOf(0) }

    val activeStrokePoints = remember { mutableStateListOf<Offset>() }
    var pageCanvasSize by remember { mutableStateOf(IntSize.Zero) }

    var showAddTextDialog by remember { mutableStateOf(false) }
    var newAnnotationText by remember { mutableStateOf("") }
    var showWatermarkDialog by remember { mutableStateOf(false) }
    var watermarkText by remember { mutableStateOf("CONFIDENTIAL") }
    var showAiAssistantDialog by remember { mutableStateOf(false) }
    var aiResultText by remember { mutableStateOf("") }
    var isAiProcessing by remember { mutableStateOf(false) }

    LaunchedEffect(doc.filePath, currentPageIndex) {
        isLoadingPage = true
        val file = File(doc.filePath)
        if (file.exists()) {
            val pageCount = PdfEngine.getPdfPageCount(context, file)
            totalPages = if (pageCount > 0) pageCount else 1
            pageBitmap = PdfEngine.renderPdfPageToBitmap(context, file, currentPageIndex)
        } else {
            pageBitmap = null
        }
        isLoadingPage = false
    }

    fun currentStrokes(): List<NormalizedDrawingStroke> {
        @Suppress("UNUSED_VARIABLE")
        val t = annotationTick
        return strokesByPage[currentPageIndex] ?: emptyList()
    }

    fun addStrokeToPage(stroke: NormalizedDrawingStroke) {
        val list = strokesByPage.getOrPut(currentPageIndex) { mutableListOf() }
        list.add(stroke)
        annotationTick++
    }

    fun addAnnotationToPage(ann: NormalizedTextAnnotation) {
        val list = annotationsByPage.getOrPut(currentPageIndex) { mutableListOf() }
        list.add(ann)
        annotationTick++
    }

    fun updateAnnotationPosition(id: String, newX: Float, newY: Float) {
        val list = annotationsByPage[currentPageIndex] ?: return
        val idx = list.indexOfFirst { it.id == id }
        if (idx >= 0) {
            list[idx] = list[idx].copy(
                xFrac = newX.coerceIn(0f, 0.82f),
                yFrac = newY.coerceIn(0f, 0.90f)
            )
            annotationTick++
        }
    }

    val nightInvertFilter = remember(isNightMode) {
        if (isNightMode) {
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        } else null
    }

    // Watermark Dialog
    if (showWatermarkDialog) {
        AlertDialog(
            onDismissRequest = { showWatermarkDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Stamp Watermark on Page ${currentPageIndex + 1}", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = watermarkText,
                    onValueChange = { watermarkText = it },
                    label = { Text("Watermark Text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (watermarkText.isNotBlank()) {
                            addAnnotationToPage(
                                NormalizedTextAnnotation(
                                    text = watermarkText.trim(),
                                    xFrac = 0.25f,
                                    yFrac = 0.45f,
                                    color = Color.Red.copy(alpha = 0.45f),
                                    isWatermark = true
                                )
                            )
                            Toast.makeText(context, "Watermark added (drag to move)", Toast.LENGTH_SHORT).show()
                        }
                        showWatermarkDialog = false
                    }
                ) {
                    Text("Apply Watermark", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showWatermarkDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Add Text Dialog
    if (showAddTextDialog) {
        AlertDialog(
            onDismissRequest = { showAddTextDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Add Text Annotation", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newAnnotationText,
                    onValueChange = { newAnnotationText = it },
                    placeholder = { Text("Type note or text overlay...") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newAnnotationText.isNotBlank()) {
                            addAnnotationToPage(
                                NormalizedTextAnnotation(
                                    text = newAnnotationText.trim(),
                                    xFrac = 0.15f,
                                    yFrac = 0.20f,
                                    color = activeInkColor
                                )
                            )
                            newAnnotationText = ""
                            Toast.makeText(context, "Text added (drag to position)", Toast.LENGTH_SHORT).show()
                        }
                        showAddTextDialog = false
                    }
                ) {
                    Text("Add", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddTextDialog = false }) { Text("Cancel") }
            }
        )
    }

    // AI Assistant Dialog
    if (showAiAssistantDialog) {
        AlertDialog(
            onDismissRequest = { showAiAssistantDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("AI PDF Assistant", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                if (isAiProcessing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Analyzing PDF with AI...")
                    }
                } else {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(aiResultText, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAiAssistantDialog = false }) { Text("Close") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isNightMode) Color(0xFF121212) else MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Action Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(onClick = onBackClicked) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Page ${currentPageIndex + 1} of $totalPages",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { isNightMode = !isNightMode }) {
                    Icon(
                        Icons.Default.Nightlight,
                        contentDescription = "Night Mode",
                        tint = if (isNightMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = {
                        isAiProcessing = true
                        showAiAssistantDialog = true
                        viewModel.summarizeDocument(doc) { summary ->
                            aiResultText = summary
                            isAiProcessing = false
                        }
                    }
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = "AI Summarize", tint = Color(0xFFA855F7))
                }

                IconButton(
                    enabled = !isSavingPdf,
                    onClick = {
                        val srcFile = File(doc.filePath)
                        if (!srcFile.exists()) {
                            Toast.makeText(context, "Source PDF not found", Toast.LENGTH_SHORT).show()
                            return@IconButton
                        }
                        val hasEdits = strokesByPage.values.any { it.isNotEmpty() } ||
                            annotationsByPage.values.any { it.isNotEmpty() }
                        if (!hasEdits) {
                            Toast.makeText(context, "Draw or add annotations first to save a new copy", Toast.LENGTH_SHORT).show()
                            return@IconButton
                        }

                        isSavingPdf = true
                        val strokesSnapshot = strokesByPage.mapValues { it.value.toList() }
                        val annotationsSnapshot = annotationsByPage.mapValues { it.value.toList() }

                        scope.launch(Dispatchers.IO) {
                            val result = runCatching {
                                val count = PdfEngine.getPdfPageCount(context, srcFile).coerceAtLeast(1)
                                val renderedPages = mutableListOf<Bitmap>()

                                for (pIdx in 0 until count) {
                                    val baseBmp = PdfEngine.renderPdfPageToBitmap(context, srcFile, pIdx) ?: continue
                                    val mutable = baseBmp.copy(Bitmap.Config.ARGB_8888, true)
                                    val canvas = AndroidCanvas(mutable)
                                    val pw = mutable.width.toFloat()
                                    val ph = mutable.height.toFloat()

                                    // Draw strokes on this page
                                    strokesSnapshot[pIdx]?.forEach { stroke ->
                                        if (stroke.points.size >= 2) {
                                            val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                                style = AndroidPaint.Style.STROKE
                                                strokeCap = AndroidPaint.Cap.ROUND
                                                strokeJoin = AndroidPaint.Join.ROUND
                                                color = stroke.color.toArgb()
                                                strokeWidth = (stroke.strokeWidthRatio * pw).coerceAtLeast(3f)
                                            }
                                            val path = AndroidPath()
                                            val first = stroke.points.first()
                                            path.moveTo(first.x * pw, first.y * ph)
                                            for (k in 1 until stroke.points.size) {
                                                val pt = stroke.points[k]
                                                path.lineTo(pt.x * pw, pt.y * ph)
                                            }
                                            canvas.drawPath(path, paint)
                                        }
                                    }

                                    // Draw text / watermark / signature annotations on this page
                                    annotationsSnapshot[pIdx]?.forEach { ann ->
                                        val txtPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                            color = ann.color.toArgb()
                                            textSize = if (ann.isWatermark) pw * 0.065f else pw * 0.032f
                                            isFakeBoldText = true
                                        }
                                        val xPx = ann.xFrac * pw
                                        val yPx = (ann.yFrac * ph) + txtPaint.textSize
                                        if (!ann.isWatermark) {
                                            val bgPaint = AndroidPaint().apply {
                                                color = android.graphics.Color.argb(90, 254, 240, 138)
                                            }
                                            val tw = txtPaint.measureText(ann.text)
                                            canvas.drawRect(
                                                xPx - 8f,
                                                yPx - txtPaint.textSize,
                                                xPx + tw + 8f,
                                                yPx + 10f,
                                                bgPaint
                                            )
                                        }
                                        canvas.drawText(ann.text, xPx, yPx, txtPaint)
                                    }

                                    renderedPages.add(mutable)
                                }

                                val outName = "${doc.title.removeSuffix(".pdf")}_Edited_${System.currentTimeMillis()}.pdf"
                                val outFile = PdfEngine.createPdfFromBitmaps(context, renderedPages, outName)
                                renderedPages.forEach { it.recycle() }
                                outFile
                            }

                            withContext(Dispatchers.Main) {
                                isSavingPdf = false
                                result.onSuccess { savedFile ->
                                    val newDoc = ScannedDocument(
                                        title = savedFile.name,
                                        filePath = savedFile.absolutePath,
                                        fileType = "PDF",
                                        fileSizeBytes = savedFile.length(),
                                        pageCount = totalPages,
                                        category = doc.category
                                    )
                                    viewModel.addNewDocument(newDoc)
                                    Toast.makeText(context, "Saved annotated PDF: ${savedFile.name}", Toast.LENGTH_LONG).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, "Save failed: ${err.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                ) {
                    if (isSavingPdf) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Save, contentDescription = "Save PDF", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Editor Toolbar Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ToolChipItem("View", Icons.Default.Crop, selectedToolMode == "VIEW") { selectedToolMode = "VIEW" }
            ToolChipItem("Pen", Icons.Default.Draw, selectedToolMode == "DRAW") { selectedToolMode = "DRAW" }
            ToolChipItem("Text", Icons.Default.TextFields, selectedToolMode == "TEXT") {
                selectedToolMode = "TEXT"
                showAddTextDialog = true
            }
            ToolChipItem("Highlight", Icons.Default.Highlight, selectedToolMode == "HIGHLIGHT") { selectedToolMode = "HIGHLIGHT" }
            ToolChipItem("Strikeout", Icons.Default.Clear, selectedToolMode == "STRIKE") { selectedToolMode = "STRIKE" }
            ToolChipItem("Signature", Icons.Default.Gesture, false) {
                addAnnotationToPage(
                    NormalizedTextAnnotation(
                        text = "Signed by ScanPro",
                        xFrac = 0.55f,
                        yFrac = 0.80f,
                        color = Color(0xFF1D4ED8)
                    )
                )
                Toast.makeText(context, "Signature stamp added (drag to move)", Toast.LENGTH_SHORT).show()
            }
            ToolChipItem("Watermark", Icons.Default.BrandingWatermark, false) { showWatermarkDialog = true }
            ToolChipItem("OCR", Icons.Default.Translate, false) {
                isAiProcessing = true
                showAiAssistantDialog = true
                viewModel.extractTextFromDocument(doc) { text ->
                    aiResultText = text
                    isAiProcessing = false
                }
            }
        }

        // Color & Brush Controls Subbar (Responsive 2-row layout — never overflows on 320dp-360dp phones)
        if (selectedToolMode == "DRAW" || selectedToolMode == "HIGHLIGHT" || selectedToolMode == "STRIKE") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            Color(0xFF2563EB),
                            Color(0xFFEF4444),
                            Color(0xFF16A34A),
                            Color(0xFFF59E0B),
                            Color.Black,
                            Color(0xFFEAB308)
                        ).forEach { color ->
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .border(
                                        width = if (activeInkColor == color) 3.dp else 1.dp,
                                        color = if (activeInkColor == color) MaterialTheme.colorScheme.primary else Color.LightGray,
                                        shape = CircleShape
                                    )
                                    .clickable { activeInkColor = color }
                            )
                        }
                    }

                    Row {
                        IconButton(
                            onClick = {
                                val list = strokesByPage[currentPageIndex]
                                if (!list.isNullOrEmpty()) {
                                    list.removeAt(list.lastIndex)
                                    annotationTick++
                                }
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo Stroke", tint = MaterialTheme.colorScheme.onSurface)
                        }
                        IconButton(
                            onClick = {
                                strokesByPage.remove(currentPageIndex)
                                annotationsByPage.remove(currentPageIndex)
                                annotationTick++
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Clear Page", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Size: ${strokeThickness.toInt()}", fontSize = 12.sp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Slider(
                        value = strokeThickness,
                        onValueChange = { strokeThickness = it },
                        valueRange = 2f..20f,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Main PDF Page Display Canvas (exact PDF aspect ratio for pixel-accurate overlay & save)
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(if (isNightMode) Color(0xFF1E1E1E) else Color(0xFFE2E8F0))
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = pageBitmap
            if (isLoadingPage) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            } else if (bmp != null) {
                val bmpRatio = (bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)).coerceAtLeast(0.2f)
                val boxRatio = (maxWidth.value / maxHeight.value.coerceAtLeast(1f)).coerceAtLeast(0.2f)
                val cardModifier = if (bmpRatio > boxRatio) {
                    Modifier.fillMaxWidth().aspectRatio(bmpRatio)
                } else {
                    Modifier.fillMaxHeight().aspectRatio(bmpRatio)
                }

                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                    modifier = cardModifier
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { pageCanvasSize = it }
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "PDF Page",
                            colorFilter = nightInvertFilter,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.FillBounds
                        )

                        val savedStrokes = currentStrokes()
                        val isDrawTool = selectedToolMode == "DRAW" || selectedToolMode == "HIGHLIGHT" || selectedToolMode == "STRIKE"

                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(selectedToolMode, activeInkColor, strokeThickness, currentPageIndex) {
                                    if (!isDrawTool) return@pointerInput
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            activeStrokePoints.clear()
                                            activeStrokePoints.add(offset)
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            if (selectedToolMode == "STRIKE" && activeStrokePoints.isNotEmpty()) {
                                                // Straight horizontal strikeout line locked to start Y
                                                val startPt = activeStrokePoints.first()
                                                if (activeStrokePoints.size == 1) {
                                                    activeStrokePoints.add(Offset(change.position.x, startPt.y))
                                                } else {
                                                    activeStrokePoints[1] = Offset(change.position.x, startPt.y)
                                                }
                                            } else {
                                                activeStrokePoints.add(change.position)
                                            }
                                        },
                                        onDragEnd = {
                                            val cw = size.width.toFloat().coerceAtLeast(1f)
                                            val ch = size.height.toFloat().coerceAtLeast(1f)
                                            if (activeStrokePoints.size >= 2) {
                                                val normPoints = activeStrokePoints.map { pt ->
                                                    Offset((pt.x / cw).coerceIn(0f, 1f), (pt.y / ch).coerceIn(0f, 1f))
                                                }
                                                val strokeColor = when (selectedToolMode) {
                                                    "HIGHLIGHT" -> activeInkColor.copy(alpha = 0.35f)
                                                    else -> activeInkColor
                                                }
                                                val widthPx = if (selectedToolMode == "HIGHLIGHT") strokeThickness * 3.5f else strokeThickness
                                                addStrokeToPage(
                                                    NormalizedDrawingStroke(
                                                        points = normPoints,
                                                        color = strokeColor,
                                                        strokeWidthRatio = widthPx / cw,
                                                        isHighlight = selectedToolMode == "HIGHLIGHT"
                                                    )
                                                )
                                            }
                                            activeStrokePoints.clear()
                                        },
                                        onDragCancel = {
                                            activeStrokePoints.clear()
                                        }
                                    )
                                }
                        ) {
                            val cw = size.width
                            val ch = size.height

                            // Saved strokes for this page
                            savedStrokes.forEach { stroke ->
                                if (stroke.points.size >= 2) {
                                    val path = Path().apply {
                                        moveTo(stroke.points[0].x * cw, stroke.points[0].y * ch)
                                        for (i in 1 until stroke.points.size) {
                                            lineTo(stroke.points[i].x * cw, stroke.points[i].y * ch)
                                        }
                                    }
                                    drawPath(
                                        path = path,
                                        color = stroke.color,
                                        style = Stroke(
                                            width = (stroke.strokeWidthRatio * cw).coerceAtLeast(2f),
                                            cap = StrokeCap.Round,
                                            join = StrokeJoin.Round
                                        )
                                    )
                                }
                            }

                            // Live stroke currently being drawn
                            if (activeStrokePoints.size >= 2) {
                                val livePath = Path().apply {
                                    moveTo(activeStrokePoints[0].x, activeStrokePoints[0].y)
                                    for (i in 1 until activeStrokePoints.size) {
                                        lineTo(activeStrokePoints[i].x, activeStrokePoints[i].y)
                                    }
                                }
                                val liveColor = if (selectedToolMode == "HIGHLIGHT") activeInkColor.copy(alpha = 0.35f) else activeInkColor
                                val liveWidth = if (selectedToolMode == "HIGHLIGHT") strokeThickness * 3.5f else strokeThickness
                                drawPath(
                                    path = livePath,
                                    color = liveColor,
                                    style = Stroke(width = liveWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }

                        // Draggable Text / Watermark / Signature Overlays for this page
                        @Suppress("UNUSED_VARIABLE")
                        val t = annotationTick
                        val pageAnnotations = annotationsByPage[currentPageIndex] ?: emptyList()
                        pageAnnotations.forEach { annotation ->
                            val xPx = (annotation.xFrac * pageCanvasSize.width).roundToInt()
                            val yPx = (annotation.yFrac * pageCanvasSize.height).roundToInt()

                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(xPx, yPx) }
                                    .pointerInput(annotation.id, pageCanvasSize) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            val cw = pageCanvasSize.width.toFloat().coerceAtLeast(1f)
                                            val ch = pageCanvasSize.height.toFloat().coerceAtLeast(1f)
                                            updateAnnotationPosition(
                                                annotation.id,
                                                annotation.xFrac + (dragAmount.x / cw),
                                                annotation.yFrac + (dragAmount.y / ch)
                                            )
                                        }
                                    }
                                    .background(
                                        if (annotation.isWatermark) Color.Transparent else Color(0x55FEF08A),
                                        shape = RoundedCornerShape(4.dp)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = annotation.text,
                                    color = annotation.color,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (annotation.isWatermark) 18.sp else 13.sp
                                )
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "Unable to load PDF document",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
        }

        // Bottom Page Thumbnails Rail
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(vertical = 8.dp)
        ) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(totalPages) { index ->
                    val isSelected = index == currentPageIndex
                    Box(
                        modifier = Modifier
                            .size(width = 46.dp, height = 58.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { currentPageIndex = index },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${index + 1}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ToolChipItem(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
