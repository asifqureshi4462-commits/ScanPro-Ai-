package com.example.ui.screens

import android.accounts.Account
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ManageHistory
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.print.PrintHelper
import com.example.data.local.ScannedDocument
import com.example.ui.ScanProViewModel
import com.example.util.CompressLevel
import com.example.util.PdfEngine
import com.example.util.PdfOpResult
import com.example.util.PdfToolsEngine
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

private const val DRIVE_UPLOAD_SCOPE = "https://www.googleapis.com/auth/drive.file"

private fun inferMimeType(file: File, fileType: String): String {
    val ext = file.extension.lowercase(Locale.US).ifBlank { fileType.lowercase(Locale.US) }
    return when {
        ext == "pdf" -> "application/pdf"
        ext == "png" -> "image/png"
        ext in setOf("jpg", "jpeg", "image") -> "image/jpeg"
        ext == "webp" -> "image/webp"
        ext == "txt" -> "text/plain"
        ext == "csv" -> "text/csv"
        ext == "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        ext == "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        ext == "zip" -> "application/zip"
        else -> "application/octet-stream"
    }
}

private fun saveFileToDownloadsPublic(context: Context, file: File, mimeType: String): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ScanPro")
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        context.contentResolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { it.copyTo(out) }
        }
        true
    } catch (_: Exception) {
        false
    }
}

@Composable
fun DocumentPreviewScreen(
    viewModel: ScanProViewModel,
    onBackClicked: () -> Unit,
    onNavigateToCamera: (() -> Unit)? = null,
    onNavigateToEditor: (() -> Unit)? = null,
    onNavigateToAiChat: (() -> Unit)? = null,
    onNavigateToTool: ((String) -> Unit)? = null,
    onOpenConvertedDoc: ((ScannedDocument) -> Unit)? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val activeDocument by viewModel.activeDocument.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val ocrLanguage by viewModel.ocrLanguage.collectAsState()

    val doc = activeDocument
    if (doc == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0F172A)),
            contentAlignment = Alignment.Center
        ) {
            Text("No document opened", color = Color.White)
        }
        return
    }

    val extUpper = doc.fileType.uppercase(Locale.US)
    val isPdf = extUpper.contains("PDF")
    val isImage = extUpper in setOf("JPG", "JPEG", "PNG", "WEBP", "IMAGE")
    val isTxt = extUpper == "TXT"
    val isWord = extUpper.contains("DOC")

    val savePhoneLabel = when {
        isPdf -> "Save PDF"
        isImage -> "Save Image"
        isTxt -> "Save TXT"
        isWord -> "Save Word"
        else -> "Save File"
    }

    val pageBitmaps = remember { mutableStateListOf<Bitmap>() }
    var singleImageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoadingPages by remember { mutableStateOf(true) }
    var reloadKey by remember { mutableIntStateOf(0) }

    var isGridPreview by remember { mutableStateOf(false) }
    var isReadMode by remember { mutableStateOf(false) }
    var readModeDark by remember { mutableStateOf(false) }

    var showMoreBottomSheet by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var workingText by remember { mutableStateOf("Processing...") }

    // Rename & Tag Dialogs
    var isRenamingDoc by remember { mutableStateOf(false) }
    var renameInputText by remember { mutableStateOf(doc.title) }
    var showTagDialog by remember { mutableStateOf(false) }
    var currentTag by remember { mutableStateOf(doc.tags.ifBlank { "Personal" }) }

    // Sign Dialog State
    var showSignDialog by remember { mutableStateOf(false) }
    var sigPoints by remember { mutableStateOf(listOf<Offset>()) }
    var sigPadSize by remember { mutableStateOf(IntSize.Zero) }

    // Text / Summary / Translate Result Dialog
    var resultDialogTitle by remember { mutableStateOf<String?>(null) }
    var resultDialogBody by remember { mutableStateOf<String?>(null) }
    var showTranslatePicker by remember { mutableStateOf(false) }

    // Lock Password Dialog
    var showLockDialog by remember { mutableStateOf(false) }
    var lockPassword by remember { mutableStateOf("") }

    // Legacy Android 9 SAF Save Launcher
    val legacySaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(inferMimeType(File(doc.filePath), doc.fileType))
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                runCatching {
                    val src = File(doc.filePath)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        src.inputStream().use { it.copyTo(out) }
                    }
                }
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Saved to device!", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Google Drive Upload Consent Launcher
    val driveUploadConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val activity = context as? Activity
        if (result.resultCode == Activity.RESULT_OK && result.data != null && activity != null) {
            try {
                val authResult = Identity.getAuthorizationClient(activity)
                    .getAuthorizationResultFromIntent(result.data)
                val token = authResult.accessToken
                if (!token.isNullOrBlank()) {
                    val file = File(doc.filePath)
                    isWorking = true
                    workingText = "Uploading to Google Drive..."
                    viewModel.uploadFileToGoogleDrive(
                        accessToken = token,
                        file = file,
                        mimeType = inferMimeType(file, doc.fileType),
                        onSuccess = { name ->
                            isWorking = false
                            Toast.makeText(context, "Uploaded '$name' to Google Drive!", Toast.LENGTH_LONG).show()
                        },
                        onError = { err ->
                            isWorking = false
                            Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                        }
                    )
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Drive authorization error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun startUploadToDrive() {
        val activity = context as? Activity ?: return
        if (currentUser?.authProvider != "google") {
            Toast.makeText(context, "Sign in with Google to upload to Google Drive.", Toast.LENGTH_LONG).show()
            return
        }
        val file = File(doc.filePath)
        if (!file.exists()) {
            Toast.makeText(context, "File not found on storage.", Toast.LENGTH_SHORT).show()
            return
        }
        val builder = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_UPLOAD_SCOPE)))
        val email = currentUser?.email.orEmpty()
        if (email.contains("@")) {
            builder.setAccount(Account(email, "com.google"))
        }

        isWorking = true
        workingText = "Connecting to Google Drive..."
        Identity.getAuthorizationClient(activity)
            .authorize(builder.build())
            .addOnSuccessListener { authResult ->
                if (authResult.hasResolution()) {
                    isWorking = false
                    val pending = authResult.pendingIntent
                    if (pending != null) {
                        driveUploadConsentLauncher.launch(
                            IntentSenderRequest.Builder(pending.intentSender).build()
                        )
                    }
                } else {
                    val token = authResult.accessToken
                    if (!token.isNullOrBlank()) {
                        workingText = "Uploading to Google Drive..."
                        viewModel.uploadFileToGoogleDrive(
                            accessToken = token,
                            file = file,
                            mimeType = inferMimeType(file, doc.fileType),
                            onSuccess = { name ->
                                isWorking = false
                                Toast.makeText(context, "Uploaded '$name' to Google Drive!", Toast.LENGTH_LONG).show()
                            },
                            onError = { err ->
                                isWorking = false
                                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            }
                        )
                    } else {
                        isWorking = false
                        Toast.makeText(context, "Could not obtain Google Drive access.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .addOnFailureListener { e ->
                isWorking = false
                Toast.makeText(context, e.message ?: "Google Drive error", Toast.LENGTH_LONG).show()
            }
    }

    fun startSaveToPhone() {
        val file = File(doc.filePath)
        if (!file.exists()) {
            Toast.makeText(context, "File not found.", Toast.LENGTH_SHORT).show()
            return
        }
        val mime = inferMimeType(file, doc.fileType)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            coroutineScope.launch(Dispatchers.IO) {
                val ok = saveFileToDownloadsPublic(context, file, mime)
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        if (ok) "Saved to Downloads/ScanPro/${file.name}" else "Failed to save file",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        } else {
            legacySaveLauncher.launch(file.name)
        }
    }

    fun openInEditorWithCurrentPages() {
        val list = if (isPdf && pageBitmaps.isNotEmpty()) {
            pageBitmaps.toList()
        } else {
            listOfNotNull(singleImageBitmap)
        }
        if (list.isEmpty()) {
            Toast.makeText(context, "No visual pages to edit", Toast.LENGTH_SHORT).show()
            return
        }
        viewModel.clearCapturedBitmaps()
        list.forEach { viewModel.addCapturedBitmap(it) }
        onNavigateToEditor?.invoke()
    }

    LaunchedEffect(doc.filePath, reloadKey) {
        isLoadingPages = true
        pageBitmaps.clear()
        singleImageBitmap = null
        val file = File(doc.filePath)
        if (file.exists()) {
            if (isPdf) {
                withContext(Dispatchers.IO) {
                    val count = PdfEngine.getPdfPageCount(context, file)
                    for (i in 0 until count) {
                        val bmp = PdfEngine.renderPdfPageToBitmap(context, file, i)
                        if (bmp != null) pageBitmaps.add(bmp)
                    }
                }
            } else if (isImage) {
                withContext(Dispatchers.IO) {
                    singleImageBitmap = BitmapFactory.decodeFile(file.absolutePath)
                }
            }
        }
        isLoadingPages = false
    }

    BackHandler(enabled = showMoreBottomSheet || isReadMode) {
        if (showMoreBottomSheet) showMoreBottomSheet = false
        else if (isReadMode) isReadMode = false
    }

    // Rename Dialog
    if (isRenamingDoc) {
        AlertDialog(
            onDismissRequest = { isRenamingDoc = false },
            containerColor = Color(0xFF1E293B),
            title = { Text("Rename Document", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameInputText,
                    onValueChange = { renameInputText = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (renameInputText.isNotBlank()) {
                            viewModel.renameDocument(doc, renameInputText.trim())
                            viewModel.setActiveDocument(doc.copy(title = renameInputText.trim()))
                        }
                        isRenamingDoc = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16C7B5))
                ) {
                    Text("Save", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { isRenamingDoc = false }) { Text("Cancel", color = Color.Gray) }
            }
        )
    }

    // Tag Editor Dialog
    if (showTagDialog) {
        AlertDialog(
            onDismissRequest = { showTagDialog = false },
            containerColor = Color(0xFF1E293B),
            title = { Text("Set Document Tag", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = currentTag,
                    onValueChange = { currentTag = it },
                    label = { Text("Tag (e.g. Invoice, Work, ID)") },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveDocumentChanges(doc.copy(tags = currentTag))
                        showTagDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16C7B5))
                ) {
                    Text("Apply Tag", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTagDialog = false }) { Text("Cancel", color = Color.Gray) }
            }
        )
    }

    // REAL SIGNATURE PAD DIALOG
    if (showSignDialog) {
        AlertDialog(
            onDismissRequest = { showSignDialog = false },
            containerColor = Color(0xFF0F172A),
            title = { Text("Draw Signature", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .border(2.dp, Color(0xFF16C7B5), RoundedCornerShape(12.dp))
                            .onSizeChanged { sigPadSize = it }
                            .pointerInput(Unit) {
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    sigPoints = sigPoints + change.position
                                }
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            for (i in 0 until sigPoints.size - 1) {
                                val a = sigPoints[i]
                                val b = sigPoints[i + 1]
                                if ((a - b).getDistance() < 90f) {
                                    drawLine(Color(0xFF0F172A), a, b, strokeWidth = 6f)
                                }
                            }
                        }
                        if (sigPoints.isEmpty()) {
                            Text("Sign here", color = Color.Gray, fontSize = 12.sp, modifier = Modifier.align(Alignment.Center))
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { sigPoints = emptyList() }) {
                            Text("Clear", color = Color(0xFFEF4444))
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (sigPoints.size < 2) {
                            Toast.makeText(context, "Draw your signature first", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val targetPages = if (isPdf) pageBitmaps.toList() else listOfNotNull(singleImageBitmap)
                        if (targetPages.isEmpty()) {
                            Toast.makeText(context, "No visual page to sign", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val pts = sigPoints.toList()
                        val padW = sigPadSize.width.coerceAtLeast(1).toFloat()
                        val padH = sigPadSize.height.coerceAtLeast(1).toFloat()
                        showSignDialog = false
                        isWorking = true
                        workingText = "Applying signature..."

                        coroutineScope.launch(Dispatchers.IO) {
                            val updatedPages = targetPages.toMutableList()
                            val lastIdx = updatedPages.lastIndex
                            val signedLast = updatedPages[lastIdx].copy(Bitmap.Config.ARGB_8888, true)
                            val canvas = AndroidCanvas(signedLast)

                            val stampW = signedLast.width * 0.32f
                            val stampH = stampW * (padH / padW)
                            val left = signedLast.width - stampW - (signedLast.width * 0.05f)
                            val top = signedLast.height - stampH - (signedLast.height * 0.05f)
                            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.rgb(15, 23, 42)
                                strokeWidth = (signedLast.width * 0.005f).coerceAtLeast(4f)
                                strokeCap = Paint.Cap.ROUND
                            }
                            for (i in 0 until pts.size - 1) {
                                val a = pts[i]
                                val b = pts[i + 1]
                                if ((a - b).getDistance() < 90f) {
                                    canvas.drawLine(
                                        left + (a.x / padW) * stampW,
                                        top + (a.y / padH) * stampH,
                                        left + (b.x / padW) * stampW,
                                        top + (b.y / padH) * stampH,
                                        paint
                                    )
                                }
                            }
                            updatedPages[lastIdx] = signedLast

                            val outFile: File
                            val outType: String
                            if (isPdf) {
                                outFile = PdfEngine.createPdfFromBitmaps(
                                    context,
                                    updatedPages,
                                    "${doc.title.removeSuffix(".pdf")}_Signed_${System.currentTimeMillis()}.pdf"
                                )
                                outType = "PDF"
                            } else {
                                val dir = File(context.filesDir, "scans").apply { if (!exists()) mkdirs() }
                                outFile = File(dir, "${doc.title.substringBeforeLast(".")}_Signed_${System.currentTimeMillis()}.jpg")
                                FileOutputStream(outFile).use { signedLast.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                                outType = "JPG"
                            }

                            val newDoc = doc.copy(
                                id = 0L,
                                title = outFile.name,
                                filePath = outFile.absolutePath,
                                fileType = outType,
                                fileSizeBytes = outFile.length(),
                                category = "Signed Docs",
                                updatedAt = System.currentTimeMillis()
                            )
                            viewModel.addNewDocument(newDoc)
                            withContext(Dispatchers.Main) {
                                sigPoints = emptyList()
                                isWorking = false
                                reloadKey++
                                Toast.makeText(context, "Signed file saved!", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16C7B5), contentColor = Color.Black)
                ) {
                    Text("Apply", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignDialog = false }) { Text("Cancel", color = Color.Gray) }
            }
        )
    }

    // LOCK PASSWORD DIALOG (REAL AES-128 ENCRYPTION)
    if (showLockDialog) {
        AlertDialog(
            onDismissRequest = { showLockDialog = false },
            containerColor = Color(0xFF0F172A),
            title = { Text("Lock PDF with Password", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = lockPassword,
                    onValueChange = { lockPassword = it },
                    label = { Text("Password (min 4 characters)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (lockPassword.length < 4) {
                            Toast.makeText(context, "Password must be at least 4 characters", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val pw = lockPassword
                        showLockDialog = false
                        lockPassword = ""
                        isWorking = true
                        workingText = "Encrypting PDF..."
                        coroutineScope.launch {
                            val res = PdfToolsEngine.protect(
                                context,
                                File(doc.filePath),
                                pw,
                                "${doc.title.removeSuffix(".pdf")}_Locked"
                            )
                            isWorking = false
                            when (res) {
                                is PdfOpResult.Success -> {
                                    val lockedFile = res.files.first()
                                    val lockedDoc = doc.copy(
                                        id = 0L,
                                        title = lockedFile.name,
                                        filePath = lockedFile.absolutePath,
                                        fileSizeBytes = lockedFile.length(),
                                        isLocked = true
                                    )
                                    viewModel.addNewDocument(lockedDoc)
                                    Toast.makeText(context, "PDF Encrypted & Saved: ${lockedFile.name}", Toast.LENGTH_LONG).show()
                                }
                                is PdfOpResult.Failure -> {
                                    Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16C7B5), contentColor = Color.Black)
                ) {
                    Text("Encrypt", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLockDialog = false }) { Text("Cancel", color = Color.Gray) }
            }
        )
    }

    // TRANSLATE LANGUAGE PICKER DIALOG
    if (showTranslatePicker) {
        AlertDialog(
            onDismissRequest = { showTranslatePicker = false },
            containerColor = Color(0xFF0F172A),
            title = { Text("Translate Document To", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    listOf("Hindi", "English", "Urdu", "Spanish", "French", "German", "Arabic").forEach { lang ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showTranslatePicker = false
                                    isWorking = true
                                    workingText = "Translating to $lang..."
                                    coroutineScope.launch {
                                        val sourceText = if (!doc.extractedText.isNullOrBlank()) {
                                            doc.extractedText!!
                                        } else {
                                            val bmp = pageBitmaps.firstOrNull() ?: singleImageBitmap
                                            if (bmp != null) viewModel.geminiService.extractTextFromImage(bmp, ocrLanguage) else doc.title
                                        }
                                        val translated = viewModel.geminiService.translateDocument(sourceText, lang)
                                        isWorking = false
                                        resultDialogTitle = "Translated ($lang)"
                                        resultDialogBody = translated
                                    }
                                }
                                .padding(vertical = 10.dp)
                        ) {
                            Text(lang, color = Color.White, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    // RESULT DIALOG (OCR / SUMMARY / TRANSLATION)
    if (resultDialogBody != null) {
        AlertDialog(
            onDismissRequest = { resultDialogBody = null },
            containerColor = Color(0xFF0F172A),
            title = { Text(resultDialogTitle ?: "Result", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(resultDialogBody ?: "", color = Color(0xFFE2E8F0), fontSize = 13.sp, lineHeight = 19.sp)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText(resultDialogTitle ?: "Text", resultDialogBody))
                        Toast.makeText(context, "Copied to clipboard!", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16C7B5), contentColor = Color.Black)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { resultDialogBody = null }) { Text("Close", color = Color.Gray) }
            }
        )
    }

    // DISTRACTION-FREE READ MODE
    if (isReadMode) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (readModeDark) Color(0xFF0F172A) else Color(0xFFFDFBF7))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            if (isPdf && pageBitmaps.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 56.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(pageBitmaps) { _, bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else if (singleImageBitmap != null) {
                Image(
                    bitmap = singleImageBitmap!!.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp)
                ) {
                    Text(
                        text = doc.extractedText ?: "No text content.",
                        color = if (readModeDark) Color.White else Color(0xFF1E293B),
                        fontSize = 16.sp,
                        lineHeight = 24.sp
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Button(
                    onClick = { readModeDark = !readModeDark },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B), contentColor = Color.White)
                ) {
                    Text(if (readModeDark) "Day Theme" else "Night Theme", fontSize = 12.sp)
                }
                Button(
                    onClick = { isReadMode = false },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16C7B5), contentColor = Color.Black)
                ) {
                    Text("Exit Read Mode", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF1F5F9))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // 1. TOP BAR
            Surface(
                color = Color.White,
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onBackClicked,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color(0xFF1E293B),
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable {
                                    renameInputText = doc.title
                                    isRenamingDoc = true
                                }
                            ) {
                                Text(
                                    text = doc.title.removeSuffix(".pdf"),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF0F172A),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Rename",
                                    tint = Color(0xFF64748B),
                                    modifier = Modifier.size(15.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(2.dp))

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFFF1F5F9))
                                    .border(0.8.dp, Color(0xFFCBD5E1), RoundedCornerShape(4.dp))
                                    .clickable { showTagDialog = true }
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = if (doc.tags.isNotBlank()) doc.tags else "Tags +",
                                    fontSize = 10.sp,
                                    color = Color(0xFF64748B),
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { isGridPreview = !isGridPreview },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Default.GridView,
                                contentDescription = "Grid View",
                                tint = if (isGridPreview) Color(0xFF0D9488) else Color(0xFF334155),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { showMoreBottomSheet = true },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = Color(0xFF334155), modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }

            // 2. MAIN DOCUMENT VIEWPORT
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color(0xFFE2E8F0))
            ) {
                if (isLoadingPages) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFF16C7B5))
                    }
                } else if (isPdf && pageBitmaps.isNotEmpty()) {
                    if (isGridPreview) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            gridItemsIndexed(pageBitmaps) { index, pageBmp ->
                                Card(
                                    shape = RoundedCornerShape(8.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color.White),
                                    modifier = Modifier.clickable {
                                        isGridPreview = false
                                        coroutineScope.launch {
                                            listState.scrollToItem(index)
                                        }
                                    }
                                ) {
                                    Column {
                                        Image(
                                            bitmap = pageBmp.asImageBitmap(),
                                            contentDescription = "Page ${index + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(0.75f)
                                        )
                                        Text(
                                            "Page ${index + 1}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth().padding(4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            itemsIndexed(pageBitmaps) { index, pageBmp ->
                                Card(
                                    shape = RoundedCornerShape(6.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color.White),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .shadow(4.dp, RoundedCornerShape(6.dp))
                                ) {
                                    Image(
                                        bitmap = pageBmp.asImageBitmap(),
                                        contentDescription = "Page ${index + 1}",
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                } else if (singleImageBitmap != null) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = singleImageBitmap!!.asImageBitmap(),
                            contentDescription = "Document Image",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp)
                    ) {
                        Text(
                            text = doc.extractedText ?: "Document ready (${doc.fileType}). Tap More for Save & Drive Upload.",
                            color = Color(0xFF334155),
                            fontSize = 13.sp
                        )
                    }
                }

                // Floating Ask AI Button
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .border(1.5.dp, Color(0xFF16C7B5), RoundedCornerShape(12.dp))
                        .clickable { onNavigateToAiChat?.invoke() }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = Color(0xFF0D9488),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Ask AI",
                            color = Color(0xFF0F766E),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            // 3. BOTTOM ACTION DOCK (Responsive weights for all screen widths)
            Surface(
                color = Color.White,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PreviewBottomDockItem(
                        icon = Icons.Default.PhotoCamera,
                        label = "Add",
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigateToCamera?.invoke() }
                    )

                    PreviewBottomDockItem(
                        icon = if (isPdf) Icons.Default.PictureAsPdf else Icons.Default.Edit,
                        label = if (isPdf) "Edit PDF" else "Edit",
                        modifier = Modifier.weight(1f),
                        onClick = { openInEditorWithCurrentPages() }
                    )

                    PreviewBottomDockItem(
                        icon = Icons.Default.Share,
                        label = "Share",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val file = File(doc.filePath)
                            if (file.exists()) {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = inferMimeType(file, doc.fileType)
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share Document"))
                            }
                        }
                    )

                    PreviewBottomDockItem(
                        icon = Icons.Default.Description,
                        label = "To Word",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            isWorking = true
                            workingText = "Converting to Word (.docx)..."
                            if (isPdf) {
                                viewModel.convertPdfToWord(
                                    doc = doc,
                                    onProgress = { _, msg -> workingText = msg },
                                    onComplete = { newDoc, _ ->
                                        isWorking = false
                                        Toast.makeText(context, "Saved Word (.docx)!", Toast.LENGTH_SHORT).show()
                                        onOpenConvertedDoc?.invoke(newDoc)
                                    },
                                    onError = { err ->
                                        isWorking = false
                                        Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                                    }
                                )
                            } else {
                                coroutineScope.launch(Dispatchers.IO) {
                                    val txt = singleImageBitmap?.let {
                                        viewModel.geminiService.extractTextFromImage(it, ocrLanguage)
                                    } ?: doc.extractedText ?: doc.title
                                    val docxFile = PdfEngine.createDocxFile(context, doc.title.substringBeforeLast("."), txt)
                                    val newDoc = ScannedDocument(
                                        title = docxFile.name,
                                        filePath = docxFile.absolutePath,
                                        fileType = "DOCX",
                                        fileSizeBytes = docxFile.length(),
                                        pageCount = 1,
                                        category = "Word Documents",
                                        extractedText = txt
                                    )
                                    viewModel.addNewDocument(newDoc)
                                    withContext(Dispatchers.Main) {
                                        isWorking = false
                                        Toast.makeText(context, "Saved Word (.docx)!", Toast.LENGTH_SHORT).show()
                                        onOpenConvertedDoc?.invoke(newDoc)
                                    }
                                }
                            }
                        }
                    )

                    PreviewBottomDockItem(
                        icon = Icons.Default.MoreVert,
                        label = "More",
                        modifier = Modifier.weight(1f),
                        onClick = { showMoreBottomSheet = true }
                    )
                }
            }
        }

        // 4. FULL WORKING "MORE" BOTTOM SHEET
        AnimatedVisibility(
            visible = showMoreBottomSheet,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable { showMoreBottomSheet = false },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.86f)
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(Color.White)
                        .clickable(enabled = false) {}
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("More", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
                        IconButton(onClick = { showMoreBottomSheet = false }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.Gray)
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Document Info Card
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFF8FAFC))
                            .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFFEEF2F6)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isImage) Icons.Default.Image else Icons.Default.PictureAsPdf,
                                contentDescription = null,
                                tint = if (isImage) Color(0xFF0EA5E9) else Color(0xFFEF4444),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = doc.title,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = Color(0xFF0F172A),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${doc.fileType} • ${(doc.fileSizeBytes / 1024).coerceAtLeast(1)} KB • ${doc.pageCount} pg",
                                fontSize = 10.sp,
                                color = Color(0xFF64748B)
                            )
                        }
                        IconButton(
                            onClick = {
                                Toast.makeText(
                                    context,
                                    "${doc.title}\n${doc.pageCount} Pages • ${(doc.fileSizeBytes / 1024).coerceAtLeast(1)} KB",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Info, contentDescription = "Info", tint = Color.Gray, modifier = Modifier.size(18.dp))
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Top 4 Quick Circles (Responsive weights)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        MoreCircleActionItem("Sign", Icons.Default.Draw, Color(0xFF10B981), Modifier.weight(1f)) {
                            showMoreBottomSheet = false
                            sigPoints = emptyList()
                            showSignDialog = true
                        }
                        MoreCircleActionItem("Send to PC", Icons.Default.Computer, Color(0xFF2563EB), Modifier.weight(1f)) {
                            showMoreBottomSheet = false
                            val file = File(doc.filePath)
                            if (file.exists()) {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = inferMimeType(file, doc.fileType)
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Send to PC"))
                            }
                        }
                        MoreCircleActionItem("PDF to Images", Icons.Default.Image, Color(0xFF3B82F6), Modifier.weight(1f)) {
                            showMoreBottomSheet = false
                            if (!isPdf) {
                                Toast.makeText(context, "Already an image file", Toast.LENGTH_SHORT).show()
                                return@MoreCircleActionItem
                            }
                            isWorking = true
                            workingText = "Exporting PDF pages to JPG..."
                            coroutineScope.launch {
                                val res = PdfToolsEngine.pdfToImages(
                                    context,
                                    File(doc.filePath),
                                    null,
                                    false,
                                    180,
                                    doc.title.removeSuffix(".pdf")
                                )
                                isWorking = false
                                when (res) {
                                    is PdfOpResult.Success -> {
                                        res.files.forEach { imgFile ->
                                            viewModel.addNewDocument(
                                                ScannedDocument(
                                                    title = imgFile.name,
                                                    filePath = imgFile.absolutePath,
                                                    fileType = "JPG",
                                                    fileSizeBytes = imgFile.length(),
                                                    pageCount = 1,
                                                    category = "Images"
                                                )
                                            )
                                        }
                                        Toast.makeText(context, "Saved ${res.files.size} JPG image(s) to Vault!", Toast.LENGTH_LONG).show()
                                    }
                                    is PdfOpResult.Failure -> Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                        MoreCircleActionItem("Print", Icons.Default.Print, Color(0xFF10B981), Modifier.weight(1f)) {
                            showMoreBottomSheet = false
                            val bmp = pageBitmaps.firstOrNull() ?: singleImageBitmap
                            if (bmp != null) {
                                PrintHelper(context).apply { scaleMode = PrintHelper.SCALE_MODE_FIT }.printBitmap(doc.title, bmp)
                            } else {
                                Toast.makeText(context, "No printable page available", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Categorized Responsive 4-Column Feature Grid
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MoreSectionHeader("Save & Cloud")
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MoreGridItem(savePhoneLabel, Icons.Default.Download, Modifier.weight(1f)) {
                                showMoreBottomSheet = false
                                startSaveToPhone()
                            }
                            MoreGridItem("Upload Drive", Icons.Default.CloudUpload, Modifier.weight(1f)) {
                                showMoreBottomSheet = false
                                startUploadToDrive()
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            Spacer(modifier = Modifier.weight(1f))
                        }

                        MoreSectionHeader("Convert")
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MoreGridItem("To Word", Icons.Default.Description, Modifier.weight(1f)) {
                                showMoreBottomSheet = false
                                isWorking = true
                                workingText = "Converting to Word (.docx)..."
                                if (isPdf) {
                                    viewModel.convertPdfToWord(
                                        doc = doc,
                                        onProgress = { _, m -> workingText = m },
                                        onComplete = { newDoc, _ ->
                                            isWorking = false
                                            onOpenConvertedDoc?.invoke(newDoc)
                                        },
                                        onError = { err ->
                                            isWorking = false
                                            Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                                        }
                                    )
                                } else {
                                    coroutineScope.launch(Dispatchers.IO) {
                                        val txt = singleImageBitmap?.let {
                                            viewModel.geminiService.extractTextFromImage(it, ocrLanguage)
                                        } ?: doc.extractedText ?: doc.title
                                        val docxFile = PdfEngine.createDocxFile(context, doc.title.substringBeforeLast("."), txt)
                                        val newDoc = ScannedDocument(
                                            title = docxFile.name,
                                            filePath = docxFile.absolutePath,
                                            fileType = "DOCX",
                                            fileSizeBytes = docxFile.length(),
                                            pageCount = 1,
                                            category = "Word Documents",
                                            extractedText = txt
                                        )
                                        viewModel.addNewDocument(newDoc)
                                        withContext(Dispatchers.Main) {
                                            isWorking = false
                                            onOpenConvertedDoc?.invoke(newDoc)
                                        }
                                    }
                                }
                            }
                            MoreGridItem("To Excel", Icons.Default.TableChart, Modifier.weight(1f)) {
                                showMoreBottomSheet = false
                                isWorking = true
                                workingText = "Extracting tables to Excel (.csv)..."
                                if (isPdf) {
                                    viewModel.convertPdfToExcel(
                                        doc = doc,
                                        onProgress = { _, m -> workingText = m },
                                        onComplete = { newDoc, _ ->
                                            isWorking = false
                                            onOpenConvertedDoc?.invoke(newDoc)
                                        },
                                        onError = { err ->
                                            isWorking = false
                                            Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                                        }
                                    )
                                } else {
                                    coroutineScope.launch(Dispatchers.IO) {
                                        val csv = singleImageBitmap?.let {
                                            viewModel.geminiService.extractTableDataFromImage(it)
                                        } ?: "Item,Text\n1,\"${doc.title}\""
                                        val dir = File(context.filesDir, "spreadsheets").apply { if (!exists()) mkdirs() }
                                        val csvFile = File(dir, "${doc.title.substringBeforeLast(".")}_Table.csv")
                                        csvFile.writeText(csv)
                                        val newDoc = ScannedDocument(
                                            title = csvFile.name,
                                            filePath = csvFile.absolutePath,
                                            fileType = "CSV",
                                            fileSizeBytes = csvFile.length(),
                                            pageCount = 1,
                                            category = "Spreadsheets",
                                            extractedText = csv
                                        )
                                        viewModel.addNewDocument(newDoc)
                                        withContext(Dispatchers.Main) {
                                            isWorking = false
                                            onOpenConvertedDoc?.invoke(newDoc)
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            Spacer(modifier = Modifier.weight(1f))
                        }

                        MoreSectionHeader("Smart Tools")
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MoreGridItem("Extract Text", Icons.Default.TextFields, Modifier.weight(1f)) {
                                showMoreBottomSheet = false
                                isWorking = true
                                workingText = "Extracting text with AI..."
                                coroutineScope.launch {
                                    val text = if (!doc.extractedText.isNullOrBlank()) {
                                        doc.extractedText!!
                                    } else {
                                        val bmp = pageBitmaps.firstOrNull() ?: singleImageBitmap
                                        if (bmp != null) {
                                            viewModel.geminiService.extractTextFromImage(bmp, ocrLanguage)
                                        } else {
                                            "No visual page found for OCR."
                                        }
                                    }
                                    isWorking = false
                                    resultDialogTitle = "Extracted Text"
                                    resultDialogBody = text
                                }
                            }
                            MoreGridItem("Translate", Icons.Default.Translate, Modifier.weight(1f)) {
                                showMoreBottomSheet = false
                                showTranslatePicker = true
                            }
                            MoreGridItem("Compress", Icons.Default.Tune, Modifier.weight(1f)) {
                                showMoreBottomSheet = false
                                val srcFile = File(doc.filePath)
                                if (!srcFile.exists()) return@MoreGridItem
                                isWorking = true
                                workingText = "Compressing file..."
                                coroutineScope.launch {
                                    if (isPdf) {
                                        val res = PdfToolsEngine.compress(
                                            context,
                                            srcFile,
                                            CompressLevel.BALANCED,
                                            "${doc.title.removeSuffix(".pdf")}_Compressed"
                                        )
                                        isWorking = false
                                        when (res) {
                                            is PdfOpResult.Success -> {
                                                val out = res.files.first()
                                                val compDoc = doc.copy(
                                                    id = 0L,
                                                    title = out.name,
                                                    filePath = out.absolutePath,
                                                    fileSizeBytes = out.length()
                                                )
                                                viewModel.addNewDocument(compDoc)
                                                Toast.makeText(context, res.note ?: "Compressed PDF saved!", Toast.LENGTH_LONG).show()
                                            }
                                            is PdfOpResult.Failure -> Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                        }
                                    } else if (isImage && singleImageBitmap != null) {
                                        val outFile = withContext(Dispatchers.IO) {
                                            val dir = File(context.filesDir, "scans").apply { if (!exists()) mkdirs() }
                                            val f = File(dir, "${doc.title.substringBeforeLast(".")}_Compressed.jpg")
                                            FileOutputStream(f).use { singleImageBitmap!!.compress(Bitmap.CompressFormat.JPEG, 60, it) }
                                            f
                                        }
                                        val compDoc = doc.copy(
                                            id = 0L,
                                            title = outFile.name,
                                            filePath = outFile.absolutePath,
                                            fileType = "JPG",
                                            fileSizeBytes = outFile.length()
                                        )
                                        viewModel.addNewDocument(compDoc)
                                        isWorking = false
                                        Toast.makeText(context, "Compressed to ${outFile.length() / 1024} KB!", Toast.LENGTH_LONG).show()
                                    } else {
                                        isWorking = false
                                        Toast.makeText(context, "Compression supports PDF & Images", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            MoreGridItem("Read Mode", Icons.Default.MenuBook, Modifier.weight(1f)) {
                                showMoreBottomSheet = false
                                isReadMode = true
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MoreGridItem("AI Summary", Icons.Default.AutoAwesome, Modifier.weight(1f)) {
                                showMoreBottomSheet = false
                                isWorking = true
                                workingText = "Generating AI summary..."
                                coroutineScope.launch {
                                    val sourceText = if (!doc.extractedText.isNullOrBlank()) {
                                        doc.extractedText!!
                                    } else {
                                        val bmp = pageBitmaps.firstOrNull() ?: singleImageBitmap
                                        if (bmp != null) viewModel.geminiService.extractTextFromImage(bmp, ocrLanguage) else doc.title
                                    }
                                    val summary = viewModel.geminiService.summarizeDocument(sourceText)
                                    isWorking = false
                                    resultDialogTitle = "AI Summary"
                                    resultDialogBody = summary
                                }
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            Spacer(modifier = Modifier.weight(1f))
                            Spacer(modifier = Modifier.weight(1f))
                        }

                        MoreSectionHeader("Manage")
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MoreGridItem("Manage Pages", Icons.Default.ManageHistory, Modifier.weight(1f)) {
                                showMoreBottomSheet = false
                                openInEditorWithCurrentPages()
                            }
                            MoreGridItem("Lock PDF", Icons.Default.Lock, Modifier.weight(1f)) {
                                showMoreBottomSheet = false
                                if (!isPdf) {
                                    Toast.makeText(context, "Password lock applies to PDF files", Toast.LENGTH_SHORT).show()
                                } else {
                                    showLockDialog = true
                                }
                            }
                            MoreGridItem("Merge Files", Icons.Default.PictureAsPdf, Modifier.weight(1f)) {
                                showMoreBottomSheet = false
                                onNavigateToTool?.invoke("merge")
                            }
                            MoreGridItem("Make a Copy", Icons.Default.ContentCopy, Modifier.weight(1f)) {
                                showMoreBottomSheet = false
                                val src = File(doc.filePath)
                                if (src.exists()) {
                                    coroutineScope.launch(Dispatchers.IO) {
                                        val dir = File(context.filesDir, "documents").apply { if (!exists()) mkdirs() }
                                        val base = doc.title.substringBeforeLast(".")
                                        val ext = src.extension.ifBlank { "pdf" }
                                        val copyFile = File(dir, "${base}_Copy_${System.currentTimeMillis()}.$ext")
                                        src.copyTo(copyFile, overwrite = true)
                                        val copyDoc = doc.copy(
                                            id = 0L,
                                            title = copyFile.name,
                                            filePath = copyFile.absolutePath,
                                            fileSizeBytes = copyFile.length(),
                                            createdAt = System.currentTimeMillis(),
                                            updatedAt = System.currentTimeMillis()
                                        )
                                        viewModel.addNewDocument(copyDoc)
                                        withContext(Dispatchers.Main) {
                                            Toast.makeText(context, "Copy saved: ${copyFile.name}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                        }

                        MoreSectionHeader("Send")
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MoreGridItem("Email File", Icons.Default.Email, Modifier.weight(1f)) {
                                showMoreBottomSheet = false
                                val file = File(doc.filePath)
                                if (file.exists()) {
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                    val emailIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = inferMimeType(file, doc.fileType)
                                        putExtra(Intent.EXTRA_SUBJECT, "ScanPro AI Document: ${doc.title}")
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(emailIntent, "Send via Email"))
                                }
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            Spacer(modifier = Modifier.weight(1f))
                            Spacer(modifier = Modifier.weight(1f))
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Delete",
                            color = Color(0xFFEF4444),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showMoreBottomSheet = false
                                    viewModel.deleteDocument(doc)
                                    onBackClicked()
                                    Toast.makeText(context, "Document deleted", Toast.LENGTH_SHORT).show()
                                }
                                .padding(vertical = 12.dp)
                        )
                    }
                }
            }
        }

        if (isWorking) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(color = Color(0xFF16C7B5))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(workingText, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun PreviewBottomDockItem(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color(0xFF334155),
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = Color(0xFF475569),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MoreCircleActionItem(
    label: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(color),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            color = Color(0xFF334155),
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MoreSectionHeader(title: String) {
    Text(
        text = title,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = Color(0xFF0F172A),
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
    )
}

@Composable
fun MoreGridItem(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFFF1F5F9)),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = Color(0xFF1E293B), modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            color = Color(0xFF475569),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 12.sp
        )
    }
}
