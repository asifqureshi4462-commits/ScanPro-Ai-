package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.data.local.ScannedDocument
import com.example.ui.ScanProViewModel
import com.example.util.PdfEngine
import com.example.util.rememberVoiceInputLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min

enum class WordHeadingLevel(val label: String, val sizeSp: Float) {
    NORMAL("Normal", 14f),
    H1("H1", 22f),
    H2("H2", 18f),
    H3("H3", 16f)
}

enum class WordFontFamilyOption(val label: String, val composeFamily: FontFamily, val wordName: String) {
    SANS("Sans", FontFamily.SansSerif, "Calibri"),
    SERIF("Serif", FontFamily.Serif, "Georgia"),
    MONO("Mono", FontFamily.Monospace, "Courier New")
}

enum class WordPageSize(val label: String, val widthPt: Int, val heightPt: Int) {
    A4("A4", 595, 842),
    LETTER("Letter", 612, 792)
}

enum class WordMarginSize(val label: String, val marginPt: Float) {
    NARROW("Narrow", 28f),
    NORMAL("Normal", 44f),
    WIDE("Wide", 64f)
}

data class LineFormat(
    val heading: WordHeadingLevel = WordHeadingLevel.NORMAL,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrike: Boolean = false,
    val fontSizeSp: Float = 14f,
    val align: TextAlign = TextAlign.Start,
    val textColor: Color = Color(0xFF0F172A),
    val highlightColor: Color = Color.Transparent
)

private data class DocVersionSnapshot(
    val id: Long,
    val title: String,
    val timestamp: Long,
    val wordCount: Int,
    val text: String
)

private data class OutlineEntry(
    val lineIndex: Int,
    val level: WordHeadingLevel,
    val title: String,
    val charOffset: Int
)

private val IMAGE_TAG_REGEX = Regex("^\\[IMAGE #(\\d+)\\]$")

private fun versionsFile(context: Context): File {
    val dir = File(context.filesDir, "doc_versions").apply { if (!exists()) mkdirs() }
    return File(dir, "snapshots.json")
}

private fun loadDocVersions(context: Context): List<DocVersionSnapshot> {
    val f = versionsFile(context)
    if (!f.exists()) return emptyList()
    return runCatching {
        val arr = JSONArray(f.readText())
        (0 until arr.length()).map { i ->
            val obj = arr.getJSONObject(i)
            DocVersionSnapshot(
                id = obj.optLong("id", i.toLong()),
                title = obj.optString("title", "Draft"),
                timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                wordCount = obj.optInt("wordCount", 0),
                text = obj.optString("text", "")
            )
        }
    }.getOrDefault(emptyList())
}

private fun saveDocVersionSnapshot(context: Context, title: String, text: String): List<DocVersionSnapshot> {
    if (text.isBlank()) return loadDocVersions(context)
    val words = text.trim().split(Regex("\\s+")).size
    val existing = loadDocVersions(context).toMutableList()
    if (existing.firstOrNull()?.text == text) return existing
    existing.add(
        0,
        DocVersionSnapshot(
            id = System.currentTimeMillis(),
            title = title,
            timestamp = System.currentTimeMillis(),
            wordCount = words,
            text = text
        )
    )
    val trimmed = existing.take(20)
    runCatching {
        val arr = JSONArray()
        trimmed.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("timestamp", s.timestamp)
                    put("wordCount", s.wordCount)
                    put("text", s.text)
                }
            )
        }
        versionsFile(context).writeText(arr.toString())
    }
    return trimmed
}

private fun decodeInlineImageFromUri(context: Context, uri: Uri, maxDim: Int = 1200): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    val longest = max(bounds.outWidth, bounds.outHeight)
    while (longest / sample > maxDim) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, opts)
    }
}

private fun currentLineIndexForCursor(text: String, cursorPos: Int): Int {
    val safePos = cursorPos.coerceIn(0, text.length)
    var count = 0
    for (i in 0 until safePos) {
        if (text[i] == '\n') count++
    }
    return count
}

private fun lineStartOffset(text: String, lineIndex: Int): Int {
    if (lineIndex <= 0) return 0
    var count = 0
    for (i in text.indices) {
        if (text[i] == '\n') {
            count++
            if (count == lineIndex) return i + 1
        }
    }
    return text.length
}

private class RichLinesVisualTransformation(
    private val lineStyles: Map<Int, LineFormat>,
    private val defaultFontFamily: FontFamily,
    private val defaultFontSizeSp: Float
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val annotated = buildAnnotatedString {
            append(raw)
            val lines = raw.split("\n")
            var pos = 0
            lines.forEachIndexed { idx, line ->
                val start = pos
                val end = pos + line.length
                val fmt = lineStyles[idx] ?: LineFormat(fontSizeSp = defaultFontSizeSp)
                if (end > start) {
                    if (IMAGE_TAG_REGEX.matches(line.trim())) {
                        addStyle(
                            style = SpanStyle(
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = Color(0xFF0284C7),
                                background = Color(0xFFE0F2FE),
                                fontFamily = FontFamily.Monospace
                            ),
                            start = start,
                            end = end
                        )
                    } else {
                        val effectiveSize = if (fmt.heading != WordHeadingLevel.NORMAL) {
                            fmt.heading.sizeSp
                        } else {
                            fmt.fontSizeSp
                        }
                        val effectiveBold = fmt.isBold || fmt.heading != WordHeadingLevel.NORMAL
                        val decoration = when {
                            fmt.isUnderline && fmt.isStrike -> TextDecoration.combine(
                                listOf(TextDecoration.Underline, TextDecoration.LineThrough)
                            )
                            fmt.isUnderline -> TextDecoration.Underline
                            fmt.isStrike -> TextDecoration.LineThrough
                            else -> TextDecoration.None
                        }
                        addStyle(
                            style = SpanStyle(
                                fontWeight = if (effectiveBold) FontWeight.Bold else FontWeight.Normal,
                                fontStyle = if (fmt.isItalic) FontStyle.Italic else FontStyle.Normal,
                                textDecoration = decoration,
                                fontSize = effectiveSize.sp,
                                color = fmt.textColor,
                                background = fmt.highlightColor,
                                fontFamily = defaultFontFamily
                            ),
                            start = start,
                            end = end
                        )
                        addStyle(
                            style = ParagraphStyle(textAlign = fmt.align),
                            start = start,
                            end = end
                        )
                    }
                }
                pos = end + 1
            }
        }
        return TransformedText(annotated, OffsetMapping.Identity)
    }
}

@Composable
fun TextToPdfToolScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onNavigateToDocPreview: (ScannedDocument) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ocrLanguage by viewModel.ocrLanguage.collectAsState()

    val defaultTitle = remember {
        PdfEngine.formatScanProFileName("pdf").removeSuffix(".pdf")
    }
    var docTitle by remember { mutableStateOf(defaultTitle) }
    var isRenaming by remember { mutableStateOf(false) }
    var renameBuffer by remember { mutableStateOf(docTitle) }

    var textFieldValue by remember { mutableStateOf(TextFieldValue("")) }
    val lineStyles = remember { mutableStateMapOf<Int, LineFormat>() }

    // Inline image attachments keyed by image ID (e.g. [IMAGE #1])
    val attachedImages = remember { mutableStateMapOf<Int, Bitmap>() }
    var nextImageId by remember { mutableIntStateOf(1) }

    val undoStack = remember { mutableStateListOf<TextFieldValue>() }
    val redoStack = remember { mutableStateListOf<TextFieldValue>() }

    var fontFamilyOption by remember { mutableStateOf(WordFontFamilyOption.SANS) }
    var globalFontSizeSp by remember { mutableFloatStateOf(14f) }
    var pageSize by remember { mutableStateOf(WordPageSize.A4) }
    var marginSize by remember { mutableStateOf(WordMarginSize.NORMAL) }
    var creamPaper by remember { mutableStateOf(false) }
    var includeHeaderFooter by remember { mutableStateOf(true) }

    var isPreviewMode by remember { mutableStateOf(false) }
    var showFindReplace by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }

    var showPageSetupDialog by remember { mutableStateOf(false) }
    var showTemplatesMenu by remember { mutableStateOf(false) }
    var showAiMenu by remember { mutableStateOf(false) }
    var isAiWorking by remember { mutableStateOf(false) }

    var showOutlineDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var versionSnapshots by remember { mutableStateOf<List<DocVersionSnapshot>>(emptyList()) }

    var isExporting by remember { mutableStateOf(false) }
    var exportedResultDoc by remember { mutableStateOf<ScannedDocument?>(null) }

    LaunchedEffect(Unit) {
        versionSnapshots = withContext(Dispatchers.IO) { loadDocVersions(context) }
    }

    val activeLineIdx = remember(textFieldValue) {
        currentLineIndexForCursor(textFieldValue.text, textFieldValue.selection.start)
    }
    val activeStyle = lineStyles[activeLineIdx] ?: LineFormat(fontSizeSp = globalFontSizeSp)

    val wordCount = remember(textFieldValue.text) {
        val trimmed = textFieldValue.text.trim()
        if (trimmed.isEmpty()) 0 else trimmed.split(Regex("\\s+")).size
    }
    val charCount = textFieldValue.text.length

    fun pushUndo(snapshot: TextFieldValue) {
        if (undoStack.lastOrNull()?.text != snapshot.text) {
            undoStack.add(snapshot)
            if (undoStack.size > 40) undoStack.removeAt(0)
            redoStack.clear()
        }
    }

    fun updateText(newValue: TextFieldValue, recordUndo: Boolean = true) {
        val oldText = textFieldValue.text
        if (recordUndo && oldText != newValue.text) {
            pushUndo(textFieldValue)
            val oldLines = oldText.count { it == '\n' }
            val newLines = newValue.text.count { it == '\n' }
            if (newLines > oldLines) {
                val curLine = currentLineIndexForCursor(oldText, textFieldValue.selection.start)
                val shifted = mutableMapOf<Int, LineFormat>()
                lineStyles.forEach { (k, v) ->
                    shifted[if (k > curLine) k + (newLines - oldLines) else k] = v
                }
                val inherited = lineStyles[curLine]?.copy(heading = WordHeadingLevel.NORMAL)
                if (inherited != null) shifted[curLine + 1] = inherited
                lineStyles.clear()
                lineStyles.putAll(shifted)
            }
        }
        textFieldValue = newValue
    }

    fun updateCurrentLineStyle(transform: (LineFormat) -> LineFormat) {
        val current = lineStyles[activeLineIdx] ?: LineFormat(fontSizeSp = globalFontSizeSp)
        lineStyles[activeLineIdx] = transform(current)
    }

    fun insertPrefixOnCurrentLine(prefix: String) {
        val txt = textFieldValue.text
        val start = lineStartOffset(txt, activeLineIdx)
        val lineEnd = txt.indexOf('\n', start).let { if (it == -1) txt.length else it }
        val currentLine = txt.substring(start, lineEnd)
        val newLine = if (currentLine.startsWith(prefix)) {
            currentLine.removePrefix(prefix)
        } else {
            prefix + currentLine
        }
        val updated = txt.substring(0, start) + newLine + txt.substring(lineEnd)
        val newCursor = (start + newLine.length).coerceAtMost(updated.length)
        updateText(TextFieldValue(updated, TextRange(newCursor)))
    }

    fun insertSnippetAtCursor(snippet: String) {
        val txt = textFieldValue.text
        val sel = textFieldValue.selection
        val start = sel.min.coerceIn(0, txt.length)
        val end = sel.max.coerceIn(0, txt.length)
        val updated = txt.substring(0, start) + snippet + txt.substring(end)
        updateText(TextFieldValue(updated, TextRange(start + snippet.length)))
    }

    val startVoiceDictation = rememberVoiceInputLauncher(
        languageName = ocrLanguage,
        prompt = "Dictate text into document..."
    ) { spoken ->
        val txt = textFieldValue.text
        val sel = textFieldValue.selection.min.coerceIn(0, txt.length)
        val needsSpace = sel > 0 && !txt[sel - 1].isWhitespace()
        insertSnippetAtCursor(if (needsSpace) " $spoken" else spoken)
    }

    val inlineImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val bmp = decodeInlineImageFromUri(context, uri)
                withContext(Dispatchers.Main) {
                    if (bmp != null) {
                        val id = nextImageId++
                        attachedImages[id] = bmp
                        insertSnippetAtCursor("\n[IMAGE #$id]\n")
                        Toast.makeText(context, "Image #$id inserted!", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Could not load image", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    fun saveSnapshotNow(notifyUser: Boolean = false) {
        val content = textFieldValue.text
        if (content.isBlank()) return
        scope.launch(Dispatchers.IO) {
            val updatedList = saveDocVersionSnapshot(context, docTitle, content)
            withContext(Dispatchers.Main) {
                versionSnapshots = updatedList
                if (notifyUser) {
                    Toast.makeText(context, "Version snapshot saved!", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val outlineEntries = remember(textFieldValue.text, lineStyles.toMap()) {
        val list = mutableListOf<OutlineEntry>()
        val lines = textFieldValue.text.split("\n")
        var offset = 0
        lines.forEachIndexed { idx, line ->
            val trimmed = line.trim()
            val fmt = lineStyles[idx]
            val lvl = when {
                fmt != null && fmt.heading != WordHeadingLevel.NORMAL -> fmt.heading
                trimmed.isNotEmpty() && trimmed.length <= 48 && trimmed == trimmed.uppercase() && trimmed.any { it.isLetter() } -> WordHeadingLevel.H2
                else -> null
            }
            if (lvl != null && trimmed.isNotEmpty() && !IMAGE_TAG_REGEX.matches(trimmed)) {
                list.add(OutlineEntry(idx, lvl, trimmed, offset))
            }
            offset += line.length + 1
        }
        list
    }

    BackHandler(enabled = isPreviewMode || showFindReplace) {
        if (isPreviewMode) isPreviewMode = false
        else if (showFindReplace) showFindReplace = false
    }

    // Rename Dialog
    if (isRenaming) {
        AlertDialog(
            onDismissRequest = { isRenaming = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Document Name", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameBuffer,
                    onValueChange = { renameBuffer = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (renameBuffer.isNotBlank()) docTitle = renameBuffer.trim()
                    isRenaming = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { isRenaming = false }) { Text("Cancel") }
            }
        )
    }

    // Document Outline Dialog
    if (showOutlineDialog) {
        AlertDialog(
            onDismissRequest = { showOutlineDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Document Outline", fontWeight = FontWeight.Bold) },
            text = {
                if (outlineEntries.isEmpty()) {
                    Text(
                        "No headings found yet. Select any line and tap H1, H2, or H3 in the toolbar to add headings to the Outline.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        outlineEntries.forEach { entry ->
                            val indent = when (entry.level) {
                                WordHeadingLevel.H1 -> 0.dp
                                WordHeadingLevel.H2 -> 14.dp
                                else -> 26.dp
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable {
                                        isPreviewMode = false
                                        val targetPos = entry.charOffset.coerceIn(0, textFieldValue.text.length)
                                        textFieldValue = textFieldValue.copy(selection = TextRange(targetPos))
                                        showOutlineDialog = false
                                    }
                                    .padding(start = 10.dp + indent, end = 10.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = entry.level.label,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = entry.title,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOutlineDialog = false }) { Text("Close") }
            }
        )
    }

    // Version History Dialog
    if (showHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Version History", fontWeight = FontWeight.Bold)
                    TextButton(onClick = { saveSnapshotNow(notifyUser = true) }) {
                        Text("+ Save Now", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            },
            text = {
                if (versionSnapshots.isEmpty()) {
                    Text(
                        "No saved versions yet. Tap '+ Save Now' or export a document to save snapshots.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        versionSnapshots.forEach { snap ->
                            val dateStr = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(snap.timestamp))
                            Card(
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(snap.title, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("$dateStr • ${snap.wordCount} words", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    TextButton(
                                        onClick = {
                                            updateText(TextFieldValue(snap.text, TextRange(snap.text.length)))
                                            showHistoryDialog = false
                                            Toast.makeText(context, "Restored version from $dateStr", Toast.LENGTH_SHORT).show()
                                        }
                                    ) {
                                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Restore", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistoryDialog = false }) { Text("Close") }
            }
        )
    }

    // Page Setup Dialog
    if (showPageSetupDialog) {
        AlertDialog(
            onDismissRequest = { showPageSetupDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Page & Document Setup", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Page Size", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WordPageSize.values().forEach { sz ->
                            FilterChip(
                                selected = pageSize == sz,
                                onClick = { pageSize = sz },
                                label = { Text(sz.label) }
                            )
                        }
                    }

                    Text("Margins", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WordMarginSize.values().forEach { mg ->
                            FilterChip(
                                selected = marginSize == mg,
                                onClick = { marginSize = mg },
                                label = { Text(mg.label, fontSize = 12.sp) }
                            )
                        }
                    }

                    Text("Font Family", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WordFontFamilyOption.values().forEach { ff ->
                            FilterChip(
                                selected = fontFamilyOption == ff,
                                onClick = { fontFamilyOption = ff },
                                label = { Text(ff.label, fontSize = 12.sp) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Cream Reading Paper", fontSize = 13.sp)
                        Switch(checked = creamPaper, onCheckedChange = { creamPaper = it })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Include Header & Page #", fontSize = 13.sp)
                        Switch(checked = includeHeaderFooter, onCheckedChange = { includeHeaderFooter = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showPageSetupDialog = false }) { Text("Done") }
            }
        )
    }

    // Export Success Dialog
    exportedResultDoc?.let { savedDoc ->
        AlertDialog(
            onDismissRequest = { exportedResultDoc = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Saved to Vault!", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(savedDoc.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        "${savedDoc.fileType} • ${(savedDoc.fileSizeBytes / 1024).coerceAtLeast(1)} KB • ${savedDoc.pageCount} page(s)",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    exportedResultDoc = null
                    onNavigateToDocPreview(savedDoc)
                }) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val file = File(savedDoc.filePath)
                        if (file.exists()) {
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            val mime = when (savedDoc.fileType.uppercase()) {
                                "PDF" -> "application/pdf"
                                "DOCX" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                else -> "text/plain"
                            }
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = mime
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(share, "Share ${savedDoc.title}"))
                        }
                    }) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Share")
                    }
                    TextButton(onClick = { exportedResultDoc = null }) {
                        Text("Keep Editing")
                    }
                }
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
        // 1. TOP APP BAR
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBackClicked, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            renameBuffer = docTitle
                            isRenaming = true
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = docTitle,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "Rename",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }

                IconButton(
                    onClick = {
                        if (undoStack.isNotEmpty()) {
                            redoStack.add(textFieldValue)
                            textFieldValue = undoStack.removeAt(undoStack.lastIndex)
                        }
                    },
                    enabled = undoStack.isNotEmpty(),
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", modifier = Modifier.size(19.dp))
                }

                IconButton(
                    onClick = {
                        if (redoStack.isNotEmpty()) {
                            undoStack.add(textFieldValue)
                            textFieldValue = redoStack.removeAt(redoStack.lastIndex)
                        }
                    },
                    enabled = redoStack.isNotEmpty(),
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", modifier = Modifier.size(19.dp))
                }

                IconButton(
                    onClick = { isPreviewMode = !isPreviewMode },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        Icons.Default.Visibility,
                        contentDescription = "Page Preview",
                        tint = if (isPreviewMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }

                IconButton(
                    onClick = { showPageSetupDialog = true },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = "Page Setup", modifier = Modifier.size(19.dp))
                }
            }
        }

        // 2. STATS + VOICE + OUTLINE + HISTORY + TEMPLATES + FIND + AI BAR
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "$wordCount words • $charCount chars",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .clickable { startVoiceDictation() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Dictate", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                    .clickable { showOutlineDialog = true }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Outline (${outlineEntries.size})", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                    .clickable { showHistoryDialog = true }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("History", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                    .clickable { showFindReplace = !showFindReplace }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Find", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Box {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                        .clickable { showTemplatesMenu = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Templates ▾", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                DropdownMenu(expanded = showTemplatesMenu, onDismissRequest = { showTemplatesMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Blank Document") },
                        onClick = {
                            showTemplatesMenu = false
                            lineStyles.clear()
                            updateText(TextFieldValue(""))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Formal Letter") },
                        onClick = {
                            showTemplatesMenu = false
                            lineStyles.clear()
                            lineStyles[0] = LineFormat(heading = WordHeadingLevel.H1, isBold = true)
                            val date = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
                            updateText(
                                TextFieldValue(
                                    "FORMAL LETTER\nDate: $date\n\nTo,\nThe Manager,\n\nSubject: Request Regarding Document Processing\n\nDear Sir/Madam,\n\nI am writing to formally submit...\n\nSincerely,\n[Your Name]"
                                )
                            )
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Resume / CV") },
                        onClick = {
                            showTemplatesMenu = false
                            lineStyles.clear()
                            lineStyles[0] = LineFormat(heading = WordHeadingLevel.H1, isBold = true, align = TextAlign.Center)
                            lineStyles[1] = LineFormat(align = TextAlign.Center, textColor = Color(0xFF475569))
                            lineStyles[3] = LineFormat(heading = WordHeadingLevel.H2, isBold = true, textColor = Color(0xFF0891B2))
                            updateText(
                                TextFieldValue(
                                    "YOUR FULL NAME\nEmail: you@example.com | Phone: +91 XXXXX XXXXX\n\nPROFESSIONAL SUMMARY\n• Dedicated specialist with strong skills in...\n\nEXPERIENCE\n• Role Title — Company Name (2024 - Present)\n\nEDUCATION\n• Bachelor Degree — University Name\n\nSKILLS\n• Communication • Leadership • Problem Solving"
                                )
                            )
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Meeting Notes") },
                        onClick = {
                            showTemplatesMenu = false
                            lineStyles.clear()
                            lineStyles[0] = LineFormat(heading = WordHeadingLevel.H1, isBold = true)
                            val date = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
                            updateText(
                                TextFieldValue(
                                    "MEETING NOTES\nDate: $date\nAttendees: \n\nAGENDA\n1. Project Updates\n2. Action Items\n\nACTION ITEMS\n☐ Follow up with team\n☐ Prepare next draft"
                                )
                            )
                        }
                    )
                }
            }

            Box {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .clickable(enabled = !isAiWorking) { showAiMenu = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isAiWorking) {
                            CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp)
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isAiWorking) "AI..." else "AI Write ▾", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                }
                DropdownMenu(expanded = showAiMenu, onDismissRequest = { showAiMenu = false }) {
                    val runAiAction: (String) -> Unit = { instruction ->
                        showAiMenu = false
                        val current = textFieldValue.text.trim()
                        if (current.isBlank()) {
                            Toast.makeText(context, "Write some text first for AI to help", Toast.LENGTH_SHORT).show()
                        } else {
                            saveSnapshotNow(notifyUser = false)
                            isAiWorking = true
                            scope.launch {
                                val res = viewModel.geminiService.generateContent("$instruction\n\nText:\n$current", null)
                                isAiWorking = false
                                if (res.startsWith("⚠️") || res.startsWith("API Error") || res.startsWith("Network/AI Error")) {
                                    Toast.makeText(context, res, Toast.LENGTH_LONG).show()
                                } else {
                                    updateText(TextFieldValue(res, TextRange(res.length)))
                                }
                            }
                        }
                    }
                    DropdownMenuItem(text = { Text("Fix Grammar & Spelling") }, onClick = {
                        runAiAction("Fix grammar, spelling and punctuation mistakes. Return ONLY the corrected text without commentary.")
                    })
                    DropdownMenuItem(text = { Text("Make Formal & Professional") }, onClick = {
                        runAiAction("Rewrite the following text in a clean, formal, professional MS Word tone. Return ONLY the rewritten text.")
                    })
                    DropdownMenuItem(text = { Text("Expand / Write More") }, onClick = {
                        runAiAction("Expand this draft into a well-structured detailed document keeping the same topic. Return ONLY the document text.")
                    })
                    DropdownMenuItem(text = { Text("Summarize Clearly") }, onClick = {
                        runAiAction("Summarize this text into clear bullet points. Return ONLY the summary.")
                    })
                    DropdownMenuItem(text = { Text("Translate to Hindi") }, onClick = {
                        runAiAction("Translate this text naturally to Hindi. Return ONLY the translated text.")
                    })
                    DropdownMenuItem(text = { Text("Translate to English") }, onClick = {
                        runAiAction("Translate this text naturally to English. Return ONLY the translated text.")
                    })
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                    .clickable { showPageSetupDialog = true }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text("${pageSize.label} • ${fontFamilyOption.label}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // 3. FIND & REPLACE BAR
        AnimatedVisibility(visible = showFindReplace) {
            Card(
                shape = RoundedCornerShape(0.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = findQuery,
                            onValueChange = { findQuery = it },
                            placeholder = { Text("Find...", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = replaceQuery,
                            onValueChange = { replaceQuery = it },
                            placeholder = { Text("Replace...", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { showFindReplace = false }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (findQuery.isNotEmpty() && textFieldValue.text.contains(findQuery, ignoreCase = true)) {
                                    val idx = textFieldValue.text.indexOf(findQuery, ignoreCase = true)
                                    val replaced = textFieldValue.text.replaceRange(idx, idx + findQuery.length, replaceQuery)
                                    updateText(TextFieldValue(replaced, TextRange(idx + replaceQuery.length)))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Replace", fontSize = 12.sp) }
                        Button(
                            onClick = {
                                if (findQuery.isNotEmpty()) {
                                    val replaced = textFieldValue.text.replace(findQuery, replaceQuery, ignoreCase = true)
                                    updateText(TextFieldValue(replaced, TextRange(replaced.length)))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Replace All", fontSize = 12.sp) }
                    }
                }
            }
        }

        // 4. MS WORD FORMATTING TOOLBAR (With Inline Image Insert button!)
        if (!isPreviewMode) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    WordHeadingLevel.values().forEach { lvl ->
                        val sel = activeStyle.heading == lvl
                        FormatTextPill(
                            label = lvl.label,
                            selected = sel,
                            onClick = { updateCurrentLineStyle { it.copy(heading = lvl) } }
                        )
                    }

                    ToolbarDivider()

                    FormatIconBtn(Icons.Default.FormatBold, "Bold", activeStyle.isBold) {
                        updateCurrentLineStyle { it.copy(isBold = !it.isBold) }
                    }
                    FormatIconBtn(Icons.Default.FormatItalic, "Italic", activeStyle.isItalic) {
                        updateCurrentLineStyle { it.copy(isItalic = !it.isItalic) }
                    }
                    FormatIconBtn(Icons.Default.FormatUnderlined, "Underline", activeStyle.isUnderline) {
                        updateCurrentLineStyle { it.copy(isUnderline = !it.isUnderline) }
                    }
                    FormatIconBtn(Icons.Default.FormatStrikethrough, "Strike", activeStyle.isStrike) {
                        updateCurrentLineStyle { it.copy(isStrike = !it.isStrike) }
                    }

                    ToolbarDivider()

                    FormatTextPill("A-", false) {
                        val next = (activeStyle.fontSizeSp - 2f).coerceAtLeast(10f)
                        globalFontSizeSp = next
                        updateCurrentLineStyle { it.copy(fontSizeSp = next, heading = WordHeadingLevel.NORMAL) }
                    }
                    Text(
                        "${activeStyle.fontSizeSp.toInt()}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                    FormatTextPill("A+", false) {
                        val next = (activeStyle.fontSizeSp + 2f).coerceAtMost(28f)
                        globalFontSizeSp = next
                        updateCurrentLineStyle { it.copy(fontSizeSp = next, heading = WordHeadingLevel.NORMAL) }
                    }

                    ToolbarDivider()

                    FormatIconBtn(Icons.AutoMirrored.Filled.FormatAlignLeft, "Left", activeStyle.align == TextAlign.Start) {
                        updateCurrentLineStyle { it.copy(align = TextAlign.Start) }
                    }
                    FormatIconBtn(Icons.Default.FormatAlignCenter, "Center", activeStyle.align == TextAlign.Center) {
                        updateCurrentLineStyle { it.copy(align = TextAlign.Center) }
                    }
                    FormatIconBtn(Icons.AutoMirrored.Filled.FormatAlignRight, "Right", activeStyle.align == TextAlign.End) {
                        updateCurrentLineStyle { it.copy(align = TextAlign.End) }
                    }

                    ToolbarDivider()

                    FormatIconBtn(Icons.Default.Image, "Insert Image", false) {
                        inlineImagePicker.launch("image/*")
                    }
                    FormatIconBtn(Icons.AutoMirrored.Filled.FormatListBulleted, "Bullet", false) {
                        insertPrefixOnCurrentLine("• ")
                    }
                    FormatIconBtn(Icons.Default.FormatListNumbered, "Numbered", false) {
                        insertPrefixOnCurrentLine("1. ")
                    }
                    FormatIconBtn(Icons.Default.CheckBox, "Checklist", false) {
                        insertPrefixOnCurrentLine("☐ ")
                    }
                    FormatIconBtn(Icons.Default.FormatQuote, "Quote", false) {
                        insertPrefixOnCurrentLine("❝ ")
                    }
                    FormatIconBtn(Icons.Default.HorizontalRule, "Divider", false) {
                        insertSnippetAtCursor("\n───────────────\n")
                    }
                    FormatIconBtn(Icons.Default.CalendarToday, "Date", false) {
                        val date = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
                        insertSnippetAtCursor(date)
                    }
                    FormatIconBtn(Icons.Default.TableChart, "Table", false) {
                        insertSnippetAtCursor("\n| Column 1 | Column 2 | Column 3 |\n| Data 1   | Data 2   | Data 3   |\n")
                    }

                    ToolbarDivider()

                    listOf(
                        Color(0xFF0F172A),
                        Color(0xFF1D4ED8),
                        Color(0xFFDC2626),
                        Color(0xFF15803D),
                        Color(0xFF7C3AED)
                    ).forEach { col ->
                        val isSel = activeStyle.textColor == col
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(col)
                                .border(
                                    width = if (isSel) 2.5.dp else 1.dp,
                                    color = if (isSel) MaterialTheme.colorScheme.primary else Color.LightGray,
                                    shape = CircleShape
                                )
                                .clickable { updateCurrentLineStyle { it.copy(textColor = col) } }
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                    }

                    ToolbarDivider()

                    listOf(
                        Color.Transparent,
                        Color(0xFFFEF08A),
                        Color(0xFFA5F3FC),
                        Color(0xFFFBCFE8)
                    ).forEach { hl ->
                        val isSel = activeStyle.highlightColor == hl
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (hl == Color.Transparent) Color.White else hl)
                                .border(
                                    width = if (isSel) 2.dp else 1.dp,
                                    color = if (isSel) MaterialTheme.colorScheme.primary else Color.Gray,
                                    shape = RoundedCornerShape(4.dp)
                                )
                                .clickable { updateCurrentLineStyle { it.copy(highlightColor = hl) } },
                            contentAlignment = Alignment.Center
                        ) {
                            if (hl == Color.Transparent) {
                                Text("×", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                    }
                }
            }
        }

        // Attached Inline Images Strip (only visible in edit mode when images are attached)
        if (!isPreviewMode && attachedImages.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Images:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                attachedImages.entries.sortedBy { it.key }.forEach { (id, bmp) ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                            .padding(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Image $id",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("#$id", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Remove Image $id",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        attachedImages.remove(id)
                                        val cleaned = textFieldValue.text.replace("[IMAGE #$id]", "")
                                        updateText(TextFieldValue(cleaned, TextRange(cleaned.length)))
                                    }
                            )
                        }
                    }
                }
            }
        }

        // 5. DOCUMENT PAPER CANVAS
        val paperBg = if (creamPaper) Color(0xFFFDFBF7) else Color.White
        val visualTransformation = remember(lineStyles.toMap(), fontFamilyOption, globalFontSizeSp) {
            RichLinesVisualTransformation(
                lineStyles = lineStyles.toMap(),
                defaultFontFamily = fontFamilyOption.composeFamily,
                defaultFontSizeSp = globalFontSizeSp
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Card(
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = paperBg),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            horizontal = when (marginSize) {
                                WordMarginSize.NARROW -> 12.dp
                                WordMarginSize.NORMAL -> 20.dp
                                WordMarginSize.WIDE -> 28.dp
                            },
                            vertical = 16.dp
                        )
                ) {
                    if (includeHeaderFooter) {
                        Text(
                            text = docTitle,
                            fontSize = 10.sp,
                            color = Color(0xFF94A3B8),
                            fontFamily = fontFamilyOption.composeFamily,
                            modifier = Modifier.fillMaxWidth()
                        )
                        HorizontalDivider(
                            color = Color(0xFFE2E8F0),
                            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                        )
                    }

                    if (isPreviewMode) {
                        val lines = textFieldValue.text.split("\n")
                        if (textFieldValue.text.isBlank()) {
                            Text(
                                "Empty document. Tap the eye icon to start writing.",
                                color = Color(0xFF94A3B8),
                                fontSize = 14.sp
                            )
                        } else {
                            lines.forEachIndexed { idx, line ->
                                val imgMatch = IMAGE_TAG_REGEX.find(line.trim())
                                val imgId = imgMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
                                val embeddedBmp = if (imgId != null) attachedImages[imgId] else null

                                if (embeddedBmp != null) {
                                    Image(
                                        bitmap = embeddedBmp.asImageBitmap(),
                                        contentDescription = "Inserted Image $imgId",
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                } else {
                                    val fmt = lineStyles[idx] ?: LineFormat(fontSizeSp = globalFontSizeSp)
                                    val size = if (fmt.heading != WordHeadingLevel.NORMAL) fmt.heading.sizeSp else fmt.fontSizeSp
                                    val bold = fmt.isBold || fmt.heading != WordHeadingLevel.NORMAL
                                    val deco = when {
                                        fmt.isUnderline && fmt.isStrike -> TextDecoration.combine(
                                            listOf(TextDecoration.Underline, TextDecoration.LineThrough)
                                        )
                                        fmt.isUnderline -> TextDecoration.Underline
                                        fmt.isStrike -> TextDecoration.LineThrough
                                        else -> TextDecoration.None
                                    }
                                    Text(
                                        text = line.ifEmpty { " " },
                                        fontSize = size.sp,
                                        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                                        fontStyle = if (fmt.isItalic) FontStyle.Italic else FontStyle.Normal,
                                        textDecoration = deco,
                                        color = fmt.textColor,
                                        fontFamily = fontFamilyOption.composeFamily,
                                        textAlign = fmt.align,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(fmt.highlightColor)
                                            .padding(vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 380.dp)
                        ) {
                            if (textFieldValue.text.isEmpty()) {
                                Text(
                                    text = "Start typing or tap 🎙️ Dictate...\nUse H1/H2/H3 for Outline, 🖼️ to insert images, and History to save drafts.",
                                    color = Color(0xFF94A3B8),
                                    fontSize = globalFontSizeSp.sp,
                                    fontFamily = fontFamilyOption.composeFamily
                                )
                            }
                            BasicTextField(
                                value = textFieldValue,
                                onValueChange = { updateText(it) },
                                textStyle = TextStyle(
                                    fontSize = globalFontSizeSp.sp,
                                    color = Color(0xFF0F172A),
                                    fontFamily = fontFamilyOption.composeFamily,
                                    lineHeight = (globalFontSizeSp * 1.45f).sp
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                visualTransformation = visualTransformation,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 380.dp)
                            )
                        }
                    }

                    if (includeHeaderFooter) {
                        Spacer(modifier = Modifier.height(24.dp))
                        HorizontalDivider(color = Color(0xFFE2E8F0))
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Page 1 • ScanPro AI",
                            fontSize = 10.sp,
                            color = Color(0xFF94A3B8),
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // 6. BOTTOM EXPORT DOCK
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        if (textFieldValue.text.isBlank()) {
                            Toast.makeText(context, "Write some text first", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        saveSnapshotNow(notifyUser = false)
                        isExporting = true
                        val imagesSnapshot = attachedImages.toMap()
                        scope.launch(Dispatchers.IO) {
                            val result = exportRichPdf(
                                context = context,
                                title = docTitle,
                                rawText = textFieldValue.text,
                                lineStyles = lineStyles.toMap(),
                                attachedImages = imagesSnapshot,
                                defaultFontSizeSp = globalFontSizeSp,
                                fontFamily = fontFamilyOption,
                                pageSize = pageSize,
                                marginSize = marginSize,
                                creamPaper = creamPaper,
                                includeHeaderFooter = includeHeaderFooter
                            )
                            val doc = ScannedDocument(
                                title = result.first.name,
                                filePath = result.first.absolutePath,
                                fileType = "PDF",
                                fileSizeBytes = result.first.length(),
                                pageCount = result.second,
                                category = "Documents",
                                extractedText = textFieldValue.text
                            )
                            viewModel.addNewDocument(doc)
                            withContext(Dispatchers.Main) {
                                isExporting = false
                                exportedResultDoc = doc
                            }
                        }
                    },
                    enabled = !isExporting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("PDF", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }

                OutlinedButton(
                    onClick = {
                        if (textFieldValue.text.isBlank()) {
                            Toast.makeText(context, "Write some text first", Toast.LENGTH_SHORT).show()
                            return@OutlinedButton
                        }
                        saveSnapshotNow(notifyUser = false)
                        isExporting = true
                        scope.launch(Dispatchers.IO) {
                            val docxFile = exportRichDocx(
                                context = context,
                                title = docTitle,
                                rawText = textFieldValue.text,
                                lineStyles = lineStyles.toMap(),
                                defaultFontSizeSp = globalFontSizeSp,
                                fontFamily = fontFamilyOption,
                                includeHeaderFooter = includeHeaderFooter
                            )
                            val doc = ScannedDocument(
                                title = docxFile.name,
                                filePath = docxFile.absolutePath,
                                fileType = "DOCX",
                                fileSizeBytes = docxFile.length(),
                                pageCount = 1,
                                category = "Word Documents",
                                extractedText = textFieldValue.text
                            )
                            viewModel.addNewDocument(doc)
                            withContext(Dispatchers.Main) {
                                isExporting = false
                                exportedResultDoc = doc
                            }
                        }
                    },
                    enabled = !isExporting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Word", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                OutlinedButton(
                    onClick = {
                        if (textFieldValue.text.isBlank()) {
                            Toast.makeText(context, "Write some text first", Toast.LENGTH_SHORT).show()
                            return@OutlinedButton
                        }
                        saveSnapshotNow(notifyUser = false)
                        isExporting = true
                        scope.launch(Dispatchers.IO) {
                            val dir = File(context.filesDir, "documents").apply { if (!exists()) mkdirs() }
                            val fileName = PdfEngine.formatScanProFileName("txt", dir)
                            val txtFile = File(dir, fileName)
                            txtFile.writeText(textFieldValue.text)
                            val doc = ScannedDocument(
                                title = txtFile.name,
                                filePath = txtFile.absolutePath,
                                fileType = "TXT",
                                fileSizeBytes = txtFile.length(),
                                pageCount = 1,
                                category = "Documents",
                                extractedText = textFieldValue.text
                            )
                            viewModel.addNewDocument(doc)
                            withContext(Dispatchers.Main) {
                                isExporting = false
                                exportedResultDoc = doc
                            }
                        }
                    },
                    enabled = !isExporting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(0.85f)
                        .height(48.dp)
                ) {
                    Text("TXT", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun FormatTextPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun FormatIconBtn(
    icon: ImageVector,
    description: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ToolbarDivider() {
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .width(1.dp)
            .height(20.dp)
            .background(MaterialTheme.colorScheme.outline)
    )
}

private fun exportRichPdf(
    context: Context,
    title: String,
    rawText: String,
    lineStyles: Map<Int, LineFormat>,
    attachedImages: Map<Int, Bitmap>,
    defaultFontSizeSp: Float,
    fontFamily: WordFontFamilyOption,
    pageSize: WordPageSize,
    marginSize: WordMarginSize,
    creamPaper: Boolean,
    includeHeaderFooter: Boolean
): Pair<File, Int> {
    val pdfDoc = PdfDocument()
    val pageW = pageSize.widthPt
    val pageH = pageSize.heightPt
    val margin = marginSize.marginPt
    val contentW = (pageW - margin * 2).toInt().coerceAtLeast(100)
    val topStart = if (includeHeaderFooter) margin + 22f else margin
    val bottomLimit = if (includeHeaderFooter) pageH - margin - 20f else pageH - margin

    val baseTypeface = when (fontFamily) {
        WordFontFamilyOption.SANS -> Typeface.SANS_SERIF
        WordFontFamilyOption.SERIF -> Typeface.SERIF
        WordFontFamilyOption.MONO -> Typeface.MONOSPACE
    }

    var pageNum = 1

    fun startNewPage(): Pair<PdfDocument.Page, Canvas> {
        val page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
        val canvas = page.canvas
        canvas.drawColor(if (creamPaper) android.graphics.Color.rgb(253, 251, 247) else android.graphics.Color.WHITE)
        if (includeHeaderFooter) {
            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(148, 163, 184)
                textSize = 9f
                typeface = baseTypeface
            }
            canvas.drawText(title, margin, margin, headerPaint)
            val linePaint = Paint().apply {
                color = android.graphics.Color.rgb(226, 232, 240)
                strokeWidth = 0.8f
            }
            canvas.drawLine(margin, margin + 6f, pageW - margin, margin + 6f, linePaint)
        }
        return page to canvas
    }

    fun finishWithFooter(page: PdfDocument.Page, canvas: Canvas) {
        if (includeHeaderFooter) {
            val footPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(148, 163, 184)
                textSize = 9f
                textAlign = Paint.Align.RIGHT
            }
            canvas.drawText("Page $pageNum • ScanPro AI", pageW - margin, pageH - margin + 12f, footPaint)
        }
        pdfDoc.finishPage(page)
    }

    var current = startNewPage()
    var y = topStart
    val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    val lines = rawText.replace("\r\n", "\n").split("\n")
    lines.forEachIndexed { idx, line ->
        val imgMatch = IMAGE_TAG_REGEX.find(line.trim())
        val imgId = imgMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
        val imgBmp = if (imgId != null) attachedImages[imgId] else null

        if (imgBmp != null) {
            val maxImgH = (bottomLimit - topStart) * 0.55f
            val scale = min(contentW.toFloat() / imgBmp.width.coerceAtLeast(1), maxImgH / imgBmp.height.coerceAtLeast(1))
            val drawW = (imgBmp.width * scale).toInt().coerceAtLeast(1)
            val drawH = (imgBmp.height * scale).toInt().coerceAtLeast(1)
            if (y + drawH > bottomLimit) {
                finishWithFooter(current.first, current.second)
                pageNum++
                current = startNewPage()
                y = topStart
            }
            val left = (margin + (contentW - drawW) / 2f).toInt()
            val dst = Rect(left, y.toInt(), left + drawW, y.toInt() + drawH)
            current.second.drawBitmap(imgBmp, null, dst, bmpPaint)
            y += drawH + 10f
            return@forEachIndexed
        }

        val fmt = lineStyles[idx] ?: LineFormat(fontSizeSp = defaultFontSizeSp)
        if (line.trim().startsWith("───")) {
            if (y + 16f > bottomLimit) {
                finishWithFooter(current.first, current.second)
                pageNum++
                current = startNewPage()
                y = topStart
            }
            val divPaint = Paint().apply {
                color = android.graphics.Color.rgb(203, 213, 225)
                strokeWidth = 1.2f
            }
            current.second.drawLine(margin, y + 8f, pageW - margin, y + 8f, divPaint)
            y += 18f
            return@forEachIndexed
        }

        val size = if (fmt.heading != WordHeadingLevel.NORMAL) fmt.heading.sizeSp else fmt.fontSizeSp
        val bold = fmt.isBold || fmt.heading != WordHeadingLevel.NORMAL
        val tfStyle = when {
            bold && fmt.isItalic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            fmt.isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            color = fmt.textColor.toArgb()
            typeface = Typeface.create(baseTypeface, tfStyle)
            isUnderlineText = fmt.isUnderline
            isStrikeThruText = fmt.isStrike
        }

        val layoutAlign = when (fmt.align) {
            TextAlign.Center -> Layout.Alignment.ALIGN_CENTER
            TextAlign.End -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_NORMAL
        }

        val displayLine = line.ifEmpty { " " }
        val layout = StaticLayout.Builder.obtain(displayLine, 0, displayLine.length, textPaint, contentW)
            .setAlignment(layoutAlign)
            .setLineSpacing(4f, 1.15f)
            .build()

        if (y + layout.height > bottomLimit) {
            finishWithFooter(current.first, current.second)
            pageNum++
            current = startNewPage()
            y = topStart
        }

        if (fmt.highlightColor != Color.Transparent && line.isNotEmpty()) {
            val hlPaint = Paint().apply { color = fmt.highlightColor.toArgb() }
            current.second.drawRect(margin, y, pageW - margin, y + layout.height.toFloat(), hlPaint)
        }

        current.second.save()
        current.second.translate(margin, y)
        layout.draw(current.second)
        current.second.restore()

        y += layout.height + 6f
    }

    finishWithFooter(current.first, current.second)

    val dir = File(context.filesDir, "documents").apply { if (!exists()) mkdirs() }
    val fileName = PdfEngine.formatScanProFileName("pdf", dir)
    val outFile = File(dir, fileName)
    FileOutputStream(outFile).use { pdfDoc.writeTo(it) }
    pdfDoc.close()
    return outFile to pageNum
}

private fun exportRichDocx(
    context: Context,
    title: String,
    rawText: String,
    lineStyles: Map<Int, LineFormat>,
    defaultFontSizeSp: Float,
    fontFamily: WordFontFamilyOption,
    includeHeaderFooter: Boolean
): File {
    val dir = File(context.filesDir, "word_documents").apply { if (!exists()) mkdirs() }
    val fileName = PdfEngine.formatScanProFileName("docx", dir)
    val docxFile = File(dir, fileName)

    fun esc(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    val paragraphs = StringBuilder()
    if (includeHeaderFooter) {
        paragraphs.append(
            """<w:p><w:pPr><w:spacing w:after="200"/></w:pPr><w:r><w:rPr><w:sz w:val="18"/><w:color w:val="64748B"/></w:rPr><w:t>${esc(title)}</w:t></w:r></w:p>"""
        )
    }

    rawText.replace("\r\n", "\n").split("\n").forEachIndexed { idx, line ->
        val fmt = lineStyles[idx] ?: LineFormat(fontSizeSp = defaultFontSizeSp)
        val sizePt = if (fmt.heading != WordHeadingLevel.NORMAL) fmt.heading.sizeSp else fmt.fontSizeSp
        val szHalfPt = (sizePt * 2).toInt().coerceIn(16, 72)
        val bold = fmt.isBold || fmt.heading != WordHeadingLevel.NORMAL
        val jcVal = when (fmt.align) {
            TextAlign.Center -> "center"
            TextAlign.End -> "right"
            else -> "left"
        }
        val argb = fmt.textColor.toArgb()
        val hexColor = String.format(Locale.US, "%06X", 0xFFFFFF and argb)
        val highlightTag = when (fmt.highlightColor) {
            Color(0xFFFEF08A) -> """<w:highlight w:val="yellow"/>"""
            Color(0xFFA5F3FC) -> """<w:highlight w:val="cyan"/>"""
            Color(0xFFFBCFE8) -> """<w:highlight w:val="magenta"/>"""
            else -> ""
        }

        val rPr = buildString {
            append("""<w:rFonts w:ascii="${fontFamily.wordName}" w:hAnsi="${fontFamily.wordName}"/>""")
            if (bold) append("<w:b/>")
            if (fmt.isItalic) append("<w:i/>")
            if (fmt.isUnderline) append("""<w:u w:val="single"/>""")
            if (fmt.isStrike) append("<w:strike/>")
            append("""<w:sz w:val="$szHalfPt"/>""")
            append("""<w:color w:val="$hexColor"/>""")
            append(highlightTag)
        }

        paragraphs.append(
            """
            <w:p>
                <w:pPr><w:jc w:val="$jcVal"/><w:spacing w:after="140"/></w:pPr>
                <w:r><w:rPr>$rPr</w:rPr><w:t xml:space="preserve">${esc(line)}</w:t></w:r>
            </w:p>
            """.trimIndent()
        )
    }

    val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
    <w:body>
        $paragraphs
        <w:sectPr>
            <w:pgSz w:w="11906" w:h="16838"/>
            <w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440"/>
        </w:sectPr>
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

    ZipOutputStream(FileOutputStream(docxFile)).use { zos ->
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
    return docxFile
}
