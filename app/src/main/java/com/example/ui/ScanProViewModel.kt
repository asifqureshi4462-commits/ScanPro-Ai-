package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiResult
import com.example.data.ai.GeminiService
import com.example.data.auth.AuthRepository
import com.example.data.auth.UserProfile
import com.example.data.local.ChatMessageEntity
import com.example.data.local.DocumentRepository
import com.example.data.local.ScanProDatabase
import com.example.data.local.ScannedDocument
import com.example.ui.theme.ThemeMode
import com.example.util.CompressLevel
import com.example.util.DocumentFilterMode
import com.example.util.OcrPdfMode
import com.example.util.PdfEngine
import com.example.util.PdfOpResult
import com.example.util.PdfToolsEngine
import com.example.util.ScannedPageData
import com.example.util.SecurityHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.min

data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val sender: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class ProcessingState(
    val isProcessing: Boolean = false,
    val progress: Float = 0f,
    val statusText: String = "",
    val completedMessage: String? = null,
    val errorMessage: String? = null
)

data class DriveStorageInfo(
    val isLoading: Boolean = false,
    val needsPermission: Boolean = true,
    val usedBytes: Long = 0L,
    val limitBytes: Long? = null,
    val errorMessage: String? = null
)

data class DriveFileItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val modifiedTimeMs: Long
)

data class DriveFilesState(
    val isLoading: Boolean = false,
    val needsPermission: Boolean = true,
    val files: List<DriveFileItem> = emptyList(),
    val errorMessage: String? = null
)

class ScanProViewModel(application: Application) : AndroidViewModel(application) {

    private val db = ScanProDatabase.getDatabase(application)
    private val dao = db.documentDao()
    val documentRepository = DocumentRepository(dao)
    private val chatDao = db.chatDao()
    val geminiService = GeminiService().apply { init(application) }
    val authRepository = AuthRepository()

    private val httpClient = OkHttpClient()

    val currentUser: StateFlow<UserProfile?> = authRepository.currentUser

    val driveStorageInfo = MutableStateFlow(DriveStorageInfo())
    val driveFilesState = MutableStateFlow(DriveFilesState())

    val pendingToolBitmap = MutableStateFlow<Bitmap?>(null)

    // Collage state persisted across DocumentEditorScreen navigation
    val collageSlots = MutableStateFlow<List<Bitmap?>>(listOf(null, null, null, null))
    var pendingCollageTargetSlot: Int? = null

    fun applyEditedBitmapsToCollage(edited: List<Bitmap>) {
        if (edited.isEmpty()) {
            pendingCollageTargetSlot = null
            return
        }
        val list = collageSlots.value.toMutableList()
        while (list.size < 4) list.add(null)

        val targetIdx = pendingCollageTargetSlot
        if (targetIdx != null && targetIdx in 0..3) {
            list[targetIdx] = edited.first()
            var extraIdx = 1
            for (i in 0..3) {
                if (extraIdx >= edited.size) break
                if (i != targetIdx && list[i] == null) {
                    list[i] = edited[extraIdx++]
                }
            }
        } else {
            var eIdx = 0
            for (i in 0..3) {
                if (eIdx >= edited.size) break
                if (list[i] == null) {
                    list[i] = edited[eIdx++]
                }
            }
            var overwriteIdx = 0
            while (eIdx < edited.size && overwriteIdx < 4) {
                list[overwriteIdx] = edited[eIdx++]
                overwriteIdx++
            }
        }
        pendingCollageTargetSlot = null
        collageSlots.value = list.toList()
    }

    fun swapCollageSlots(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in 0..3 || toIndex !in 0..3 || fromIndex == toIndex) return
        val list = collageSlots.value.toMutableList()
        while (list.size < 4) list.add(null)
        val tmp = list[fromIndex]
        list[fromIndex] = list[toIndex]
        list[toIndex] = tmp
        collageSlots.value = list.toList()
    }

    fun removeCollageSlot(index: Int) {
        if (index !in 0..3) return
        val list = collageSlots.value.toMutableList()
        while (list.size < 4) list.add(null)
        list[index] = null
        collageSlots.value = list.toList()
    }

    fun clearCollageSlots() {
        pendingCollageTargetSlot = null
        collageSlots.value = listOf(null, null, null, null)
    }

    fun setDriveLoading(loading: Boolean) {
        driveStorageInfo.value = driveStorageInfo.value.copy(
            isLoading = loading,
            errorMessage = if (loading) null else driveStorageInfo.value.errorMessage
        )
    }

    fun setDriveError(error: String?, needsPermission: Boolean = false) {
        driveStorageInfo.value = driveStorageInfo.value.copy(
            isLoading = false,
            needsPermission = needsPermission,
            errorMessage = error
        )
    }

    fun setDriveFilesLoading(loading: Boolean) {
        driveFilesState.value = driveFilesState.value.copy(
            isLoading = loading,
            errorMessage = if (loading) null else driveFilesState.value.errorMessage
        )
    }

    fun setDriveFilesError(error: String?, needsPermission: Boolean = false) {
        driveFilesState.value = driveFilesState.value.copy(
            isLoading = false,
            needsPermission = needsPermission,
            errorMessage = error
        )
    }

    fun clearDriveStorage() {
        driveStorageInfo.value = DriveStorageInfo()
        driveFilesState.value = DriveFilesState()
    }

    fun fetchGoogleDriveStorage(accessToken: String) {
        viewModelScope.launch {
            driveStorageInfo.value = driveStorageInfo.value.copy(
                isLoading = true,
                needsPermission = false,
                errorMessage = null
            )
            try {
                val result = withContext(Dispatchers.IO) {
                    val request = Request.Builder()
                        .url("https://www.googleapis.com/drive/v3/about?fields=storageQuota")
                        .addHeader("Authorization", "Bearer $accessToken")
                        .get()
                        .build()

                    httpClient.newCall(request).execute().use { response ->
                        val body = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            val apiError = runCatching {
                                JSONObject(body).optJSONObject("error")?.optString("message")
                            }.getOrNull()
                            throw IllegalStateException(
                                apiError ?: "Google Drive request failed (${response.code})"
                            )
                        }
                        val quota = JSONObject(body).optJSONObject("storageQuota")
                        val usage = quota?.optString("usage", "0")?.toLongOrNull() ?: 0L
                        val limit = quota?.optString("limit", "")?.toLongOrNull()
                        Pair(usage, limit)
                    }
                }
                driveStorageInfo.value = DriveStorageInfo(
                    isLoading = false,
                    needsPermission = false,
                    usedBytes = result.first,
                    limitBytes = result.second,
                    errorMessage = null
                )
            } catch (e: Exception) {
                driveStorageInfo.value = DriveStorageInfo(
                    isLoading = false,
                    needsPermission = false,
                    errorMessage = e.message ?: "Could not load Google Drive storage."
                )
            }
        }
    }

    fun fetchGoogleDriveFiles(accessToken: String) {
        viewModelScope.launch {
            driveFilesState.value = driveFilesState.value.copy(
                isLoading = true,
                needsPermission = false,
                errorMessage = null
            )
            try {
                val items = withContext(Dispatchers.IO) {
                    val url = "https://www.googleapis.com/drive/v3/files" +
                        "?q=trashed%3Dfalse%20and%20mimeType!%3D'application/vnd.google-apps.folder'" +
                        "&fields=files(id,name,mimeType,size,modifiedTime)" +
                        "&orderBy=modifiedTime%20desc&pageSize=60"

                    val request = Request.Builder()
                        .url(url)
                        .addHeader("Authorization", "Bearer $accessToken")
                        .get()
                        .build()

                    httpClient.newCall(request).execute().use { response ->
                        val body = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            val apiError = runCatching {
                                JSONObject(body).optJSONObject("error")?.optString("message")
                            }.getOrNull()
                            throw IllegalStateException(
                                apiError ?: "Failed to load Google Drive files (${response.code})"
                            )
                        }
                        val arr = JSONObject(body).optJSONArray("files")
                        val list = mutableListOf<DriveFileItem>()
                        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                            timeZone = TimeZone.getTimeZone("UTC")
                        }
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val obj = arr.optJSONObject(i) ?: continue
                                val id = obj.optString("id")
                                val name = obj.optString("name", "Drive_File")
                                val mime = obj.optString("mimeType", "")
                                val size = obj.optString("size", "0").toLongOrNull() ?: 0L
                                val modStr = obj.optString("modifiedTime", "").take(19)
                                val modMs = runCatching {
                                    if (modStr.isNotBlank()) parser.parse(modStr)?.time else null
                                }.getOrNull() ?: System.currentTimeMillis()
                                list.add(
                                    DriveFileItem(
                                        id = id,
                                        name = name,
                                        mimeType = mime,
                                        sizeBytes = size,
                                        modifiedTimeMs = modMs
                                    )
                                )
                            }
                        }
                        list
                    }
                }
                driveFilesState.value = DriveFilesState(
                    isLoading = false,
                    needsPermission = false,
                    files = items,
                    errorMessage = null
                )
            } catch (e: Exception) {
                driveFilesState.value = DriveFilesState(
                    isLoading = false,
                    needsPermission = false,
                    errorMessage = e.message ?: "Could not load Google Drive documents."
                )
            }
        }
    }

    fun uploadFileToGoogleDrive(
        accessToken: String,
        file: File,
        mimeType: String,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val uploadedName = withContext(Dispatchers.IO) {
                    if (!file.exists()) throw IllegalStateException("File not found on device.")
                    val metadataJson = JSONObject().put("name", file.name).toString()
                    val body = MultipartBody.Builder()
                        .setType("multipart/related".toMediaType())
                        .addPart(metadataJson.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                        .addPart(file.asRequestBody(mimeType.toMediaType()))
                        .build()

                    val request = Request.Builder()
                        .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name")
                        .addHeader("Authorization", "Bearer $accessToken")
                        .post(body)
                        .build()

                    httpClient.newCall(request).execute().use { response ->
                        val raw = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            val apiErr = runCatching {
                                JSONObject(raw).optJSONObject("error")?.optString("message")
                            }.getOrNull()
                            throw IllegalStateException(apiErr ?: "Upload failed (${response.code})")
                        }
                        JSONObject(raw).optString("name", file.name)
                    }
                }
                onSuccess(uploadedName)
            } catch (e: Exception) {
                onError(e.message ?: "Could not upload to Google Drive.")
            }
        }
    }

    fun downloadAndOpenDriveFile(
        accessToken: String,
        item: DriveFileItem,
        onOpened: (ScannedDocument) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val doc = withContext(Dispatchers.IO) {
                    val isGoogleWorkspaceDoc = item.mimeType.startsWith("application/vnd.google-apps.")
                    val downloadUrl = if (isGoogleWorkspaceDoc) {
                        "https://www.googleapis.com/drive/v3/files/${item.id}/export?mimeType=application/pdf"
                    } else {
                        "https://www.googleapis.com/drive/v3/files/${item.id}?alt=media"
                    }

                    val cacheDir = File(getApplication<Application>().cacheDir, "drive_files").apply {
                        if (!exists()) mkdirs()
                    }
                    val safeName = if (isGoogleWorkspaceDoc && !item.name.endsWith(".pdf", ignoreCase = true)) {
                        "${item.name}.pdf"
                    } else {
                        item.name
                    }
                    val outFile = File(cacheDir, "${item.id}_$safeName")

                    val request = Request.Builder()
                        .url(downloadUrl)
                        .addHeader("Authorization", "Bearer $accessToken")
                        .get()
                        .build()

                    httpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IllegalStateException("Download failed (${response.code})")
                        }
                        val stream = response.body?.byteStream()
                            ?: throw IllegalStateException("Empty file stream")
                        FileOutputStream(outFile).use { out ->
                            stream.copyTo(out)
                        }
                    }

                    val ext = safeName.substringAfterLast(".", "PDF").uppercase()
                    ScannedDocument(
                        title = safeName,
                        filePath = outFile.absolutePath,
                        fileType = ext,
                        fileSizeBytes = outFile.length(),
                        pageCount = 1,
                        category = "Google Drive",
                        createdAt = item.modifiedTimeMs,
                        updatedAt = item.modifiedTimeMs
                    )
                }
                onOpened(doc)
            } catch (e: Exception) {
                onError(e.message ?: "Failed to open Google Drive file.")
            }
        }
    }

    private val prefs = application.getSharedPreferences("scanpro_prefs", Context.MODE_PRIVATE)

    val customTimestampLabel = MutableStateFlow(
        prefs.getString("timestamp_label", "VERIFIED DOCUMENT SCAN") ?: "VERIFIED DOCUMENT SCAN"
    )

    fun setCustomTimestampLabel(label: String) {
        val clean = label.ifBlank { "VERIFIED DOCUMENT SCAN" }
        prefs.edit().putString("timestamp_label", clean).apply()
        customTimestampLabel.value = clean
    }

    val isSetupWizardCompleted = MutableStateFlow(
        prefs.getBoolean("setup_wizard_completed", false)
    )

    fun markSetupWizardCompleted(completed: Boolean = true) {
        prefs.edit().putBoolean("setup_wizard_completed", completed).apply()
        isSetupWizardCompleted.value = completed
    }

    val themeMode = MutableStateFlow(
        try {
            ThemeMode.valueOf(prefs.getString("theme_mode", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name)
        } catch (_: Exception) {
            ThemeMode.SYSTEM
        }
    )

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString("theme_mode", mode.name).apply()
        themeMode.value = mode
    }

    val appLockEnabled = MutableStateFlow(prefs.getBoolean("app_lock_enabled", false))

    // -------------------------------------------------------------------------
    // C3 FIX: Cryptographic PBKDF2 PIN hashing, salt, & brute-force delay
    // -------------------------------------------------------------------------

    private var failedPinAttempts = 0
    private var lockoutUntilMs = 0L

    fun hasAppLockPin(): Boolean {
        val hasHash = !prefs.getString("pin_hash", null).isNullOrBlank()
        val hasLegacy = !prefs.getString("app_lock_pin", null).isNullOrBlank()
        return hasHash || hasLegacy
    }

    fun setAppLockPin(pin: String) {
        val clean = pin.trim()
        if (clean.length < 4) return
        val salt = SecurityHelper.generateSalt()
        val hash = SecurityHelper.hashPin(clean, salt)
        val saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        prefs.edit()
            .putString("pin_salt", saltBase64)
            .putString("pin_hash", hash)
            .remove("app_lock_pin") // Remove legacy plain text PIN immediately
            .apply()
    }

    fun setAppLockEnabled(enabled: Boolean) {
        if (enabled && !hasAppLockPin()) return
        prefs.edit().putBoolean("app_lock_enabled", enabled).apply()
        appLockEnabled.value = enabled
    }

    fun verifyAppLockPin(input: String): Boolean {
        val clean = input.trim()
        if (clean.isBlank()) return false
        val now = System.currentTimeMillis()
        if (now < lockoutUntilMs) return false

        val saltBase64 = prefs.getString("pin_salt", null)
        val hash = prefs.getString("pin_hash", null)

        val verified = if (!saltBase64.isNullOrBlank() && !hash.isNullOrBlank()) {
            SecurityHelper.verifyPin(clean, saltBase64, hash)
        } else {
            // One-time legacy plain-text verification and auto-migration
            val legacy = prefs.getString("app_lock_pin", null)
            if (legacy == clean) {
                setAppLockPin(clean)
                true
            } else {
                false
            }
        }

        if (verified) {
            failedPinAttempts = 0
            lockoutUntilMs = 0L
        } else {
            failedPinAttempts++
            if (failedPinAttempts >= 5) {
                lockoutUntilMs = System.currentTimeMillis() + 30_000L // 30-sec lockout after 5 fails
            }
        }
        return verified
    }

    val cloudBackupEnabled = MutableStateFlow(prefs.getBoolean("cloud_backup_enabled", true))

    fun setCloudBackupEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("cloud_backup_enabled", enabled).apply()
        cloudBackupEnabled.value = enabled
    }

    val ocrLanguage = MutableStateFlow(prefs.getString("ocr_language", "English") ?: "English")

    fun setOcrLanguage(lang: String) {
        prefs.edit().putString("ocr_language", lang).apply()
        ocrLanguage.value = lang
    }

    val syncStatusMessage = MutableStateFlow<String?>(null)
    val isSyncing = MutableStateFlow(false)

    fun syncNow() {
        if (isSyncing.value) return
        viewModelScope.launch {
            isSyncing.value = true
            syncStatusMessage.value = null
            val firestore = try {
                com.google.firebase.firestore.FirebaseFirestore.getInstance()
            } catch (_: Exception) {
                null
            }
            val user = currentUser.value
            when {
                firestore == null -> {
                    isSyncing.value = false
                    syncStatusMessage.value = "Cloud sync isn't set up yet (missing google-services.json)."
                }
                user == null || user.uid.startsWith("guest_") -> {
                    isSyncing.value = false
                    syncStatusMessage.value = "Sign in with a real account to enable cloud sync."
                }
                else -> {
                    try {
                        val docs = documents.value
                        if (docs.isEmpty()) {
                            isSyncing.value = false
                            syncStatusMessage.value = "Nothing to sync yet."
                        } else {
                            val userDocsRef = firestore.collection("users").document(user.uid).collection("documents")
                            val tasks = docs.map { doc ->
                                val data = hashMapOf(
                                    "title" to doc.title,
                                    "fileType" to doc.fileType,
                                    "fileSizeBytes" to doc.fileSizeBytes,
                                    "updatedAt" to doc.updatedAt,
                                    "pageCount" to doc.pageCount
                                )
                                userDocsRef.document(doc.id.toString()).set(data)
                            }
                            com.google.android.gms.tasks.Tasks.whenAll(tasks)
                                .addOnCompleteListener { result ->
                                    isSyncing.value = false
                                    syncStatusMessage.value = if (result.isSuccessful) {
                                        "Synced metadata for ${docs.size} document(s) to cloud."
                                    } else {
                                        "Sync failed: ${result.exception?.message}"
                                    }
                                }
                        }
                    } catch (e: Exception) {
                        isSyncing.value = false
                        syncStatusMessage.value = "Sync failed: ${e.message}"
                    }
                }
            }
        }
    }

    fun clearSyncStatus() {
        syncStatusMessage.value = null
    }

    // ---- "Open with / Share to ScanPro" (MainActivity yahan URIs bhejti hai) ----
    val incomingUris = MutableStateFlow<List<android.net.Uri>>(emptyList())

    fun postIncomingUris(uris: List<android.net.Uri>) {
        if (uris.isNotEmpty()) incomingUris.value = uris
    }

    fun clearIncomingUris() {
        incomingUris.value = emptyList()
    }

    /** Bahar se aayi files ko app ke imported folder me copy karke Room me save karta hai. Aakhri document return karta hai. */
    suspend fun importExternalUris(uris: List<android.net.Uri>): ScannedDocument? = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        val dir = File(app.filesDir, "imported").apply { if (!exists()) mkdirs() }
        var last: ScannedDocument? = null
        uris.forEach { uri ->
            runCatching {
                var name: String? = null
                app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) name = c.getString(0)
                }
                val mime = app.contentResolver.getType(uri).orEmpty()
                var ext = (name ?: "").substringAfterLast('.', "").lowercase(Locale.US)
                if (ext.isBlank()) {
                    ext = when {
                        mime.contains("pdf") -> "pdf"
                        mime.contains("png") -> "png"
                        mime.contains("webp") -> "webp"
                        else -> "jpg"
                    }
                }
                val base = (name ?: "Imported_${System.currentTimeMillis()}").substringBeforeLast('.')
                    .replace(Regex("[^A-Za-z0-9 _.-]"), "_").ifBlank { "Imported" }
                var dest = File(dir, "$base.$ext")
                if (dest.exists()) dest = File(dir, "${base}_${System.currentTimeMillis()}.$ext")
                app.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                }
                if (dest.exists() && dest.length() > 0L) {
                    val doc = ScannedDocument(
                        title = dest.name,
                        filePath = dest.absolutePath,
                        fileType = ext.uppercase(Locale.US),
                        fileSizeBytes = dest.length(),
                        pageCount = 1,
                        category = "Imported",
                        createdAt = System.currentTimeMillis()
                    )
                    val id = dao.insertDocument(doc)
                    last = doc.copy(id = id)
                }
            }
        }
        last
    }

    val searchQuery = MutableStateFlow("")
    val selectedCategory = MutableStateFlow("All")
    val viewModeGrid = MutableStateFlow(false)

    val documents: StateFlow<List<ScannedDocument>> = combine(
        dao.getAllDocuments(),
        searchQuery,
        selectedCategory
    ) { docs, query, category ->
        var list = docs
        if (category == "Favorites") {
            list = list.filter { it.isFavorite }
        } else if (category != "All") {
            list = list.filter { it.category == category }
        }
        if (query.isNotBlank()) {
            list = list.filter {
                it.title.contains(query, ignoreCase = true) ||
                    (it.extractedText?.contains(query, ignoreCase = true) == true)
            }
        }
        list
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val storageUsedBytes: StateFlow<Long?> = dao.getTotalStorageUsageBytes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    // -------------------------------------------------------------------------
    // F4 FEATURE: Recycle Bin (Trash) Observables & Operations
    // -------------------------------------------------------------------------

    val trashDocuments: StateFlow<List<ScannedDocument>> = documentRepository.trashDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashCount: StateFlow<Int> = documentRepository.trashCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val activeDocument = MutableStateFlow<ScannedDocument?>(null)
    val capturedBitmaps = MutableStateFlow<List<Bitmap>>(emptyList())
    val selectedScanMode = MutableStateFlow("Document")
    val flashEnabled = MutableStateFlow(false)
    val hdModeEnabled = MutableStateFlow(true)
    val selectedFilter = MutableStateFlow("Original")

    fun addCapturedBitmap(bitmap: Bitmap) {
        capturedBitmaps.value = capturedBitmaps.value + bitmap
    }

    fun updateCapturedBitmap(index: Int, bitmap: Bitmap) {
        val list = capturedBitmaps.value.toMutableList()
        if (index in list.indices) {
            list[index] = bitmap
            capturedBitmaps.value = list
        }
    }

    fun removeCapturedBitmap(index: Int) {
        val list = capturedBitmaps.value.toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            capturedBitmaps.value = list
        }
    }

    fun clearCapturedBitmaps() {
        capturedBitmaps.value = emptyList()
    }

    val chatMessages: StateFlow<List<ChatMessage>> = chatDao.getAllChatMessages()
        .map { list ->
            list.map { ChatMessage(id = it.id, sender = it.sender, message = it.message, timestamp = it.timestamp) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val isAiThinking = MutableStateFlow(false)
    val processingState = MutableStateFlow(ProcessingState())

    init {
        viewModelScope.launch {
            // F4: Auto-purge documents in trash older than 30 days on app startup
            val thirtyDaysAgo = System.currentTimeMillis() - (30L * 24 * 60 * 60 * 1000L)
            documentRepository.purgeOldTrash(thirtyDaysAgo)

            val existingMsgs = chatDao.getAllChatMessages().first()
            if (existingMsgs.isEmpty()) {
                val initialList = listOf(
                    ChatMessageEntity(
                        id = "msg_1",
                        sender = "ai",
                        message = "👋 Hello! I'm ScanPro AI. Tap ⚙️ above to set your OpenRouter, Gemini, ChatGPT, or Claude API key and start chatting!",
                        timestamp = System.currentTimeMillis() - 600000
                    )
                )
                chatDao.insertAll(initialList)
            }
        }
    }

    fun sendChatMessage(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val userMsg = ChatMessageEntity(
                sender = "user",
                message = text,
                timestamp = System.currentTimeMillis()
            )
            chatDao.insertChatMessage(userMsg)

            isAiThinking.value = true
            val contextText = activeDocument.value?.let { doc ->
                val body = doc.extractedText?.takeIf { it.isNotBlank() } ?: doc.summary.orEmpty()
                if (body.isNotBlank()) "Document Title: ${doc.title}\n$body" else "Document Title: ${doc.title}"
            } ?: "General Document Assistant"

            val response = when (val res = geminiService.askDocumentQuestionResult(contextText, text)) {
                is AiResult.Success -> res.text
                is AiResult.Failure -> "⚠️ ${res.message}"
            }
            val aiMsg = ChatMessageEntity(
                sender = "ai",
                message = response,
                timestamp = System.currentTimeMillis()
            )
            chatDao.insertChatMessage(aiMsg)
            isAiThinking.value = false
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            chatDao.clearAllMessages()
        }
    }

    fun toggleFavorite(doc: ScannedDocument) {
        viewModelScope.launch {
            dao.updateDocument(doc.copy(isFavorite = !doc.isFavorite, updatedAt = System.currentTimeMillis()))
        }
    }

    // F4 Feature: Safe Move to Trash instead of immediate unlinking
    fun deleteDocument(doc: ScannedDocument) {
        viewModelScope.launch {
            if (doc.id > 0L) {
                documentRepository.moveToTrash(doc.id)
            } else {
                runCatching { File(doc.filePath).delete() }
                dao.deleteDocument(doc)
            }
            if (activeDocument.value?.id == doc.id) {
                activeDocument.value = null
            }
        }
    }

    fun deleteMultipleDocuments(docs: List<ScannedDocument>) {
        viewModelScope.launch {
            val roomIds = docs.filter { it.id > 0L }.map { it.id }
            if (roomIds.isNotEmpty()) {
                documentRepository.moveMultipleToTrash(roomIds)
            }
            val diskDocs = docs.filter { it.id <= 0L }
            diskDocs.forEach { d ->
                runCatching { File(d.filePath).delete() }
                dao.deleteDocument(d)
            }
            if (activeDocument.value != null && docs.any { it.id == activeDocument.value!!.id }) {
                activeDocument.value = null
            }
        }
    }

    fun restoreDocument(doc: ScannedDocument) {
        viewModelScope.launch {
            documentRepository.restoreFromTrash(doc.id)
        }
    }

    fun permanentlyDeleteDocument(doc: ScannedDocument) {
        viewModelScope.launch {
            runCatching { File(doc.filePath).delete() }
            dao.deleteDocument(doc)
            if (activeDocument.value?.id == doc.id) {
                activeDocument.value = null
            }
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            val trashList = documentRepository.trashDocuments.first()
            trashList.forEach { doc ->
                runCatching { File(doc.filePath).delete() }
            }
            documentRepository.emptyTrash()
        }
    }

    fun addNewDocument(doc: ScannedDocument) {
        viewModelScope.launch {
            val id = dao.insertDocument(doc)
            setActiveDocument(doc.copy(id = id))
        }
    }

    fun saveDocumentChanges(doc: ScannedDocument) {
        viewModelScope.launch {
            dao.updateDocument(doc.copy(updatedAt = System.currentTimeMillis()))
            setActiveDocument(doc)
        }
    }

    private suspend fun loadBitmapForOcr(doc: ScannedDocument): Bitmap? = withContext(Dispatchers.IO) {
        val file = File(doc.filePath)
        if (!file.exists()) return@withContext null
        val ext = doc.fileType.uppercase(Locale.US)
        if (ext in setOf("JPG", "JPEG", "PNG", "WEBP", "IMAGE")) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            val longest = max(bounds.outWidth, bounds.outHeight)
            while (longest / sample > 1600) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } else {
            PdfEngine.renderPdfPageToBitmap(getApplication(), file, 0)
        }
    }

    fun summarizeDocument(doc: ScannedDocument, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val text = doc.extractedText ?: doc.title
            when (val res = geminiService.summarizeDocumentResult(text)) {
                is AiResult.Success -> onResult(res.text)
                is AiResult.Failure -> onResult("Error: ${res.message}")
            }
        }
    }

    fun askAiQuestion(prompt: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            when (val res = geminiService.askDocumentQuestionResult("General Document Assistant", prompt)) {
                is AiResult.Success -> onResult(res.text)
                is AiResult.Failure -> onResult("Error: ${res.message}")
            }
        }
    }

    fun extractTextFromDocument(doc: ScannedDocument, onResult: (String) -> Unit) {
        viewModelScope.launch {
            if (!doc.extractedText.isNullOrBlank()) {
                onResult(doc.extractedText)
                return@launch
            }
            val bmp = loadBitmapForOcr(doc)
            if (bmp == null) {
                onResult("Unable to render image for OCR.")
                return@launch
            }
            when (val res = geminiService.extractTextResult(bmp, ocrLanguage.value)) {
                is AiResult.Success -> {
                    bmp.recycle()
                    dao.updateOcrResult(doc.id, res.text, doc.summary, doc.ocrSummary)
                    setActiveDocument(doc.copy(extractedText = res.text))
                    onResult(res.text)
                }
                is AiResult.Failure -> {
                    bmp.recycle()
                    onResult(res.message)
                }
            }
        }
    }

    fun runAiOcrOnDocument(doc: ScannedDocument) {
        viewModelScope.launch {
            processingState.value = ProcessingState(isProcessing = true, statusText = "Extracting OCR text...")
            val bmp = loadBitmapForOcr(doc)
            if (bmp == null) {
                processingState.value = ProcessingState(isProcessing = false, errorMessage = "Could not load document image.")
                return@launch
            }
            when (val res = geminiService.extractTextResult(bmp, ocrLanguage.value)) {
                is AiResult.Success -> {
                    bmp.recycle()
                    val updated = doc.copy(extractedText = res.text, updatedAt = System.currentTimeMillis())
                    dao.updateDocument(updated)
                    setActiveDocument(updated)
                    processingState.value = ProcessingState(isProcessing = false, completedMessage = "OCR Text extracted successfully!")
                }
                is AiResult.Failure -> {
                    bmp.recycle()
                    processingState.value = ProcessingState(isProcessing = false, errorMessage = res.message)
                }
            }
        }
    }

    fun runAiSummarizeDocument(doc: ScannedDocument) {
        viewModelScope.launch {
            processingState.value = ProcessingState(isProcessing = true, statusText = "Generating summary...")
            val text = doc.extractedText ?: doc.title
            when (val res = geminiService.summarizeDocumentResult(text)) {
                is AiResult.Success -> {
                    val updated = doc.copy(summary = res.text, ocrSummary = res.text, updatedAt = System.currentTimeMillis())
                    dao.updateDocument(updated)
                    setActiveDocument(updated)
                    processingState.value = ProcessingState(isProcessing = false, completedMessage = "Summary ready!")
                }
                is AiResult.Failure -> {
                    processingState.value = ProcessingState(isProcessing = false, errorMessage = res.message)
                }
            }
        }
    }

    fun runAiTranslateDocument(doc: ScannedDocument, targetLang: String) {
        viewModelScope.launch {
            processingState.value = ProcessingState(isProcessing = true, statusText = "Translating to $targetLang...")
            val text = doc.extractedText ?: doc.title
            when (val res = geminiService.translateDocumentResult(text, targetLang)) {
                is AiResult.Success -> {
                    val updated = doc.copy(translatedText = res.text, updatedAt = System.currentTimeMillis())
                    dao.updateDocument(updated)
                    setActiveDocument(updated)
                    processingState.value = ProcessingState(isProcessing = false, completedMessage = "Translation complete!")
                }
                is AiResult.Failure -> {
                    processingState.value = ProcessingState(isProcessing = false, errorMessage = res.message)
                }
            }
        }
    }

    fun watermarkDocument(doc: ScannedDocument, watermarkText: String) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val src = File(doc.filePath)
            if (!src.exists()) return@launch
            processingState.value = ProcessingState(isProcessing = true, statusText = "Applying watermark...")
            val res = PdfToolsEngine.watermark(
                context = app,
                input = src,
                text = watermarkText.ifBlank { "CONFIDENTIAL" },
                opacity = 0.25f,
                sizePercent = 0.65f,
                rgb = Triple(128, 128, 128),
                diagonal = true,
                outputName = "${doc.title.removeSuffix(".pdf")}_Watermarked"
            )
            when (res) {
                is PdfOpResult.Success -> {
                    val out = res.files.first()
                    val updated = doc.copy(
                        id = 0L,
                        title = out.name,
                        filePath = out.absolutePath,
                        fileSizeBytes = out.length(),
                        updatedAt = System.currentTimeMillis()
                    )
                    val newId = dao.insertDocument(updated)
                    setActiveDocument(updated.copy(id = newId))
                    processingState.value = ProcessingState(isProcessing = false, completedMessage = "Watermark applied: ${out.name}")
                }
                is PdfOpResult.Failure -> {
                    processingState.value = ProcessingState(isProcessing = false, errorMessage = res.message)
                }
            }
        }
    }

    fun compressDocument(doc: ScannedDocument) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val src = File(doc.filePath)
            if (!src.exists()) return@launch
            processingState.value = ProcessingState(isProcessing = true, statusText = "Compressing PDF...")
            val res = PdfToolsEngine.compress(
                context = app,
                input = src,
                level = CompressLevel.BALANCED,
                outputName = "${doc.title.removeSuffix(".pdf")}_Compressed"
            )
            when (res) {
                is PdfOpResult.Success -> {
                    val out = res.files.first()
                    val updated = doc.copy(
                        id = 0L,
                        title = out.name,
                        filePath = out.absolutePath,
                        fileSizeBytes = out.length(),
                        updatedAt = System.currentTimeMillis()
                    )
                    val newId = dao.insertDocument(updated)
                    setActiveDocument(updated.copy(id = newId))
                    processingState.value = ProcessingState(isProcessing = false, completedMessage = res.note ?: "PDF compressed!")
                }
                is PdfOpResult.Failure -> {
                    processingState.value = ProcessingState(isProcessing = false, errorMessage = res.message)
                }
            }
        }
    }

    fun applyFilterToDocument(doc: ScannedDocument, filterName: String) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val inputFile = File(doc.filePath)
            if (inputFile.exists()) {
                val filteredFile = PdfEngine.applyFilterToPdf(app, inputFile, filterName)
                val updated = doc.copy(
                    filePath = filteredFile.absolutePath,
                    fileSizeBytes = filteredFile.length(),
                    updatedAt = System.currentTimeMillis()
                )
                dao.updateDocument(updated)
                setActiveDocument(updated)
            }
        }
    }

    fun exportAndShareDocumentWithOcr(doc: ScannedDocument, ocrMode: OcrPdfMode) {
        val app = getApplication<Application>()
        val file = File(doc.filePath)
        if (file.exists()) {
            PdfEngine.sharePdf(app, file, doc.title)
        }
    }

    fun exportOcrTextToPdfAndShare(title: String, text: String) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val docsDir = File(app.filesDir, "documents").apply { if (!exists()) mkdirs() }
            val fileName = PdfEngine.formatScanProFileName("pdf", docsDir)
            val pdfFile = PdfEngine.createPdfFromText(app, title, text, fileName)
            val doc = ScannedDocument(
                title = pdfFile.name,
                filePath = pdfFile.absolutePath,
                fileType = "PDF",
                fileSizeBytes = pdfFile.length(),
                pageCount = 1,
                extractedText = text,
                createdAt = System.currentTimeMillis()
            )
            addNewDocument(doc)
            PdfEngine.sharePdf(app, pdfFile, pdfFile.name)
        }
    }

    fun signDocument(doc: ScannedDocument, signatureBitmap: Bitmap) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val src = File(doc.filePath)
            if (!src.exists()) return@launch
            processingState.value = ProcessingState(isProcessing = true, statusText = "Applying signature...")
            val signedFile = withContext(Dispatchers.IO) {
                val count = PdfEngine.getPdfPageCount(app, src).coerceAtLeast(1)
                val pages = mutableListOf<Bitmap>()
                for (i in 0 until count) {
                    PdfEngine.renderPdfPageToBitmap(app, src, i)?.let { pages.add(it) }
                }
                if (pages.isEmpty()) return@withContext null
                val lastIdx = pages.lastIndex
                val lastPage = pages[lastIdx].copy(Bitmap.Config.ARGB_8888, true)
                val canvas = Canvas(lastPage)
                val maxW = lastPage.width * 0.30f
                val scale = min(maxW / signatureBitmap.width.coerceAtLeast(1), (lastPage.height * 0.15f) / signatureBitmap.height.coerceAtLeast(1))
                val dw = (signatureBitmap.width * scale).toInt().coerceAtLeast(1)
                val dh = (signatureBitmap.height * scale).toInt().coerceAtLeast(1)
                val left = (lastPage.width - dw - (lastPage.width * 0.05f)).toInt()
                val top = (lastPage.height - dh - (lastPage.height * 0.05f)).toInt()
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(signatureBitmap, null, Rect(left, top, left + dw, top + dh), paint)
                pages[lastIdx] = lastPage
                val out = PdfEngine.createPdfFromBitmaps(
                    app,
                    pages,
                    "${doc.title.removeSuffix(".pdf")}_Signed_${System.currentTimeMillis()}.pdf"
                )
                pages.forEach { it.recycle() }
                out
            }
            if (signedFile != null && signedFile.exists()) {
                val updated = doc.copy(
                    id = 0L,
                    title = signedFile.name,
                    filePath = signedFile.absolutePath,
                    fileSizeBytes = signedFile.length(),
                    category = "Signed Docs",
                    updatedAt = System.currentTimeMillis()
                )
                val newId = dao.insertDocument(updated)
                setActiveDocument(updated.copy(id = newId))
                processingState.value = ProcessingState(isProcessing = false, completedMessage = "Signed PDF saved!")
            } else {
                processingState.value = ProcessingState(isProcessing = false, errorMessage = "Unable to sign PDF.")
            }
        }
    }

    fun saveScannedDocument(
        title: String,
        category: String,
        includeOcr: Boolean,
        ocrMode: OcrPdfMode,
        filterMode: DocumentFilterMode,
        shareAfterSaving: Boolean,
        password: String?,
        onSaved: () -> Unit
    ) {
        viewModelScope.launch {
            processingState.value = ProcessingState(isProcessing = true, statusText = "Compiling PDF document...")
            try {
                val bitmaps = capturedBitmaps.value
                if (bitmaps.isEmpty()) {
                    processingState.value = ProcessingState(isProcessing = false, errorMessage = "No captured pages to save.")
                    return@launch
                }

                val app = getApplication<Application>()
                val ocrTexts: List<String?> = if (includeOcr) {
                    processingState.value = ProcessingState(
                        isProcessing = true,
                        statusText = "Reading text (OCR) from ${bitmaps.size} page(s)..."
                    )
                    val sem = Semaphore(3)
                    coroutineScope {
                        bitmaps.map { bmp ->
                            async(Dispatchers.Default) {
                                sem.withPermit {
                                    (geminiService.extractTextResult(bmp, ocrLanguage.value) as? AiResult.Success)?.text
                                }
                            }
                        }.awaitAll()
                    }
                } else {
                    emptyList()
                }

                val pages = bitmaps.mapIndexed { idx, bmp ->
                    ScannedPageData(
                        bitmap = bmp,
                        ocrText = ocrTexts.getOrNull(idx),
                        pageIndex = idx + 1,
                        filterMode = filterMode
                    )
                }

                val generatedPdf = PdfEngine.createPdfWithOcr(app, pages, title, if (includeOcr) ocrMode else OcrPdfMode.NONE)
                var finalPdf = generatedPdf
                var isActuallyLocked = false

                if (!password.isNullOrBlank()) {
                    val encRes = PdfToolsEngine.protect(
                        context = app,
                        input = generatedPdf,
                        password = password,
                        outputName = "${generatedPdf.nameWithoutExtension}_Locked"
                    )
                    if (encRes is PdfOpResult.Success && encRes.files.isNotEmpty()) {
                        finalPdf = encRes.files.first()
                        runCatching { generatedPdf.delete() }
                        isActuallyLocked = true
                    }
                }

                val combinedOcr = ocrTexts.filterNotNull().filter { it.isNotBlank() }.joinToString("\n\n").ifBlank { null }
                val newDoc = ScannedDocument(
                    title = finalPdf.name,
                    filePath = finalPdf.absolutePath,
                    fileType = "PDF",
                    fileSizeBytes = finalPdf.length(),
                    pageCount = bitmaps.size,
                    category = category,
                    extractedText = combinedOcr,
                    isLocked = isActuallyLocked,
                    password = null,
                    createdAt = System.currentTimeMillis()
                )

                val id = dao.insertDocument(newDoc)
                val savedDoc = newDoc.copy(id = id)
                setActiveDocument(savedDoc)
                clearCapturedBitmaps()

                if (shareAfterSaving) {
                    PdfEngine.sharePdf(app, finalPdf, savedDoc.title)
                }

                processingState.value = ProcessingState(isProcessing = false, completedMessage = "Document saved successfully!")
                onSaved()
            } catch (e: Exception) {
                processingState.value = ProcessingState(
                    isProcessing = false,
                    errorMessage = e.message ?: "Failed to save document. Please try again."
                )
            }
        }
    }

    fun renameDocument(doc: ScannedDocument, newName: String) {
        viewModelScope.launch {
            dao.updateDocument(doc.copy(title = newName, updatedAt = System.currentTimeMillis()))
        }
    }

    fun setActiveDocument(doc: ScannedDocument?) {
        activeDocument.value = doc
    }

    fun convertPdfToExcel(
        doc: ScannedDocument,
        onProgress: (Float, String) -> Unit,
        onComplete: (ScannedDocument, String) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                onProgress(0.1f, "Opening PDF document...")
                val context = getApplication<Application>()
                val inputFile = File(doc.filePath)
                if (!inputFile.exists()) {
                    onError("Source PDF file does not exist.")
                    return@launch
                }

                val totalPages = PdfEngine.getPdfPageCount(context, inputFile).coerceAtMost(5)
                val csvBuilder = StringBuilder()

                for (pageIdx in 0 until totalPages) {
                    onProgress(
                        0.2f + (0.6f * (pageIdx.toFloat() / totalPages.toFloat())),
                        "Analyzing Page ${pageIdx + 1} table structures..."
                    )
                    val bitmap = PdfEngine.renderPdfPageToBitmap(context, inputFile, pageIdx)
                    if (bitmap != null) {
                        val res = geminiService.extractTableDataResult(bitmap)
                        bitmap.recycle()
                        if (res is AiResult.Success && res.text.isNotBlank()) {
                            if (csvBuilder.isNotEmpty()) csvBuilder.append("\n\n")
                            csvBuilder.append(res.text)
                        }
                    }
                }

                val finalCsvContent = if (csvBuilder.isNotBlank()) {
                    csvBuilder.toString()
                } else {
                    "Item,Description,Record\n1,No clear tabular data detected,N/A"
                }

                onProgress(0.9f, "Generating spreadsheet file (.csv)...")
                val docsDir = File(context.filesDir, "spreadsheets").apply { if (!exists()) mkdirs() }
                val csvFile = File(docsDir, PdfEngine.formatScanProFileName("csv", docsDir))
                csvFile.writeText(finalCsvContent)

                val newDoc = ScannedDocument(
                    title = csvFile.name,
                    filePath = csvFile.absolutePath,
                    fileType = "CSV",
                    fileSizeBytes = csvFile.length(),
                    pageCount = 1,
                    category = "Spreadsheets",
                    extractedText = finalCsvContent,
                    createdAt = System.currentTimeMillis()
                )

                val id = dao.insertDocument(newDoc)
                val insertedDoc = newDoc.copy(id = id)
                setActiveDocument(insertedDoc)

                onProgress(1.0f, "Completed successfully!")
                onComplete(insertedDoc, finalCsvContent)
            } catch (e: Exception) {
                onError("Table extraction error: ${e.message}")
            }
        }
    }

    fun convertPdfToWord(
        doc: ScannedDocument,
        onProgress: (Float, String) -> Unit,
        onComplete: (ScannedDocument, String) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                onProgress(0.1f, "Opening PDF document...")
                val context = getApplication<Application>()
                val inputFile = File(doc.filePath)
                if (!inputFile.exists()) {
                    onError("Source PDF file does not exist.")
                    return@launch
                }

                val totalPages = PdfEngine.getPdfPageCount(context, inputFile).coerceAtMost(5)
                val docTextBuilder = StringBuilder()

                for (pageIdx in 0 until totalPages) {
                    onProgress(
                        0.2f + (0.6f * (pageIdx.toFloat() / totalPages.toFloat())),
                        "Transcribing Page ${pageIdx + 1}..."
                    )
                    val bitmap = PdfEngine.renderPdfPageToBitmap(context, inputFile, pageIdx)
                    if (bitmap != null) {
                        val res = geminiService.extractTextResult(bitmap, ocrLanguage.value)
                        bitmap.recycle()
                        if (res is AiResult.Success && res.text.isNotBlank()) {
                            if (docTextBuilder.isNotEmpty()) docTextBuilder.append("\n\n")
                            docTextBuilder.append("--- PAGE ${pageIdx + 1} ---\n\n")
                            docTextBuilder.append(res.text)
                        }
                    }
                }

                val fullText = docTextBuilder.toString().ifBlank { "No text content detected in document." }
                onProgress(0.85f, "Assembling Microsoft Word (.docx) document...")

                val wordDir = File(context.filesDir, "word_documents").apply { if (!exists()) mkdirs() }
                val docxFile = PdfEngine.createDocxFile(
                    context = context,
                    title = doc.title.substringBeforeLast("."),
                    bodyText = fullText,
                    outputFileName = PdfEngine.formatScanProFileName("docx", wordDir)
                )

                val newDoc = ScannedDocument(
                    title = docxFile.name,
                    filePath = docxFile.absolutePath,
                    fileType = "DOCX",
                    fileSizeBytes = docxFile.length(),
                    pageCount = totalPages,
                    category = "Word Documents",
                    extractedText = fullText,
                    createdAt = System.currentTimeMillis()
                )

                val id = dao.insertDocument(newDoc)
                val insertedDoc = newDoc.copy(id = id)
                setActiveDocument(insertedDoc)

                onProgress(1.0f, "Completed successfully!")
                onComplete(insertedDoc, fullText)
            } catch (e: Exception) {
                onError("Word extraction error: ${e.message}")
            }
        }
    }
}
