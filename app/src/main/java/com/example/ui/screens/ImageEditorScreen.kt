package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ScannedDocument
import com.example.ui.ScanProViewModel
import com.example.util.DocumentFilterMode
import com.example.util.OpenCvDocumentDetector
import com.example.util.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

private fun decodeSampledBitmapFromFile(file: File, maxDim: Int = 2048): Bitmap? {
    if (!file.exists()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sampleSize = 1
    val longest = max(bounds.outWidth, bounds.outHeight)
    while (longest / sampleSize > maxDim) {
        sampleSize *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return BitmapFactory.decodeFile(file.absolutePath, opts)
}

private fun applyImageEditorFilter(src: Bitmap, filterName: String): Bitmap {
    return when (filterName.trim().lowercase()) {
        "original" -> src
        "magic color" -> OpenCvDocumentDetector.applyFilter(src, DocumentFilterMode.MAGIC_COLOR)
        "grayscale" -> OpenCvDocumentDetector.applyFilter(src, DocumentFilterMode.GRAYSCALE)
        "b&w" -> OpenCvDocumentDetector.applyFilter(src, DocumentFilterMode.BLACK_AND_WHITE)
        "invert" -> OpenCvDocumentDetector.applyFilter(src, DocumentFilterMode.INVERT)
        "vintage" -> {
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val sepiaMatrix = ColorMatrix(
                floatArrayOf(
                    0.393f, 0.769f, 0.189f, 0f, 0f,
                    0.349f, 0.686f, 0.168f, 0f, 0f,
                    0.272f, 0.534f, 0.131f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(sepiaMatrix)
            }
            canvas.drawBitmap(src, 0f, 0f, paint)
            out
        }
        else -> src
    }
}

private fun applyRotationToBitmap(src: Bitmap, rotationAngle: Float): Bitmap {
    if (rotationAngle % 360f == 0f) return src
    val matrix = Matrix().apply { postRotate(rotationAngle) }
    return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
}

@Composable
fun ImageEditorScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeDocument by viewModel.activeDocument.collectAsState()
    val doc = activeDocument ?: return

    var imageBitmap by remember(doc.filePath) { mutableStateOf<Bitmap?>(null) }
    var previewFiltered by remember { mutableStateOf<Bitmap?>(null) }
    var rotationAngle by remember { mutableFloatStateOf(0f) }
    var selectedFilter by remember { mutableStateOf("Original") }
    var qualityCompression by remember { mutableFloatStateOf(85f) }
    var isSaving by remember { mutableStateOf(false) }

    var showOcrDialog by remember { mutableStateOf(false) }
    var ocrExtractedText by remember { mutableStateOf("") }
    var isOcrProcessing by remember { mutableStateOf(false) }

    // Safe background image load
    LaunchedEffect(doc.filePath) {
        imageBitmap = withContext(Dispatchers.IO) {
            decodeSampledBitmapFromFile(File(doc.filePath))
        }
    }

    // Background filter rendering for smooth UI
    LaunchedEffect(imageBitmap, selectedFilter) {
        val src = imageBitmap
        previewFiltered = if (src != null) {
            withContext(Dispatchers.IO) {
                applyImageEditorFilter(src, selectedFilter)
            }
        } else {
            null
        }
    }

    if (showOcrDialog) {
        AlertDialog(
            onDismissRequest = { showOcrDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFF0EA5E9))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("OCR Image Text Recognition", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                if (isOcrProcessing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Extracting text from image...")
                    }
                } else {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(ocrExtractedText, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOcrDialog = false }) { Text("Close") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1E293B))
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(onClick = onBackClicked) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF0EA5E9).copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Image, contentDescription = null, tint = Color(0xFF0EA5E9), modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Image Studio (${doc.fileType})",
                        fontSize = 11.sp,
                        color = Color(0xFF94A3B8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        isOcrProcessing = true
                        showOcrDialog = true
                        viewModel.extractTextFromDocument(doc) { text ->
                            ocrExtractedText = text
                            isOcrProcessing = false
                        }
                    }
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = "OCR Text", tint = Color(0xFFA855F7))
                }

                IconButton(
                    enabled = !isSaving && imageBitmap != null,
                    onClick = {
                        val bmp = imageBitmap ?: return@IconButton
                        isSaving = true
                        scope.launch(Dispatchers.IO) {
                            val processed = applyRotationToBitmap(applyImageEditorFilter(bmp, selectedFilter), rotationAngle)
                            val pdfFile = PdfEngine.createPdfFromBitmaps(
                                context,
                                listOf(processed),
                                "${doc.title.substringBeforeLast(".")}_Image.pdf"
                            )
                            val newDoc = ScannedDocument(
                                title = pdfFile.name,
                                filePath = pdfFile.absolutePath,
                                fileType = "PDF",
                                fileSizeBytes = pdfFile.length(),
                                createdAt = System.currentTimeMillis()
                            )
                            viewModel.addNewDocument(newDoc)
                            withContext(Dispatchers.Main) {
                                isSaving = false
                                Toast.makeText(context, "Exported PDF: ${pdfFile.name}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = "Convert PDF", tint = Color(0xFFEF4444))
                }

                IconButton(
                    enabled = !isSaving && imageBitmap != null,
                    onClick = {
                        val bmp = imageBitmap ?: return@IconButton
                        isSaving = true
                        scope.launch(Dispatchers.IO) {
                            val result = runCatching {
                                val finalBmp = applyRotationToBitmap(applyImageEditorFilter(bmp, selectedFilter), rotationAngle)
                                val targetFile = if (doc.id < 0L && !File(doc.filePath).canWrite()) {
                                    val dir = File(context.filesDir, "scans").apply { if (!exists()) mkdirs() }
                                    File(dir, "${doc.title.substringBeforeLast(".")}_Edited.jpg")
                                } else {
                                    File(doc.filePath).also { it.parentFile?.mkdirs() }
                                }
                                val isPng = targetFile.extension.equals("png", ignoreCase = true)
                                FileOutputStream(targetFile).use { out ->
                                    finalBmp.compress(
                                        if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                                        qualityCompression.toInt(),
                                        out
                                    )
                                }
                                targetFile
                            }
                            withContext(Dispatchers.Main) {
                                isSaving = false
                                result.onSuccess { savedFile ->
                                    val updated = doc.copy(
                                        filePath = savedFile.absolutePath,
                                        fileSizeBytes = savedFile.length(),
                                        updatedAt = System.currentTimeMillis()
                                    )
                                    if (doc.id > 0L) {
                                        viewModel.saveDocumentChanges(updated)
                                    } else {
                                        viewModel.addNewDocument(updated.copy(id = 0L))
                                    }
                                    Toast.makeText(context, "Saved with $selectedFilter filter!", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, "Save failed: ${err.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Icon(Icons.Default.Save, contentDescription = "Save Image", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Main Image Canvas Container
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            val disp = previewFiltered
            if (disp != null) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Image(
                        bitmap = disp.asImageBitmap(),
                        contentDescription = "Editing Image",
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = rotationAngle },
                        contentScale = ContentScale.Fit
                    )
                }
            } else {
                CircularProgressIndicator(color = Color.White)
            }
        }

        // Bottom Image Tool Controls Bar (Responsive 2-row controls, zero overflow)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1E293B))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Visual Filters", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Original", "Magic Color", "Grayscale", "B&W", "Vintage", "Invert").forEach { filter ->
                    val isSel = selectedFilter == filter
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) MaterialTheme.colorScheme.primary else Color(0xFF334155))
                            .clickable { selectedFilter = filter }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(filter, fontSize = 12.sp, color = Color.White, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { rotationAngle = (rotationAngle + 90f) % 360f }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.RotateRight, contentDescription = "Rotate", tint = Color.White, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Rotate 90°", fontSize = 12.sp, color = Color.White)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val bmp = imageBitmap ?: return@clickable
                            scope.launch(Dispatchers.IO) {
                                val quad = OpenCvDocumentDetector.detectDocumentEdges(bmp)
                                val cropped = OpenCvDocumentDetector.cropAndWarpPerspective(bmp, quad)
                                withContext(Dispatchers.Main) {
                                    imageBitmap = cropped
                                    Toast.makeText(context, "Document Edges Cropped!", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.Crop, contentDescription = "Auto Crop", tint = Color(0xFF00F2FE), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Auto Crop", fontSize = 12.sp, color = Color(0xFF00F2FE), fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Quality: ${qualityCompression.toInt()}%", fontSize = 12.sp, color = Color.White)
                Spacer(modifier = Modifier.width(10.dp))
                Slider(
                    value = qualityCompression,
                    onValueChange = { qualityCompression = it },
                    valueRange = 20f..100f,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
