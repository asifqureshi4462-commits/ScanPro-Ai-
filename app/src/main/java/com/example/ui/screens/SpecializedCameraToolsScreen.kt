package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Timer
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ScannedDocument
import com.example.ui.ScanProViewModel
import com.example.util.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private fun decodeSafeGalleryBitmap(context: Context, uri: Uri, maxDim: Int = 1800): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    val longest = max(bounds.outWidth, bounds.outHeight)
    while (longest / sample > maxDim) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, opts)
    }
}

private fun centerCropScaleBitmap(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
    val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val srcRatio = src.width.toFloat() / src.height.toFloat().coerceAtLeast(1f)
    val dstRatio = targetW.toFloat() / targetH.toFloat().coerceAtLeast(1f)

    val srcRect = if (srcRatio > dstRatio) {
        val cropW = (src.height * dstRatio).toInt().coerceIn(1, src.width)
        val left = (src.width - cropW) / 2
        Rect(left, 0, left + cropW, src.height)
    } else {
        val cropH = (src.width / dstRatio).toInt().coerceIn(1, src.height)
        val top = (src.height - cropH) / 2
        Rect(0, top, src.width, top + cropH)
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    canvas.drawBitmap(src, srcRect, Rect(0, 0, targetW, targetH), paint)
    return out
}

// ==========================================
// 1. ID PHOTO MAKER (PASSPORT & VISA PRINT SHEET)
// ==========================================
@Composable
fun IdPhotoMakerToolScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onNavigateToDocPreview: (ScannedDocument) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var selectedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var selectedFormat by remember { mutableStateOf("Passport (2x2 in)") }
    var selectedBgColor by remember { mutableStateOf("White") }
    var isGeneratingSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.pendingToolBitmap.value?.let { bmp ->
            selectedBitmap = bmp
            viewModel.pendingToolBitmap.value = null
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                val bmp = decodeSafeGalleryBitmap(context, uri)
                withContext(Dispatchers.Main) {
                    if (bmp != null) selectedBitmap = bmp
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        ToolHeader(
            title = "ID Photo Maker",
            description = "Passport, Visa & License 8-Photo Print Sheet",
            icon = Icons.Default.Badge,
            iconColor = Color(0xFFA855F7),
            onBackClicked = onBackClicked
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (selectedBitmap != null) {
                        Box(
                            modifier = Modifier
                                .size(180.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                        ) {
                            Image(
                                bitmap = selectedBitmap!!.asImageBitmap(),
                                contentDescription = "ID Portrait",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(onClick = { photoPicker.launch("image/*") }) {
                            Text("Change Photo", fontSize = 12.sp)
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(150.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = { photoPicker.launch("image/*") }) {
                            Text("Select Portrait Photo", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("1. ID Specification Size", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    val formats = listOf("Passport (2x2 in)", "Visa (35x45 mm)", "License (30x40 mm)")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        formats.forEach { fmt ->
                            FilterChip(
                                selected = selectedFormat == fmt,
                                onClick = { selectedFormat = fmt },
                                label = { Text(fmt, fontSize = 11.sp, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Text("2. Sheet Border Frame", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    val bgColors = listOf("White", "Blue", "Light Gray")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        bgColors.forEach { bg ->
                            FilterChip(
                                selected = selectedBgColor == bg,
                                onClick = { selectedBgColor = bg },
                                label = { Text(bg, fontSize = 11.sp, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                )
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = {
                    val bmp = selectedBitmap
                    if (bmp == null) {
                        Toast.makeText(context, "Please select a portrait image first", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isGeneratingSheet = true
                    coroutineScope.launch(Dispatchers.IO) {
                        val sheetW = 1200
                        val sheetH = 1600
                        val sheetBmp = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(sheetBmp)
                        canvas.drawColor(AndroidColor.WHITE)

                        val frameColor = when (selectedBgColor) {
                            "Blue" -> AndroidColor.rgb(219, 234, 254)
                            "Light Gray" -> AndroidColor.rgb(241, 245, 249)
                            else -> AndroidColor.WHITE
                        }

                        val (photoW, photoH) = when {
                            selectedFormat.startsWith("Passport") -> 250 to 250
                            selectedFormat.startsWith("Visa") -> 230 to 296
                            else -> 225 to 300
                        }
                        val paddingX = 36
                        val paddingY = 60
                        val startX = (sheetW - (4 * photoW + 3 * paddingX)) / 2
                        val startY = 180

                        val croppedPhoto = centerCropScaleBitmap(bmp, photoW, photoH)
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                        val framePaint = Paint().apply { color = frameColor }
                        val borderPaint = Paint().apply {
                            color = AndroidColor.LTGRAY
                            style = Paint.Style.STROKE
                            strokeWidth = 2f
                        }

                        val titlePaint = Paint().apply {
                            color = AndroidColor.BLACK
                            textSize = 30f
                            isFakeBoldText = true
                        }
                        canvas.drawText("ScanPro AI • ID Photo Sheet ($selectedFormat)", startX.toFloat(), 100f, titlePaint)

                        for (row in 0..1) {
                            for (col in 0..3) {
                                val x = startX + col * (photoW + paddingX)
                                val y = startY + row * (photoH + paddingY)
                                canvas.drawRect(
                                    RectF((x - 8).toFloat(), (y - 8).toFloat(), (x + photoW + 8).toFloat(), (y + photoH + 8).toFloat()),
                                    framePaint
                                )
                                canvas.drawBitmap(croppedPhoto, x.toFloat(), y.toFloat(), paint)
                                canvas.drawRect(RectF(x.toFloat(), y.toFloat(), (x + photoW).toFloat(), (y + photoH).toFloat()), borderPaint)
                            }
                        }

                        val pdfFile = PdfEngine.createPdfFromBitmaps(context, listOf(sheetBmp), "ID_Photo_Sheet_${System.currentTimeMillis()}.pdf")
                        val doc = ScannedDocument(
                            title = pdfFile.name,
                            filePath = pdfFile.absolutePath,
                            fileType = "PDF",
                            fileSizeBytes = pdfFile.length(),
                            pageCount = 1,
                            category = "ID Card",
                            createdAt = System.currentTimeMillis()
                        )
                        viewModel.addNewDocument(doc)

                        withContext(Dispatchers.Main) {
                            isGeneratingSheet = false
                            Toast.makeText(context, "ID Photo sheet saved to Vault!", Toast.LENGTH_SHORT).show()
                            onNavigateToDocPreview(doc)
                        }
                    }
                },
                enabled = !isGeneratingSheet,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (isGeneratingSheet) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(24.dp))
                } else {
                    Icon(Icons.Default.Print, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Generate Printable 8-Photo PDF Sheet", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

// ==========================================
// 2. COUNTCAM (REAL OBJECT COUNTER + PDF EXPORT)
// ==========================================
@Composable
fun CountCamToolScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var inputBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val markerPoints = remember { mutableStateListOf<Offset>() }
    var imageCanvasSize by remember { mutableStateOf(IntSize.Zero) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.pendingToolBitmap.value?.let { bmp ->
            inputBitmap = bmp
            markerPoints.clear()
            viewModel.pendingToolBitmap.value = null
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                val bmp = decodeSafeGalleryBitmap(context, uri)
                withContext(Dispatchers.Main) {
                    if (bmp != null) {
                        inputBitmap = bmp
                        markerPoints.clear()
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        ToolHeader(
            title = "Tap Counter",
            description = "Tap objects in photo to count and export PDF",
            icon = Icons.Default.CropFree,
            iconColor = Color(0xFFA855F7),
            onBackClicked = onBackClicked
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("TOTAL ITEMS COUNTED", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                        Text("${markerPoints.size}", fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(
                            onClick = { if (markerPoints.isNotEmpty()) markerPoints.removeAt(markerPoints.size - 1) },
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Undo", tint = MaterialTheme.colorScheme.onSurface)
                        }
                        IconButton(
                            onClick = { markerPoints.clear() },
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Icon(Icons.Default.RestartAlt, contentDescription = "Reset", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                val bmp = inputBitmap
                if (bmp != null) {
                    val scale = min(
                        maxWidth.value / bmp.width.toFloat().coerceAtLeast(1f),
                        maxHeight.value / bmp.height.toFloat().coerceAtLeast(1f)
                    )
                    val renderedW = (bmp.width * scale).coerceAtLeast(1f)
                    val renderedH = (bmp.height * scale).coerceAtLeast(1f)

                    Box(
                        modifier = Modifier
                            .size(width = renderedW.dp, height = renderedH.dp)
                            .onSizeChanged { imageCanvasSize = it }
                            .pointerInput(bmp) {
                                detectTapGestures { offset ->
                                    markerPoints.add(offset)
                                }
                            }
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Count scene",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.FillBounds
                        )

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            markerPoints.forEach { point ->
                                drawCircle(color = Color(0xFF16C7B5), radius = 16f, center = point)
                                drawCircle(color = Color.White, radius = 5f, center = point)
                            }
                        }
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Image, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(54.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Select a photo to count items", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = { imagePicker.launch("image/*") }) {
                            Text("Import Photo", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { imagePicker.launch("image/*") },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("Change Image", fontSize = 12.sp, maxLines = 1)
                }

                Button(
                    onClick = {
                        val bmp = inputBitmap
                        if (bmp == null) {
                            Toast.makeText(context, "Select an image first", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        isSaving = true
                        coroutineScope.launch(Dispatchers.IO) {
                            val rendered = bmp.copy(Bitmap.Config.ARGB_8888, true)
                            val canvas = Canvas(rendered)
                            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(22, 199, 181) }
                            val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE }
                            val cw = imageCanvasSize.width.coerceAtLeast(1).toFloat()
                            val ch = imageCanvasSize.height.coerceAtLeast(1).toFloat()
                            val rx = rendered.width / cw
                            val ry = rendered.height / ch
                            val dotR = (rendered.width * 0.015f).coerceAtLeast(10f)

                            markerPoints.forEach { pt ->
                                canvas.drawCircle(pt.x * rx, pt.y * ry, dotR, dotPaint)
                                canvas.drawCircle(pt.x * rx, pt.y * ry, dotR * 0.35f, centerPaint)
                            }

                            val pdfFile = PdfEngine.createPdfFromBitmaps(
                                context,
                                listOf(rendered),
                                "CountCam_${markerPoints.size}Items_${System.currentTimeMillis()}.pdf"
                            )
                            val doc = ScannedDocument(
                                title = pdfFile.name,
                                filePath = pdfFile.absolutePath,
                                fileType = "PDF",
                                fileSizeBytes = pdfFile.length(),
                                pageCount = 1,
                                category = "Documents",
                                extractedText = "CountCam Total Items: ${markerPoints.size}"
                            )
                            viewModel.addNewDocument(doc)
                            withContext(Dispatchers.Main) {
                                isSaving = false
                                Toast.makeText(context, "Saved count (${markerPoints.size} items) to Vault!", Toast.LENGTH_SHORT).show()
                                onBackClicked()
                            }
                        }
                    },
                    enabled = !isSaving && inputBitmap != null,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Text("Save Count PDF", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

// ==========================================
// 3. SMART ERASER (SMOOTH CONTINUOUS STROKES + PDF SAVE)
// ==========================================
private data class EraseStroke(
    val points: List<Offset>,
    val brushRadiusPx: Float
)

@Composable
fun SmartEraserToolScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onNavigateToDocPreview: (ScannedDocument) -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var inputBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var brushSize by remember { mutableFloatStateOf(28f) }
    val erasedStrokes = remember { mutableStateListOf<EraseStroke>() }
    val activePoints = remember { mutableStateListOf<Offset>() }
    var imageCanvasSize by remember { mutableStateOf(IntSize.Zero) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.pendingToolBitmap.value?.let { bmp ->
            inputBitmap = bmp
            erasedStrokes.clear()
            viewModel.pendingToolBitmap.value = null
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                val bmp = decodeSafeGalleryBitmap(context, uri)
                withContext(Dispatchers.Main) {
                    if (bmp != null) {
                        inputBitmap = bmp
                        erasedStrokes.clear()
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        ToolHeader(
            title = "White Brush Eraser",
            description = "Paint over stamps, stains, or unwanted marks with white",
            icon = Icons.Default.AutoAwesome,
            iconColor = Color(0xFF10B981),
            onBackClicked = onBackClicked
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                val bmp = inputBitmap
                if (bmp != null) {
                    val scale = min(
                        maxWidth.value / bmp.width.toFloat().coerceAtLeast(1f),
                        maxHeight.value / bmp.height.toFloat().coerceAtLeast(1f)
                    )
                    val renderedW = (bmp.width * scale).coerceAtLeast(1f)
                    val renderedH = (bmp.height * scale).coerceAtLeast(1f)

                    Box(
                        modifier = Modifier
                            .size(width = renderedW.dp, height = renderedH.dp)
                            .onSizeChanged { imageCanvasSize = it }
                            .pointerInput(bmp, brushSize) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        activePoints.clear()
                                        activePoints.add(start)
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        activePoints.add(change.position)
                                    },
                                    onDragEnd = {
                                        if (activePoints.isNotEmpty()) {
                                            erasedStrokes.add(EraseStroke(activePoints.toList(), brushSize))
                                        }
                                        activePoints.clear()
                                    },
                                    onDragCancel = {
                                        activePoints.clear()
                                    }
                                )
                            }
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Eraser target",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.FillBounds
                        )

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            erasedStrokes.forEach { stroke ->
                                if (stroke.points.size == 1) {
                                    drawCircle(color = Color.White, radius = stroke.brushRadiusPx, center = stroke.points[0])
                                } else if (stroke.points.size >= 2) {
                                    val path = Path().apply {
                                        moveTo(stroke.points[0].x, stroke.points[0].y)
                                        for (i in 1 until stroke.points.size) {
                                            lineTo(stroke.points[i].x, stroke.points[i].y)
                                        }
                                    }
                                    drawPath(
                                        path = path,
                                        color = Color.White,
                                        style = Stroke(width = stroke.brushRadiusPx * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }

                            if (activePoints.size == 1) {
                                drawCircle(color = Color.White, radius = brushSize, center = activePoints[0])
                            } else if (activePoints.size >= 2) {
                                val livePath = Path().apply {
                                    moveTo(activePoints[0].x, activePoints[0].y)
                                    for (i in 1 until activePoints.size) {
                                        lineTo(activePoints[i].x, activePoints[i].y)
                                    }
                                }
                                drawPath(
                                    path = livePath,
                                    color = Color.White,
                                    style = Stroke(width = brushSize * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Draw, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(54.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Select document photo to erase marks", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = { imagePicker.launch("image/*") }) {
                            Text("Open Image", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Brush: ${brushSize.toInt()}px", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.width(10.dp))
                Slider(
                    value = brushSize,
                    onValueChange = { brushSize = it },
                    valueRange = 10f..80f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { erasedStrokes.clear() }) {
                    Icon(Icons.Default.RestartAlt, contentDescription = "Clear", tint = MaterialTheme.colorScheme.error)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = {
                    val bmp = inputBitmap
                    if (bmp == null) {
                        Toast.makeText(context, "Select an image first", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isSaving = true
                    val strokesSnapshot = erasedStrokes.toList()
                    coroutineScope.launch(Dispatchers.IO) {
                        val cleaned = bmp.copy(Bitmap.Config.ARGB_8888, true)
                        val canvas = Canvas(cleaned)
                        val cw = imageCanvasSize.width.coerceAtLeast(1).toFloat()
                        val ch = imageCanvasSize.height.coerceAtLeast(1).toFloat()
                        val rx = cleaned.width / cw
                        val ry = cleaned.height / ch

                        strokesSnapshot.forEach { stroke ->
                            val radiusPx = stroke.brushRadiusPx * rx
                            if (stroke.points.size == 1) {
                                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE }
                                canvas.drawCircle(stroke.points[0].x * rx, stroke.points[0].y * ry, radiusPx, dotPaint)
                            } else if (stroke.points.size >= 2) {
                                val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                    color = AndroidColor.WHITE
                                    style = Paint.Style.STROKE
                                    strokeWidth = radiusPx * 2f
                                    strokeCap = Paint.Cap.ROUND
                                    strokeJoin = Paint.Join.ROUND
                                }
                                val path = AndroidPath().apply {
                                    moveTo(stroke.points[0].x * rx, stroke.points[0].y * ry)
                                    for (i in 1 until stroke.points.size) {
                                        lineTo(stroke.points[i].x * rx, stroke.points[i].y * ry)
                                    }
                                }
                                canvas.drawPath(path, strokePaint)
                            }
                        }

                        val pdfFile = PdfEngine.createPdfFromBitmaps(
                            context,
                            listOf(cleaned),
                            "Cleaned_Doc_${System.currentTimeMillis()}.pdf"
                        )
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
                            isSaving = false
                            Toast.makeText(context, "Cleaned document saved to Vault!", Toast.LENGTH_SHORT).show()
                            onNavigateToDocPreview(doc)
                        }
                    }
                },
                enabled = !isSaving && inputBitmap != null,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(Icons.Default.Check, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Apply & Save Cleaned PDF", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ==========================================
// 4. TIMESTAMP CAMERA STAMP SETTINGS
// ==========================================
@Composable
fun TimestampToolScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit
) {
    val context = LocalContext.current
    val savedLabel by viewModel.customTimestampLabel.collectAsState()
    var customLabel by remember(savedLabel) { mutableStateOf(savedLabel) }

    val formattedDate = remember {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding()
    ) {
        ToolHeader(
            title = "Timestamp Camera Stamp",
            description = "Customize label burned with live date & time on scans",
            icon = Icons.Default.Timer,
            iconColor = Color(0xFFF97316),
            onBackClicked = onBackClicked
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text("LIVE STAMP PREVIEW", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0F172A))
                            .padding(14.dp)
                    ) {
                        Column {
                            Text(customLabel.ifBlank { "VERIFIED DOCUMENT SCAN" }, color = Color(0xFF16C7B5), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("DATE: $formattedDate", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = customLabel,
                onValueChange = { customLabel = it },
                label = { Text("Custom Stamp Label") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    viewModel.setCustomTimestampLabel(customLabel)
                    Toast.makeText(context, "Timestamp label saved! Use Timestamp mode in Camera.", Toast.LENGTH_SHORT).show()
                    onBackClicked()
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save Timestamp Label", fontWeight = FontWeight.Bold)
            }
        }
    }
}
