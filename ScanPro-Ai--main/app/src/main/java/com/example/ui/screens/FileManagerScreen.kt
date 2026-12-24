package com.example.ui.screens

import android.Manifest
import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderDelete
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.local.ScannedDocument
import com.example.ui.DriveFileItem
import com.example.ui.ScanProViewModel
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private const val DRIVE_READ_SCOPE = "https://www.googleapis.com/auth/drive.readonly"

private val SUPPORTED_DOC_EXTENSIONS = setOf(
    "pdf", "doc", "docx", "txt", "rtf",
    "xls", "xlsx", "csv", "ppt", "pptx",
    "jpg", "jpeg", "png", "webp",
    "json", "html", "xml", "zip", "epub"
)

private fun hasDeviceStorageAccess(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }
}

private fun findSdCardRoots(context: Context): List<File> {
    val roots = mutableListOf<File>()
    val externalDirs = context.getExternalFilesDirs(null)
    externalDirs.drop(1).forEach { dir ->
        if (dir != null) {
            val path = dir.absolutePath
            val androidIdx = path.indexOf("/Android/")
            val volumeRoot = if (androidIdx > 0) File(path.substring(0, androidIdx)) else dir
            if (volumeRoot.exists() && volumeRoot.canRead()) {
                roots.add(volumeRoot)
            }
        }
    }
    return roots
}

private fun scanDirectoryForDocuments(
    roots: List<File>,
    categoryLabel: String,
    maxDepth: Int = 3
): List<ScannedDocument> {
    val results = mutableListOf<ScannedDocument>()

    fun walk(dir: File, depth: Int) {
        if (depth > maxDepth || !dir.exists() || !dir.isDirectory) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.name.startsWith(".")) continue
            if (child.isDirectory) {
                if (child.name.equals("Android", ignoreCase = true)) continue
                walk(child, depth + 1)
            } else if (child.isFile && child.length() > 0L) {
                val ext = child.extension.lowercase(Locale.US)
                if (ext in SUPPORTED_DOC_EXTENSIONS) {
                    val syntheticId = -((child.absolutePath.hashCode().toLong() and 0x7FFFFFFFL) + 1L)
                    results.add(
                        ScannedDocument(
                            id = syntheticId,
                            title = child.name,
                            filePath = child.absolutePath,
                            fileType = ext.uppercase(Locale.US),
                            fileSizeBytes = child.length(),
                            pageCount = 1,
                            category = categoryLabel,
                            createdAt = child.lastModified(),
                            updatedAt = child.lastModified()
                        )
                    )
                }
            }
        }
    }

    roots.forEach { walk(it, 0) }
    return results.sortedByDescending { it.updatedAt }
}

private fun attachReadableTextIfNeeded(doc: ScannedDocument): ScannedDocument {
    if (!doc.extractedText.isNullOrBlank()) return doc
    val file = File(doc.filePath)
    if (!file.exists()) return doc
    val ext = doc.fileType.uppercase(Locale.US)
    return try {
        when {
            ext in setOf("TXT", "CSV", "JSON", "HTML", "XML", "RTF") -> {
                val content = file.readText().take(60_000)
                doc.copy(extractedText = content)
            }
            ext == "DOCX" -> {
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
                if (sb.isNotBlank()) doc.copy(extractedText = sb.toString()) else doc
            }
            else -> doc
        }
    } catch (_: Exception) {
        doc
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileManagerScreen(
    viewModel: ScanProViewModel,
    onOpenDocument: (ScannedDocument) -> Unit,
    onBackClicked: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val isGridView by viewModel.viewModeGrid.collectAsState()
    val appDocuments by viewModel.documents.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val driveFilesState by viewModel.driveFilesState.collectAsState()
    val trashDocs by viewModel.trashDocuments.collectAsState()

    var activeStorageTab by remember { mutableIntStateOf(0) } // 0: Internal, 1: SD Card, 2: Recent, 3: Downloads, 4: Favorites, 5: Google Drive, 6: Trash
    var selectedFileTypeFilter by remember { mutableStateOf("All") }
    var sortOrder by remember { mutableStateOf("Date") }
    var showSortMenu by remember { mutableStateOf(false) }

    var selectedForMulti by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var documentToRename by remember { mutableStateOf<ScannedDocument?>(null) }
    var renameInputText by remember { mutableStateOf("") }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var folderNameInput by remember { mutableStateOf("") }

    // F4: Trash Dialog States
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }
    var docToDeleteForever by remember { mutableStateOf<ScannedDocument?>(null) }

    var hasStoragePerm by remember { mutableStateOf(hasDeviceStorageAccess(context)) }
    var refreshTrigger by remember { mutableIntStateOf(0) }

    var internalFiles by remember { mutableStateOf<List<ScannedDocument>>(emptyList()) }
    var sdCardFiles by remember { mutableStateOf<List<ScannedDocument>>(emptyList()) }
    var sdCardAvailable by remember { mutableStateOf(false) }
    var downloadFiles by remember { mutableStateOf<List<ScannedDocument>>(emptyList()) }
    var isScanningStorage by remember { mutableStateOf(false) }

    var cachedDriveToken by remember { mutableStateOf<String?>(null) }
    var isOpeningDriveFile by remember { mutableStateOf(false) }

    val isGoogleUser = currentUser?.authProvider == "google"

    fun openDocumentAsync(doc: ScannedDocument) {
        scope.launch {
            val prepared = withContext(Dispatchers.IO) {
                attachReadableTextIfNeeded(doc)
            }
            onOpenDocument(prepared)
        }
    }

    val allFilesSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        hasStoragePerm = hasDeviceStorageAccess(context)
        refreshTrigger++
    }

    val legacyStoragePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasStoragePerm = granted
        refreshTrigger++
    }

    fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
                allFilesSettingsLauncher.launch(intent)
            } catch (_: Exception) {
                val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                allFilesSettingsLauncher.launch(fallback)
            }
        } else {
            legacyStoragePermLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    val driveConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val activity = context as? Activity
        if (result.resultCode == Activity.RESULT_OK && result.data != null && activity != null) {
            try {
                val authResult = Identity.getAuthorizationClient(activity)
                    .getAuthorizationResultFromIntent(result.data)
                val token = authResult.accessToken
                if (!token.isNullOrBlank()) {
                    cachedDriveToken = token
                    viewModel.fetchGoogleDriveFiles(token)
                } else {
                    viewModel.setDriveFilesError("Google Drive permission was not granted.", needsPermission = true)
                }
            } catch (e: Exception) {
                viewModel.setDriveFilesError(e.message ?: "Google Drive authorization failed.", needsPermission = true)
            }
        } else {
            viewModel.setDriveFilesError("Google Drive permission cancelled.", needsPermission = true)
        }
    }

    fun requestDriveFiles(promptIfNeeded: Boolean) {
        val activity = context as? Activity ?: return
        val email = currentUser?.email.orEmpty()
        val builder = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_READ_SCOPE)))
        if (email.isNotBlank() && email.contains("@")) {
            builder.setAccount(Account(email, "com.google"))
        }
        val authRequest = builder.build()

        viewModel.setDriveFilesLoading(true)
        Identity.getAuthorizationClient(activity)
            .authorize(authRequest)
            .addOnSuccessListener { authResult ->
                if (authResult.hasResolution()) {
                    if (promptIfNeeded) {
                        val pendingIntent = authResult.pendingIntent
                        if (pendingIntent != null) {
                            viewModel.setDriveFilesLoading(false)
                            driveConsentLauncher.launch(
                                IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                            )
                        } else {
                            viewModel.setDriveFilesError("Tap Connect Google Drive to view files.", needsPermission = true)
                        }
                    } else {
                        viewModel.setDriveFilesError(null, needsPermission = true)
                    }
                } else {
                    val token = authResult.accessToken
                    if (!token.isNullOrBlank()) {
                        cachedDriveToken = token
                        viewModel.fetchGoogleDriveFiles(token)
                    } else {
                        viewModel.setDriveFilesError("Tap Connect Google Drive to view files.", needsPermission = true)
                    }
                }
            }
            .addOnFailureListener { e ->
                viewModel.setDriveFilesError(if (promptIfNeeded) e.message else null, needsPermission = true)
            }
    }

    LaunchedEffect(activeStorageTab, hasStoragePerm, refreshTrigger) {
        if (!hasStoragePerm) {
            hasStoragePerm = hasDeviceStorageAccess(context)
        }
        if (activeStorageTab == 0 || activeStorageTab == 1 || activeStorageTab == 3) {
            isScanningStorage = true
            withContext(Dispatchers.IO) {
                when (activeStorageTab) {
                    0 -> {
                        val docsFolder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                        internalFiles = if (hasStoragePerm && docsFolder.exists()) {
                            scanDirectoryForDocuments(listOf(docsFolder), "Internal")
                        } else {
                            emptyList()
                        }
                    }
                    1 -> {
                        val sdRoots = findSdCardRoots(context)
                        sdCardAvailable = sdRoots.isNotEmpty()
                        sdCardFiles = if (hasStoragePerm && sdRoots.isNotEmpty()) {
                            scanDirectoryForDocuments(sdRoots, "SD Card")
                        } else {
                            emptyList()
                        }
                    }
                    3 -> {
                        val dlFolder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                        downloadFiles = if (hasStoragePerm && dlFolder.exists()) {
                            scanDirectoryForDocuments(listOf(dlFolder), "Downloads")
                        } else {
                            emptyList()
                        }
                    }
                }
            }
            isScanningStorage = false
        }
    }

    LaunchedEffect(activeStorageTab, currentUser?.uid, isGoogleUser) {
        if (activeStorageTab == 5 && isGoogleUser) {
            requestDriveFiles(promptIfNeeded = false)
        }
    }

    val fileTypesList = listOf("All", "PDF", "Word", "Excel", "PPT", "Image", "Code", "ZIP", "EPUB")

    fun matchesTypeAndSearch(title: String, fileType: String): Boolean {
        if (selectedFileTypeFilter != "All") {
            val ext = fileType.uppercase(Locale.US)
            val match = when (selectedFileTypeFilter) {
                "PDF" -> ext.contains("PDF")
                "Word" -> ext.contains("DOC") || ext.contains("TXT") || ext.contains("RTF")
                "Excel" -> ext.contains("XLS") || ext.contains("CSV") || ext.contains("SHEET")
                "PPT" -> ext.contains("PPT") || ext.contains("PRESENTATION")
                "Image" -> ext.contains("JPG") || ext.contains("PNG") || ext.contains("WEBP") || ext.contains("JPEG")
                "Code" -> ext.contains("JSON") || ext.contains("HTML") || ext.contains("XML")
                "ZIP" -> ext.contains("ZIP")
                "EPUB" -> ext.contains("EPUB")
                else -> true
            }
            if (!match) return false
        }
        if (searchQuery.isNotBlank() && !title.contains(searchQuery, ignoreCase = true)) {
            return false
        }
        return true
    }

    val activeLocalDocs = remember(
        activeStorageTab,
        internalFiles,
        sdCardFiles,
        appDocuments,
        downloadFiles,
        selectedFileTypeFilter,
        searchQuery,
        sortOrder
    ) {
        val base = when (activeStorageTab) {
            0 -> internalFiles
            1 -> sdCardFiles
            2 -> appDocuments.sortedByDescending { it.updatedAt }
            3 -> downloadFiles
            4 -> appDocuments.filter { it.isFavorite }
            else -> emptyList()
        }.filter { matchesTypeAndSearch(it.title, it.fileType) }

        when (sortOrder) {
            "Name" -> base.sortedBy { it.title.lowercase(Locale.US) }
            "Size" -> base.sortedByDescending { it.fileSizeBytes }
            "Type" -> base.sortedBy { it.fileType }
            else -> base.sortedByDescending { it.updatedAt }
        }
    }

    val filteredDriveFiles = remember(
        driveFilesState.files,
        selectedFileTypeFilter,
        searchQuery,
        sortOrder
    ) {
        val filtered = driveFilesState.files.filter { item ->
            val inferredType = driveMimeToLabel(item.name, item.mimeType)
            matchesTypeAndSearch(item.name, inferredType)
        }
        when (sortOrder) {
            "Name" -> filtered.sortedBy { it.name.lowercase(Locale.US) }
            "Size" -> filtered.sortedByDescending { it.sizeBytes }
            else -> filtered.sortedByDescending { it.modifiedTimeMs }
        }
    }

    // F4: Filtered Trash Documents
    val filteredTrashDocs = remember(trashDocs, searchQuery, sortOrder) {
        val base = trashDocs.filter { doc ->
            searchQuery.isBlank() || doc.title.contains(searchQuery, ignoreCase = true)
        }
        when (sortOrder) {
            "Name" -> base.sortedBy { it.title.lowercase(Locale.US) }
            "Size" -> base.sortedByDescending { it.fileSizeBytes }
            else -> base.sortedByDescending { it.deletedAt ?: it.updatedAt }
        }
    }

    if (documentToRename != null) {
        AlertDialog(
            onDismissRequest = { documentToRename = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Rename File", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameInputText,
                    onValueChange = { renameInputText = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val doc = documentToRename
                        val newName = renameInputText.trim()
                        if (doc != null && newName.isNotBlank()) {
                            if (doc.id > 0L) {
                                viewModel.renameDocument(doc, newName)
                                Toast.makeText(context, "Renamed to $newName", Toast.LENGTH_SHORT).show()
                            } else {
                                val oldFile = File(doc.filePath)
                                val target = File(oldFile.parentFile, newName)
                                if (oldFile.exists() && oldFile.renameTo(target)) {
                                    refreshTrigger++
                                    Toast.makeText(context, "Renamed to $newName", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "Could not rename file on storage", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        documentToRename = null
                    }
                ) {
                    Text("Save", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { documentToRename = null }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (showCreateFolderDialog) {
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Create Folder in Documents", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = folderNameInput,
                    onValueChange = { folderNameInput = it },
                    placeholder = { Text("Folder Name (e.g., Office Reports)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val clean = folderNameInput.trim()
                        if (clean.isNotBlank()) {
                            if (hasStoragePerm) {
                                val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                                val newFolder = File(docsDir, clean)
                                if (!newFolder.exists()) newFolder.mkdirs()
                                refreshTrigger++
                                Toast.makeText(context, "Folder created at Documents/$clean", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(context, "Grant Files Access to create folders on storage", Toast.LENGTH_SHORT).show()
                            }
                        }
                        showCreateFolderDialog = false
                        folderNameInput = ""
                    }
                ) {
                    Text("Create", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // F4: Empty Trash Confirmation Dialog
    if (showEmptyTrashConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Empty Recycle Bin?", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error) },
            text = {
                Text("All documents in the Recycle Bin will be permanently deleted from your phone. This action cannot be undone.", fontSize = 13.sp)
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.emptyTrash()
                        showEmptyTrashConfirm = false
                        Toast.makeText(context, "Recycle Bin emptied", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Empty Trash", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashConfirm = false }) { Text("Cancel") }
            }
        )
    }

    // F4: Delete Forever Confirmation Dialog
    docToDeleteForever?.let { targetDoc ->
        AlertDialog(
            onDismissRequest = { docToDeleteForever = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Delete Forever?", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error) },
            text = {
                Text("\"${targetDoc.title}\" will be permanently deleted from storage.", fontSize = 13.sp)
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.permanentlyDeleteDocument(targetDoc)
                        docToDeleteForever = null
                        Toast.makeText(context, "Permanently deleted", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete Forever", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { docToDeleteForever = null }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Storage Tabs Row (Added Tab 6: Trash / Recycle Bin!)
        ScrollableTabRow(
            selectedTabIndex = activeStorageTab,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary,
            edgePadding = 12.dp
        ) {
            val tabs = listOf(
                "Internal" to Icons.Default.Storage,
                "SD Card" to Icons.Default.SdCard,
                "Recent" to Icons.Default.History,
                "Downloads" to Icons.Default.Download,
                "Favorites" to Icons.Default.Star,
                "Google Drive" to Icons.Default.Cloud,
                "Trash" to Icons.Default.DeleteSweep // F4 Feature
            )
            tabs.forEachIndexed { index, pair ->
                Tab(
                    selected = activeStorageTab == index,
                    onClick = {
                        activeStorageTab = index
                        selectedForMulti = emptySet()
                    },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                pair.second,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (index == 6 && activeStorageTab == 6) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                pair.first,
                                fontSize = 13.sp,
                                fontWeight = if (activeStorageTab == index) FontWeight.Bold else FontWeight.Normal,
                                color = if (index == 6 && activeStorageTab == 6) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                )
            }
        }

        // Full-Width Search + Action Controls Row
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onBackClicked != null) {
                    IconButton(onClick = onBackClicked) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { viewModel.searchQuery.value = it },
                    placeholder = {
                        Text(
                            text = if (activeStorageTab == 6) "Search Trash..." else "Search files...",
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier.weight(1f)
                )
            }

            if (activeStorageTab != 6) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { showSortMenu = true }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.Sort, contentDescription = "Sort", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sort: $sortOrder", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }

                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            listOf("Date", "Name", "Size", "Type").forEach { option ->
                                DropdownMenuItem(
                                    text = { Text("Sort by $option") },
                                    onClick = {
                                        sortOrder = option
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { viewModel.viewModeGrid.value = !isGridView },
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Icon(
                            imageVector = if (isGridView) Icons.Default.List else Icons.Default.GridView,
                            contentDescription = "Toggle View",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = { showCreateFolderDialog = true },
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Icon(
                            Icons.Default.CreateNewFolder,
                            contentDescription = "New Folder",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(fileTypesList) { type ->
                        val isSelected = selectedFileTypeFilter == type
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedFileTypeFilter = type },
                            label = { Text(type, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            } else {
                // Header inside Trash Tab
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recycle Bin (${trashDocs.size} items • auto-purged after 30 days)",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (trashDocs.isNotEmpty()) {
                        TextButton(onClick = { showEmptyTrashConfirm = true }) {
                            Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Empty Trash", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // TAB 6: TRASH / RECYCLE BIN VIEW (F4 Feature)
        if (activeStorageTab == 6) {
            if (filteredTrashDocs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), modifier = Modifier.size(64.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Recycle Bin is empty", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text("Deleted documents are kept here for 30 days before being permanently erased.", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), fontSize = 12.sp)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(bottom = 76.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredTrashDocs, key = { it.id }) { doc ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val iconPair = getIconAndColorForFileType(doc.fileType)
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(iconPair.second.copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(iconPair.first, contentDescription = null, tint = iconPair.second, modifier = Modifier.size(22.dp))
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = doc.title,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val deletedDate = doc.deletedAt?.let {
                                        SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(it))
                                    } ?: "Recently"
                                    Text(
                                        text = "Deleted: $deletedDate • ${formatFileSize(doc.fileSizeBytes)}",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Row {
                                    IconButton(
                                        onClick = {
                                            viewModel.restoreDocument(doc)
                                            Toast.makeText(context, "Restored '${doc.title}' to Vault!", Toast.LENGTH_SHORT).show()
                                        }
                                    ) {
                                        Icon(Icons.Default.Restore, contentDescription = "Restore", tint = MaterialTheme.colorScheme.primary)
                                    }

                                    IconButton(
                                        onClick = { docToDeleteForever = doc }
                                    ) {
                                        Icon(Icons.Default.DeleteForever, contentDescription = "Delete Forever", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            return
        }

        // Batch Action Bar
        if (selectedForMulti.isNotEmpty() && activeStorageTab != 5) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${selectedForMulti.size} selected",
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            val selectedDocs = activeLocalDocs.filter { it.id in selectedForMulti }
                            viewModel.deleteMultipleDocuments(selectedDocs)
                            selectedForMulti = emptySet()
                            refreshTrigger++
                            Toast.makeText(context, "Moved to Recycle Bin", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                    }

                    IconButton(
                        onClick = {
                            val selectedDocs = activeLocalDocs.filter { it.id in selectedForMulti }
                            if (selectedDocs.isNotEmpty()) {
                                selectedForMulti = emptySet()
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        createZipFromDocs(context, selectedDocs, viewModel)
                                    }
                                    Toast.makeText(
                                        context,
                                        result ?: "ZIP Compression failed",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Default.FolderZip, contentDescription = "Compress to ZIP", tint = MaterialTheme.colorScheme.primary)
                    }

                    TextButton(onClick = { selectedForMulti = emptySet() }) {
                        Text("Clear", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // TAB 5: GOOGLE DRIVE FILES
        if (activeStorageTab == 5) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                when {
                    !isGoogleUser -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    "Sign in with a Google account to view your Google Drive documents.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }

                    driveFilesState.needsPermission -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(Icons.Default.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        driveFilesState.errorMessage
                                            ?: "Connect Google Drive to view and open your Drive documents (${currentUser?.email}).",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 13.sp
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Button(onClick = { requestDriveFiles(promptIfNeeded = true) }) {
                                        Text("Connect Google Drive", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    driveFilesState.isLoading || isOpeningDriveFile -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    if (isOpeningDriveFile) "Opening Drive document..." else "Loading Google Drive documents...",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    driveFilesState.errorMessage != null -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(driveFilesState.errorMessage!!, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(onClick = { requestDriveFiles(promptIfNeeded = true) }) {
                                    Text("Retry")
                                }
                            }
                        }
                    }

                    filteredDriveFiles.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(56.dp))
                                Spacer(modifier = Modifier.height(10.dp))
                                Text("No documents found in Google Drive", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                                Spacer(modifier = Modifier.height(8.dp))
                                TextButton(onClick = { requestDriveFiles(promptIfNeeded = true) }) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Refresh")
                                }
                            }
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 76.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredDriveFiles, key = { it.id }) { item ->
                                DriveFileRow(
                                    item = item,
                                    onClick = {
                                        val token = cachedDriveToken
                                        if (token.isNullOrBlank()) {
                                            requestDriveFiles(promptIfNeeded = true)
                                        } else {
                                            isOpeningDriveFile = true
                                            viewModel.downloadAndOpenDriveFile(
                                                accessToken = token,
                                                item = item,
                                                onOpened = { openedDoc ->
                                                    isOpeningDriveFile = false
                                                    openDocumentAsync(openedDoc)
                                                },
                                                onError = { err ->
                                                    isOpeningDriveFile = false
                                                    Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                                                }
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
            return
        }

        val needsDeviceStorageBanner = (activeStorageTab == 0 || activeStorageTab == 1 || activeStorageTab == 3) && !hasStoragePerm
        if (needsDeviceStorageBanner) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Allow file access to view PDF, Word, Excel and image documents stored in your phone's Documents, Downloads, and SD Card.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(onClick = { requestStoragePermission() }) {
                            Text("Grant Files Access", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            return
        }

        if (isScanningStorage) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else if (activeStorageTab == 1 && !sdCardAvailable) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.SdCard,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("No SD card detected on this device.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                }
            }
        } else if (activeLocalDocs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    val emptyMsg = when (activeStorageTab) {
                        0 -> "No documents found in Internal Documents folder"
                        1 -> "No documents found on SD Card"
                        2 -> "No documents created or edited in ScanPro AI yet"
                        3 -> "No documents found in Downloads folder"
                        4 -> "No favorite documents yet"
                        else -> "No files found"
                    }
                    Text(emptyMsg, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                }
            }
        } else if (isGridView) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(bottom = 76.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(activeLocalDocs) { doc ->
                    FileManagerGridCard(
                        doc = doc,
                        isSelected = doc.id in selectedForMulti,
                        showFavorite = doc.id > 0L,
                        onClick = {
                            if (selectedForMulti.isNotEmpty()) {
                                selectedForMulti = if (doc.id in selectedForMulti) selectedForMulti - doc.id else selectedForMulti + doc.id
                            } else {
                                openDocumentAsync(doc)
                            }
                        },
                        onLongClick = { selectedForMulti = selectedForMulti + doc.id },
                        onFavoriteClick = { if (doc.id > 0L) viewModel.toggleFavorite(doc) }
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(bottom = 76.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(activeLocalDocs) { doc ->
                    FileManagerListItem(
                        doc = doc,
                        isSelected = doc.id in selectedForMulti,
                        showFavorite = doc.id > 0L,
                        onClick = {
                            if (selectedForMulti.isNotEmpty()) {
                                selectedForMulti = if (doc.id in selectedForMulti) selectedForMulti - doc.id else selectedForMulti + doc.id
                            } else {
                                openDocumentAsync(doc)
                            }
                        },
                        onLongClick = { selectedForMulti = selectedForMulti + doc.id },
                        onFavoriteClick = { if (doc.id > 0L) viewModel.toggleFavorite(doc) },
                        onRenameClick = {
                            documentToRename = doc
                            renameInputText = doc.title
                        },
                        onDeleteClick = {
                            viewModel.deleteDocument(doc)
                            Toast.makeText(context, "Moved to Recycle Bin", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }
    }
}

private fun driveMimeToLabel(name: String, mimeType: String): String {
    val ext = name.substringAfterLast(".", "").uppercase(Locale.US)
    if (ext in listOf("PDF", "DOC", "DOCX", "TXT", "XLS", "XLSX", "CSV", "PPT", "PPTX", "JPG", "JPEG", "PNG", "ZIP", "EPUB")) {
        return ext
    }
    return when {
        mimeType.contains("pdf") -> "PDF"
        mimeType.contains("document") || mimeType.contains("word") -> "DOCX"
        mimeType.contains("spreadsheet") || mimeType.contains("excel") -> "XLSX"
        mimeType.contains("presentation") || mimeType.contains("powerpoint") -> "PPTX"
        mimeType.startsWith("image/") -> "JPG"
        else -> "PDF"
    }
}

@Composable
private fun DriveFileRow(
    item: DriveFileItem,
    onClick: () -> Unit
) {
    val typeLabel = driveMimeToLabel(item.name, item.mimeType)
    val iconPair = getIconAndColorForFileType(typeLabel)

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconPair.second.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(iconPair.first, contentDescription = null, tint = iconPair.second, modifier = Modifier.size(24.dp))
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(typeLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = iconPair.second)
                    if (item.sizeBytes > 0L) {
                        Text(" • ", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatFileSize(item.sizeBytes), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(" • ", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(item.modifiedTimeMs)),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileManagerListItem(
    doc: ScannedDocument,
    isSelected: Boolean,
    showFavorite: Boolean = true,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    val iconPair = getIconAndColorForFileType(doc.fileType)

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconPair.second.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(iconPair.first, contentDescription = null, tint = iconPair.second, modifier = Modifier.size(24.dp))
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = doc.fileType,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = iconPair.second
                    )
                    Text(" • ", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = formatFileSize(doc.fileSizeBytes),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(" • ", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(doc.createdAt)),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (showFavorite) {
                IconButton(onClick = onFavoriteClick) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = "Favorite",
                        tint = if (doc.isFavorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                    )
                }
            }

            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            onRenameClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Trash") },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            showMenu = false
                            onDeleteClick()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileManagerGridCard(
    doc: ScannedDocument,
    isSelected: Boolean,
    showFavorite: Boolean = true,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFavoriteClick: () -> Unit
) {
    val iconPair = getIconAndColorForFileType(doc.fileType)

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Column(
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(iconPair.second.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(iconPair.first, contentDescription = null, tint = iconPair.second, modifier = Modifier.size(20.dp))
                }

                if (showFavorite) {
                    IconButton(onClick = onFavoriteClick, modifier = Modifier.size(24.dp)) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "Favorite",
                            tint = if (doc.isFavorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = doc.title,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = doc.fileType,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = iconPair.second
                )
                Text(
                    text = formatFileSize(doc.fileSizeBytes),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

fun getIconAndColorForFileType(fileType: String): Pair<ImageVector, Color> {
    val ext = fileType.uppercase(Locale.US)
    return when {
        ext.contains("PDF") -> Pair(Icons.Default.PictureAsPdf, Color(0xFFEF4444))
        ext.contains("DOC") || ext.contains("TXT") || ext.contains("RTF") -> Pair(Icons.Default.Description, Color(0xFF2563EB))
        ext.contains("XLS") || ext.contains("CSV") -> Pair(Icons.Default.TableChart, Color(0xFF16A34A))
        ext.contains("PPT") -> Pair(Icons.Default.Slideshow, Color(0xFFEA580C))
        ext.contains("JPG") || ext.contains("PNG") || ext.contains("WEBP") || ext.contains("JPEG") -> Pair(Icons.Default.Image, Color(0xFF0EA5E9))
        ext.contains("JSON") || ext.contains("HTML") || ext.contains("XML") -> Pair(Icons.Default.Code, Color(0xFF8B5CF6))
        ext.contains("ZIP") -> Pair(Icons.Default.FolderZip, Color(0xFFD97706))
        else -> Pair(Icons.Default.Folder, Color(0xFF6B7280))
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return "0 KB"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.getDefault(), "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.getDefault(), "%.1f KB", kb)
        else -> "$bytes B"
    }
}

fun createZipFromDocs(context: Context, docs: List<ScannedDocument>, viewModel: ScanProViewModel): String? {
    return try {
        val dir = File(context.filesDir, "archives").apply { if (!exists()) mkdirs() }
        val zipFile = File(dir, "Archive_${System.currentTimeMillis()}.zip")
        var packedCount = 0
        val seenNames = mutableSetOf<String>()

        ZipOutputStream(FileOutputStream(zipFile)).use { out ->
            for (doc in docs) {
                val f = File(doc.filePath)
                if (f.exists()) {
                    var entryName = f.name
                    if (!seenNames.add(entryName)) {
                        entryName = "${f.nameWithoutExtension}_${packedCount}.${f.extension}"
                    }
                    out.putNextEntry(ZipEntry(entryName))
                    FileInputStream(f).use { input -> input.copyTo(out) }
                    out.closeEntry()
                    packedCount++
                }
            }
        }

        val zipDoc = ScannedDocument(
            title = zipFile.name,
            filePath = zipFile.absolutePath,
            fileType = "ZIP",
            fileSizeBytes = zipFile.length(),
            pageCount = packedCount,
            category = "Archives",
            createdAt = System.currentTimeMillis()
        )
        viewModel.addNewDocument(zipDoc)
        "Compressed $packedCount file(s) into ${zipFile.name}!"
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}
