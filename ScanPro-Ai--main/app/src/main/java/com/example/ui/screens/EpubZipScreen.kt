package com.example.ui.screens

import android.widget.Toast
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableIntStateOf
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
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipInputStream

private data class EpubChapter(
    val title: String,
    val body: String
)

private fun stripHtmlToPlainText(html: String): String {
    return html
        .replace(Regex("<script[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), "")
        .replace(Regex("<style[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), "")
        .replace(Regex("</(p|div|h1|h2|h3|h4|li|br|tr)>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
}

private fun parseEpubChapters(file: File): List<EpubChapter> {
    if (!file.exists()) return emptyList()
    val chapters = mutableListOf<EpubChapter>()
    try {
        ZipInputStream(FileInputStream(file)).use { zipIn ->
            var entry = zipIn.nextEntry
            while (entry != null) {
                val lower = entry.name.lowercase(Locale.US)
                if (!entry.isDirectory && (lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm"))) {
                    val raw = zipIn.bufferedReader().readText()
                    val titleMatch = Regex("<title[^>]*>(.*?)</title>", RegexOption.IGNORE_CASE).find(raw)
                    val rawTitle = titleMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    val plain = stripHtmlToPlainText(raw)
                    if (plain.length > 20) {
                        val fallbackTitle = entry.name.substringAfterLast("/").substringBeforeLast(".")
                        chapters.add(
                            EpubChapter(
                                title = rawTitle.ifBlank { fallbackTitle },
                                body = plain
                            )
                        )
                    }
                }
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }
    } catch (_: Exception) {
    }
    return chapters
}

private fun listZipEntries(file: File): List<String> {
    if (!file.exists()) return emptyList()
    val entries = mutableListOf<String>()
    try {
        ZipInputStream(FileInputStream(file)).use { zipIn ->
            var entry = zipIn.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries.add(entry.name)
                }
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }
    } catch (_: Exception) {
    }
    return entries
}

private fun extractZipEntries(
    zipFile: File,
    destDir: File,
    targetEntry: String? = null
): List<File> {
    if (!zipFile.exists()) return emptyList()
    if (!destDir.exists()) destDir.mkdirs()
    val destCanonical = destDir.canonicalPath
    val extracted = mutableListOf<File>()

    ZipInputStream(FileInputStream(zipFile)).use { zipIn ->
        var entry = zipIn.nextEntry
        while (entry != null) {
            if (!entry.isDirectory && (targetEntry == null || entry.name == targetEntry)) {
                val outFile = File(destDir, entry.name)
                // Prevent Zip-Slip path traversal
                if (outFile.canonicalPath.startsWith(destCanonical + File.separator)) {
                    outFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
                    FileOutputStream(outFile).use { out ->
                        zipIn.copyTo(out)
                    }
                    extracted.add(outFile)
                }
            }
            zipIn.closeEntry()
            entry = zipIn.nextEntry
        }
    }
    return extracted
}

@Composable
fun EpubZipScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeDocument by viewModel.activeDocument.collectAsState()
    val doc = activeDocument ?: return

    val isEpub = doc.fileType.contains("EPUB", ignoreCase = true)

    if (isEpub) {
        var fontSizeSp by remember { mutableFloatStateOf(16f) }
        var readerBgColor by remember { mutableStateOf(Color(0xFFFDFBF7)) }
        var readerTextColor by remember { mutableStateOf(Color(0xFF2D251E)) }
        var chapters by remember(doc.filePath) { mutableStateOf<List<EpubChapter>>(emptyList()) }
        var isLoadingBook by remember(doc.filePath) { mutableStateOf(true) }
        var chapterIndex by remember(doc.filePath) { mutableIntStateOf(0) }

        LaunchedEffect(doc.filePath) {
            isLoadingBook = true
            chapters = withContext(Dispatchers.IO) {
                parseEpubChapters(File(doc.filePath))
            }
            isLoadingBook = false
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(readerBgColor)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Header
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
                            .background(Color(0xFF8B5CF6).copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Book, contentDescription = null, tint = Color(0xFF8B5CF6), modifier = Modifier.size(18.dp))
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
                            text = if (chapters.isNotEmpty()) "Chapter ${chapterIndex + 1} of ${chapters.size}" else "EPUB eBook Reader",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(1.dp, Color.Gray, CircleShape)
                            .clickable {
                                readerBgColor = Color.White
                                readerTextColor = Color.Black
                            }
                    )
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFDFBF7))
                            .border(1.dp, Color.Gray, CircleShape)
                            .clickable {
                                readerBgColor = Color(0xFFFDFBF7)
                                readerTextColor = Color(0xFF2D251E)
                            }
                    )
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF121212))
                            .border(1.dp, Color.Gray, CircleShape)
                            .clickable {
                                readerBgColor = Color(0xFF121212)
                                readerTextColor = Color(0xFFE2E8F0)
                            }
                    )
                }
            }

            // Reader Font Adjuster Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Font: ", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Slider(
                    value = fontSizeSp,
                    onValueChange = { fontSizeSp = it },
                    valueRange = 12f..28f,
                    modifier = Modifier.weight(1f)
                )
                Text("${fontSizeSp.toInt()} sp", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }

            // Reader Canvas
            if (isLoadingBook) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                val activeChapter = chapters.getOrNull(chapterIndex)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                    if (activeChapter != null) {
                        Text(
                            text = activeChapter.title,
                            fontSize = (fontSizeSp + 5f).sp,
                            fontWeight = FontWeight.Bold,
                            color = readerTextColor
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = activeChapter.body,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.55f).sp,
                            color = readerTextColor
                        )
                    } else {
                        Text(
                            text = doc.extractedText ?: "No readable chapters found in this EPUB file.",
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.55f).sp,
                            color = readerTextColor
                        )
                    }
                }

                if (chapters.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            enabled = chapterIndex > 0,
                            onClick = { chapterIndex-- }
                        ) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = null)
                            Text("Prev")
                        }
                        Text("${chapterIndex + 1} / ${chapters.size}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        TextButton(
                            enabled = chapterIndex < chapters.lastIndex,
                            onClick = { chapterIndex++ }
                        ) {
                            Text("Next")
                            Icon(Icons.Default.ChevronRight, contentDescription = null)
                        }
                    }
                }
            }
        }
    } else {
        // REAL ZIP ARCHIVE EXPLORER & EXTRACTOR
        var archiveFiles by remember(doc.filePath) { mutableStateOf<List<String>>(emptyList()) }
        var isLoadingZip by remember(doc.filePath) { mutableStateOf(true) }
        var isExtracting by remember { mutableStateOf(false) }

        LaunchedEffect(doc.filePath) {
            isLoadingZip = true
            archiveFiles = withContext(Dispatchers.IO) {
                listZipEntries(File(doc.filePath))
            }
            isLoadingZip = false
        }

        fun runExtract(singleEntry: String?) {
            if (isExtracting) return
            isExtracting = true
            scope.launch(Dispatchers.IO) {
                val destRoot = File(context.filesDir, "unzipped/${doc.title.substringBeforeLast(".")}")
                val result = runCatching {
                    extractZipEntries(File(doc.filePath), destRoot, singleEntry)
                }
                withContext(Dispatchers.Main) {
                    isExtracting = false
                    result.onSuccess { files ->
                        files.forEach { outFile ->
                            val ext = outFile.extension.uppercase(Locale.US).ifBlank { "FILE" }
                            viewModel.addNewDocument(
                                ScannedDocument(
                                    title = outFile.name,
                                    filePath = outFile.absolutePath,
                                    fileType = ext,
                                    fileSizeBytes = outFile.length(),
                                    pageCount = 1,
                                    category = "Extracted"
                                )
                            )
                        }
                        Toast.makeText(
                            context,
                            if (files.isEmpty()) "No files extracted" else "Extracted ${files.size} file(s) to Vault!",
                            Toast.LENGTH_LONG
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(context, "Extract failed: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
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
                            .background(Color(0xFFD97706).copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.FolderZip, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(18.dp))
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
                            text = "ZIP Archive (${archiveFiles.size} files)",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Button(
                    enabled = !isExtracting && archiveFiles.isNotEmpty(),
                    onClick = { runExtract(null) },
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    if (isExtracting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(Icons.Default.Unarchive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Extract All", fontSize = 12.sp)
                    }
                }
            }

            if (isLoadingZip) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (archiveFiles.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("This ZIP archive is empty or invalid.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(archiveFiles) { fileName ->
                        Card(
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = fileName,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    enabled = !isExtracting,
                                    onClick = { runExtract(fileName) }
                                ) {
                                    Text("Extract", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
