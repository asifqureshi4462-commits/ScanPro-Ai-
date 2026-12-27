package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.material.icons.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.FormatAlignRight
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.PictureAsPdf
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ScannedDocument
import com.example.ui.ScanProViewModel
import com.example.util.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private fun readWordOrTextFromFile(file: File, fileType: String): String? {
    if (!file.exists() || file.length() == 0L) return null
    val ext = file.extension.lowercase(Locale.US).ifBlank { fileType.lowercase(Locale.US) }
    return try {
        when {
            ext == "docx" -> {
                val sb = StringBuilder()
                ZipInputStream(FileInputStream(file)).use { zis ->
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
                sb.toString().takeIf { it.isNotBlank() }
            }
            ext in setOf("txt", "rtf", "md", "csv") -> file.readText().take(80_000)
            else -> null
        }
    } catch (_: Exception) {
        null
    }
}

private fun writeWordOrTextToFile(file: File, fileType: String, content: String) {
    file.parentFile?.let { if (!it.exists()) it.mkdirs() }
    val ext = file.extension.lowercase(Locale.US).ifBlank { fileType.lowercase(Locale.US) }
    if (ext == "docx") {
        fun esc(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val paragraphs = buildString {
            content.split("\n").forEach { line ->
                append(
                    """<w:p><w:pPr><w:spacing w:after="140"/></w:pPr><w:r><w:rPr><w:sz w:val="24"/></w:rPr><w:t xml:space="preserve">${esc(line)}</w:t></w:r></w:p>"""
                )
            }
        }
        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
    <w:body>
        $paragraphs
        <w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440"/></w:sectPr>
    </w:body>
</w:document>""".trimIndent()
        val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
    <Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.relationships+xml"/>
    <Default Extension="xml" ContentType="application/xml"/>
    <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>""".trimIndent()
        val relsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
    <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>""".trimIndent()

        ZipOutputStream(FileOutputStream(file)).use { zos ->
            zos.putNextEntry(ZipEntry("[Content_Types].xml"))
            zos.write(contentTypesXml.toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("_rels/.rels"))
            zos.write(relsXml.toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write(documentXml.toByteArray())
            zos.closeEntry()
        }
    } else {
        file.writeText(content)
    }
}

@Composable
fun WordEditorScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeDocument by viewModel.activeDocument.collectAsState()
    val doc = activeDocument ?: return

    var contentText by remember(doc.id, doc.filePath) {
        mutableStateOf(doc.extractedText.orEmpty())
    }
    var isSaving by remember { mutableStateOf(false) }

    var loaded by remember(doc.id, doc.filePath) { mutableStateOf(false) }
    val draft = rememberDraftAutoSave("${doc.id}|${doc.filePath}", doc.filePath, contentText, loaded) { contentText = it }

    LaunchedEffect(doc.id, doc.filePath) {
        if (contentText.isBlank()) {
            val loaded = withContext(Dispatchers.IO) {
                readWordOrTextFromFile(File(doc.filePath), doc.fileType)
            }
            contentText = loaded ?: "Start editing ${doc.title}..."
        }
        loaded = true
    }

    var isBold by remember { mutableStateOf(false) }
    var isItalic by remember { mutableStateOf(false) }
    var isUnderline by remember { mutableStateOf(false) }
    var alignment by remember { mutableStateOf(TextAlign.Left) }
    var showAiModal by remember { mutableStateOf(false) }
    var aiResultContent by remember { mutableStateOf("") }
    var isAiLoading by remember { mutableStateOf(false) }

    if (showAiModal) {
        AlertDialog(
            onDismissRequest = { showAiModal = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("AI Document Assistant", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                if (isAiLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Analyzing document with AI...")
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
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Top Toolbar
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
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF2563EB).copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Description, contentDescription = null, tint = Color(0xFF2563EB), modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Word & Text Editor (${doc.fileType})",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        isAiLoading = true
                        showAiModal = true
                        viewModel.askAiQuestion("Summarize and optimize this document content:\n\n$contentText") { res ->
                            aiResultContent = res
                            isAiLoading = false
                        }
                    }
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = "AI Assistant", tint = Color(0xFFA855F7))
                }

                IconButton(
                    onClick = {
                        if (contentText.isBlank()) {
                            Toast.makeText(context, "Document is empty", Toast.LENGTH_SHORT).show()
                            return@IconButton
                        }
                        scope.launch(Dispatchers.IO) {
                            val pdfFile = PdfEngine.createPdfFromText(context, doc.title.substringBeforeLast("."), contentText)
                            val newDoc = ScannedDocument(
                                title = pdfFile.name,
                                filePath = pdfFile.absolutePath,
                                fileType = "PDF",
                                fileSizeBytes = pdfFile.length(),
                                createdAt = System.currentTimeMillis()
                            )
                            viewModel.addNewDocument(newDoc)
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, "Exported to PDF: ${pdfFile.name}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = "Export PDF", tint = Color(0xFFEF4444))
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
                                    File(doc.filePath)
                                }
                                require(!isTooLargeToEdit(doc.filePath, 80000)) { "File is too large to edit safely." }
                                writeWordOrTextToFile(targetFile, doc.fileType, contentText)
                                targetFile
                            }
                            withContext(Dispatchers.Main) {
                                isSaving = false
                                result.onSuccess { savedFile ->
                                    val updatedDoc = doc.copy(
                                        filePath = savedFile.absolutePath,
                                        fileSizeBytes = savedFile.length(),
                                        extractedText = contentText,
                                        updatedAt = System.currentTimeMillis()
                                    )
                                    if (doc.id > 0L) {
                                        viewModel.saveDocumentChanges(updatedDoc)
                                    } else {
                                        viewModel.addNewDocument(updatedDoc.copy(id = 0L))
                                    }
                                    draft.markSaved(contentText)
                                    Toast.makeText(context, "Saved to ${savedFile.name}!", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, "Save failed: ${err.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Save, contentDescription = "Save", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Formatting Controls Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(onClick = { isBold = !isBold }) {
                Icon(Icons.Default.FormatBold, contentDescription = "Bold", tint = if (isBold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = { isItalic = !isItalic }) {
                Icon(Icons.Default.FormatItalic, contentDescription = "Italic", tint = if (isItalic) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = { isUnderline = !isUnderline }) {
                Icon(Icons.Default.FormatUnderlined, contentDescription = "Underline", tint = if (isUnderline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = { alignment = TextAlign.Left }) {
                Icon(Icons.Default.FormatAlignLeft, contentDescription = "Align Left", tint = if (alignment == TextAlign.Left) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = { alignment = TextAlign.Center }) {
                Icon(Icons.Default.FormatAlignCenter, contentDescription = "Align Center", tint = if (alignment == TextAlign.Center) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = { alignment = TextAlign.Right }) {
                Icon(Icons.Default.FormatAlignRight, contentDescription = "Align Right", tint = if (alignment == TextAlign.Right) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = { alignment = TextAlign.Justify }) {
                Icon(Icons.Default.FormatAlignJustify, contentDescription = "Align Justify", tint = if (alignment == TextAlign.Justify) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
        }

        // Text Editor Area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                .padding(14.dp)
                .verticalScroll(rememberScrollState())
        ) {
            BasicTextField(
                value = contentText,
                onValueChange = { contentText = it },
                textStyle = TextStyle(
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (isItalic) FontStyle.Italic else FontStyle.Normal,
                    textDecoration = if (isUnderline) TextDecoration.Underline else TextDecoration.None,
                    textAlign = alignment,
                    lineHeight = 22.sp
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 360.dp)
            )
        }
    }
}
