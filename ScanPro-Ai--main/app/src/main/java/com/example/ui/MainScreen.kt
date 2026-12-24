package com.example.ui

import android.app.Activity
import android.graphics.Bitmap
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.ScannedDocument
import com.example.ui.screens.AiChatScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DocumentEditorScreen
import com.example.ui.screens.DocumentExportScreen
import com.example.ui.screens.DocumentPreviewScreen
import com.example.ui.screens.EpubZipScreen
import com.example.ui.screens.ExcelEditorScreen
import com.example.ui.screens.FileManagerScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ImageEditorScreen
import com.example.ui.screens.ImportFilesScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PdfViewerEditorScreen
import com.example.ui.screens.PresentationViewerScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ScannerCameraScreen
import com.example.ui.screens.SetupWizardScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.TextCodeEditorScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.screens.WordEditorScreen
import com.example.util.BiometricHelper
import kotlinx.coroutines.launch

enum class AppDestination {
    SPLASH,
    ONBOARDING,
    AUTH,
    SETUP_WIZARD,
    MAIN_TABS,
    SCANNER_CAMERA,
    DOCUMENT_EDITOR,
    DOCUMENT_EXPORT,
    AI_CHAT,
    PDF_EDITOR,
    WORD_EDITOR,
    EXCEL_EDITOR,
    PRESENTATION_VIEWER,
    IMAGE_EDITOR,
    TEXT_CODE_EDITOR,
    EPUB_READER,
    ZIP_MANAGER,
    DOC_PREVIEW,
    IMPORT_FILES
}

@Composable
fun MainScreen(viewModel: ScanProViewModel = viewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isSetupCompleted by viewModel.isSetupWizardCompleted.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()

    var currentDestination by remember { mutableStateOf(AppDestination.SPLASH) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var activeToolFromScanner by remember { mutableStateOf<String?>(null) }
    var isOnboardingGoogleLoading by remember { mutableStateOf(false) }

    var exportPagesList by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var exportDocTitle by remember { mutableStateOf("ScanPro_Document") }

    var isCollageEditing by remember { mutableStateOf(false) }

    val appLockEnabled by viewModel.appLockEnabled.collectAsState()
    var appLockPassed by remember { mutableStateOf(false) }

    val activity = context as? Activity

    // C3 Security Fix: Set FLAG_SECURE on window while lock screen is active
    DisposableEffect(appLockEnabled, appLockPassed) {
        if (appLockEnabled && !appLockPassed) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    LaunchedEffect(currentDestination) {
        if (currentDestination == AppDestination.MAIN_TABS && exportPagesList.isNotEmpty()) {
            exportPagesList = emptyList()
        }
    }

    DisposableEffect(Unit) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                appLockPassed = false
            }
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(observer)
        onDispose {
            ProcessLifecycleOwner.get().lifecycle.removeObserver(observer)
        }
    }

    val isPreAuthScreen = currentDestination in setOf(
        AppDestination.SPLASH,
        AppDestination.ONBOARDING,
        AppDestination.AUTH,
        AppDestination.SETUP_WIZARD
    )

    BackHandler(
        enabled = !isPreAuthScreen &&
            (currentDestination != AppDestination.MAIN_TABS || selectedTab != 0)
    ) {
        if (currentDestination != AppDestination.MAIN_TABS) {
            currentDestination = AppDestination.MAIN_TABS
        } else if (selectedTab != 0) {
            selectedTab = 0
        }
    }

    val openDocumentDedicated: (ScannedDocument) -> Unit = { doc ->
        viewModel.setActiveDocument(doc)
        val ext = doc.fileType.uppercase()
        currentDestination = when {
            ext.contains("XLS") || ext.contains("CSV") -> AppDestination.EXCEL_EDITOR
            ext.contains("DOC") || ext.contains("TXT") || ext.contains("RTF") -> AppDestination.WORD_EDITOR
            ext.contains("PPT") -> AppDestination.PRESENTATION_VIEWER
            ext.contains("JSON") || ext.contains("HTML") || ext.contains("XML") -> AppDestination.TEXT_CODE_EDITOR
            ext.contains("EPUB") -> AppDestination.EPUB_READER
            ext.contains("ZIP") -> AppDestination.ZIP_MANAGER
            else -> AppDestination.DOC_PREVIEW
        }
    }

    // "Open with / Share to ScanPro": bahar se aayi files import karke khol do (lock pass hone ke baad)
    val incomingUris by viewModel.incomingUris.collectAsState()
    LaunchedEffect(incomingUris, currentDestination, appLockEnabled, appLockPassed) {
        if (incomingUris.isNotEmpty() &&
            currentDestination == AppDestination.MAIN_TABS &&
            (!appLockEnabled || appLockPassed)
        ) {
            val uris = incomingUris
            viewModel.clearIncomingUris()
            val doc = viewModel.importExternalUris(uris)
            if (doc != null) {
                Toast.makeText(context, "Imported ${uris.size} file(s)", Toast.LENGTH_SHORT).show()
                openDocumentDedicated(doc)
            } else {
                Toast.makeText(context, "Could not import the shared file(s).", Toast.LENGTH_SHORT).show()
            }
        }
    }

    when (currentDestination) {
        AppDestination.SPLASH -> {
            SplashScreen(
                onSplashFinished = {
                    currentDestination = when {
                        currentUser != null && isSetupCompleted -> AppDestination.MAIN_TABS
                        currentUser != null -> AppDestination.SETUP_WIZARD
                        else -> AppDestination.ONBOARDING
                    }
                }
            )
        }

        AppDestination.ONBOARDING -> {
            OnboardingScreen(
                onFinishOnboarding = {
                    currentDestination = AppDestination.AUTH
                },
                isGoogleLoading = isOnboardingGoogleLoading,
                onGoogleSignInClicked = {
                    val act = context as? Activity
                    if (act == null) {
                        Toast.makeText(context, "Unable to start Google Sign-In.", Toast.LENGTH_SHORT).show()
                        currentDestination = AppDestination.AUTH
                    } else {
                        isOnboardingGoogleLoading = true
                        scope.launch {
                            val err = viewModel.authRepository.signInWithGoogle(act)
                            isOnboardingGoogleLoading = false
                            if (err == null) {
                                currentDestination = if (isSetupCompleted) {
                                    AppDestination.MAIN_TABS
                                } else {
                                    AppDestination.SETUP_WIZARD
                                }
                            } else {
                                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                                currentDestination = AppDestination.AUTH
                            }
                        }
                    }
                }
            )
        }

        AppDestination.AUTH -> {
            AuthScreen(
                authRepository = viewModel.authRepository,
                onAuthSuccess = {
                    currentDestination = if (!isSetupCompleted) {
                        AppDestination.SETUP_WIZARD
                    } else {
                        AppDestination.MAIN_TABS
                    }
                }
            )
        }

        AppDestination.SETUP_WIZARD -> {
            SetupWizardScreen(
                onSetupComplete = {
                    viewModel.markSetupWizardCompleted(true)
                    currentDestination = AppDestination.MAIN_TABS
                }
            )
        }

        AppDestination.SCANNER_CAMERA -> {
            ScannerCameraScreen(
                viewModel = viewModel,
                onCloseScanner = {
                    activeToolFromScanner = null
                    currentDestination = AppDestination.MAIN_TABS
                },
                onNavigateToEditor = {
                    currentDestination = AppDestination.DOCUMENT_EDITOR
                },
                onOpenToolDedicated = { toolId ->
                    when (toolId) {
                        "import_files_screen" -> currentDestination = AppDestination.IMPORT_FILES
                        "ai_chat" -> currentDestination = AppDestination.AI_CHAT
                        else -> {
                            activeToolFromScanner = toolId
                            selectedTab = 3
                            currentDestination = AppDestination.MAIN_TABS
                        }
                    }
                }
            )
        }

        AppDestination.DOCUMENT_EDITOR -> {
            DocumentEditorScreen(
                viewModel = viewModel,
                onBackToCamera = {
                    if (isCollageEditing) {
                        isCollageEditing = false
                        activeToolFromScanner = "collage"
                        selectedTab = 3
                        currentDestination = AppDestination.MAIN_TABS
                    } else {
                        currentDestination = AppDestination.SCANNER_CAMERA
                    }
                },
                onAddMorePages = {
                    currentDestination = AppDestination.SCANNER_CAMERA
                },
                onProceedToExport = { renderedPages, docTitle ->
                    if (isCollageEditing) {
                        isCollageEditing = false
                        viewModel.applyEditedBitmapsToCollage(renderedPages)
                        activeToolFromScanner = "collage"
                        selectedTab = 3
                        currentDestination = AppDestination.MAIN_TABS
                    } else {
                        exportPagesList = renderedPages
                        exportDocTitle = docTitle
                        currentDestination = AppDestination.DOCUMENT_EXPORT
                    }
                },
                onExtractTextClicked = { doc ->
                    openDocumentDedicated(doc)
                }
            )
        }

        AppDestination.DOCUMENT_EXPORT -> {
            DocumentExportScreen(
                viewModel = viewModel,
                pages = exportPagesList,
                initialTitle = exportDocTitle,
                onBackToEditor = {
                    currentDestination = AppDestination.DOCUMENT_EDITOR
                },
                onDoneOpenDocument = { doc ->
                    exportPagesList = emptyList()
                    openDocumentDedicated(doc)
                }
            )
        }

        AppDestination.DOC_PREVIEW -> {
            DocumentPreviewScreen(
                viewModel = viewModel,
                onBackClicked = {
                    currentDestination = AppDestination.MAIN_TABS
                },
                onNavigateToCamera = {
                    currentDestination = AppDestination.SCANNER_CAMERA
                },
                onNavigateToEditor = {
                    currentDestination = AppDestination.DOCUMENT_EDITOR
                },
                onNavigateToAiChat = {
                    currentDestination = AppDestination.AI_CHAT
                },
                onNavigateToTool = { toolId ->
                    activeToolFromScanner = toolId
                    selectedTab = 3
                    currentDestination = AppDestination.MAIN_TABS
                },
                onOpenConvertedDoc = openDocumentDedicated
            )
        }

        AppDestination.IMPORT_FILES -> {
            ImportFilesScreen(
                viewModel = viewModel,
                onBackClicked = { currentDestination = AppDestination.SCANNER_CAMERA },
                onDocumentImported = { doc ->
                    openDocumentDedicated(doc)
                }
            )
        }

        AppDestination.AI_CHAT -> {
            val isImeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (!isImeOpen) {
                        BottomNavWithCenterFab(
                            selectedTab = selectedTab,
                            onTabSelected = { tab ->
                                activeToolFromScanner = null
                                selectedTab = tab
                                currentDestination = AppDestination.MAIN_TABS
                            },
                            onCenterScanClicked = {
                                activeToolFromScanner = null
                                currentDestination = AppDestination.SCANNER_CAMERA
                            }
                        )
                    }
                }
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = if (isImeOpen) 0.dp else padding.calculateBottomPadding())
                        .statusBarsPadding()
                ) {
                    AiChatScreen(viewModel = viewModel)
                }
            }
        }

        AppDestination.PDF_EDITOR -> {
            PdfViewerEditorScreen(
                viewModel = viewModel,
                onBackClicked = { currentDestination = AppDestination.MAIN_TABS }
            )
        }

        AppDestination.WORD_EDITOR -> {
            WordEditorScreen(
                viewModel = viewModel,
                onBackClicked = { currentDestination = AppDestination.MAIN_TABS }
            )
        }

        AppDestination.EXCEL_EDITOR -> {
            ExcelEditorScreen(
                viewModel = viewModel,
                onBackClicked = { currentDestination = AppDestination.MAIN_TABS }
            )
        }

        AppDestination.PRESENTATION_VIEWER -> {
            PresentationViewerScreen(
                viewModel = viewModel,
                onBackClicked = { currentDestination = AppDestination.MAIN_TABS }
            )
        }

        AppDestination.IMAGE_EDITOR -> {
            ImageEditorScreen(
                viewModel = viewModel,
                onBackClicked = { currentDestination = AppDestination.MAIN_TABS }
            )
        }

        AppDestination.TEXT_CODE_EDITOR -> {
            TextCodeEditorScreen(
                viewModel = viewModel,
                onBackClicked = { currentDestination = AppDestination.MAIN_TABS }
            )
        }

        AppDestination.EPUB_READER, AppDestination.ZIP_MANAGER -> {
            EpubZipScreen(
                viewModel = viewModel,
                onBackClicked = { currentDestination = AppDestination.MAIN_TABS }
            )
        }

        AppDestination.MAIN_TABS -> {
            if (appLockEnabled && !appLockPassed) {
                AppLockScreen(
                    onUnlock = { pin -> viewModel.verifyAppLockPin(pin) },
                    onUnlocked = { appLockPassed = true }
                )
            } else {
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        BottomNavWithCenterFab(
                            selectedTab = selectedTab,
                            onTabSelected = {
                                activeToolFromScanner = null
                                selectedTab = it
                            },
                            onCenterScanClicked = {
                                activeToolFromScanner = null
                                currentDestination = AppDestination.SCANNER_CAMERA
                            }
                        )
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = innerPadding.calculateBottomPadding())
                            .statusBarsPadding()
                    ) {
                        when (selectedTab) {
                            0 -> HomeScreen(
                                viewModel = viewModel,
                                onNavigateToScan = { currentDestination = AppDestination.SCANNER_CAMERA },
                                onNavigateToAiChat = { currentDestination = AppDestination.AI_CHAT },
                                onNavigateToDocPreview = openDocumentDedicated,
                                onNavigateToTools = {
                                    activeToolFromScanner = null
                                    selectedTab = 3
                                },
                                onImportFileClicked = { currentDestination = AppDestination.IMPORT_FILES },
                                onNavigateToProfile = { selectedTab = 4 },
                                onNavigateToFiles = {
                                    activeToolFromScanner = null
                                    selectedTab = 1
                                },
                                onOpenToolDirect = { toolId ->
                                    activeToolFromScanner = toolId
                                    selectedTab = 3
                                }
                            )

                            1 -> FileManagerScreen(
                                viewModel = viewModel,
                                onOpenDocument = openDocumentDedicated
                            )

                            3 -> ToolsScreen(
                                viewModel = viewModel,
                                initialToolId = activeToolFromScanner,
                                onNavigateToDocPreview = openDocumentDedicated,
                                onNavigateToCamera = { currentDestination = AppDestination.SCANNER_CAMERA },
                                onNavigateToAiChat = { currentDestination = AppDestination.AI_CHAT },
                                onLaunchCollageEditor = {
                                    isCollageEditing = true
                                    currentDestination = AppDestination.DOCUMENT_EDITOR
                                },
                                onOpenPdfEditor = { doc ->
                                    viewModel.activeDocument.value = doc
                                    currentDestination = AppDestination.PDF_EDITOR
                                }
                            )

                            4 -> ProfileScreen(
                                viewModel = viewModel,
                                onNavigateToAuth = { currentDestination = AppDestination.AUTH },
                                onNavigateToSetupWizard = { currentDestination = AppDestination.SETUP_WIZARD }
                            )

                            else -> HomeScreen(
                                viewModel = viewModel,
                                onNavigateToScan = { currentDestination = AppDestination.SCANNER_CAMERA },
                                onNavigateToAiChat = { currentDestination = AppDestination.AI_CHAT },
                                onNavigateToDocPreview = openDocumentDedicated,
                                onNavigateToTools = { selectedTab = 3 },
                                onImportFileClicked = { currentDestination = AppDestination.IMPORT_FILES },
                                onNavigateToProfile = { selectedTab = 4 },
                                onNavigateToFiles = { selectedTab = 1 },
                                onOpenToolDirect = { toolId ->
                                    activeToolFromScanner = toolId
                                    selectedTab = 3
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BottomNavWithCenterFab(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onCenterScanClicked: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        NavigationBar(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.primary,
            windowInsets = WindowInsets(0, 0, 0, 0),
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
        ) {
            val primaryColor = MaterialTheme.colorScheme.primary
            val unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
            val indicatorColor = MaterialTheme.colorScheme.primaryContainer

            NavigationBarItem(
                selected = selectedTab == 0,
                onClick = { onTabSelected(0) },
                icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                label = { Text("HOME", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = primaryColor,
                    selectedTextColor = primaryColor,
                    indicatorColor = indicatorColor,
                    unselectedIconColor = unselectedColor,
                    unselectedTextColor = unselectedColor
                )
            )

            NavigationBarItem(
                selected = selectedTab == 1,
                onClick = { onTabSelected(1) },
                icon = { Icon(Icons.Default.Folder, contentDescription = "Files") },
                label = { Text("FILES", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = primaryColor,
                    selectedTextColor = primaryColor,
                    indicatorColor = indicatorColor,
                    unselectedIconColor = unselectedColor,
                    unselectedTextColor = unselectedColor
                )
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .align(Alignment.CenterVertically),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.background)
                        .border(3.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .clickable { onCenterScanClicked() },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.secondary
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.DocumentScanner,
                            contentDescription = "Scan",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }

            NavigationBarItem(
                selected = selectedTab == 3,
                onClick = { onTabSelected(3) },
                icon = { Icon(Icons.Default.Build, contentDescription = "Tools") },
                label = { Text("TOOLS", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = primaryColor,
                    selectedTextColor = primaryColor,
                    indicatorColor = indicatorColor,
                    unselectedIconColor = unselectedColor,
                    unselectedTextColor = unselectedColor
                )
            )

            NavigationBarItem(
                selected = selectedTab == 4,
                onClick = { onTabSelected(4) },
                icon = { Icon(Icons.Default.Person, contentDescription = "Profile") },
                label = { Text("USER", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = primaryColor,
                    selectedTextColor = primaryColor,
                    indicatorColor = indicatorColor,
                    unselectedIconColor = unselectedColor,
                    unselectedTextColor = unselectedColor
                )
            )
        }
    }
}

@Composable
private fun AppLockScreen(
    onUnlock: (String) -> Boolean,
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val fragmentActivity = context as? FragmentActivity
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("Incorrect PIN, try again.") }

    val hasBiometric = remember { BiometricHelper.isBiometricAvailable(context) }

    fun triggerBiometric() {
        if (fragmentActivity != null && hasBiometric) {
            BiometricHelper.showBiometricPrompt(
                activity = fragmentActivity,
                title = "Unlock ScanPro AI",
                subtitle = "Scan your fingerprint or face to open your vault",
                negativeButtonText = "Use PIN",
                onSuccess = { onUnlocked() },
                onError = { err ->
                    errorMessage = err
                    error = true
                }
            )
        }
    }

    LaunchedEffect(hasBiometric) {
        if (hasBiometric) {
            triggerBiometric()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            Icon(
                Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                "Enter your PIN to unlock ScanPro AI",
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
            Spacer(modifier = Modifier.height(20.dp))
            OutlinedTextField(
                value = pin,
                onValueChange = {
                    if (it.length <= 6) {
                        pin = it.filter { c -> c.isDigit() }
                        error = false
                    }
                },
                label = { Text("PIN") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                isError = error,
                modifier = Modifier.fillMaxWidth(0.75f)
            )
            if (error) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(errorMessage, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, textAlign = TextAlign.Center)
            }
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = {
                    if (onUnlock(pin)) {
                        onUnlocked()
                    } else {
                        errorMessage = "Incorrect PIN, try again."
                        error = true
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.fillMaxWidth(0.75f)
            ) {
                Text("Unlock", fontWeight = FontWeight.Bold)
            }

            // F6 Feature: Dedicated Biometric Fingerprint sensor button
            if (hasBiometric) {
                Spacer(modifier = Modifier.height(18.dp))
                IconButton(
                    onClick = { triggerBiometric() },
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Icon(
                        imageVector = Icons.Default.Fingerprint,
                        contentDescription = "Unlock with Biometrics",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Touch sensor to unlock",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
