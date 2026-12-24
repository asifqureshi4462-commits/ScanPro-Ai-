package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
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
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.StringReader
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.max
import kotlin.math.min

private fun getDisplayNameForUri(context: Context, uri: Uri, fallback: String): String {
    var result: String? = null
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) result = c.getString(idx)
            }
        }
    }
    return result?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast("/") ?: fallback
}

private fun decodeSampledUriBitmap(context: Context, uri: Uri, maxDim: Int = 1800): Bitmap? {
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

private fun readWordDocumentFromUri(context: Context, uri: Uri, fileName: String): String {
    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
    if (ext == "docx") {
        val sb = StringBuilder()
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ZipInputStream(stream).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (entry.name == "word/document.xml") {
                            val xml = zis.bufferedReader().readText()
                            val plain = xml
                                .replace(Regex("</w:p>"), "\n")
                                .replace(Regex("<[^>]+>"), "")
                                .replace("&amp;", "&")
                                .replace("&lt;", "<")
                                .replace("&gt;", ">")
                            sb.append(plain.trim())
                            break
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
        }
        return sb.toString().ifBlank { "Could not read text from DOCX file." }
    }
    return context.contentResolver.openInputStream(uri)?.use { stream ->
        BufferedReader(InputStreamReader(stream)).readText()
    } ?: "No data read"
}

private fun readSpreadsheetFromUri(context: Context, uri: Uri, fileName: String): String {
    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
    if (ext == "xlsx") {
        val shared = mutableListOf<String>()
        val sheetXmls = mutableListOf<String>()
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ZipInputStream(stream).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (entry.name == "xl/sharedStrings.xml") {
                            val xml = zis.bufferedReader().readText()
                            val p = Xml.newPullParser()
                            p.setInput(StringReader(xml))
                            var ev = p.eventType
                            var inSi = false
                            var inT = false
                            val buf = StringBuilder()
                            while (ev != XmlPullParser.END_DOCUMENT) {
                                when (ev) {
                                    XmlPullParser.START_TAG -> {
                                        if (p.name == "si") { inSi = true; buf.clear() }
                                        else if (p.name == "t" && inSi) inT = true
                                    }
                                    XmlPullParser.TEXT -> if (inSi && inT) buf.append(p.text)
                                    XmlPullParser.END_TAG -> {
                                        if (p.name == "t") inT = false
                                        else if (p.name == "si") { inSi = false; shared.add(buf.toString()) }
                                    }
                                }
                                ev = p.next()
                            }
                        } else if (entry.name.startsWith("xl/worksheets/sheet") && entry.name.endsWith(".xml")) {
                            sheetXmls.add(zis.bufferedReader().readText())
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
        }
        if (sheetXmls.isNotEmpty()) {
            val sb = StringBuilder()
            sheetXmls.forEach { xml ->
                runCatching {
                    val p = Xml.newPullParser()
                    p.setInput(StringReader(xml))
                    var ev = p.eventType
                    var inRow = false
                    var cType = ""
                    var inVal = false
                    val valBuf = StringBuilder()
                    val rowCells = mutableListOf<String>()
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        when (ev) {
                            XmlPullParser.START_TAG -> when (p.name) {
                                "row" -> { inRow = true; rowCells.clear() }
                                "c" -> { cType = p.getAttributeValue(null, "t").orEmpty(); valBuf.clear() }
                                "v", "t" -> { inVal = true; valBuf.clear() }
                            }
                            XmlPullParser.TEXT -> if (inRow && inVal) valBuf.append(p.text)
                            XmlPullParser.END_TAG -> when (p.name) {
                                "v", "t" -> inVal = false
                                "c" -> {
                                    val raw = valBuf.toString()
                                    val text = if (cType == "s") {
                                        val idx = raw.toIntOrNull()
                                        if (idx != null && idx in shared.indices) shared[idx] else raw
                                    } else raw
                                    if (text.isNotEmpty()) rowCells.add(text)
                                }
                                "row" -> {
                                    inRow = false
                                    if (rowCells.isNotEmpty()) sb.append(rowCells.joinToString(" | ")).append("\n")
                                }
                            }
                        }
                        ev = p.next()
                    }
                }
            }
            if (sb.isNotBlank()) return sb.toString().trim()
        }
        return "Could not parse XLSX data."
    }
    return context.contentResolver.openInputStream(uri)?.use { stream ->
        BufferedReader(InputStreamReader(stream)).readText()
    } ?: "No data read"
}

@Composable
fun ToolHeader(
    title: String,
    description: String,
    icon: ImageVector,
    iconColor: Color,
    badgeText: String? = null,
    onBackClicked: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            IconButton(onClick = onBackClicked) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = description,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ==========================================
// EXCEL / XLSX / CSV TO PDF SCREEN
// ==========================================
@Composable
fun ExcelToPdfToolScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onNavigateToDocPreview: (ScannedDocument) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var selectedFileName by remember { mutableStateOf<String?>(null) }
    var fileContent by remember { mutableStateOf<String?>(null) }
    var isConverting by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                val name = getDisplayNameForUri(context, uri, "Spreadsheet.csv")
                val text = readSpreadsheetFromUri(context, uri, name)
                withContext(Dispatchers.Main) {
                    selectedFileName = name
                    fileContent = text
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
            title = "Excel / CSV to PDF",
            description = "Convert .xlsx, .csv & tables into PDF",
            icon = Icons.Default.TableChart,
            iconColor = Color(0xFF10B981),
            onBackClicked = onBackClicked
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Select Spreadsheet (.xlsx, .csv, .txt)", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { filePicker.launch(arrayOf("text/*", "application/*")) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Folder, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (selectedFileName != null) "Change: $selectedFileName" else "Browse Spreadsheet File",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (fileContent != null) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Spreadsheet Data Preview:", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(fileContent!!, color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp)
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val content = fileContent
                    if (content.isNullOrBlank()) {
                        Toast.makeText(context, "Select a spreadsheet file first", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isConverting = true
                    coroutineScope.launch(Dispatchers.IO) {
                        val title = (selectedFileName ?: "Spreadsheet_Export").substringBeforeLast(".")
                        val pdfFile = PdfEngine.createPdfFromText(context, title, content)
                        val doc = ScannedDocument(
                            title = pdfFile.name,
                            filePath = pdfFile.absolutePath,
                            fileType = "PDF",
                            fileSizeBytes = pdfFile.length(),
                            pageCount = 1,
                            category = "Spreadsheets",
                            createdAt = System.currentTimeMillis()
                        )
                        viewModel.addNewDocument(doc)
                        withContext(Dispatchers.Main) {
                            isConverting = false
                            Toast.makeText(context, "Rendered Spreadsheet to PDF!", Toast.LENGTH_SHORT).show()
                            onNavigateToDocPreview(doc)
                        }
                    }
                },
                enabled = !isConverting && fileContent != null,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                if (isConverting) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
                } else {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Render Spreadsheet to PDF", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ==========================================
// WORD / DOCX / TXT TO PDF SCREEN
// ==========================================
@Composable
fun WordToPdfToolScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onNavigateToDocPreview: (ScannedDocument) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var selectedFileName by remember { mutableStateOf<String?>(null) }
    var fileContent by remember { mutableStateOf<String?>(null) }
    var isConverting by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                val name = getDisplayNameForUri(context, uri, "Document.docx")
                val text = readWordDocumentFromUri(context, uri, name)
                withContext(Dispatchers.Main) {
                    selectedFileName = name
                    fileContent = text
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
            title = "Word / TXT to PDF",
            description = "Convert .docx & text documents into PDF",
            icon = Icons.Default.Description,
            iconColor = Color(0xFF2563EB),
            onBackClicked = onBackClicked
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Select Document File (.docx, .txt, .rtf)", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { filePicker.launch(arrayOf("text/*", "application/*")) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Folder, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (selectedFileName != null) "Change: $selectedFileName" else "Browse Document File",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (fileContent != null) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Document Text Preview:", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(fileContent!!, color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp)
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val content = fileContent
                    if (content.isNullOrBlank()) {
                        Toast.makeText(context, "Select a document file first", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isConverting = true
                    coroutineScope.launch(Dispatchers.IO) {
                        val title = (selectedFileName ?: "Word_Document").substringBeforeLast(".")
                        val pdfFile = PdfEngine.createPdfFromText(context, title, content)
                        val doc = ScannedDocument(
                            title = pdfFile.name,
                            filePath = pdfFile.absolutePath,
                            fileType = "PDF",
                            fileSizeBytes = pdfFile.length(),
                            pageCount = 1,
                            category = "Documents",
                            createdAt = System.currentTimeMillis()
                        )
                        viewModel.addNewDocument(doc)
                        withContext(Dispatchers.Main) {
                            isConverting = false
                            Toast.makeText(context, "Rendered Document to PDF!", Toast.LENGTH_SHORT).show()
                            onNavigateToDocPreview(doc)
                        }
                    }
                },
                enabled = !isConverting && fileContent != null,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                if (isConverting) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
                } else {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Render Document to PDF", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ==========================================
// IMAGE TO PDF TOOL SCREEN
// ==========================================
@Composable
fun ImageToPdfToolScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onNavigateToDocPreview: (ScannedDocument) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isProcessing by remember { mutableStateOf(false) }
    var selectedUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            selectedUris = uris
            Toast.makeText(context, "Loaded ${uris.size} image(s)", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        ToolHeader(
            title = "Image to PDF",
            description = "Convert photos & graphics into a unified PDF file",
            icon = Icons.Default.Image,
            iconColor = Color(0xFF0EA5E9),
            onBackClicked = onBackClicked
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Select Images from Gallery", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    Text("Pick single or multiple JPG / PNG files", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = { imagePicker.launch("image/*") }) {
                        Text(if (selectedUris.isNotEmpty()) "${selectedUris.size} Images Selected" else "Browse Gallery Photos", fontWeight = FontWeight.Bold)
                    }
                }
            }

            Button(
                onClick = {
                    if (selectedUris.isEmpty()) {
                        Toast.makeText(context, "Select at least 1 image", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isProcessing = true
                    coroutineScope.launch(Dispatchers.IO) {
                        val bitmaps = selectedUris.mapNotNull { uri ->
                            decodeSampledUriBitmap(context, uri, maxDim = 1800)
                        }
                        if (bitmaps.isEmpty()) {
                            withContext(Dispatchers.Main) {
                                isProcessing = false
                                Toast.makeText(context, "Could not decode selected images", Toast.LENGTH_SHORT).show()
                            }
                            return@launch
                        }
                        val title = "Image_Scan_${System.currentTimeMillis()}.pdf"
                        val pdfFile = PdfEngine.createPdfFromBitmaps(context, bitmaps, title)
                        bitmaps.forEach { it.recycle() }
                        val newDoc = ScannedDocument(
                            title = title,
                            filePath = pdfFile.absolutePath,
                            fileType = "PDF",
                            fileSizeBytes = pdfFile.length(),
                            pageCount = bitmaps.size,
                            category = "Images",
                            createdAt = System.currentTimeMillis()
                        )
                        viewModel.addNewDocument(newDoc)
                        withContext(Dispatchers.Main) {
                            isProcessing = false
                            Toast.makeText(context, "Images converted to PDF!", Toast.LENGTH_SHORT).show()
                            onNavigateToDocPreview(newDoc)
                        }
                    }
                },
                enabled = !isProcessing && selectedUris.isNotEmpty(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                if (isProcessing) CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
                else Text("Create & Save PDF File", fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ==========================================
// OCR TEXT EXTRACTOR + PDF OCR + TRANSLATE SCREEN
// ==========================================
@Composable
fun OcrTextToolScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onNavigateToDocPreview: (ScannedDocument) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    val ocrLang by viewModel.ocrLanguage.collectAsState()
    var extractedText by remember { mutableStateOf("") }
    var isScanning by remember { mutableStateOf(false) }
    var statusLabel by remember { mutableStateOf("") }
    var targetTranslateLang by remember { mutableStateOf("Hindi") }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            isScanning = true
            statusLabel = "Extracting text from image..."
            coroutineScope.launch(Dispatchers.IO) {
                val bmp = decodeSampledUriBitmap(context, uri, maxDim = 1800)
                val text = if (bmp != null) {
                    viewModel.geminiService.extractTextFromImage(bmp, ocrLang).also { bmp.recycle() }
                } else {
                    "Could not read image."
                }
                withContext(Dispatchers.Main) {
                    extractedText = text
                    isScanning = false
                }
            }
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            isScanning = true
            statusLabel = "Running AI OCR on PDF pages..."
            coroutineScope.launch(Dispatchers.IO) {
                val temp = File(context.cacheDir, "ocr_src_${System.currentTimeMillis()}.pdf")
                context.contentResolver.openInputStream(uri)?.use { ins ->
                    temp.outputStream().use { out -> ins.copyTo(out) }
                }
                val pages = PdfEngine.getPdfPageCount(context, temp).coerceAtMost(5)
                val sb = StringBuilder()
                for (i in 0 until pages) {
                    val bmp = PdfEngine.renderPdfPageToBitmap(context, temp, i) ?: continue
                    val pageText = viewModel.geminiService.extractTextFromImage(bmp, ocrLang)
                    bmp.recycle()
                    if (pageText.isNotBlank()) {
                        if (sb.isNotEmpty()) sb.append("\n\n")
                        sb.append("--- Page ${i + 1} ---\n").append(pageText)
                    }
                }
                temp.delete()
                withContext(Dispatchers.Main) {
                    extractedText = sb.toString().ifBlank { "No text found in PDF." }
                    isScanning = false
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding()
    ) {
        ToolHeader(
            title = "OCR Text & Translate",
            description = "Extract & translate text from images or PDFs",
            icon = Icons.Default.AutoAwesome,
            iconColor = Color(0xFFA855F7),
            onBackClicked = onBackClicked
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { imagePicker.launch("image/*") },
                    enabled = !isScanning,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pick Image", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                }

                OutlinedButton(
                    onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    enabled = !isScanning,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pick PDF", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                }
            }

            if (isScanning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(statusLabel, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
            }

            OutlinedTextField(
                value = extractedText,
                onValueChange = { extractedText = it },
                label = { Text("Extracted / Editable Text") },
                placeholder = { Text("Pick an image/PDF or paste text here to translate or export...") },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
            )

            Text("Translate To:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Hindi", "English", "Urdu", "Spanish", "French", "German", "Arabic").forEach { lang ->
                    FilterChip(
                        selected = targetTranslateLang == lang,
                        onClick = { targetTranslateLang = lang },
                        label = { Text(lang, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }

            Button(
                onClick = {
                    if (extractedText.isBlank()) {
                        Toast.makeText(context, "Extract or type text first", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isScanning = true
                    statusLabel = "Translating to $targetTranslateLang..."
                    coroutineScope.launch {
                        val translated = viewModel.geminiService.translateDocument(extractedText, targetTranslateLang)
                        extractedText = translated
                        isScanning = false
                    }
                },
                enabled = !isScanning && extractedText.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Translate Text to $targetTranslateLang", fontWeight = FontWeight.Bold)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        if (extractedText.isNotBlank()) {
                            clipboardManager.setText(AnnotatedString(extractedText))
                            Toast.makeText(context, "Copied to Clipboard", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Copy")
                }

                Button(
                    onClick = {
                        if (extractedText.isNotBlank()) {
                            viewModel.exportOcrTextToPdfAndShare("OCR_Scan_${System.currentTimeMillis()}", extractedText)
                        } else {
                            Toast.makeText(context, "No text to export yet", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.weight(1.2f)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Export PDF", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ==========================================
// SIGN PDF TOOL SCREEN (SMOOTH MULTI-STROKE SIGNATURE STAMP)
// ==========================================
@Composable
fun SignPdfToolScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onNavigateToDocPreview: (ScannedDocument) -> Unit
) {
    val documents by viewModel.documents.collectAsState()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var selectedDoc by remember { mutableStateOf<ScannedDocument?>(documents.firstOrNull { it.fileType.contains("PDF", ignoreCase = true) }) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    val activePoints = remember { mutableStateListOf<Offset>() }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    var isSigning by remember { mutableStateOf(false) }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                val realName = getDisplayNameForUri(context, uri, "Document.pdf")
                val input = context.contentResolver.openInputStream(uri)
                val temp = File(context.cacheDir, "sign_src_${System.currentTimeMillis()}.pdf")
                temp.outputStream().use { out -> input?.copyTo(out) }
                withContext(Dispatchers.Main) {
                    selectedDoc = ScannedDocument(
                        title = realName,
                        filePath = temp.absolutePath,
                        fileType = "PDF",
                        fileSizeBytes = temp.length()
                    )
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
            title = "Sign PDF Studio",
            description = "Draw your e-signature and stamp it onto a PDF",
            icon = Icons.Default.Draw,
            iconColor = Color(0xFF6366F1),
            onBackClicked = onBackClicked
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Target PDF:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = selectedDoc?.title ?: "No PDF selected",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(onClick = { pdfPicker.launch(arrayOf("application/pdf")) }) {
                        Text("Pick PDF", fontSize = 12.sp)
                    }
                }
            }

            Text("Draw Signature Below:", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold, fontSize = 13.sp)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                    .onSizeChanged { padSize = it }
                    .pointerInput(Unit) {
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
                                if (activePoints.size >= 2) {
                                    strokes.add(activePoints.toList())
                                }
                                activePoints.clear()
                            },
                            onDragCancel = { activePoints.clear() }
                        )
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    fun drawPts(pts: List<Offset>) {
                        if (pts.size < 2) return
                        val path = Path().apply {
                            moveTo(pts[0].x, pts[0].y)
                            for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                        }
                        drawPath(
                            path = path,
                            color = Color.Black,
                            style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                    strokes.forEach { drawPts(it) }
                    drawPts(activePoints)
                }
                IconButton(
                    onClick = {
                        strokes.clear()
                        activePoints.clear()
                    },
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Clear", tint = Color.Red)
                }
            }

            Button(
                onClick = {
                    if (strokes.isEmpty()) {
                        Toast.makeText(context, "Draw your signature first", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val doc = selectedDoc
                    if (doc == null || !File(doc.filePath).exists()) {
                        Toast.makeText(context, "Pick a valid PDF document first", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isSigning = true
                    val strokesSnapshot = strokes.toList()
                    coroutineScope.launch(Dispatchers.IO) {
                        val pdfFile = File(doc.filePath)
                        val count = PdfEngine.getPdfPageCount(context, pdfFile)
                        val renderedPages = mutableListOf<Bitmap>()
                        for (i in 0 until count) {
                            PdfEngine.renderPdfPageToBitmap(context, pdfFile, i)?.let { renderedPages.add(it) }
                        }
                        if (renderedPages.isNotEmpty()) {
                            val lastIdx = renderedPages.lastIndex
                            val lastPage = renderedPages[lastIdx].copy(Bitmap.Config.ARGB_8888, true)
                            val canvas = Canvas(lastPage)

                            val padW = padSize.width.coerceAtLeast(1).toFloat()
                            val padH = padSize.height.coerceAtLeast(1).toFloat()
                            val stampW = lastPage.width * 0.30f
                            val stampH = stampW * (padH / padW)
                            val stampLeft = lastPage.width - stampW - (lastPage.width * 0.06f)
                            val stampTop = lastPage.height - stampH - (lastPage.height * 0.06f)

                            val sigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = AndroidColor.rgb(15, 23, 42)
                                style = Paint.Style.STROKE
                                strokeWidth = (lastPage.width * 0.005f).coerceAtLeast(4f)
                                strokeCap = Paint.Cap.ROUND
                                strokeJoin = Paint.Join.ROUND
                            }

                            strokesSnapshot.forEach { pts ->
                                if (pts.size >= 2) {
                                    val path = android.graphics.Path().apply {
                                        moveTo(stampLeft + (pts[0].x / padW) * stampW, stampTop + (pts[0].y / padH) * stampH)
                                        for (i in 1 until pts.size) {
                                            lineTo(stampLeft + (pts[i].x / padW) * stampW, stampTop + (pts[i].y / padH) * stampH)
                                        }
                                    }
                                    canvas.drawPath(path, sigPaint)
                                }
                            }
                            renderedPages[lastIdx] = lastPage

                            val signedFile = PdfEngine.createPdfFromBitmaps(
                                context,
                                renderedPages,
                                "${doc.title.removeSuffix(".pdf")}_Signed_${System.currentTimeMillis()}.pdf"
                            )
                            val signedDoc = ScannedDocument(
                                title = signedFile.name,
                                filePath = signedFile.absolutePath,
                                fileType = "PDF",
                                fileSizeBytes = signedFile.length(),
                                pageCount = renderedPages.size,
                                category = "Signed Docs"
                            )
                            viewModel.addNewDocument(signedDoc)
                            withContext(Dispatchers.Main) {
                                isSigning = false
                                Toast.makeText(context, "Signed PDF saved to Vault!", Toast.LENGTH_SHORT).show()
                                onNavigateToDocPreview(signedDoc)
                            }
                        } else {
                            withContext(Dispatchers.Main) {
                                isSigning = false
                                Toast.makeText(context, "Could not render PDF pages", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                enabled = !isSigning,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                if (isSigning) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                } else {
                    Icon(Icons.Default.Draw, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Apply Signature & Save PDF", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ==========================================
// REAL ID / PASSPORT / WHITEBOARD TOOL SCREEN
// ==========================================
@Composable
fun SpecializedScanToolScreen(
    title: String,
    description: String,
    icon: ImageVector,
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onNavigateToDocPreview: (ScannedDocument) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var frontBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var backBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.pendingToolBitmap.value?.let { bmp ->
            frontBitmap = bmp
            viewModel.pendingToolBitmap.value = null
        }
    }

    val frontCameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) frontBitmap = bmp
    }
    val backCameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) backBitmap = bmp
    }
    val frontGalleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                val bmp = decodeSampledUriBitmap(context, uri)
                withContext(Dispatchers.Main) { if (bmp != null) frontBitmap = bmp }
            }
        }
    }
    val backGalleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                val bmp = decodeSampledUriBitmap(context, uri)
                withContext(Dispatchers.Main) { if (bmp != null) backBitmap = bmp }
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
            title = title,
            description = description,
            icon = icon,
            iconColor = Color(0xFF0D9488),
            onBackClicked = onBackClicked
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("1. Front Side", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    frontBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Front Side",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { frontCameraLauncher.launch(null) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (frontBitmap != null) "Retake" else "Camera", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { frontGalleryLauncher.launch("image/*") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Gallery", fontSize = 12.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text("2. Back Side (Optional)", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    backBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Back Side",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { backCameraLauncher.launch(null) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (backBitmap != null) "Retake" else "Camera", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { backGalleryLauncher.launch("image/*") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Gallery", fontSize = 12.sp)
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val front = frontBitmap
                    if (front == null) {
                        Toast.makeText(context, "Capture or select Front side first", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isSaving = true
                    coroutineScope.launch(Dispatchers.IO) {
                        val back = backBitmap
                        val pageW = 1240
                        val pageH = 1754
                        val a4 = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(a4)
                        canvas.drawColor(AndroidColor.WHITE)
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

                        fun drawFitted(bmp: Bitmap, topY: Int, maxH: Int) {
                            val maxW = pageW - 160
                            val s = min(maxW.toFloat() / bmp.width, maxH.toFloat() / bmp.height)
                            val dw = (bmp.width * s).toInt()
                            val dh = (bmp.height * s).toInt()
                            val left = (pageW - dw) / 2
                            val top = topY + (maxH - dh) / 2
                            canvas.drawBitmap(bmp, null, Rect(left, top, left + dw, top + dh), paint)
                        }

                        if (back != null) {
                            drawFitted(front, 120, 700)
                            drawFitted(back, 900, 700)
                        } else {
                            drawFitted(front, 140, 1400)
                        }

                        val cleanPrefix = title.replace(" ", "_").replace("&", "and")
                        val pdfFile = PdfEngine.createPdfFromBitmaps(
                            context,
                            listOf(a4),
                            "${cleanPrefix}_${System.currentTimeMillis()}.pdf"
                        )
                        val category = if (title.contains("ID", ignoreCase = true)) "ID Card" else "Documents"
                        val doc = ScannedDocument(
                            title = pdfFile.name,
                            filePath = pdfFile.absolutePath,
                            fileType = "PDF",
                            fileSizeBytes = pdfFile.length(),
                            pageCount = 1,
                            category = category,
                            createdAt = System.currentTimeMillis()
                        )
                        viewModel.addNewDocument(doc)
                        withContext(Dispatchers.Main) {
                            isSaving = false
                            Toast.makeText(context, "$title PDF saved to Vault!", Toast.LENGTH_SHORT).show()
                            onNavigateToDocPreview(doc)
                        }
                    }
                },
                enabled = !isSaving && frontBitmap != null,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                } else {
                    Icon(Icons.Default.Save, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save $title PDF", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ==========================================
// REAL BOOK & CURVE SCAN TOOL SCREEN
// ==========================================
@Composable
fun BookScanToolScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onNavigateToDocPreview: (ScannedDocument) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var inputBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isCurveCorrection by remember { mutableStateOf(true) }
    var isProcessing by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                val bmp = decodeSampledUriBitmap(context, uri)
                withContext(Dispatchers.Main) { if (bmp != null) inputBitmap = bmp }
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
            title = "Book & Curvature Scan",
            description = "Crop book pages & enhance readability",
            icon = Icons.Default.Book,
            iconColor = Color(0xFF8B5CF6),
            onBackClicked = onBackClicked
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Select Book Page Image:", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { imagePicker.launch("image/*") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (inputBitmap != null) "Change Book Page Image" else "Browse Book Photo")
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto Edge Crop & Enhance", color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
                    Switch(
                        checked = isCurveCorrection,
                        onCheckedChange = { isCurveCorrection = it }
                    )
                }
            }

            Button(
                onClick = {
                    val bmp = inputBitmap
                    if (bmp == null) {
                        Toast.makeText(context, "Please select an image first", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isProcessing = true
                    coroutineScope.launch(Dispatchers.IO) {
                        val processed = if (isCurveCorrection) {
                            val quad = OpenCvDocumentDetector.detectDocumentEdges(bmp)
                            val flattened = OpenCvDocumentDetector.cropAndWarpPerspective(bmp, quad)
                            OpenCvDocumentDetector.applyFilter(flattened, DocumentFilterMode.ENHANCE)
                        } else {
                            bmp
                        }

                        val pdfFile = PdfEngine.createPdfFromBitmaps(context, listOf(processed), "Book_${System.currentTimeMillis()}.pdf")
                        val doc = ScannedDocument(
                            title = pdfFile.name,
                            filePath = pdfFile.absolutePath,
                            fileType = "PDF",
                            fileSizeBytes = pdfFile.length(),
                            pageCount = 1,
                            category = "Books",
                            createdAt = System.currentTimeMillis()
                        )
                        viewModel.addNewDocument(doc)

                        withContext(Dispatchers.Main) {
                            isProcessing = false
                            Toast.makeText(context, "Book page saved to Vault!", Toast.LENGTH_SHORT).show()
                            onNavigateToDocPreview(doc)
                        }
                    }
                },
                enabled = !isProcessing && inputBitmap != null,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                } else {
                    Icon(Icons.Default.Check, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save Book Page PDF", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
