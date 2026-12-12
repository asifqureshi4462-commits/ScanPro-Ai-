package com.example.ui.screens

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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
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
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import kotlin.math.min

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
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

// ==========================================
// EXCEL / CSV TO PDF SCREEN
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
                val name = uri.lastPathSegment?.substringAfterLast("/") ?: "Spreadsheet.csv"
                selectedFileName = name
                val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream)).readText()
                } ?: "No data read"
                fileContent = text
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
            description = "Convert spreadsheet tables directly into printable PDF documents",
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
                    Text("Select Spreadsheet (.csv, .txt)", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { filePicker.launch(arrayOf("text/*", "application/*")) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Folder, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (selectedFileName != null) "Change: $selectedFileName" else "Browse Spreadsheet File", fontWeight = FontWeight.Bold)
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
                                .height(160.dp)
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
                        val title = selectedFileName ?: "Spreadsheet_Export"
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
// WORD / TXT TO PDF SCREEN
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
                val name = uri.lastPathSegment?.substringAfterLast("/") ?: "Document.txt"
                selectedFileName = name
                val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream)).readText()
                } ?: "No data read"
                fileContent = text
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
            description = "Convert documents & notes into printable PDF files",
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
                    Text("Select Document File (.txt, .rtf)", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { filePicker.launch(arrayOf("text/*", "application/*")) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Folder, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (selectedFileName != null) "Change: $selectedFileName" else "Browse Document File", fontWeight = FontWeight.Bold)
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
                                .height(160.dp)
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
                        val title = selectedFileName ?: "Word_Document"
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
                            context.contentResolver.openInputStream(uri)?.use { stream ->
                                BitmapFactory.decodeStream(stream)
                            }
                        }
                        val title = "Image_Scan_${System.currentTimeMillis()}.pdf"
                        val pdfFile = PdfEngine.createPdfFromBitmaps(context, bitmaps, title)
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
// TEXT TO PDF STUDIO SCREEN
// ==========================================
@Composable
fun TextToPdfToolScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onNavigateToDocPreview: (ScannedDocument) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var docTitle by remember { mutableStateOf("My_Notes") }
    var textContent by remember { mutableStateOf("") }
    var isGenerating by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        ToolHeader(
            title = "Text to PDF Studio",
            description = "Type or paste text to generate a PDF document",
            icon = Icons.Default.TextFields,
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
            OutlinedTextField(
                value = docTitle,
                onValueChange = { docTitle = it },
                label = { Text("Document Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = textContent,
                onValueChange = { textContent = it },
                modifier = Modifier.fillMaxWidth().height(220.dp),
                placeholder = { Text("Write or paste document body content here...") }
            )

            Button(
                onClick = {
                    if (textContent.isBlank()) {
                        Toast.makeText(context, "Text content cannot be empty", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isGenerating = true
                    coroutineScope.launch(Dispatchers.IO) {
                        val pdfFile = PdfEngine.createPdfFromText(context, docTitle, textContent, "${docTitle}.pdf")
                        val doc = ScannedDocument(
                            title = "${docTitle}.pdf",
                            filePath = pdfFile.absolutePath,
                            fileType = "PDF",
                            fileSizeBytes = pdfFile.length(),
                            pageCount = 1
                        )
                        viewModel.addNewDocument(doc)
                        withContext(Dispatchers.Main) {
                            isGenerating = false
                            Toast.makeText(context, "Exported PDF Document!", Toast.LENGTH_SHORT).show()
                            onNavigateToDocPreview(doc)
                        }
                    }
                },
                enabled = !isGenerating,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                if (isGenerating) CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
                else Text("Export & Generate PDF Document", fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ==========================================
// OCR TEXT EXTRACTOR SCREEN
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

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            isScanning = true
            coroutineScope.launch(Dispatchers.IO) {
                val bmp = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
                if (bmp != null) {
                    val text = viewModel.geminiService.extractTextFromImage(bmp, ocrLang)
                    withContext(Dispatchers.Main) {
                        extractedText = text
                        isScanning = false
                    }
                } else {
                    withContext(Dispatchers.Main) { isScanning = false }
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
            title = "OCR Text Recognition",
            description = "Extract editable text from images using Gemini AI",
            icon = Icons.Default.AutoAwesome,
            iconColor = Color(0xFFA855F7),
            onBackClicked = onBackClicked
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Button(
                onClick = { imagePicker.launch("image/*") },
                enabled = !isScanning,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isScanning) "Analyzing Document..." else "Select Image for OCR", fontWeight = FontWeight.Bold)
            }

            OutlinedTextField(
                value = extractedText,
                onValueChange = { extractedText = it },
                label = { Text("Extracted OCR Text") },
                placeholder = { Text("Tap above to pick an image for OCR recognition...") },
                modifier = Modifier.fillMaxWidth().height(260.dp)
            )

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
// SIGN PDF TOOL SCREEN (REAL SIGNATURE STAMP ON PDF)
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
    var points by remember { mutableStateOf(listOf<Offset>()) }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    var isSigning by remember { mutableStateOf(false) }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                val input = context.contentResolver.openInputStream(uri)
                val temp = File(context.cacheDir, "sign_src_${System.currentTimeMillis()}.pdf")
                temp.outputStream().use { out -> input?.copyTo(out) }
                withContext(Dispatchers.Main) {
                    selectedDoc = ScannedDocument(
                        title = temp.name,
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
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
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
                        detectDragGestures { change, _ ->
                            change.consume()
                            points = points + change.position
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    for (i in 0 until points.size - 1) {
                        val a = points[i]
                        val b = points[i + 1]
                        if ((a - b).getDistance() < 90f) {
                            drawLine(
                                color = Color.Black,
                                start = a,
                                end = b,
                                strokeWidth = 6f
                            )
                        }
                    }
                }
                IconButton(
                    onClick = { points = emptyList() },
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Clear", tint = Color.Red)
                }
            }

            Button(
                onClick = {
                    if (points.size < 2) {
                        Toast.makeText(context, "Draw your signature first", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val doc = selectedDoc
                    if (doc == null || !File(doc.filePath).exists()) {
                        Toast.makeText(context, "Pick a valid PDF document first", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isSigning = true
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
                                strokeWidth = (lastPage.width * 0.005f).coerceAtLeast(4f)
                                strokeCap = Paint.Cap.ROUND
                            }

                            for (i in 0 until points.size - 1) {
                                val a = points[i]
                                val b = points[i + 1]
                                if ((a - b).getDistance() < 90f) {
                                    val x1 = stampLeft + (a.x / padW) * stampW
                                    val y1 = stampTop + (a.y / padH) * stampH
                                    val x2 = stampLeft + (b.x / padW) * stampW
                                    val y2 = stampTop + (b.y / padH) * stampH
                                    canvas.drawLine(x1, y1, x2, y2, sigPaint)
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
            context.contentResolver.openInputStream(uri)?.use { stream ->
                frontBitmap = BitmapFactory.decodeStream(stream)
            }
        }
    }
    val backGalleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                backBitmap = BitmapFactory.decodeStream(stream)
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
                        // Combine Front & Back onto a single crisp A4 sheet bitmap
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
            context.contentResolver.openInputStream(uri)?.use { stream ->
                inputBitmap = BitmapFactory.decodeStream(stream)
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
