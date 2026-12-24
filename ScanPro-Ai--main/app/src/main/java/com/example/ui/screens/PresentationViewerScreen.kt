package com.example.ui.screens

import android.content.Context
import android.util.Xml
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.Surface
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.ScanProViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileInputStream
import java.io.StringReader
import java.util.Locale
import java.util.zip.ZipInputStream

data class SlideItem(
    var title: String,
    var subtitle: String,
    var bulletPoints: MutableList<String>,
    var speakerNotes: String,
    val bgGradientColor: Color = Color(0xFF0F172A)
)

private fun presentationJsonFile(context: Context, docId: Long): File {
    val dir = File(context.filesDir, "presentations")
    if (!dir.exists()) dir.mkdirs()
    return File(dir, "ppt_$docId.json")
}

private fun slidesToJson(slides: List<SlideItem>): String {
    val arr = JSONArray()
    slides.forEach { s ->
        val obj = JSONObject()
        obj.put("title", s.title)
        obj.put("subtitle", s.subtitle)
        obj.put("notes", s.speakerNotes)
        val bullets = JSONArray()
        s.bulletPoints.forEach { bullets.put(it) }
        obj.put("bullets", bullets)
        arr.put(obj)
    }
    return arr.toString()
}

private fun jsonToSlides(json: String): List<SlideItem> {
    val arr = JSONArray(json)
    val out = mutableListOf<SlideItem>()
    for (i in 0 until arr.length()) {
        val obj = arr.getJSONObject(i)
        val bArr = obj.optJSONArray("bullets")
        val bullets = mutableListOf<String>()
        if (bArr != null) {
            for (j in 0 until bArr.length()) {
                bullets.add(bArr.optString(j, ""))
            }
        }
        out.add(
            SlideItem(
                title = obj.optString("title", "Slide ${i + 1}"),
                subtitle = obj.optString("subtitle", ""),
                bulletPoints = bullets,
                speakerNotes = obj.optString("notes", "")
            )
        )
    }
    return out
}

private fun extractParagraphsFromSlideXml(xml: String): List<String> {
    val paragraphs = mutableListOf<String>()
    try {
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xml))
        var event = parser.eventType
        var inParagraph = false
        var inText = false
        val currentPara = StringBuilder()

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val localName = parser.name.substringAfter(":")
                    if (localName == "p") {
                        inParagraph = true
                        currentPara.clear()
                    } else if (localName == "t" && inParagraph) {
                        inText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inParagraph && inText) {
                        currentPara.append(parser.text)
                    }
                }
                XmlPullParser.END_TAG -> {
                    val localName = parser.name.substringAfter(":")
                    if (localName == "t") {
                        inText = false
                    } else if (localName == "p" && inParagraph) {
                        inParagraph = false
                        val txt = currentPara.toString().trim()
                        if (txt.isNotEmpty()) paragraphs.add(txt)
                    }
                }
            }
            event = parser.next()
        }
    } catch (_: Exception) {
    }
    return paragraphs
}

private fun parsePptxSlides(file: File): List<SlideItem> {
    if (!file.exists() || file.length() == 0L) return emptyList()
    val slideXmlMap = mutableMapOf<Int, String>()
    val notesXmlMap = mutableMapOf<Int, String>()

    try {
        ZipInputStream(FileInputStream(file)).use { zipIn ->
            var entry = zipIn.nextEntry
            while (entry != null) {
                val name = entry.name
                val slideMatch = Regex("^ppt/slides/slide(\\d+)\\.xml$").find(name)
                val noteMatch = Regex("^ppt/notesSlides/notesSlide(\\d+)\\.xml$").find(name)
                if (slideMatch != null) {
                    val idx = slideMatch.groupValues[1].toIntOrNull()
                    if (idx != null) slideXmlMap[idx] = zipIn.bufferedReader().readText()
                } else if (noteMatch != null) {
                    val idx = noteMatch.groupValues[1].toIntOrNull()
                    if (idx != null) notesXmlMap[idx] = zipIn.bufferedReader().readText()
                }
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }
    } catch (_: Exception) {
    }

    if (slideXmlMap.isEmpty()) return emptyList()

    return slideXmlMap.keys.sorted().map { num ->
        val paras = extractParagraphsFromSlideXml(slideXmlMap[num].orEmpty())
        val notesParas = notesXmlMap[num]?.let { extractParagraphsFromSlideXml(it) }.orEmpty()
        val title = paras.firstOrNull() ?: "Slide $num"
        val subtitle = paras.getOrNull(1) ?: ""
        val bullets = if (paras.size > 2) paras.drop(2).toMutableList() else mutableListOf()
        SlideItem(
            title = title,
            subtitle = subtitle,
            bulletPoints = bullets,
            speakerNotes = notesParas.joinToString("\n")
        )
    }
}

private fun loadSlidesForPresentation(
    context: Context,
    docId: Long,
    filePath: String,
    docTitle: String,
    extractedText: String?
): List<SlideItem> {
    if (docId > 0L) {
        val jsonFile = presentationJsonFile(context, docId)
        if (jsonFile.exists()) {
            runCatching {
                val loaded = jsonToSlides(jsonFile.readText())
                if (loaded.isNotEmpty()) return loaded
            }
        }
    }

    val pptxSlides = parsePptxSlides(File(filePath))
    if (pptxSlides.isNotEmpty()) return pptxSlides

    if (!extractedText.isNullOrBlank()) {
        val lines = extractedText.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        return listOf(
            SlideItem(
                title = docTitle.substringBeforeLast("."),
                subtitle = lines.firstOrNull() ?: "",
                bulletPoints = lines.drop(1).take(6).toMutableList(),
                speakerNotes = ""
            )
        )
    }

    return listOf(
        SlideItem(
            title = docTitle.substringBeforeLast("."),
            subtitle = "Tap Edit to customize slide content",
            bulletPoints = mutableListOf("Point 1", "Point 2"),
            speakerNotes = ""
        )
    )
}

@Composable
fun PresentationViewerScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeDocument by viewModel.activeDocument.collectAsState()
    val doc = activeDocument ?: return

    val slides = remember { mutableStateListOf<SlideItem>() }
    var isLoading by remember(doc.id, doc.filePath) { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }

    var currentSlideIndex by remember { mutableIntStateOf(0) }
    var isPresentationMode by remember { mutableStateOf(false) }
    var showSpeakerNotes by remember { mutableStateOf(false) }

    var laserPos by remember { mutableStateOf<Offset?>(null) }
    var isLaserActive by remember { mutableStateOf(false) }
    var presentationSeconds by remember { mutableIntStateOf(0) }
    var slideRefreshTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(doc.id, doc.filePath) {
        isLoading = true
        val loaded = withContext(Dispatchers.IO) {
            loadSlidesForPresentation(context, doc.id, doc.filePath, doc.title, doc.extractedText)
        }
        slides.clear()
        slides.addAll(loaded)
        currentSlideIndex = 0
        isLoading = false
    }

    LaunchedEffect(isPresentationMode) {
        if (isPresentationMode) {
            presentationSeconds = 0
            while (isPresentationMode) {
                delay(1000)
                presentationSeconds++
            }
        }
    }

    BackHandler(enabled = isPresentationMode) {
        isPresentationMode = false
    }

    if (isLoading || slides.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = Color(0xFFEA580C))
        }
        return
    }

    val safeIndex = currentSlideIndex.coerceIn(0, slides.lastIndex)
    val currentSlide = slides[safeIndex]

    var showEditSlideDialog by remember { mutableStateOf(false) }
    var editTitleText by remember { mutableStateOf("") }
    var editSubtitleText by remember { mutableStateOf("") }
    var editBulletsText by remember { mutableStateOf("") }
    var editNotesText by remember { mutableStateOf("") }

    if (showEditSlideDialog) {
        AlertDialog(
            onDismissRequest = { showEditSlideDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Edit Slide ${safeIndex + 1}", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = editTitleText,
                        onValueChange = { editTitleText = it },
                        label = { Text("Slide Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editSubtitleText,
                        onValueChange = { editSubtitleText = it },
                        label = { Text("Slide Subtitle") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editBulletsText,
                        onValueChange = { editBulletsText = it },
                        label = { Text("Bullet Points (one per line)") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 90.dp, max = 160.dp)
                    )
                    OutlinedTextField(
                        value = editNotesText,
                        onValueChange = { editNotesText = it },
                        label = { Text("Speaker Notes") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp, max = 120.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        currentSlide.title = editTitleText.trim().ifBlank { "Slide ${safeIndex + 1}" }
                        currentSlide.subtitle = editSubtitleText.trim()
                        currentSlide.bulletPoints = editBulletsText
                            .split("\n")
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .toMutableList()
                        currentSlide.speakerNotes = editNotesText.trim()
                        slideRefreshTick++
                        showEditSlideDialog = false
                        Toast.makeText(context, "Slide updated!", Toast.LENGTH_SHORT).show()
                    }
                ) { Text("Apply", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showEditSlideDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Full Screen Presentation Mode
    if (isPresentationMode) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(currentSlide.bgGradientColor)
                .statusBarsPadding()
                .navigationBarsPadding()
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            isLaserActive = true
                            laserPos = offset
                        },
                        onDrag = { change, _ ->
                            laserPos = change.position
                        },
                        onDragEnd = {
                            isLaserActive = false
                            laserPos = null
                        }
                    )
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 68.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = currentSlide.title,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                if (currentSlide.subtitle.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = currentSlide.subtitle,
                        fontSize = 16.sp,
                        color = Color(0xFF94A3B8),
                        textAlign = TextAlign.Center
                    )
                }

                if (currentSlide.bulletPoints.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(24.dp))
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.Start,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        currentSlide.bulletPoints.forEach { point ->
                            Row(verticalAlignment = Alignment.Top) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 7.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF38BDF8))
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(point, fontSize = 16.sp, color = Color.White)
                            }
                        }
                    }
                }
            }

            if (isLaserActive && laserPos != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(color = Color.Red, radius = 16f, center = laserPos!!)
                    drawCircle(color = Color.White, radius = 6f, center = laserPos!!)
                }
            }

            // Presentation Top HUD
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Timer, contentDescription = null, tint = Color.Yellow, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    val mins = presentationSeconds / 60
                    val secs = presentationSeconds % 60
                    Text(String.format(Locale.US, "%02d:%02d", mins, secs), color = Color.Yellow, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }

                IconButton(onClick = { isPresentationMode = false }) {
                    Icon(Icons.Default.Close, contentDescription = "Exit Slideshow", tint = Color.White)
                }
            }

            // Slide Navigation Controls (Bottom)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { if (safeIndex > 0) currentSlideIndex = safeIndex - 1 },
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.2f))
                ) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Prev Slide", tint = Color.White)
                }

                Text("Slide ${safeIndex + 1} / ${slides.size}", color = Color.White, fontWeight = FontWeight.Bold)

                IconButton(
                    onClick = { if (safeIndex < slides.lastIndex) currentSlideIndex = safeIndex + 1 },
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.2f))
                ) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Next Slide", tint = Color.White)
                }
            }
        }
        return
    }

    // Normal Editor / Viewer Mode
    @Suppress("UNUSED_VARIABLE")
    val tick = slideRefreshTick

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
                        .background(Color(0xFFEA580C).copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Slideshow, contentDescription = null, tint = Color(0xFFEA580C), modifier = Modifier.size(18.dp))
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
                        text = "Slides (${slides.size} pages)",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { isPresentationMode = true }) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Start Slideshow", tint = Color(0xFF16A34A))
                }

                IconButton(onClick = { showSpeakerNotes = !showSpeakerNotes }) {
                    Icon(
                        Icons.Default.FormatListBulleted,
                        contentDescription = "Speaker Notes",
                        tint = if (showSpeakerNotes) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = {
                        editTitleText = currentSlide.title
                        editSubtitleText = currentSlide.subtitle
                        editBulletsText = currentSlide.bulletPoints.joinToString("\n")
                        editNotesText = currentSlide.speakerNotes
                        showEditSlideDialog = true
                    }
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit Slide")
                }

                IconButton(
                    enabled = !isSaving,
                    onClick = {
                        isSaving = true
                        scope.launch(Dispatchers.IO) {
                            val summaryText = slides.joinToString("\n\n") { s ->
                                buildString {
                                    append(s.title)
                                    if (s.subtitle.isNotBlank()) append("\n").append(s.subtitle)
                                    s.bulletPoints.forEach { append("\n• ").append(it) }
                                }
                            }
                            if (doc.id > 0L) {
                                presentationJsonFile(context, doc.id).writeText(slidesToJson(slides))
                            }
                            withContext(Dispatchers.Main) {
                                isSaving = false
                                val updated = doc.copy(
                                    pageCount = slides.size,
                                    extractedText = summaryText,
                                    updatedAt = System.currentTimeMillis()
                                )
                                if (doc.id > 0L) {
                                    viewModel.saveDocumentChanges(updated)
                                } else {
                                    viewModel.addNewDocument(updated.copy(id = 0L))
                                }
                                Toast.makeText(context, "Presentation changes saved!", Toast.LENGTH_SHORT).show()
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

        // Slide Canvas Center Stage
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFFE2E8F0))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = currentSlide.bgGradientColor),
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 340.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(currentSlide.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
                    if (currentSlide.subtitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(currentSlide.subtitle, fontSize = 13.sp, color = Color(0xFF94A3B8), textAlign = TextAlign.Center)
                    }

                    if (currentSlide.bulletPoints.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            currentSlide.bulletPoints.forEach { pt ->
                                Row(verticalAlignment = Alignment.Top) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 6.dp)
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF38BDF8))
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(pt, fontSize = 13.sp, color = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = showSpeakerNotes) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("Speaker Notes (Slide ${safeIndex + 1}):", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = currentSlide.speakerNotes.ifBlank { "No notes for this slide. Tap Edit to add notes." },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Bottom Slide Thumbnail Strip & Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Slides (${slides.size})", fontWeight = FontWeight.Bold, fontSize = 13.sp)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (slides.size > 1) {
                        TextButton(
                            onClick = {
                                slides.removeAt(safeIndex)
                                currentSlideIndex = (safeIndex - 1).coerceAtLeast(0)
                            }
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Delete", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(
                        onClick = {
                            slides.add(
                                SlideItem(
                                    title = "New Slide #${slides.size + 1}",
                                    subtitle = "Tap Edit to customize",
                                    bulletPoints = mutableListOf("Key point 1", "Key point 2"),
                                    speakerNotes = ""
                                )
                            )
                            currentSlideIndex = slides.lastIndex
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Slide", fontSize = 12.sp)
                    }
                }
            }

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(slides) { idx, slide ->
                    val isSelected = idx == safeIndex
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = slide.bgGradientColor),
                        modifier = Modifier
                            .size(width = 108.dp, height = 70.dp)
                            .border(
                                width = if (isSelected) 3.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { currentSlideIndex = idx }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = slide.title,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
