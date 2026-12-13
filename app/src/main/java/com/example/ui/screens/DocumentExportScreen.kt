package com.example.ui.screens

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.print.PrintHelper
import com.example.data.local.ScannedDocument
import com.example.ui.ScanProViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

enum class ExportFormatType {
    PDF,
    JPG,
    PNG,
    ALL_IMAGES
}

enum class PdfPageSizeOption {
    A4,
    LETTER,
    ORIGINAL
}

enum class PageOrientationOption {
    PORTRAIT,
    LANDSCAPE
}

private fun buildConfiguredPdf(
    context: Context,
    pages: List<Bitmap>,
    cleanFileName: String,
    pageSize: PdfPageSizeOption,
    orientation: PageOrientationOption,
    compressPdf: Boolean
): File {
    val docsDir = File(context.filesDir, "scans").apply { if (!exists()) mkdirs() }
    var outFile = File(docsDir, "$cleanFileName.pdf")
    var suffix = 1
    while (outFile.exists()) {
        outFile = File(docsDir, "${cleanFileName}_$suffix.pdf")
        suffix++
    }

    val pdfDoc = PdfDocument()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    pages.forEachIndexed { idx, rawBmp ->
        val bmpToDraw = if (compressPdf) {
            val maxDim = 1400
            val longest = max(rawBmp.width, rawBmp.height)
            val scaled = if (longest > maxDim) {
                val ratio = maxDim.toFloat() / longest
                Bitmap.createScaledBitmap(
                    rawBmp,
                    max(1, (rawBmp.width * ratio).toInt()),
                    max(1, (rawBmp.height * ratio).toInt()),
                    true
                )
            } else rawBmp
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 65, baos)
            val bytes = baos.toByteArray()
            if (scaled !== rawBmp) scaled.recycle()
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: rawBmp
        } else {
            rawBmp
        }

        val (pageW, pageH) = when (pageSize) {
            PdfPageSizeOption.A4 -> {
                if (orientation == PageOrientationOption.LANDSCAPE) 842 to 595 else 595 to 842
            }
            PdfPageSizeOption.LETTER -> {
                if (orientation == PageOrientationOption.LANDSCAPE) 792 to 612 else 612 to 792
            }
            PdfPageSizeOption.ORIGINAL -> {
                val w = bmpToDraw.width.coerceAtLeast(1)
                val h = bmpToDraw.height.coerceAtLeast(1)
                if (orientation == PageOrientationOption.LANDSCAPE && h > w) h to w
                else if (orientation == PageOrientationOption.PORTRAIT && w > h) h to w
                else w to h
            }
        }

        val page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create())
        val canvas: Canvas = page.canvas
        canvas.drawColor(AndroidColor.WHITE)

        val margin = if (pageSize == PdfPageSizeOption.ORIGINAL) 0f else 18f
        val availW = (pageW - margin * 2).coerceAtLeast(1f)
        val availH = (pageH - margin * 2).coerceAtLeast(1f)
        val scale = min(availW / bmpToDraw.width.toFloat(), availH / bmpToDraw.height.toFloat())
        val drawW = bmpToDraw.width * scale
        val drawH = bmpToDraw.height * scale
        val left = margin + (availW - drawW) / 2f
        val top = margin + (availH - drawH) / 2f

        val srcRect = Rect(0, 0, bmpToDraw.width, bmpToDraw.height)
        val dstRect = Rect(left.toInt(), top.toInt(), (left + drawW).toInt(), (top + drawH).toInt())
        canvas.drawBitmap(bmpToDraw, srcRect, dstRect, paint)
        pdfDoc.finishPage(page)

        if (bmpToDraw !== rawBmp) bmpToDraw.recycle()
    }

    FileOutputStream(outFile).use { out ->
        pdfDoc.writeTo(out)
    }
    pdfDoc.close()
    return outFile
}

private fun printPdfFile(context: Context, pdfFile: File, jobName: String) {
    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
    val adapter = object : PrintDocumentAdapter() {
        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback?,
            extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback?.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder(pdfFile.name)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build()
            callback?.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor?,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback?
        ) {
            try {
                FileInputStream(pdfFile).use { input ->
                    FileOutputStream(destination!!.fileDescriptor).use { output ->
                        input.copyTo(output)
                    }
                }
                callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback?.onWriteFailed(e.message)
            }
        }
    }
    printManager.print(jobName, adapter, null)
}

private fun saveFilesToPublicDownloads(context: Context, files: List<File>, mimeType: String): Int {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return -1
    var saved = 0
    files.filter { it.exists() }.forEach { file ->
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ScanPro")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().use { it.copyTo(out) }
                }
                saved++
            }
        }
    }
    return saved
}

@Composable
fun DocumentExportScreen(
    viewModel: ScanProViewModel,
    pages: List<Bitmap>,
    initialTitle: String,
    onBackToEditor: () -> Unit,
    onDoneOpenDocument: (ScannedDocument) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var docTitle by remember { mutableStateOf(initialTitle) }
    var isRenaming by remember { mutableStateOf(false) }
    var tempRenameText by remember { mutableStateOf(docTitle) }

    var selectedFormat by remember { mutableStateOf(ExportFormatType.PDF) }
    var selectedPageSize by remember { mutableStateOf(PdfPageSizeOption.A4) }
    var selectedOrientation by remember { mutableStateOf(PageOrientationOption.PORTRAIT) }
    var imageQualityPercent by remember { mutableFloatStateOf(85f) }
    var isCompressPdf by remember { mutableStateOf(false) }

    var isExporting by remember { mutableStateOf(false) }
    var exportStatusNote by remember { mutableStateOf<String?>(null) }
    var savedResultDocument by remember { mutableStateOf<ScannedDocument?>(null) }
    var savedAllFiles by remember { mutableStateOf<List<File>>(emptyList()) }

    val totalPages = pages.size
    val firstPreviewBitmap = pages.firstOrNull()

    val estimatedKb = remember(pages, selectedFormat, imageQualityPercent, isCompressPdf) {
        val pdfBase = if (isCompressPdf) 140 else 260
        val baseKbPerPage = when (selectedFormat) {
            ExportFormatType.PDF -> pdfBase
            ExportFormatType.PNG -> 580
            ExportFormatType.JPG -> (220 * (imageQualityPercent / 100f)).toInt()
            ExportFormatType.ALL_IMAGES -> (220 * (imageQualityPercent / 100f)).toInt()
        }
        when (selectedFormat) {
            ExportFormatType.JPG, ExportFormatType.PNG -> baseKbPerPage
            ExportFormatType.PDF, ExportFormatType.ALL_IMAGES -> baseKbPerPage * totalPages
        }
    }

    val safFileSaverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            if (selectedFormat == ExportFormatType.PDF) "application/pdf"
            else if (selectedFormat == ExportFormatType.PNG) "image/png"
            else "image/jpeg"
        )
    ) { uri: Uri? ->
        if (uri != null && savedResultDocument != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val srcFile = File(savedResultDocument!!.filePath)
                    context.contentResolver.openOutputStream(uri)?.use { outStream ->
                        srcFile.inputStream().use { inStream -> inStream.copyTo(outStream) }
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Saved file to device storage successfully!", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Storage save failed: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    BackHandler {
        onBackToEditor()
    }

    if (isRenaming) {
        AlertDialog(
            onDismissRequest = { isRenaming = false },
            containerColor = Color(0xFF1E293B),
            title = { Text("Rename Document", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = tempRenameText,
                    onValueChange = { tempRenameText = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (tempRenameText.isNotBlank()) {
                            docTitle = tempRenameText.trim()
                        }
                        isRenaming = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16C7B5))
                ) {
                    Text("OK", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { isRenaming = false }) { Text("Cancel", color = Color.Gray) }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0E17))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackToEditor,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1E293B))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to Editor",
                    tint = Color.White
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text("Export Document", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("PDF, Image & Print Settings", color = Color(0xFF16C7B5), fontSize = 11.sp)
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1E2A)),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFF16C7B5).copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (firstPreviewBitmap != null) {
                        Image(
                            bitmap = firstPreviewBitmap.asImageBitmap(),
                            contentDescription = "Preview",
                            modifier = Modifier
                                .size(width = 64.dp, height = 80.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = docTitle,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Rename",
                                tint = Color(0xFF16C7B5),
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        tempRenameText = docTitle
                                        isRenaming = true
                                    }
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Total Pages: $totalPages", color = Color(0xFF94A3B8), fontSize = 12.sp)
                        Text("Estimated Size: ~$estimatedKb KB", color = Color(0xFF16C7B5), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1724)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("1. Choose Export Format", color = Color(0xFF16C7B5), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val formats = listOf(
                            ExportFormatType.PDF to "PDF Document",
                            ExportFormatType.JPG to "JPG (Page 1)",
                            ExportFormatType.PNG to "PNG (Page 1)",
                            ExportFormatType.ALL_IMAGES to "All Pages (JPGs)"
                        )

                        formats.forEach { (type, label) ->
                            val isSel = selectedFormat == type
                            FilterChip(
                                selected = isSel,
                                onClick = {
                                    selectedFormat = type
                                    savedResultDocument = null
                                    savedAllFiles = emptyList()
                                },
                                label = { Text(label, fontSize = 11.sp) },
                                leadingIcon = if (isSel) {
                                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                } else null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF16C7B5),
                                    selectedLabelColor = Color.Black,
                                    containerColor = Color(0xFF1E293B),
                                    labelColor = Color.White
                                )
                            )
                        }
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1724)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    if (selectedFormat == ExportFormatType.PDF) {
                        Text("2. PDF Page Dimensions & Orientation", color = Color(0xFF16C7B5), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                PdfPageSizeOption.A4 to "A4 Fit",
                                PdfPageSizeOption.LETTER to "Letter",
                                PdfPageSizeOption.ORIGINAL to "Original"
                            ).forEach { (size, label) ->
                                val isSel = selectedPageSize == size
                                FilterChip(
                                    selected = isSel,
                                    onClick = { selectedPageSize = size },
                                    label = { Text(label, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFF16C7B5),
                                        selectedLabelColor = Color.Black,
                                        containerColor = Color(0xFF1E293B),
                                        labelColor = Color.White
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                PageOrientationOption.PORTRAIT to "Portrait",
                                PageOrientationOption.LANDSCAPE to "Landscape"
                            ).forEach { (orient, label) ->
                                val isSel = selectedOrientation == orient
                                FilterChip(
                                    selected = isSel,
                                    onClick = { selectedOrientation = orient },
                                    label = { Text(label, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFF16C7B5),
                                        selectedLabelColor = Color.Black,
                                        containerColor = Color(0xFF1E293B),
                                        labelColor = Color.White
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Compress PDF", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Reduce file size for easy sharing", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            }
                            Switch(
                                checked = isCompressPdf,
                                onCheckedChange = { isCompressPdf = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF16C7B5))
                            )
                        }
                    } else {
                        Text("2. Image Quality (${imageQualityPercent.toInt()}%)", color = Color(0xFF16C7B5), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Slider(
                            value = imageQualityPercent,
                            onValueChange = { imageQualityPercent = it },
                            valueRange = 30f..100f,
                            colors = SliderDefaults.colors(thumbColor = Color(0xFF16C7B5), activeTrackColor = Color(0xFF16C7B5))
                        )
                    }
                }
            }

            if (isExporting) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1E2A)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFF16C7B5), RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(color = Color(0xFF16C7B5), modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = exportStatusNote ?: "Compiling document pages...",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (savedResultDocument != null) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1724)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, Color(0xFF16C7B5), RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (savedAllFiles.size > 1) "${savedAllFiles.size} Files Ready in Vault!" else "Ready in Local Vault!",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }

                        val totalSavedKb = savedAllFiles.sumOf { it.length() } / 1024
                        Text(
                            text = "Saved: ${savedResultDocument!!.title} (${totalSavedKb.coerceAtLeast(1)} KB)",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        // Compact responsive action row — never wraps/clips on 320dp-360dp phones
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                        scope.launch(Dispatchers.IO) {
                                            val mime = when (selectedFormat) {
                                                ExportFormatType.PDF -> "application/pdf"
                                                ExportFormatType.PNG -> "image/png"
                                                else -> "image/jpeg"
                                            }
                                            val count = saveFilesToPublicDownloads(context, savedAllFiles, mime)
                                            withContext(Dispatchers.Main) {
                                                Toast.makeText(
                                                    context,
                                                    if (count > 0) "Saved $count file(s) to Downloads/ScanPro" else "Failed to save to Downloads",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    } else {
                                        val ext = when (selectedFormat) {
                                            ExportFormatType.PDF -> "pdf"
                                            ExportFormatType.PNG -> "png"
                                            else -> "jpg"
                                        }
                                        safFileSaverLauncher.launch("${docTitle.replace(" ", "_")}.$ext")
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B)),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save", fontSize = 12.sp, maxLines = 1, softWrap = false)
                            }

                            Button(
                                onClick = {
                                    val filesToShare = savedAllFiles.filter { it.exists() }
                                    if (filesToShare.isEmpty()) return@Button
                                    val mime = when (selectedFormat) {
                                        ExportFormatType.PDF -> "application/pdf"
                                        ExportFormatType.PNG -> "image/png"
                                        else -> "image/jpeg"
                                    }
                                    if (filesToShare.size == 1) {
                                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", filesToShare.first())
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = mime
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Share Document"))
                                    } else {
                                        val uris = ArrayList<Uri>()
                                        filesToShare.forEach { f ->
                                            uris.add(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f))
                                        }
                                        val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                            type = mime
                                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Share ${uris.size} Images"))
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B)),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Share", fontSize = 12.sp, maxLines = 1, softWrap = false)
                            }

                            Button(
                                onClick = {
                                    val pdfFile = savedAllFiles.firstOrNull()
                                    if (selectedFormat == ExportFormatType.PDF && pdfFile != null && pdfFile.exists()) {
                                        printPdfFile(context, pdfFile, docTitle)
                                    } else {
                                        val bmp = pages.firstOrNull()
                                        if (bmp != null) {
                                            PrintHelper(context).apply {
                                                scaleMode = PrintHelper.SCALE_MODE_FIT
                                            }.printBitmap(docTitle, bmp)
                                        } else {
                                            Toast.makeText(context, "No printable page available", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B)),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Print", fontSize = 12.sp, maxLines = 1, softWrap = false)
                            }
                        }

                        Button(
                            onClick = { onDoneOpenDocument(savedResultDocument!!) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16C7B5), contentColor = Color.Black),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Default.OpenInNew, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Open in Vault", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Button(
                onClick = {
                    isExporting = true
                    exportStatusNote = "Rendering ${pages.size} page(s) & saving..."
                    scope.launch(Dispatchers.IO) {
                        try {
                            val cleanName = docTitle.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").ifBlank { "ScanPro_Doc" }
                            val docsDir = File(context.filesDir, "scans").apply { if (!exists()) mkdirs() }

                            val generatedFiles = mutableListOf<File>()
                            val createdDocs = mutableListOf<ScannedDocument>()

                            when (selectedFormat) {
                                ExportFormatType.PDF -> {
                                    val pdfFile = buildConfiguredPdf(
                                        context = context,
                                        pages = pages,
                                        cleanFileName = cleanName,
                                        pageSize = selectedPageSize,
                                        orientation = selectedOrientation,
                                        compressPdf = isCompressPdf
                                    )
                                    generatedFiles.add(pdfFile)
                                    createdDocs.add(
                                        ScannedDocument(
                                            title = pdfFile.name,
                                            filePath = pdfFile.absolutePath,
                                            fileType = "PDF",
                                            fileSizeBytes = pdfFile.length(),
                                            pageCount = pages.size,
                                            category = "Documents",
                                            createdAt = System.currentTimeMillis()
                                        )
                                    )
                                }

                                ExportFormatType.JPG, ExportFormatType.PNG -> {
                                    val isPng = selectedFormat == ExportFormatType.PNG
                                    val ext = if (isPng) "png" else "jpg"
                                    val format = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                                    var imgFile = File(docsDir, "${cleanName}_Page1.$ext")
                                    var c = 1
                                    while (imgFile.exists()) {
                                        imgFile = File(docsDir, "${cleanName}_Page1_$c.$ext")
                                        c++
                                    }
                                    FileOutputStream(imgFile).use { out ->
                                        pages.first().compress(format, imageQualityPercent.toInt(), out)
                                    }
                                    generatedFiles.add(imgFile)
                                    createdDocs.add(
                                        ScannedDocument(
                                            title = imgFile.name,
                                            filePath = imgFile.absolutePath,
                                            fileType = ext.uppercase(),
                                            fileSizeBytes = imgFile.length(),
                                            pageCount = 1,
                                            category = "Images",
                                            createdAt = System.currentTimeMillis()
                                        )
                                    )
                                }

                                ExportFormatType.ALL_IMAGES -> {
                                    pages.forEachIndexed { idx, bmp ->
                                        var imgFile = File(docsDir, "${cleanName}_Page${idx + 1}.jpg")
                                        var c = 1
                                        while (imgFile.exists()) {
                                            imgFile = File(docsDir, "${cleanName}_Page${idx + 1}_$c.jpg")
                                            c++
                                        }
                                        FileOutputStream(imgFile).use { out ->
                                            bmp.compress(Bitmap.CompressFormat.JPEG, imageQualityPercent.toInt(), out)
                                        }
                                        generatedFiles.add(imgFile)
                                        createdDocs.add(
                                            ScannedDocument(
                                                title = imgFile.name,
                                                filePath = imgFile.absolutePath,
                                                fileType = "JPG",
                                                fileSizeBytes = imgFile.length(),
                                                pageCount = 1,
                                                category = "Images",
                                                createdAt = System.currentTimeMillis()
                                            )
                                        )
                                    }
                                }
                            }

                            createdDocs.forEach { viewModel.addNewDocument(it) }
                            viewModel.clearCapturedBitmaps()

                            withContext(Dispatchers.Main) {
                                isExporting = false
                                savedAllFiles = generatedFiles
                                savedResultDocument = createdDocs.firstOrNull()
                                Toast.makeText(
                                    context,
                                    "Saved ${createdDocs.size} file(s) to ScanPro AI Vault!",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        } catch (e: Exception) {
                            withContext(Dispatchers.Main) {
                                isExporting = false
                                Toast.makeText(context, "Export failed: ${e.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                enabled = !isExporting && pages.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16C7B5), contentColor = Color.Black),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                if (isExporting) {
                    CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(22.dp))
                } else {
                    Icon(Icons.Default.CheckCircle, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when (selectedFormat) {
                            ExportFormatType.PDF -> "Save as PDF"
                            ExportFormatType.ALL_IMAGES -> "Save All ${pages.size} JPGs"
                            else -> "Save Image File"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}
