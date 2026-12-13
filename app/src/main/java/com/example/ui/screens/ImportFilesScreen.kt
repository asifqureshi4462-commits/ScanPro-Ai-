package com.example.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ScannedDocument
import com.example.ui.ScanProViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

private fun resolveUriDisplayNameAndExt(context: Context, uri: Uri): Pair<String, String> {
    var displayName: String? = null
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) displayName = cursor.getString(idx)
            }
        }
    }

    val mime = context.contentResolver.getType(uri).orEmpty().lowercase(Locale.US)
    val extFromName = displayName?.substringAfterLast('.', "")?.lowercase(Locale.US)?.takeIf { it.isNotBlank() && it.length <= 6 }
    val extFromMime = when {
        mime.contains("pdf") -> "pdf"
        mime.contains("wordprocessingml") -> "docx"
        mime.contains("msword") -> "doc"
        mime.contains("spreadsheetml") -> "xlsx"
        mime.contains("ms-excel") -> "xls"
        mime.contains("csv") -> "csv"
        mime.contains("presentationml") -> "pptx"
        mime.contains("powerpoint") -> "ppt"
        mime.contains("png") -> "png"
        mime.contains("webp") -> "webp"
        mime.contains("image") -> "jpg"
        mime.contains("json") -> "json"
        mime.contains("html") -> "html"
        mime.contains("xml") -> "xml"
        mime.contains("epub") -> "epub"
        mime.contains("zip") -> "zip"
        mime.startsWith("text/") -> "txt"
        else -> "pdf"
    }

    val finalExt = extFromName ?: extFromMime
    val cleanBase = (displayName?.substringBeforeLast('.') ?: "Imported_${System.currentTimeMillis()}")
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .ifBlank { "Imported_${System.currentTimeMillis()}" }
    return "$cleanBase.$finalExt" to finalExt
}

@Composable
fun ImportFilesScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onDocumentImported: (ScannedDocument) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val recentDocuments by viewModel.documents.collectAsState()

    var isProcessing by remember { mutableStateOf(false) }

    val supportedMimes = remember {
        arrayOf(
            "application/pdf",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/zip",
            "application/epub+zip",
            "application/json",
            "text/*",
            "image/*"
        )
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            isProcessing = true
            coroutineScope.launch(Dispatchers.IO) {
                var lastImportedDoc: ScannedDocument? = null
                val docsDir = File(context.filesDir, "imported").apply { if (!exists()) mkdirs() }

                uris.forEach { uri ->
                    runCatching {
                        val (originalName, extension) = resolveUriDisplayNameAndExt(context, uri)
                        var destFile = File(docsDir, originalName)
                        if (destFile.exists()) {
                            val base = originalName.substringBeforeLast(".")
                            destFile = File(docsDir, "${base}_${System.currentTimeMillis()}.$extension")
                        }
                        context.contentResolver.openInputStream(uri)?.use { inputStream ->
                            FileOutputStream(destFile).use { out -> inputStream.copyTo(out) }
                        }

                        if (destFile.exists() && destFile.length() > 0L) {
                            val doc = ScannedDocument(
                                title = destFile.name,
                                filePath = destFile.absolutePath,
                                fileType = extension.uppercase(Locale.US),
                                fileSizeBytes = destFile.length(),
                                pageCount = 1,
                                category = "Imported",
                                createdAt = System.currentTimeMillis()
                            )
                            viewModel.addNewDocument(doc)
                            lastImportedDoc = doc
                        }
                    }
                }

                withContext(Dispatchers.Main) {
                    isProcessing = false
                    if (lastImportedDoc != null) {
                        Toast.makeText(context, "Imported ${uris.size} document(s) successfully!", Toast.LENGTH_SHORT).show()
                        onDocumentImported(lastImportedDoc!!)
                    } else {
                        Toast.makeText(context, "Could not import selected file(s).", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackClicked) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text("Import Files", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("Add PDF, Office, Text, EPUB, ZIP & Images", color = Color(0xFF16C7B5), fontSize = 11.sp)
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1E2A)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, Color(0xFF16C7B5).copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .clickable { documentPickerLauncher.launch(supportedMimes) }
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF16C7B5).copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, tint = Color(0xFF16C7B5), modifier = Modifier.size(28.dp))
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Browse Device Files", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("PDF, Word, Excel, PPTX, TXT, CSV, Images", color = Color.Gray, fontSize = 12.sp)
                        }
                        Icon(Icons.Default.UploadFile, contentDescription = null, tint = Color(0xFF16C7B5))
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1724)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                        .clickable { documentPickerLauncher.launch(supportedMimes) }
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF3B82F6).copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.CloudQueue, contentDescription = null, tint = Color(0xFF3B82F6), modifier = Modifier.size(26.dp))
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Cloud & System Providers", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("Open via Google Drive, OneDrive or Downloads", color = Color.Gray, fontSize = 11.sp)
                        }
                    }
                }
            }

            if (isProcessing) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(color = Color(0xFF16C7B5), modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Importing document into Vault...", color = Color.White, fontSize = 13.sp)
                    }
                }
            }

            item {
                Text(
                    text = "RECENT VAULT DOCUMENTS",
                    color = Color(0xFF16C7B5),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 1.sp
                )
            }

            items(recentDocuments.take(8)) { doc ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1724)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onDocumentImported(doc) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = when {
                                doc.fileType.contains("XLS") || doc.fileType.contains("CSV") -> Icons.Default.TableChart
                                doc.fileType.contains("DOC") || doc.fileType.contains("TXT") -> Icons.Default.Description
                                doc.fileType.contains("JPG") || doc.fileType.contains("PNG") -> Icons.Default.Image
                                else -> Icons.Default.PictureAsPdf
                            },
                            contentDescription = null,
                            tint = Color(0xFF16C7B5),
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(doc.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${doc.fileType} • ${(doc.fileSizeBytes / 1024).coerceAtLeast(1)} KB", color = Color.Gray, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}
