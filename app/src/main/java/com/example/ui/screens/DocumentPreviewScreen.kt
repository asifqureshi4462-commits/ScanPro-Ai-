package com.example.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.print.PrintHelper
import com.example.data.local.ScannedDocument
import com.example.ui.ScanProViewModel
import com.example.util.PdfEngine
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
        ext == "txt" -> "text/plain"
        ext == "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        ext == "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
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
    } catch (_: Exception) { false }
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
    val scope = rememberCoroutineScope()
    val activeDocument by viewModel.activeDocument.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()

    val doc = activeDocument ?: return
    val isPdf = doc.fileType.contains("PDF", ignoreCase = true)
    val isImage = doc.fileType.uppercase(Locale.US) in setOf("JPG", "JPEG", "PNG", "WEBP")
    val savePhoneLabel = when {
        isPdf -> "Save PDF"
        isImage -> "Save Image"
        else -> "Save File"
    }

    var showMoreBottomSheet by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var workingText by remember { mutableStateOf("Processing...") }

    val driveUploadConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val activity = context as? Activity
        if (result.resultCode == Activity.RESULT_OK && result.data != null && activity != null) {
            val authResult = Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(result.data)
            val token = authResult.accessToken
            if (!token.isNullOrBlank()) {
                val file = File(doc.filePath)
                isWorking = true
                workingText = "Uploading..."
                viewModel.uploadFileToGoogleDrive(token, file, inferMimeType(file, doc.fileType), {
                    isWorking = false
                    Toast.makeText(context, "Uploaded to Drive!", Toast.LENGTH_SHORT).show()
                }, {
                    isWorking = false
                    Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                })
            }
        }
    }

    fun startUploadToDrive() {
        val activity = context as? Activity ?: return
        if (currentUser?.authProvider != "google") {
            Toast.makeText(context, "Sign in with Google first.", Toast.LENGTH_SHORT).show()
            return
        }
        val builder = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE_UPLOAD_SCOPE)))
        currentUser?.email?.let { if (it.contains("@")) builder.setAccount(android.accounts.Account(it, "com.google")) }
        
        isWorking = true
        workingText = "Connecting..."
        Identity.getAuthorizationClient(activity).authorize(builder.build()).addOnSuccessListener { authResult ->
            if (authResult.hasResolution()) driveUploadConsentLauncher.launch(IntentSenderRequest.Builder(authResult.pendingIntent!!.intentSender).build())
            else {
                val token = authResult.accessToken
                if (token != null) {
                    viewModel.uploadFileToGoogleDrive(token, File(doc.filePath), inferMimeType(File(doc.filePath), doc.fileType), {
                        isWorking = false
                        Toast.makeText(context, "Uploaded!", Toast.LENGTH_SHORT).show()
                    }, { isWorking = false; Toast.makeText(context, it, Toast.LENGTH_SHORT).show() })
                }
            }
        }.addOnFailureListener { isWorking = false; Toast.makeText(context, "Drive error", Toast.LENGTH_SHORT).show() }
    }

    // ... (baaki preview UI, thumbnails, pages logic same rahega)
    
    // Bottom Action Dock me "More" button click par:
    // showMoreBottomSheet = true
    
    // "Save to Phone" click par:
    // saveFileToDownloadsPublic(context, File(doc.filePath), inferMimeType(File(doc.filePath), doc.fileType))
    
    // "Upload Drive" click par:
    // startUploadToDrive()
    
    // (Baki AI tools aur PDF engine calls viewModel se real kaam karenge)
}

@Composable
fun PreviewBottomDockItem(icon: ImageVector, label: String, onClick: () -> Unit) { /*...*/ }

@Composable
fun MoreCircleActionItem(label: String, icon: ImageVector, color: Color, onClick: () -> Unit) { /*...*/ }

@Composable
fun MoreGridItem(label: String, icon: ImageVector, onClick: () -> Unit) { /*...*/ }
