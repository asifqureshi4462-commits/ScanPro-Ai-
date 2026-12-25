package com.example.ui.screens

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ai.AiProvider
import com.example.data.local.ScannedDocument
import com.example.ui.NotesJobStatus
import com.example.ui.NotesSourceMode
import com.example.ui.ScanProViewModel
import com.example.ui.YoutubeNotesJobBus
import com.example.ui.YoutubeNotesViewModel
import com.example.util.NoteBlock
import com.example.util.NoteBlockType
import com.example.util.NotesDoc
import com.example.util.NotesFont
import com.example.util.NotesFormat
import com.example.util.NotesHistoryItem
import com.example.util.NotesPalette
import com.example.util.NotesParser
import com.example.util.PdfProbe
import com.example.util.PdfToolsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val NOTE_LANGUAGES = listOf(
    "English", "Hindi", "Urdu", "Arabic", "Bengali", "Marathi", "Gujarati", "Punjabi",
    "Tamil", "Telugu", "Spanish", "French", "German", "Turkish", "Indonesian", "Chinese", "Russian"
)

@Composable
private fun NotesCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun ScrollChips(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEachIndexed { i, label ->
            FilterChip(
                selected = i == selected,
                onClick = { onSelect(i) },
                label = { Text(label, fontSize = 13.sp) }
            )
        }
    }
}

private fun toast(context: Context, msg: String) {
    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
}

@Composable
fun YoutubeNotesScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onOpenDocument: (ScannedDocument) -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as Application
    val vm: YoutubeNotesViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return YoutubeNotesViewModel(app, viewModel.geminiService) as T
            }
        }
    )
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    val jobState by vm.jobState.collectAsState()
    val doc by vm.current.collectAsState()
    val pipelineInfo by vm.pipelineInfo.collectAsState()
    val style by vm.style.collectAsState()
    val keys by vm.keys.collectAsState()
    val configuredProviders by vm.configuredProviders.collectAsState()
    val pipeline by vm.pipeline.collectAsState()
    val history by vm.history.collectAsState()

    var url by remember { mutableStateOf("") }
    var langIdx by remember {
        mutableIntStateOf(NOTE_LANGUAGES.indexOf(vm.savedString("language", "English")).coerceAtLeast(0))
    }
    var kind by remember { mutableIntStateOf(vm.savedInt("kind", 1)) }
    var quiz by remember { mutableStateOf(vm.savedBool("quiz", false)) }
    var partial by remember { mutableStateOf(false) }
    var sharp by remember { mutableStateOf(false) }
    var startText by remember { mutableStateOf("") }
    var endText by remember { mutableStateOf("") }
    var formatIdx by remember {
        mutableIntStateOf(
            NotesFormat.values().indexOfFirst { it.name == vm.savedString("format", NotesFormat.PDF.name) }.coerceAtLeast(0)
        )
    }

    var showPipeline by remember { mutableStateOf(true) }
    var showKeys by remember { mutableStateOf(configuredProviders.isEmpty()) }
    var selectedKeyProvider by remember { mutableStateOf(AiProvider.GROQ) }
    var providerKeyDraft by remember(selectedKeyProvider) { mutableStateOf(vm.getSavedKeyFor(selectedKeyProvider)) }
    var providerModelDraft by remember(selectedKeyProvider) { mutableStateOf(vm.getSavedModelFor(selectedKeyProvider)) }
    var revealKey by remember { mutableStateOf(false) }
    var newGeminiKey by remember { mutableStateOf("") }

    var busy by remember { mutableStateOf(false) }
    var startDownload by remember { mutableStateOf(false) }
    var pendingFile by remember { mutableStateOf<File?>(null) }
    var triggerStartAfterNotifPerm by remember { mutableStateOf(false) }

    val format = NotesFormat.values()[formatIdx]
    val working = jobState.status == NotesJobStatus.RUNNING
    val providers = AiProvider.values().toList()

    fun launchNotesJob() {
        vm.saveChoice(NOTE_LANGUAGES[langIdx], kind, quiz, format)
        vm.generate(
            url = url,
            language = NOTE_LANGUAGES[langIdx],
            kind = kind,
            quiz = quiz,
            startText = if (partial) startText else "",
            endText = if (partial) endText else "",
            sharp = sharp
        )
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        if (!granted) {
            toast(context, "Notification permission off hai — notes fir bhi background me ban kar History me save honge.")
        }
        triggerStartAfterNotifPerm = true
    }

    LaunchedEffect(triggerStartAfterNotifPerm) {
        if (triggerStartAfterNotifPerm) {
            triggerStartAfterNotifPerm = false
            launchNotesJob()
        }
    }

    // ---------------------------------------------------------------- saving helpers

    suspend fun doDownload() {
        busy = true
        try {
            val file = vm.exportFile(format)
            val n = withContext(Dispatchers.IO) { PdfToolsEngine.saveToDownloads(context, listOf(file)) }
            if (n > 0) toast(context, "Phone me save ho gaya: Downloads/ScanPro/${file.name}")
            else toast(context, "Save nahi ho saka. 'Share' ya 'Drive / folder' try karein.")
        } catch (e: Throwable) {
            toast(context, "File nahi ban saki: ${e.message ?: "unknown error"}")
        }
        busy = false
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted: Boolean ->
        if (granted) startDownload = true
        else toast(context, "Storage permission ke bina Android 9 par phone me save nahi ho sakta. 'Share' use karein.")
    }

    LaunchedEffect(startDownload) {
        if (startDownload) {
            startDownload = false
            doDownload()
        }
    }

    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mime)) { uri: Uri? ->
        val f = pendingFile
        if (uri != null && f != null) {
            scope.launch {
                busy = true
                val ok = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            f.inputStream().use { it.copyTo(out) }
                        } != null
                    } catch (_: Throwable) {
                        false
                    }
                }
                toast(context, if (ok) "Save ho gaya (Drive ya jo folder aapne chuna)." else "Is jagah save nahi ho saka.")
                busy = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackClicked) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text("YouTube Notes", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Multi-AI Pipeline • Background Service + Notification",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ---------------------------------------------------------- 1. link
            NotesCard("1. YouTube link") {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it.trim(); vm.clearError() },
                    label = { Text("https://www.youtube.com/watch?v=...") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        TextButton(onClick = {
                            val t = clipboard.getText()?.text
                            if (!t.isNullOrBlank()) url = t.trim()
                        }) { Text("Paste") }
                    }
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Video public honi chahiye. Auto mode pehle free captions nikaalta hai (~30x kam tokens).",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // ---------------------------------------------------------- 2. options
            NotesCard("2. Notes options") {
                Text("Language", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ScrollChips(NOTE_LANGUAGES, langIdx) { langIdx = it }
                Spacer(Modifier.height(10.dp))
                Text("Notes type", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ScrollChips(listOf("Short", "Detailed", "Exam focused"), kind) { kind = it }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = quiz, onCheckedChange = { quiz = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Add practice questions with answers", fontSize = 13.sp, modifier = Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = partial, onCheckedChange = { partial = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Only a part of the video (long lectures)", fontSize = 13.sp, modifier = Modifier.weight(1f))
                }
                if (partial) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startText,
                            onValueChange = { startText = it.filter { c -> c.isDigit() || c == ':' }.take(8) },
                            label = { Text("From (mm:ss)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = endText,
                            onValueChange = { endText = it.filter { c -> c.isDigit() || c == ':' }.take(8) },
                            label = { Text("To (mm:ss)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // ---------------------------------------------------------- 3. Multi-AI Pipeline
            NotesCard("3. AI Pipeline (Har step ke liye alag AI)") {
                Text(
                    "Writer: ${pipeline.writerProvider.displayName}" +
                        (pipeline.reviewerProvider?.let { "  |  Reviewer: ${it.displayName}" } ?: ""),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = { showPipeline = !showPipeline }) {
                    Text(if (showPipeline) "Pipeline chhupayein" else "Pipeline customize karein")
                }

                if (showPipeline) {
                    Text("Video / Transcript Source", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ScrollChips(
                        NotesSourceMode.values().map { it.label },
                        pipeline.sourceMode.ordinal
                    ) { i ->
                        vm.setPipeline(pipeline.copy(sourceMode = NotesSourceMode.values()[i]))
                    }

                    if (pipeline.sourceMode == NotesSourceMode.GEMINI_VIDEO) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(checked = sharp, onCheckedChange = { sharp = it })
                            Spacer(Modifier.width(8.dp))
                            Text("Sharper picture (zyada tokens lagte hain)", fontSize = 12.sp, modifier = Modifier.weight(1f))
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = pipeline.includeVisualGemini,
                                onCheckedChange = { vm.setPipeline(pipeline.copy(includeVisualGemini = it)) }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Slides/board bhi padho (Gemini Video extra step)",
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    Text("Notes Writer AI (Main Draft)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    ScrollChips(
                        providers.map { p ->
                            val tag = if (p in configuredProviders) " ✓" else ""
                            p.displayName.substringBefore(" (") + tag
                        },
                        providers.indexOf(pipeline.writerProvider).coerceAtLeast(0)
                    ) { idx ->
                        val p = providers[idx]
                        vm.setPipeline(pipeline.copy(writerProvider = p, writerModel = vm.getSavedModelFor(p)))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Writer Model", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ScrollChips(
                        pipeline.writerProvider.presetModels.map { it.substringAfterLast('/') },
                        pipeline.writerProvider.presetModels.indexOf(pipeline.writerModel)
                    ) { idx ->
                        vm.setPipeline(pipeline.copy(writerModel = pipeline.writerProvider.presetModels[idx]))
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = pipeline.writerModel,
                        onValueChange = { vm.setPipeline(pipeline.copy(writerModel = it)) },
                        label = { Text("Writer Model ID (custom bhi likh sakte ho)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    val revOptions = listOf("Off") + providers.map { it.displayName.substringBefore(" (") }
                    val revSelected = pipeline.reviewerProvider?.let { providers.indexOf(it) + 1 } ?: 0
                    Text("Reviewer / Polish & Quiz AI (Optional 2nd AI)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    ScrollChips(revOptions, revSelected) { idx ->
                        if (idx == 0) {
                            vm.setPipeline(pipeline.copy(reviewerProvider = null, reviewerModel = ""))
                        } else {
                            val p = providers[idx - 1]
                            vm.setPipeline(pipeline.copy(reviewerProvider = p, reviewerModel = vm.getSavedModelFor(p)))
                        }
                    }
                    val rp = pipeline.reviewerProvider
                    if (rp != null) {
                        Spacer(Modifier.height(6.dp))
                        ScrollChips(
                            rp.presetModels.map { it.substringAfterLast('/') },
                            rp.presetModels.indexOf(pipeline.reviewerModel)
                        ) { idx ->
                            vm.setPipeline(pipeline.copy(reviewerModel = rp.presetModels[idx]))
                        }
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = pipeline.reviewerModel,
                            onValueChange = { vm.setPipeline(pipeline.copy(reviewerModel = it)) },
                            label = { Text("Reviewer Model ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = pipeline.autoFallback,
                            onCheckedChange = { vm.setPipeline(pipeline.copy(autoFallback = it)) }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Auto-fallback (limit khatam ho to agli saved API key use karo)",
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // ---------------------------------------------------------- 4. API keys
            NotesCard("4. API Keys (Encrypted on device)") {
                val readyNames = if (configuredProviders.isEmpty()) "Koi key saved nahi"
                else configuredProviders.joinToString(", ") { it.displayName.substringBefore(" (") }
                Text("Ready: $readyNames", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { showKeys = !showKeys }) {
                    Text(if (showKeys) "API keys chhupayein" else "API keys add / edit karein")
                }

                if (showKeys) {
                    ScrollChips(
                        providers.map { p ->
                            val mark = if (p in configuredProviders) " ✓" else ""
                            p.displayName.substringBefore(" (") + mark
                        },
                        providers.indexOf(selectedKeyProvider).coerceAtLeast(0)
                    ) { idx ->
                        selectedKeyProvider = providers[idx]
                        revealKey = false
                    }

                    Spacer(Modifier.height(8.dp))

                    if (selectedKeyProvider == AiProvider.GEMINI) {
                        Text(
                            "Gemini Pool (1 se 5 alag project keys — automatic rotation):",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        keys.forEachIndexed { i, k ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Key ${i + 1}: ${k.masked}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        if (k.coolingDownMinutes > 0) "Cooldown: ${k.coolingDownMinutes} min" else "Ready",
                                        fontSize = 11.sp,
                                        color = if (k.coolingDownMinutes > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { vm.removeKey(i) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove key")
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = newGeminiKey,
                            onValueChange = { newGeminiKey = it.trim() },
                            label = { Text("Nayi Gemini API key") },
                            placeholder = { Text(AiProvider.GEMINI.keyHint) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = {
                                val err = vm.addKey(newGeminiKey)
                                if (err == null) {
                                    newGeminiKey = ""
                                    toast(context, "Gemini key save ho gayi.")
                                } else {
                                    toast(context, err)
                                }
                            },
                            enabled = newGeminiKey.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) { Text("Add Gemini Key") }
                    } else {
                        Text(
                            "${selectedKeyProvider.displayName} Key & Default Model:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = providerKeyDraft,
                            onValueChange = { providerKeyDraft = it.trim() },
                            label = { Text("${selectedKeyProvider.displayName} API Key") },
                            placeholder = { Text(selectedKeyProvider.keyHint) },
                            singleLine = true,
                            visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { revealKey = !revealKey }) {
                                    Icon(
                                        if (revealKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = "Show/hide key"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        ScrollChips(
                            selectedKeyProvider.presetModels.map { it.substringAfterLast('/') },
                            selectedKeyProvider.presetModels.indexOf(providerModelDraft)
                        ) { idx ->
                            providerModelDraft = selectedKeyProvider.presetModels[idx]
                        }
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = providerModelDraft,
                            onValueChange = { providerModelDraft = it },
                            label = { Text("Default Model ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = {
                                val err = vm.saveProviderCredentials(
                                    selectedKeyProvider, providerKeyDraft, providerModelDraft
                                )
                                if (err == null) toast(context, "${selectedKeyProvider.displayName} save ho gaya.")
                                else toast(context, err)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) { Text("Save ${selectedKeyProvider.displayName}") }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Free keys: console.groq.com (Groq), openrouter.ai (OpenRouter), aistudio.google.com/apikey (Gemini). " +
                            "OpenRouter ki ek hi key se multiple models alag steps par use ho sakte hain.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ---------------------------------------------------------- Live Progress + Timer + ETA
            if (working) {
                val elapsedStr = YoutubeNotesJobBus.formatDuration(jobState.elapsedSec)
                val etaStr = if (jobState.etaSec > 0) {
                    "~${YoutubeNotesJobBus.formatDuration(jobState.etaSec)}"
                } else {
                    "Finishing..."
                }
                val pct = (jobState.progress * 100f).toInt().coerceIn(2, 99)

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Background me ban rahe hain",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "$pct%",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(jobState.statusText, fontSize = 13.sp)
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { jobState.progress.coerceIn(0.03f, 0.99f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Elapsed Time", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(elapsedStr, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Estimated Time Left", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(etaStr, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Aap app band kar sakte ho — notes background me bante rahenge aur ready hote hi notification aa jayega.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        TextButton(onClick = { vm.cancel() }) {
                            Text("Cancel", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            } else if (jobState.status == NotesJobStatus.FAILED && !jobState.errorMessage.isNullOrBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Text(
                        jobState.errorMessage.orEmpty(),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        launchNotesJob()
                    }
                },
                enabled = !working && url.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(54.dp)
            ) {
                if (working) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    if (working) "Ban rahe hain (${YoutubeNotesJobBus.formatDuration(jobState.elapsedSec)})..."
                    else "Notes banayein",
                    fontSize = 16.sp
                )
            }

            // ---------------------------------------------------------- notes + download
            val d = doc
            if (d != null) {
                NotesCard("5. Aap ke notes") {
                    if (pipelineInfo.isNotBlank()) {
                        Text(
                            "Pipeline: $pipelineInfo",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    Text("Channel: ${d.cover.channel}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("Video: ${d.cover.videoTitle}", fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("Topic: ${NotesParser.plain(d.cover.topic)}", fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))

                    Text("Text size: ${(style.scale * 100).toInt()}%", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(
                        value = style.fontScale,
                        onValueChange = { vm.setStyle(style.copy(fontScale = it)) },
                        valueRange = 0.8f..1.6f
                    )
                    Text("Font style", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ScrollChips(NotesFont.values().map { it.label }, style.font.ordinal) { i ->
                        vm.setStyle(style.copy(font = NotesFont.values()[i]))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Heading color", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        NotesPalette.all.forEach { (_, argb) ->
                            val selected = style.accent == argb
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        if (selected) 3.dp else 1.dp,
                                        if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                                        CircleShape
                                    )
                                    .clickable { vm.setStyle(style.copy(accent = argb)) },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) Text("\u2713", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Preview", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp)
                    ) {
                        NotesPreview(d, style.scale, style.font, Color(style.accent))
                    }
                }

                NotesCard("6. Download (Local Offline — 0 Tokens)") {
                    ScrollChips(NotesFormat.values().map { it.label }, formatIdx) { formatIdx = it }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Har page par ScanPro AI watermark, neeche left me app ka naam, beech me page number aur right me Asif Qureshi likha hoga.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                            ) {
                                permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            } else {
                                scope.launch { doDownload() }
                            }
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) { Text("Download to phone (${format.label})") }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        val f = vm.exportFile(format)
                                        pendingFile = f
                                        createLauncher.launch(f.name)
                                    } catch (e: Throwable) {
                                        toast(context, "File nahi ban saki: ${e.message ?: "unknown error"}")
                                    }
                                    busy = false
                                }
                            },
                            enabled = !busy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) { Text("Drive / folder", fontSize = 13.sp) }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        val f = vm.exportFile(format)
                                        PdfToolsEngine.share(context, listOf(f))
                                    } catch (e: Throwable) {
                                        toast(context, "File nahi ban saki: ${e.message ?: "unknown error"}")
                                    }
                                    busy = false
                                }
                            },
                            enabled = !busy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) { Text("Share", fontSize = 13.sp) }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    val f = vm.exportFile(format)
                                    val saved = withContext(Dispatchers.IO) {
                                        val dest = PdfToolsEngine.uniqueFile(
                                            PdfToolsEngine.documentsDir(context), f.nameWithoutExtension, format.ext
                                        )
                                        f.copyTo(dest, overwrite = true)
                                        val pages = if (format == NotesFormat.PDF) {
                                            val p = PdfToolsEngine.probe(dest)
                                            if (p is PdfProbe.Ok) p.pageCount else 1
                                        } else 1
                                        ScannedDocument(
                                            title = dest.name,
                                            filePath = dest.absolutePath,
                                            fileType = if (format == NotesFormat.MD || format == NotesFormat.TXT) "TXT" else format.ext.uppercase(),
                                            fileSizeBytes = dest.length(),
                                            pageCount = pages,
                                            category = "YouTube Notes",
                                            createdAt = System.currentTimeMillis()
                                        )
                                    }
                                    val id = viewModel.documentRepository.insertDocument(saved)
                                    toast(context, "ScanPro Vault me add ho gaya.")
                                    onOpenDocument(saved.copy(id = id))
                                } catch (e: Throwable) {
                                    toast(context, "Vault me add nahi ho saka: ${e.message ?: "unknown error"}")
                                }
                                busy = false
                            }
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text("Add to ScanPro Vault and open", fontSize = 13.sp) }
                    if (busy) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            // ---------------------------------------------------------- history
            if (history.isNotEmpty()) {
                NotesCard("Pichhle notes") {
                    history.take(20).forEach { item ->
                        HistoryRow(item, onOpen = { vm.open(item) }, onDelete = { vm.deleteHistory(item) })
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun HistoryRow(item: NotesHistoryItem, onOpen: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { onOpen() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                NotesParser.plain(item.title),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${item.cover.channel}  |  ${item.cover.language}  |  ${item.cover.dateText}",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Default.Delete, contentDescription = "Delete notes")
        }
    }
}

@Composable
private fun NotesPreview(doc: NotesDoc, scale: Float, font: NotesFont, accent: Color) {
    val family = when (font) {
        NotesFont.SANS -> FontFamily.SansSerif
        NotesFont.SERIF -> FontFamily.Serif
        NotesFont.MONO -> FontFamily.Monospace
    }
    val dark = Color(0xFF1F2937)
    fun styled(text: String) = buildAnnotatedString {
        NotesParser.boldSegments(text).forEach { (piece, bold) ->
            if (bold) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(piece) } else append(piece)
        }
    }
    CompositionLocalProvider(
        LocalLayoutDirection provides (if (doc.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr)
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            doc.blocks.take(400).forEach { b: NoteBlock ->
                when (b.type) {
                    NoteBlockType.H1 -> Text(styled(b.text), fontSize = (19 * scale).sp, fontWeight = FontWeight.Bold, color = accent, fontFamily = family, modifier = Modifier.padding(top = 8.dp))
                    NoteBlockType.H2 -> Text(styled(b.text), fontSize = (15.5f * scale).sp, fontWeight = FontWeight.Bold, color = accent, fontFamily = family, modifier = Modifier.padding(top = 6.dp))
                    NoteBlockType.H3 -> Text(styled(b.text), fontSize = (13 * scale).sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), fontFamily = family, modifier = Modifier.padding(top = 4.dp))
                    NoteBlockType.PARAGRAPH -> Text(styled(b.text), fontSize = (12 * scale).sp, color = dark, fontFamily = family)
                    NoteBlockType.BULLET -> Row {
                        Text("\u2022", fontSize = (12 * scale).sp, color = accent, fontWeight = FontWeight.Bold, fontFamily = family)
                        Spacer(Modifier.width(8.dp))
                        Text(styled(b.text), fontSize = (12 * scale).sp, color = dark, fontFamily = family, modifier = Modifier.weight(1f))
                    }
                    NoteBlockType.NUMBERED -> Row {
                        Text("${b.number}.", fontSize = (12 * scale).sp, color = accent, fontWeight = FontWeight.Bold, fontFamily = family)
                        Spacer(Modifier.width(8.dp))
                        Text(styled(b.text), fontSize = (12 * scale).sp, color = dark, fontFamily = family, modifier = Modifier.weight(1f))
                    }
                    NoteBlockType.CALLOUT -> Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(accent.copy(alpha = 0.10f))
                    ) {
                        Box(modifier = Modifier.width(4.dp).heightIn(min = 24.dp).background(accent))
                        Text(
                            styled(b.text),
                            fontSize = (12 * scale).sp,
                            color = Color(0xFF111827),
                            fontFamily = family,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }
    }
}
