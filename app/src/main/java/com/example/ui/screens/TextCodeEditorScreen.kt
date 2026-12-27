package com.example.ui.screens

import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.example.util.isTooLargeToEdit
import com.example.util.rememberDraftAutoSave
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.ScanProViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun TextCodeEditorScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeDocument by viewModel.activeDocument.collectAsState()
    val doc = activeDocument ?: return

    var codeText by remember(doc.id, doc.filePath) {
        mutableStateOf(doc.extractedText.orEmpty())
    }
    var isSaving by remember { mutableStateOf(false) }

    var loaded by remember(doc.id, doc.filePath) { mutableStateOf(false) }
    val draft = rememberDraftAutoSave("${doc.id}|${doc.filePath}", doc.filePath, codeText, loaded) { codeText = it }

    LaunchedEffect(doc.id, doc.filePath) {
        if (codeText.isBlank()) {
            val fromDisk = withContext(Dispatchers.IO) {
                val f = File(doc.filePath)
                if (f.exists() && f.length() > 0L) runCatching { f.readText().take(120_000) }.getOrNull() else null
            }
            codeText = fromDisk ?: when {
                doc.fileType.contains("JSON", ignoreCase = true) -> "{\n  \"key\": \"value\"\n}"
                doc.fileType.contains("HTML", ignoreCase = true) -> "<!DOCTYPE html>\n<html>\n<body>\n  <h1>Hello ScanPro AI</h1>\n</body>\n</html>"
                else -> "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<document title=\"${doc.title}\">\n</document>"
            }
        }
        loaded = true
    }

    var isLiveHtmlPreview by remember { mutableStateOf(false) }
    var showAiModal by remember { mutableStateOf(false) }
    var aiResultContent by remember { mutableStateOf("") }
    var isAiLoading by remember { mutableStateOf(false) }

    if (showAiModal) {
        AlertDialog(
            onDismissRequest = { showAiModal = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFF8B5CF6))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("AI Code Analysis", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                if (isAiLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Analyzing code structure...")
                    }
                } else {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(aiResultContent, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAiModal = false }) { Text("Close") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Header Bar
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
                        .background(Color(0xFF8B5CF6).copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Code, contentDescription = null, tint = Color(0xFF8B5CF6), modifier = Modifier.size(18.dp))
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
                        text = "Code & Data Editor (${doc.fileType})",
                        fontSize = 11.sp,
                        color = Color(0xFF94A3B8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (doc.fileType.contains("HTML", ignoreCase = true)) {
                    IconButton(onClick = { isLiveHtmlPreview = !isLiveHtmlPreview }) {
                        Icon(
                            Icons.Default.Preview,
                            contentDescription = "Toggle Live HTML Preview",
                            tint = if (isLiveHtmlPreview) Color(0xFF38BDF8) else Color.White
                        )
                    }
                }

                IconButton(
                    onClick = {
                        isAiLoading = true
                        showAiModal = true
                        viewModel.askAiQuestion("Review and explain this code or JSON data:\n\n$codeText") { res ->
                            aiResultContent = res
                            isAiLoading = false
                        }
                    }
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = "AI Review", tint = Color(0xFFA855F7))
                }

                IconButton(
                    enabled = !isSaving,
                    onClick = {
                        isSaving = true
                        scope.launch(Dispatchers.IO) {
                            val result = runCatching {
                                val targetFile = if (doc.id < 0L && !File(doc.filePath).canWrite()) {
                                    val dir = File(context.filesDir, "documents").apply { if (!exists()) mkdirs() }
                                    File(dir, doc.title)
                                } else {
                                    File(doc.filePath).also { it.parentFile?.mkdirs() }
                                }
                                require(!isTooLargeToEdit(doc.filePath, 120000)) { "File is too large to edit safely." }
                                targetFile.writeText(codeText)
                                targetFile
                            }
                            withContext(Dispatchers.Main) {
                                isSaving = false
                                result.onSuccess { savedFile ->
                                    val updated = doc.copy(
                                        filePath = savedFile.absolutePath,
                                        fileSizeBytes = savedFile.length(),
                                        extractedText = codeText,
                                        updatedAt = System.currentTimeMillis()
                                    )
                                    if (doc.id > 0L) {
                                        viewModel.saveDocumentChanges(updated)
                                    } else {
                                        viewModel.addNewDocument(updated.copy(id = 0L))
                                    }
                                    draft.markSaved(codeText)
                                    Toast.makeText(context, "Saved ${savedFile.name}!", Toast.LENGTH_SHORT).show()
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
                        Icon(Icons.Default.Save, contentDescription = "Save Code", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Main Editor Canvas / Live WebView Render
        if (isLiveHtmlPreview && doc.fileType.contains("HTML", ignoreCase = true)) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewClient = WebViewClient()
                        loadDataWithBaseURL(null, codeText, "text/html", "UTF-8", null)
                    }
                },
                update = { webView ->
                    webView.loadDataWithBaseURL(null, codeText, "text/html", "UTF-8", null)
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val sharedVerticalScroll = rememberScrollState()
            val lines = codeText.split("\n")

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp)
                    .background(Color(0xFF1E293B), RoundedCornerShape(12.dp))
                    .verticalScroll(sharedVerticalScroll)
                    .padding(12.dp)
            ) {
                // Line Numbers Rail (synced with code vertical scroll)
                Column(modifier = Modifier.padding(end = 12.dp)) {
                    lines.indices.forEach { idx ->
                        Text(
                            text = "${idx + 1}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                ) {
                    BasicTextField(
                        value = codeText,
                        onValueChange = { codeText = it },
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            color = Color(0xFF38BDF8),
                            lineHeight = 19.sp
                        ),
                        cursorBrush = SolidColor(Color(0xFF38BDF8)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 380.dp)
                    )
                }
            }
        }
    }
}
