package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.MediaActionSound
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.data.local.ScannedDocument
import com.example.ui.ScanProViewModel
import com.example.ui.camera.CameraScanResolution
import com.example.ui.camera.CameraSettingsManager
import com.example.ui.camera.FlashOption
import com.example.ui.camera.ScanCaptureMode
import com.example.util.DocumentFilterMode
import com.example.util.DocumentQuad
import com.example.util.OpenCvDocumentDetector
import com.example.util.PdfEngine
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max

data class AllFeaturesGridItem(
    val id: String,
    val title: String,
    val icon: ImageVector,
    val badgeColor: Color,
    val category: String
)

private fun isQuadSteady(a: DocumentQuad, b: DocumentQuad): Boolean {
    val maxDelta = maxOf(
        abs(a.topLeft.x - b.topLeft.x),
        abs(a.topLeft.y - b.topLeft.y),
        abs(a.topRight.x - b.topRight.x),
        abs(a.topRight.y - b.topRight.y),
        abs(a.bottomRight.x - b.bottomRight.x),
        abs(a.bottomRight.y - b.bottomRight.y),
        abs(a.bottomLeft.x - b.bottomLeft.x),
        abs(a.bottomLeft.y - b.bottomLeft.y)
    )
    return maxDelta < 0.035f
}

private fun decodeAndRotateCapturedBytes(bytes: ByteArray, degrees: Int, maxDim: Int = 2400): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    val longest = max(bounds.outWidth, bounds.outHeight)
    while (longest / sampleSize > maxDim) {
        sampleSize *= 2
    }

    val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
    if (degrees == 0) return decoded
    val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
    val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (rotated !== decoded) decoded.recycle()
    return rotated
}

private fun decodeSafeUriBitmap(context: Context, uri: Uri, maxDim: Int = 2048): Bitmap? {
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

private fun burnTimestampOnBitmap(source: Bitmap, label: String): Bitmap {
    val mutable = source.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = Canvas(mutable)
    val scale = (mutable.width / 1080f).coerceAtLeast(0.7f)

    val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
    val dateStr = SimpleDateFormat("EEEE | dd.MM.yyyy", Locale.getDefault()).format(Date())

    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(150, 0, 0, 0)
    }
    val boxHeight = 170f * scale
    canvas.drawRect(0f, mutable.height - boxHeight, mutable.width.toFloat(), mutable.height.toFloat(), bgPaint)

    val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 56f * scale
        isFakeBoldText = true
    }
    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(22, 199, 181)
        textSize = 26f * scale
        isFakeBoldText = true
    }
    val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 28f * scale
    }

    val left = 36f * scale
    canvas.drawText(timeStr, left, mutable.height - (102f * scale), timePaint)
    canvas.drawText(dateStr, left, mutable.height - (62f * scale), datePaint)
    canvas.drawText(label, left, mutable.height - (26f * scale), subPaint)

    return mutable
}

@OptIn(ExperimentalGetImage::class)
@Composable
fun ScannerCameraScreen(
    viewModel: ScanProViewModel,
    onCloseScanner: () -> Unit,
    onNavigateToEditor: () -> Unit,
    onOpenToolDedicated: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    val settingsManager = remember { CameraSettingsManager(context) }
    var cameraPrefs by remember { mutableStateOf(settingsManager.load()) }

    val capturedBitmaps by viewModel.capturedBitmaps.collectAsState()
    val customTimestampLabel by viewModel.customTimestampLabel.collectAsState()
    val ocrLanguage by viewModel.ocrLanguage.collectAsState()

    var captureMode by remember { mutableStateOf(ScanCaptureMode.SINGLE) }
    var isBookTwoPageSplit by remember { mutableStateOf(true) }

    val ribbonModes = listOf(
        "Slides",
        "To Excel",
        "ID Photo Maker",
        "Timestamp",
        "Extract Text",
        "To Word",
        "Sign",
        "Scan",
        "Smart Erase",
        "ID Cards",
        "Question Set",
        "Translate",
        "White Brush",
        "Book",
        "Whiteboard",
        "Scan Code",
        "Tap Counter"
    )
    var selectedRibbonMode by remember { mutableStateOf("Scan") }

    var translateTargetLang by remember { mutableStateOf("English") }
    var showTranslateLangDialog by remember { mutableStateOf(false) }

    var aiModeResultTitle by remember { mutableStateOf<String?>(null) }
    var aiModeResultText by remember { mutableStateOf<String?>(null) }
    var isAiModeProcessing by remember { mutableStateOf(false) }
    var aiProcessingStatus by remember { mutableStateOf("Processing...") }

    var qrScannedResult by remember { mutableStateOf<String?>(null) }
    var autoStabilityHint by remember { mutableStateOf<String?>(null) }

    var currentTimeMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(selectedRibbonMode) {
        while (selectedRibbonMode == "Timestamp") {
            currentTimeMillis = System.currentTimeMillis()
            delay(1000)
        }
    }

    var showAllFeaturesSheet by remember { mutableStateOf(false) }
    var showFlashMenu by remember { mutableStateOf(false) }
    var showResolutionPicker by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    var detectedQuad by remember { mutableStateOf<DocumentQuad?>(null) }

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var previewViewInstance by remember { mutableStateOf<PreviewView?>(null) }
    var cameraProviderInstance by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var isCapturing by remember { mutableStateOf(false) }

    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }
    var zoomScale by remember { mutableFloatStateOf(1f) }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val barcodeScanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_QR_CODE,
                Barcode.FORMAT_DATA_MATRIX,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39
            )
            .build()
        BarcodeScanning.getClient(options)
    }

    val mediaActionSound = remember { MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) } }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    BackHandler(
        enabled = showAllFeaturesSheet || showResolutionPicker || showSettingsDialog ||
            showTranslateLangDialog || aiModeResultText != null || qrScannedResult != null
    ) {
        when {
            showAllFeaturesSheet -> showAllFeaturesSheet = false
            showResolutionPicker -> showResolutionPicker = false
            showSettingsDialog -> showSettingsDialog = false
            showTranslateLangDialog -> showTranslateLangDialog = false
            aiModeResultText != null -> {
                aiModeResultTitle = null
                aiModeResultText = null
            }
            qrScannedResult != null -> qrScannedResult = null
        }
    }

    LaunchedEffect(cameraPrefs.flashOption, boundCamera) {
        val cam = boundCamera ?: return@LaunchedEffect
        if (cam.cameraInfo.hasFlashUnit()) {
            when (cameraPrefs.flashOption) {
                FlashOption.STAY_ON -> cam.cameraControl.enableTorch(true)
                FlashOption.OFF, FlashOption.ON, FlashOption.AUTO -> cam.cameraControl.enableTorch(false)
            }
        }
        imageCapture?.flashMode = when (cameraPrefs.flashOption) {
            FlashOption.ON -> ImageCapture.FLASH_MODE_ON
            FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
            else -> ImageCapture.FLASH_MODE_OFF
        }
    }

    DisposableEffect(lifecycleOwner) {
        onDispose {
            runCatching { cameraProviderInstance?.unbindAll() }
            runCatching { barcodeScanner.close() }
            runCatching { analysisExecutor.shutdown() }
            runCatching { mediaActionSound.release() }
        }
    }

    LaunchedEffect(focusTapOffset) {
        if (focusTapOffset != null) {
            delay(1400)
            focusTapOffset = null
        }
    }

    val imageImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            coroutineScope.launch(Dispatchers.IO) {
                val imported = uris.mapNotNull { uri ->
                    decodeSafeUriBitmap(context, uri, maxDim = 2048)
                }
                withContext(Dispatchers.Main) {
                    if (imported.isNotEmpty()) {
                        imported.forEach { bmp -> viewModel.addCapturedBitmap(bmp) }
                        Toast.makeText(context, "Imported ${imported.size} image(s)", Toast.LENGTH_SHORT).show()
                        onNavigateToEditor()
                    } else {
                        Toast.makeText(context, "Could not load selected image(s)", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    fun handleCapturedBitmap(rawBitmap: Bitmap) {
        when (selectedRibbonMode) {
            "Timestamp" -> {
                val stamped = burnTimestampOnBitmap(rawBitmap, customTimestampLabel)
                viewModel.addCapturedBitmap(stamped)
                if (captureMode == ScanCaptureMode.SINGLE) onNavigateToEditor()
            }

            "Book" -> {
                coroutineScope.launch(Dispatchers.IO) {
                    val quad = OpenCvDocumentDetector.detectDocumentEdges(rawBitmap)
                    val warped = OpenCvDocumentDetector.cropAndWarpPerspective(rawBitmap, quad)
                    if (isBookTwoPageSplit && warped.width >= 100) {
                        val midX = warped.width / 2
                        val leftPage = Bitmap.createBitmap(warped, 0, 0, midX, warped.height)
                        val rightPage = Bitmap.createBitmap(warped, midX, 0, warped.width - midX, warped.height)
                        val leftEnhanced = OpenCvDocumentDetector.applyFilter(leftPage, DocumentFilterMode.ENHANCE)
                        val rightEnhanced = OpenCvDocumentDetector.applyFilter(rightPage, DocumentFilterMode.ENHANCE)
                        leftPage.recycle()
                        rightPage.recycle()
                        withContext(Dispatchers.Main) {
                            viewModel.addCapturedBitmap(leftEnhanced)
                            viewModel.addCapturedBitmap(rightEnhanced)
                            Toast.makeText(context, "Book split into 2 pages!", Toast.LENGTH_SHORT).show()
                            if (captureMode == ScanCaptureMode.SINGLE) onNavigateToEditor()
                        }
                    } else {
                        val enhanced = OpenCvDocumentDetector.applyFilter(warped, DocumentFilterMode.ENHANCE)
                        withContext(Dispatchers.Main) {
                            viewModel.addCapturedBitmap(enhanced)
                            if (captureMode == ScanCaptureMode.SINGLE) onNavigateToEditor()
                        }
                    }
                }
            }

            "Whiteboard" -> {
                coroutineScope.launch(Dispatchers.IO) {
                    val quad = OpenCvDocumentDetector.detectDocumentEdges(rawBitmap)
                    val warped = OpenCvDocumentDetector.cropAndWarpPerspective(rawBitmap, quad)
                    val enhanced = OpenCvDocumentDetector.applyFilter(warped, DocumentFilterMode.LIGHTEN)
                    withContext(Dispatchers.Main) {
                        viewModel.addCapturedBitmap(enhanced)
                        if (captureMode == ScanCaptureMode.SINGLE) onNavigateToEditor()
                    }
                }
            }

            "ID Photo Maker" -> {
                viewModel.pendingToolBitmap.value = rawBitmap
                onOpenToolDedicated?.invoke("id_photo_maker")
            }

            "Tap Counter" -> {
                viewModel.pendingToolBitmap.value = rawBitmap
                onOpenToolDedicated?.invoke("count_cam")
            }

            "Smart Erase", "White Brush" -> {
                viewModel.pendingToolBitmap.value = rawBitmap
                onOpenToolDedicated?.invoke("smart_eraser")
            }

            "ID Cards" -> {
                viewModel.pendingToolBitmap.value = rawBitmap
                onOpenToolDedicated?.invoke("id_cards")
            }

            "Sign" -> {
                viewModel.pendingToolBitmap.value = rawBitmap
                onOpenToolDedicated?.invoke("sign")
            }

            "Extract Text" -> {
                isAiModeProcessing = true
                aiProcessingStatus = "Extracting text with AI..."
                coroutineScope.launch(Dispatchers.IO) {
                    val text = viewModel.geminiService.extractTextFromImage(rawBitmap, ocrLanguage)
                    withContext(Dispatchers.Main) {
                        isAiModeProcessing = false
                        aiModeResultTitle = "Extracted Text"
                        aiModeResultText = text
                    }
                }
            }

            "Translate" -> {
                isAiModeProcessing = true
                aiProcessingStatus = "Translating to $translateTargetLang..."
                coroutineScope.launch(Dispatchers.IO) {
                    val extracted = viewModel.geminiService.extractTextFromImage(rawBitmap, ocrLanguage)
                    val translated = viewModel.geminiService.translateDocument(extracted, translateTargetLang)
                    withContext(Dispatchers.Main) {
                        isAiModeProcessing = false
                        aiModeResultTitle = "Translated ($translateTargetLang)"
                        aiModeResultText = translated
                    }
                }
            }

            "To Word" -> {
                isAiModeProcessing = true
                aiProcessingStatus = "Creating Word (.docx) document..."
                coroutineScope.launch(Dispatchers.IO) {
                    val text = viewModel.geminiService.extractTextFromImage(rawBitmap, ocrLanguage)
                    val title = "Scan_Word_${System.currentTimeMillis()}"
                    val docxFile = PdfEngine.createDocxFile(context, title, text)
                    val doc = ScannedDocument(
                        title = docxFile.name,
                        filePath = docxFile.absolutePath,
                        fileType = "DOCX",
                        fileSizeBytes = docxFile.length(),
                        pageCount = 1,
                        category = "Word Documents",
                        extractedText = text
                    )
                    viewModel.addNewDocument(doc)
                    withContext(Dispatchers.Main) {
                        isAiModeProcessing = false
                        Toast.makeText(context, "Saved Word document to Vault!", Toast.LENGTH_SHORT).show()
                        aiModeResultTitle = "Word Document Saved (${docxFile.name})"
                        aiModeResultText = text
                    }
                }
            }

            "To Excel" -> {
                isAiModeProcessing = true
                aiProcessingStatus = "Extracting table into Excel (.csv)..."
                coroutineScope.launch(Dispatchers.IO) {
                    val csv = viewModel.geminiService.extractTableDataFromImage(rawBitmap)
                    val docsDir = File(context.filesDir, "spreadsheets").apply { if (!exists()) mkdirs() }
                    val csvFile = File(docsDir, "Scan_Table_${System.currentTimeMillis()}.csv")
                    csvFile.writeText(csv)
                    val doc = ScannedDocument(
                        title = csvFile.name,
                        filePath = csvFile.absolutePath,
                        fileType = "CSV",
                        fileSizeBytes = csvFile.length(),
                        pageCount = 1,
                        category = "Spreadsheets",
                        extractedText = csv
                    )
                    viewModel.addNewDocument(doc)
                    withContext(Dispatchers.Main) {
                        isAiModeProcessing = false
                        Toast.makeText(context, "Saved Spreadsheet to Vault!", Toast.LENGTH_SHORT).show()
                        aiModeResultTitle = "Spreadsheet Saved (${csvFile.name})"
                        aiModeResultText = csv
                    }
                }
            }

            "Question Set" -> {
                isAiModeProcessing = true
                aiProcessingStatus = "Parsing Question Set with AI..."
                coroutineScope.launch(Dispatchers.IO) {
                    val questions = viewModel.geminiService.extractQuestionSetFromImage(rawBitmap)
                    withContext(Dispatchers.Main) {
                        isAiModeProcessing = false
                        aiModeResultTitle = "Extracted Question Set"
                        aiModeResultText = questions
                    }
                }
            }

            else -> {
                viewModel.addCapturedBitmap(rawBitmap)
                if (captureMode == ScanCaptureMode.SINGLE) {
                    onNavigateToEditor()
                }
            }
        }
    }

    fun triggerShutterCapture() {
        if (isCapturing || isAiModeProcessing) return
        if (selectedRibbonMode == "Scan Code") {
            Toast.makeText(context, "Point camera at a QR or Barcode to scan", Toast.LENGTH_SHORT).show()
            return
        }
        val capture = imageCapture
        if (capture == null) {
            Toast.makeText(context, "Camera is initializing, please wait...", Toast.LENGTH_SHORT).show()
            return
        }
        isCapturing = true
        autoStabilityHint = null
        if (cameraPrefs.shutterSound) {
            runCatching { mediaActionSound.play(MediaActionSound.SHUTTER_CLICK) }
        }
        capture.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    coroutineScope.launch(Dispatchers.IO) {
                        val rotated = runCatching {
                            val buffer = image.planes[0].buffer
                            val bytes = ByteArray(buffer.remaining())
                            buffer.get(bytes)
                            decodeAndRotateCapturedBytes(bytes, image.imageInfo.rotationDegrees)
                        }.getOrNull()
                        image.close()

                        withContext(Dispatchers.Main) {
                            isCapturing = false
                            if (rotated != null) {
                                handleCapturedBitmap(rotated)
                            } else {
                                Toast.makeText(context, "Could not process photo, please try again.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    exception.printStackTrace()
                    isCapturing = false
                    Toast.makeText(context, "Capture failed: ${exception.message}", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    val isDocumentFrameMode = selectedRibbonMode in listOf("Scan", "Book", "Whiteboard", "Slides", "ID Cards")
    val supportsBatch = selectedRibbonMode in listOf("Scan", "Slides", "Book", "Whiteboard", "Timestamp")

    val currentRibbonState by rememberUpdatedState(selectedRibbonMode)
    val currentQrState by rememberUpdatedState(qrScannedResult)
    val currentPrefsState by rememberUpdatedState(cameraPrefs)
    val canAutoCaptureNow by rememberUpdatedState(
        cameraPrefs.autoCapture &&
            isDocumentFrameMode &&
            !isCapturing &&
            !isAiModeProcessing &&
            !showAllFeaturesSheet &&
            !showSettingsDialog &&
            !showFlashMenu &&
            !showResolutionPicker &&
            aiModeResultText == null
    )
    val autoTriggerLambda by rememberUpdatedState(::triggerShutterCapture)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (hasCameraPermission) {
            val transformableState = rememberTransformableState { zoomChange, _, _ ->
                zoomScale = (zoomScale * zoomChange).coerceIn(1f, 5f)
                boundCamera?.cameraControl?.setZoomRatio(zoomScale)
            }

            AndroidView(
                factory = { ctx ->
                    val previewView = PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    }
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    var lastEdgeAnalysisMs = 0L
                    var prevStableQuad: DocumentQuad? = null
                    var stableFrames = 0
                    var lastAutoShotMs = 0L

                    cameraProviderFuture.addListener({
                        try {
                            val cameraProvider = cameraProviderFuture.get()
                            cameraProviderInstance = cameraProvider

                            val preview = Preview.Builder().build().also {
                                it.setSurfaceProvider(previewView.surfaceProvider)
                            }

                            val capture = ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                                .setResolutionSelector(settingsManager.buildResolutionSelector(cameraPrefs.resolution))
                                .setFlashMode(
                                    when (cameraPrefs.flashOption) {
                                        FlashOption.ON -> ImageCapture.FLASH_MODE_ON
                                        FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
                                        else -> ImageCapture.FLASH_MODE_OFF
                                    }
                                )
                                .build()

                            val imageAnalysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                                .also { analysis ->
                                    analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                        if (currentRibbonState == "Scan Code" && currentQrState == null) {
                                            val mediaImage = imageProxy.image
                                            if (mediaImage != null) {
                                                val inputImage = InputImage.fromMediaImage(
                                                    mediaImage,
                                                    imageProxy.imageInfo.rotationDegrees
                                                )
                                                barcodeScanner.process(inputImage)
                                                    .addOnSuccessListener { barcodes ->
                                                        val rawVal = barcodes.firstOrNull()?.rawValue
                                                        if (!rawVal.isNullOrBlank() && currentQrState == null) {
                                                            qrScannedResult = rawVal
                                                        }
                                                    }
                                                    .addOnCompleteListener {
                                                        imageProxy.close()
                                                    }
                                            } else {
                                                imageProxy.close()
                                            }
                                        } else {
                                            val now = System.currentTimeMillis()
                                            if ((currentPrefsState.autoCrop || currentPrefsState.autoCapture) &&
                                                (now - lastEdgeAnalysisMs >= 160L)
                                            ) {
                                                lastEdgeAnalysisMs = now
                                                val quad = OpenCvDocumentDetector.analyzeFrame(imageProxy)
                                                detectedQuad = quad

                                                if (canAutoCaptureNow && quad.confidence >= 0.85f) {
                                                    val prev = prevStableQuad
                                                    if (prev != null && isQuadSteady(prev, quad)) {
                                                        stableFrames++
                                                        if (stableFrames >= 5 && (now - lastAutoShotMs >= 3000L)) {
                                                            lastAutoShotMs = now
                                                            stableFrames = 0
                                                            prevStableQuad = null
                                                            ContextCompat.getMainExecutor(ctx).execute {
                                                                autoStabilityHint = null
                                                                autoTriggerLambda()
                                                            }
                                                        } else {
                                                            ContextCompat.getMainExecutor(ctx).execute {
                                                                autoStabilityHint = "Hold steady..."
                                                            }
                                                        }
                                                    } else {
                                                        stableFrames = 0
                                                        ContextCompat.getMainExecutor(ctx).execute {
                                                            autoStabilityHint = null
                                                        }
                                                    }
                                                    prevStableQuad = quad
                                                } else {
                                                    stableFrames = 0
                                                    prevStableQuad = null
                                                    if (autoStabilityHint != null) {
                                                        ContextCompat.getMainExecutor(ctx).execute {
                                                            autoStabilityHint = null
                                                        }
                                                    }
                                                }
                                            }
                                            imageProxy.close()
                                        }
                                    }
                                }

                            imageCapture = capture
                            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                            cameraProvider.unbindAll()
                            val camera = cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                cameraSelector,
                                preview,
                                capture,
                                imageAnalysis
                            )
                            boundCamera = camera
                            previewViewInstance = previewView
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }, ContextCompat.getMainExecutor(ctx))

                    previewView
                },
                modifier = Modifier
                    .fillMaxSize()
                    .transformable(state = transformableState)
                    .pointerInput(boundCamera, previewViewInstance) {
                        detectTapGestures { offset ->
                            val cam = boundCamera
                            val pv = previewViewInstance
                            if (cam != null && pv != null) {
                                focusTapOffset = offset
                                val point = pv.meteringPointFactory.createPoint(offset.x, offset.y)
                                val action = FocusMeteringAction.Builder(point).build()
                                cam.cameraControl.startFocusAndMetering(action)
                            }
                        }
                    }
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0F172A))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.PhotoCamera,
                        contentDescription = null,
                        tint = Color(0xFF16C7B5),
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        "Camera permission is required to scan documents.",
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16C7B5), contentColor = Color.Black)
                    ) {
                        Text("Grant Camera Permission", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // GRID LINES & LIVE DOCUMENT BOUNDARY & BOOK SPINE GUIDE & FOCUS RETICLE
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (cameraPrefs.showGrid) {
                val w = size.width
                val h = size.height
                val gridColor = Color.White.copy(alpha = 0.25f)
                drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 1.5f)
                drawLine(gridColor, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), strokeWidth = 1.5f)
                drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 1.5f)
                drawLine(gridColor, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), strokeWidth = 1.5f)
            }

            if (selectedRibbonMode == "Book" && isBookTwoPageSplit) {
                val cx = size.width / 2f
                val topY = size.height * 0.16f
                val botY = size.height * 0.72f
                drawLine(
                    color = Color(0xFF16C7B5).copy(alpha = 0.85f),
                    start = Offset(cx, topY),
                    end = Offset(cx, botY),
                    strokeWidth = 3f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f)
                )
            }

            if (isDocumentFrameMode && cameraPrefs.autoCrop) {
                detectedQuad?.let { quad ->
                    if (quad.confidence >= 0.85f) {
                        val w = size.width
                        val topY = size.height * 0.12f
                        val vfHeight = size.height * 0.64f
                        val path = Path().apply {
                            moveTo(quad.topLeft.x * w, topY + quad.topLeft.y * vfHeight)
                            lineTo(quad.topRight.x * w, topY + quad.topRight.y * vfHeight)
                            lineTo(quad.bottomRight.x * w, topY + quad.bottomRight.y * vfHeight)
                            lineTo(quad.bottomLeft.x * w, topY + quad.bottomLeft.y * vfHeight)
                            close()
                        }
                        drawPath(path, color = Color(0xFF16C7B5).copy(alpha = 0.78f), style = Stroke(width = 3.5f))
                    }
                }
            }

            focusTapOffset?.let { pt ->
                drawCircle(
                    color = Color(0xFF16C7B5),
                    radius = 44f,
                    center = pt,
                    style = Stroke(width = 3f)
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. TOP APP BAR
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onCloseScanner,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f))
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (cameraPrefs.autoCapture) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF16C7B5).copy(alpha = 0.25f))
                                .border(1.dp, Color(0xFF16C7B5), RoundedCornerShape(6.dp))
                                .clickable {
                                    val updated = cameraPrefs.copy(autoCapture = false)
                                    cameraPrefs = updated
                                    settingsManager.save(updated)
                                }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text("AUTO", color = Color(0xFF16C7B5), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }

                    IconButton(
                        onClick = { showFlashMenu = true },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                    ) {
                        val flashIcon = when (cameraPrefs.flashOption) {
                            FlashOption.OFF -> Icons.Default.FlashOff
                            FlashOption.ON -> Icons.Default.FlashOn
                            FlashOption.AUTO -> Icons.Default.FlashAuto
                            FlashOption.STAY_ON -> Icons.Default.FlashOn
                        }
                        val flashTint = if (cameraPrefs.flashOption == FlashOption.OFF) Color.White else Color(0xFF16C7B5)
                        Icon(flashIcon, contentDescription = "Flashlight", tint = flashTint, modifier = Modifier.size(20.dp))
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.5f))
                            .border(1.dp, Color(0xFF16C7B5), RoundedCornerShape(6.dp))
                            .clickable { showResolutionPicker = true }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = cameraPrefs.resolution.label,
                            color = Color(0xFF16C7B5),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    IconButton(
                        onClick = { showSettingsDialog = true },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Settings", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
            }

            // 2. MIDDLE VIEWFINDER GUIDE AREA
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                // Auto-Capture Stability Pill
                if (autoStabilityHint != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xFF16C7B5))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = autoStabilityHint ?: "Hold steady...",
                            color = Color.Black,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                when (selectedRibbonMode) {
                    "Book" -> {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = if (autoStabilityHint != null) 44.dp else 8.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .border(1.dp, Color(0xFF16C7B5).copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                                .padding(horizontal = 4.dp, vertical = 3.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (!isBookTwoPageSplit) Color(0xFF16C7B5) else Color.Transparent)
                                        .clickable { isBookTwoPageSplit = false }
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        "1 Page",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (!isBookTwoPageSplit) Color.Black else Color.White
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (isBookTwoPageSplit) Color(0xFF16C7B5) else Color.Transparent)
                                        .clickable { isBookTwoPageSplit = true }
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        "2-Page Split",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isBookTwoPageSplit) Color.Black else Color.White
                                    )
                                }
                            }
                        }
                    }

                    "ID Cards" -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.85f)
                                    .aspectRatio(1.58f)
                                    .border(2.dp, Color(0xFF16C7B5), RoundedCornerShape(14.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.Badge, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("Align ID Card Inside Frame", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = { onOpenToolDedicated?.invoke("id_cards") },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16C7B5), contentColor = Color.Black),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Text("Scan Front & Back to PDF", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }

                    "ID Photo Maker" -> {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = size.width / 2f
                            val cy = size.height * 0.45f
                            val headRadius = size.width * 0.20f

                            drawCircle(
                                color = Color.White,
                                radius = headRadius,
                                center = Offset(cx, cy - 20f),
                                style = Stroke(width = 3.5f)
                            )
                            val shoulderPath = Path().apply {
                                moveTo(cx - headRadius * 1.8f, cy + headRadius * 1.5f)
                                quadraticTo(cx, cy + headRadius * 0.55f, cx + headRadius * 1.8f, cy + headRadius * 1.5f)
                            }
                            drawPath(shoulderPath, color = Color.White, style = Stroke(width = 3.5f))
                        }
                    }

                    "Timestamp" -> {
                        val liveTime = remember(currentTimeMillis) {
                            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(currentTimeMillis))
                        }
                        val liveDate = remember(currentTimeMillis) {
                            SimpleDateFormat("EEEE | dd.MM.yyyy", Locale.getDefault()).format(Date(currentTimeMillis))
                        }

                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 20.dp, bottom = 16.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.55f))
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Column {
                                Text(liveTime, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                                Text(liveDate, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Text(customTimestampLabel, color = Color(0xFF16C7B5), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    "Translate" -> {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 8.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.Black.copy(alpha = 0.7f))
                                .border(1.dp, Color(0xFF16C7B5).copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                                .clickable { showTranslateLangDialog = true }
                                .padding(horizontal = 16.dp, vertical = 7.dp)
                        ) {
                            Text(
                                "Auto Detect  →  $translateTargetLang ▾",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    "Scan Code" -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Box(
                                modifier = Modifier
                                    .size(240.dp)
                                    .border(2.dp, Color(0xFF16C7B5), RoundedCornerShape(14.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                val scanAnim = rememberInfiniteTransition(label = "qr_laser")
                                val laserY by scanAnim.animateFloat(
                                    initialValue = -95f,
                                    targetValue = 95f,
                                    animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                                    label = "qr_y"
                                )
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawLine(
                                        color = Color(0xFF16C7B5),
                                        start = Offset(12f, size.height / 2f + laserY),
                                        end = Offset(size.width - 12f, size.height / 2f + laserY),
                                        strokeWidth = 3.5f
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = Color.White, modifier = Modifier.size(34.dp))
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("Point at QR or Barcode", color = Color.White, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    else -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.CropFree, contentDescription = null, tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(34.dp))
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(selectedRibbonMode, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                            }
                        }
                    }
                }

                if (isAiModeProcessing) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.6f)),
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
                                Text(aiProcessingStatus, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // 3. SINGLE | BATCH PILL
            if (supportsBatch) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color.Black.copy(alpha = 0.78f))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val isSingle = captureMode == ScanCaptureMode.SINGLE
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (isSingle) Color(0xFF16C7B5) else Color.Transparent)
                                    .clickable { captureMode = ScanCaptureMode.SINGLE }
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    "Single",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSingle) Color.Black else Color.White
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (!isSingle) Color(0xFF16C7B5) else Color.Transparent)
                                    .clickable { captureMode = ScanCaptureMode.BATCH }
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    "Batch",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (!isSingle) Color.Black else Color.White
                                )
                            }
                        }
                    }
                }
            }

            // 4. BOTTOM BLACK CONTROLS DOCK
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .navigationBarsPadding()
            ) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(ribbonModes) { mode ->
                        val isSelected = selectedRibbonMode == mode
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clickable { selectedRibbonMode = mode }
                                .padding(horizontal = 6.dp)
                        ) {
                            Text(
                                text = mode,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) Color(0xFF16C7B5) else Color.White.copy(alpha = 0.75f)
                            )
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 3.dp)
                                        .height(2.5.dp)
                                        .width(22.dp)
                                        .background(Color(0xFF16C7B5), RoundedCornerShape(2.dp))
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left: All Features
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .widthIn(min = 76.dp)
                            .clickable { showAllFeaturesSheet = true }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF1E293B)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.GridView, contentDescription = "All Features", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("All Features", color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    // Center: Shutter Button
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .border(3.dp, Color(0xFF16C7B5), CircleShape)
                            .clickable { triggerShutterCapture() }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        ) {
                            if (isCapturing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.fillMaxSize(),
                                    color = Color(0xFF16C7B5),
                                    strokeWidth = 3.dp
                                )
                            }
                        }
                    }

                    // Right: Batch Done OR Import Images
                    if (capturedBitmaps.isNotEmpty()) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .widthIn(min = 76.dp)
                                .clickable { onNavigateToEditor() }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(2.dp, Color(0xFF16C7B5), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = capturedBitmaps.last().asImageBitmap(),
                                    contentDescription = "Captured Pages",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .clip(CircleShape)
                                        .background(Color(0xFF16C7B5))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                ) {
                                    Text("${capturedBitmaps.size}", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "Done (${capturedBitmaps.size})",
                                color = Color(0xFF16C7B5),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .widthIn(min = 76.dp)
                                .clickable { imageImportLauncher.launch("image/*") }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF1E293B)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = "Import Images", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Import", color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        // LIVE QR/BARCODE RESULT BOTTOM SHEET
        AnimatedVisibility(
            visible = qrScannedResult != null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
        ) {
            val codeText = qrScannedResult.orEmpty()
            val isUrl = codeText.startsWith("http://", ignoreCase = true) || codeText.startsWith("https://", ignoreCase = true)
            Card(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1724)),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, Color(0xFF16C7B5), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("SCANNED CODE RESULT", color = Color(0xFF16C7B5), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        IconButton(onClick = { qrScannedResult = null }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Refresh, contentDescription = "Scan Again", tint = Color.White)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(codeText, color = Color.White, fontSize = 14.sp)
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("QR Code", codeText))
                                Toast.makeText(context, "Copied!", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B), contentColor = Color.White),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy", fontSize = 12.sp)
                        }
                        if (isUrl) {
                            Button(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(codeText)))
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16C7B5), contentColor = Color.Black),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Button(
                            onClick = {
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, codeText)
                                }
                                context.startActivity(Intent.createChooser(share, "Share"))
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B), contentColor = Color.White),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // EXTRACT TEXT / TRANSLATE / QUESTION SET RESULT DIALOG
        if (aiModeResultText != null) {
            AlertDialog(
                onDismissRequest = { aiModeResultTitle = null; aiModeResultText = null },
                containerColor = Color(0xFF0F172A),
                title = { Text(aiModeResultTitle ?: "Result", color = Color.White, fontWeight = FontWeight.Bold) },
                text = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(aiModeResultText ?: "", color = Color(0xFFE2E8F0), fontSize = 13.sp, lineHeight = 19.sp)
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val txt = aiModeResultText.orEmpty()
                            val title = (aiModeResultTitle ?: "ScanPro_Text").replace(" ", "_")
                            viewModel.exportOcrTextToPdfAndShare(title, txt)
                            aiModeResultTitle = null
                            aiModeResultText = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16C7B5), contentColor = Color.Black)
                    ) {
                        Text("Export PDF", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    Row {
                        TextButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Result", aiModeResultText))
                                Toast.makeText(context, "Copied!", Toast.LENGTH_SHORT).show()
                            }
                        ) { Text("Copy", color = Color(0xFF16C7B5)) }
                        TextButton(onClick = { aiModeResultTitle = null; aiModeResultText = null }) {
                            Text("Close", color = Color.Gray)
                        }
                    }
                }
            )
        }

        // TRANSLATE TARGET LANGUAGE PICKER DIALOG
        if (showTranslateLangDialog) {
            AlertDialog(
                onDismissRequest = { showTranslateLangDialog = false },
                containerColor = Color(0xFF0F172A),
                title = { Text("Translate Target Language", color = Color.White, fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        listOf("English", "Hindi", "Urdu", "Spanish", "French", "German", "Arabic").forEach { lang ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        translateTargetLang = lang
                                        showTranslateLangDialog = false
                                    }
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(lang, color = Color.White)
                                if (translateTargetLang == lang) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF16C7B5))
                                }
                            }
                        }
                    }
                },
                confirmButton = {}
            )
        }

        // ALL FEATURES BOTTOM SHEET
        AnimatedVisibility(
            visible = showAllFeaturesSheet,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
        ) {
            AllFeaturesBottomSheet(
                onDismiss = { showAllFeaturesSheet = false },
                onSelectFeature = { featureId ->
                    showAllFeaturesSheet = false
                    when (featureId) {
                        "slides" -> selectedRibbonMode = "Slides"
                        "to_excel" -> selectedRibbonMode = "To Excel"
                        "id_photo_maker" -> selectedRibbonMode = "ID Photo Maker"
                        "timestamp" -> selectedRibbonMode = "Timestamp"
                        "to_word" -> selectedRibbonMode = "To Word"
                        "sign" -> selectedRibbonMode = "Sign"
                        "scan" -> selectedRibbonMode = "Scan"
                        "smart_eraser" -> selectedRibbonMode = "Smart Erase"
                        "id_cards" -> selectedRibbonMode = "ID Cards"
                        "question_set" -> selectedRibbonMode = "Question Set"
                        "translate" -> selectedRibbonMode = "Translate"
                        "restore_photo" -> selectedRibbonMode = "White Brush"
                        "book" -> selectedRibbonMode = "Book"
                        "whiteboard" -> selectedRibbonMode = "Whiteboard"
                        "scan_code" -> selectedRibbonMode = "Scan Code"
                        "count_cam" -> selectedRibbonMode = "Tap Counter"
                        else -> onOpenToolDedicated?.invoke(featureId)
                    }
                }
            )
        }

        // FLASH DIALOG
        if (showFlashMenu) {
            AlertDialog(
                onDismissRequest = { showFlashMenu = false },
                containerColor = Color(0xFF0F172A),
                title = { Text("Flashlight Mode", color = Color.White, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FlashOption.values().forEach { opt ->
                            val isSel = cameraPrefs.flashOption == opt
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSel) Color(0xFF16C7B5).copy(alpha = 0.2f) else Color.Transparent)
                                    .border(1.dp, if (isSel) Color(0xFF16C7B5) else Color.White.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
                                    .clickable {
                                        val updated = cameraPrefs.copy(flashOption = opt)
                                        cameraPrefs = updated
                                        settingsManager.save(updated)
                                        showFlashMenu = false
                                    }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(opt.label, color = if (isSel) Color(0xFF16C7B5) else Color.White, fontWeight = FontWeight.Bold)
                                if (isSel) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF16C7B5))
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showFlashMenu = false }) { Text("Close", color = Color(0xFF16C7B5)) }
                }
            )
        }

        // RESOLUTION DIALOG
        if (showResolutionPicker) {
            AlertDialog(
                onDismissRequest = { showResolutionPicker = false },
                containerColor = Color(0xFF0F172A),
                title = { Text("Camera Capture Resolution", color = Color.White, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CameraScanResolution.values().forEach { res ->
                            val isSel = cameraPrefs.resolution == res
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSel) Color(0xFF16C7B5).copy(alpha = 0.2f) else Color.Transparent)
                                    .border(1.dp, if (isSel) Color(0xFF16C7B5) else Color.White.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
                                    .clickable {
                                        val updated = cameraPrefs.copy(resolution = res)
                                        cameraPrefs = updated
                                        settingsManager.save(updated)
                                        showResolutionPicker = false
                                    }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(res.label, color = if (isSel) Color(0xFF16C7B5) else Color.White, fontWeight = FontWeight.Bold)
                                    Text("${res.approxWidth} x ${res.approxHeight} px", color = Color.Gray, fontSize = 11.sp)
                                }
                                if (isSel) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF16C7B5))
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showResolutionPicker = false }) { Text("Close", color = Color(0xFF16C7B5)) }
                }
            )
        }

        // SETTINGS DIALOG (Includes working Auto Capture toggle!)
        if (showSettingsDialog) {
            AlertDialog(
                onDismissRequest = { showSettingsDialog = false },
                containerColor = Color(0xFF0F172A),
                title = { Text("Camera & Scanner Settings", color = Color.White, fontWeight = FontWeight.Bold) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto Capture (Hold Steady)", color = Color.White)
                                Text("Snap automatically when steady", color = Color.Gray, fontSize = 11.sp)
                            }
                            Switch(
                                checked = cameraPrefs.autoCapture,
                                onCheckedChange = {
                                    val u = cameraPrefs.copy(autoCapture = it)
                                    cameraPrefs = u; settingsManager.save(u)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF16C7B5))
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Auto Edge Frame", color = Color.White)
                            Switch(
                                checked = cameraPrefs.autoCrop,
                                onCheckedChange = {
                                    val u = cameraPrefs.copy(autoCrop = it)
                                    cameraPrefs = u; settingsManager.save(u)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF16C7B5))
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Alignment Grid", color = Color.White)
                            Switch(
                                checked = cameraPrefs.showGrid,
                                onCheckedChange = {
                                    val u = cameraPrefs.copy(showGrid = it)
                                    cameraPrefs = u; settingsManager.save(u)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF16C7B5))
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Shutter Audio Sound", color = Color.White)
                            Switch(
                                checked = cameraPrefs.shutterSound,
                                onCheckedChange = {
                                    val u = cameraPrefs.copy(shutterSound = it)
                                    cameraPrefs = u; settingsManager.save(u)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF16C7B5))
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSettingsDialog = false }) { Text("Save & Close", color = Color(0xFF16C7B5), fontWeight = FontWeight.Bold) }
                }
            )
        }
    }
}

@Composable
fun AllFeaturesBottomSheet(
    onDismiss: () -> Unit,
    onSelectFeature: (String) -> Unit
) {
    val items = listOf(
        AllFeaturesGridItem("slides", "Slides", Icons.Default.Slideshow, Color(0xFF2563EB), "Scan Documents"),
        AllFeaturesGridItem("to_excel", "To Excel", Icons.Default.TableChart, Color(0xFF10B981), "Scan Documents"),
        AllFeaturesGridItem("id_photo_maker", "ID Photo\nMaker", Icons.Default.Badge, Color(0xFFA855F7), "Scan Documents"),
        AllFeaturesGridItem("timestamp", "Timestamp", Icons.Default.Timer, Color(0xFFF97316), "Scan Documents"),

        AllFeaturesGridItem("to_word", "To Word", Icons.Default.Description, Color(0xFF2563EB), "Convert Formats"),
        AllFeaturesGridItem("to_excel", "To Excel", Icons.Default.TableChart, Color(0xFF10B981), "Convert Formats"),

        AllFeaturesGridItem("sign", "Sign", Icons.Default.Draw, Color(0xFFEC4899), "Doc Tools"),
        AllFeaturesGridItem("scan", "Scan", Icons.Default.CropFree, Color(0xFF16C7B5), "Doc Tools"),
        AllFeaturesGridItem("smart_eraser", "Smart\nEraser", Icons.Default.AutoAwesome, Color(0xFF10B981), "Doc Tools"),
        AllFeaturesGridItem("id_cards", "ID Cards", Icons.Default.Badge, Color(0xFF0EA5E9), "Doc Tools"),

        AllFeaturesGridItem("question_set", "Question Set", Icons.Default.QuestionAnswer, Color(0xFFA855F7), "Enhance Images"),
        AllFeaturesGridItem("translate", "Translate", Icons.Default.Translate, Color(0xFF16C7B5), "Enhance Images"),
        AllFeaturesGridItem("restore_photo", "White Brush", Icons.Default.Image, Color(0xFFF97316), "Enhance Images"),
        AllFeaturesGridItem("book", "Book", Icons.Default.Book, Color(0xFF0EA5E9), "Enhance Images"),

        AllFeaturesGridItem("whiteboard", "Whiteboard", Icons.Default.Tv, Color(0xFF10B981), "Capture Screens"),
        AllFeaturesGridItem("scan_code", "Scan Code", Icons.Default.QrCodeScanner, Color(0xFF16C7B5), "Capture Screens"),

        AllFeaturesGridItem("count_cam", "Tap Counter", Icons.Default.CenterFocusStrong, Color(0xFFA855F7), "More Tools"),
        AllFeaturesGridItem("ai_chat", "AI Chat", Icons.Default.AutoAwesome, Color(0xFFA855F7), "More Tools")
    )

    val categories = items.map { it.category }.distinct()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable { onDismiss() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.80f)
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(Color(0xFF060B12))
                .border(1.5.dp, Color(0xFF16C7B5).copy(alpha = 0.6f), RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .clickable(enabled = false) {}
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFF16C7B5), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("All Features", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                categories.forEach { category ->
                    Text(
                        text = category,
                        color = Color(0xFF16C7B5),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    val catItems = items.filter { it.category == category }
                    val rows = catItems.chunked(4)

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        rows.forEach { rowItems ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEach { item ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .heightIn(min = 84.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF0D1724))
                                            .border(1.dp, Color(0xFF16C7B5).copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                                            .clickable { onSelectFeature(item.id) }
                                            .padding(horizontal = 4.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = item.icon,
                                                contentDescription = item.title,
                                                tint = item.badgeColor,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.height(5.dp))
                                            Text(
                                                text = item.title,
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                textAlign = TextAlign.Center,
                                                lineHeight = 12.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                repeat(4 - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }
}
