package com.example.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AnalysisUiState
import com.example.model.DiagnosisResult
import com.example.model.LocalizedCopy
import com.example.model.MainTab
import com.example.model.copyFor
import com.example.ui.components.ScanningOverlayScreen
import com.example.ui.screens.AnalysisErrorScreen
import com.example.ui.screens.AnalysisResultScreen
import com.example.ui.screens.GuideScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.ScanHomeScreen
import com.example.ui.viewmodel.CropDoctorViewModel
import java.io.File

@Composable
fun CropDoctorApp(
    viewModel: CropDoctorViewModel
) {
    val context = LocalContext.current
    val language by viewModel.language.collectAsStateWithLifecycle()
    val copy = remember(language) { copyFor(language) }
    val selectedCropId by viewModel.selectedCropId.collectAsStateWithLifecycle()
    val historyItems by viewModel.historyItems.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val analysisState by viewModel.analysisState.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()

    var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uriStr = pendingCameraUriString
        pendingCameraUriString = null
        if (success && !uriStr.isNullOrBlank()) {
            viewModel.onPhotoSelected(Uri.parse(uriStr))
        }
    }

    val legacyGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (uri != null) {
            viewModel.onPhotoSelected(uri)
        }
    }

    val launchCamera = {
        try {
            val uri = createTempCameraUri(context)
            pendingCameraUriString = uri.toString()
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            pendingCameraUriString = null
            viewModel.showBannerMessage("Camera could not open: ${e.localizedMessage ?: e.javaClass.simpleName}")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCamera()
        } else {
            viewModel.showCameraPermissionMessage()
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.onPhotoSelected(uri)
        }
    }

    val onTakePhotoClick = {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            launchCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val onChoosePhotoClick: () -> Unit = {
        try {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } catch (_: Exception) {
            val fallbackIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "image/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
            runCatching { legacyGalleryLauncher.launch(fallbackIntent) }
                .onFailure { e ->
                    viewModel.showBannerMessage("Gallery could not open: ${e.localizedMessage ?: e.javaClass.simpleName}")
                }
        }
    }

    val onCallHelpline = {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:18001801551"))
        runCatching { context.startActivity(intent) }
    }

    // Proper BackHandler for sub-screens and secondary tabs
    BackHandler(enabled = analysisState !is AnalysisUiState.Idle) {
        viewModel.dismissAnalysisOverlay()
    }
    BackHandler(enabled = analysisState is AnalysisUiState.Idle && activeTab != MainTab.SCAN) {
        viewModel.selectTab(MainTab.SCAN)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        when (val state = analysisState) {
            is AnalysisUiState.Analyzing -> {
                Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { innerPadding ->
                    ScanningOverlayScreen(
                        photoPath = state.photoPath,
                        copy = copy,
                        onCancel = { viewModel.cancelAnalysis() },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }

            is AnalysisUiState.Result -> {
                val resultCopy = copyFor(state.language)
                Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        AnalysisResultScreen(
                            photoPath = state.photoPath,
                            diagnosis = state.diagnosis,
                            copy = resultCopy,
                            onBack = { viewModel.dismissAnalysisOverlay() },
                            onScanAnother = {
                                viewModel.dismissAnalysisOverlay()
                                onTakePhotoClick()
                            },
                            onShare = { shareDiagnosis(context, state.diagnosis, resultCopy) },
                            onCallHelpline = { onCallHelpline() },
                            modifier = Modifier.widthIn(max = 680.dp)
                        )
                    }
                }
            }

            is AnalysisUiState.Error -> {
                Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { innerPadding ->
                    AnalysisErrorScreen(
                        message = state.message,
                        photoPath = state.photoPath,
                        debugDetail = state.debugDetail,
                        copy = copy,
                        onRetry = state.photoPath?.let { path -> { viewModel.retryLastPhoto(path) } },
                        onBack = { viewModel.dismissAnalysisOverlay() },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }

            AnalysisUiState.Idle -> {
                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        if (!useRail) {
                            CropDoctorBottomBar(
                                activeTab = activeTab,
                                copy = copy,
                                onSelectTab = viewModel::selectTab
                            )
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useRail) {
                            CropDoctorNavRail(
                                activeTab = activeTab,
                                copy = copy,
                                onSelectTab = viewModel::selectTab
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Crossfade(
                                targetState = activeTab,
                                label = "tab_crossfade",
                                modifier = Modifier.widthIn(max = 700.dp)
                            ) { tab ->
                                when (tab) {
                                    MainTab.SCAN -> ScanHomeScreen(
                                        language = language,
                                        copy = copy,
                                        selectedCropId = selectedCropId,
                                        recentScans = historyItems,
                                        bannerMessage = bannerMessage,
                                        onSelectLanguage = viewModel::selectLanguage,
                                        onSelectCrop = viewModel::selectCrop,
                                        onTakePhotoClick = onTakePhotoClick,
                                        onChoosePhotoClick = onChoosePhotoClick,
                                        onOpenScan = viewModel::openHistoryItem,
                                        onSeeAllHistory = { viewModel.selectTab(MainTab.HISTORY) },
                                        onCallHelpline = { onCallHelpline() },
                                        onDismissBanner = viewModel::clearBanner
                                    )

                                    MainTab.HISTORY -> HistoryScreen(
                                        items = historyItems,
                                        copy = copy,
                                        onOpenItem = viewModel::openHistoryItem,
                                        onDeleteItem = viewModel::deleteHistoryItem,
                                        onClearAll = viewModel::clearAllHistory,
                                        onStartScan = { viewModel.selectTab(MainTab.SCAN) }
                                    )

                                    MainTab.GUIDE -> GuideScreen(
                                        language = language,
                                        copy = copy,
                                        onSelectLanguage = viewModel::selectLanguage,
                                        onCallHelpline = { onCallHelpline() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CropDoctorBottomBar(
    activeTab: MainTab,
    copy: LocalizedCopy,
    onSelectTab: (MainTab) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        NavigationBarItem(
            selected = activeTab == MainTab.SCAN,
            onClick = { onSelectTab(MainTab.SCAN) },
            icon = {
                Icon(
                    imageVector = if (activeTab == MainTab.SCAN) {
                        Icons.Rounded.DocumentScanner
                    } else Icons.Outlined.DocumentScanner,
                    contentDescription = copy.tabScan
                )
            },
            label = { Text(copy.tabScan) },
            modifier = Modifier.testTag("nav_tab_scan")
        )
        NavigationBarItem(
            selected = activeTab == MainTab.HISTORY,
            onClick = { onSelectTab(MainTab.HISTORY) },
            icon = {
                Icon(
                    imageVector = if (activeTab == MainTab.HISTORY) {
                        Icons.Rounded.History
                    } else Icons.Outlined.History,
                    contentDescription = copy.tabHistory
                )
            },
            label = { Text(copy.tabHistory) },
            modifier = Modifier.testTag("nav_tab_history")
        )
        NavigationBarItem(
            selected = activeTab == MainTab.GUIDE,
            onClick = { onSelectTab(MainTab.GUIDE) },
            icon = {
                Icon(
                    imageVector = if (activeTab == MainTab.GUIDE) {
                        Icons.Rounded.MenuBook
                    } else Icons.Outlined.MenuBook,
                    contentDescription = copy.tabGuide
                )
            },
            label = { Text(copy.tabGuide) },
            modifier = Modifier.testTag("nav_tab_guide")
        )
    }
}

@Composable
private fun CropDoctorNavRail(
    activeTab: MainTab,
    copy: LocalizedCopy,
    onSelectTab: (MainTab) -> Unit
) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        NavigationRailItem(
            selected = activeTab == MainTab.SCAN,
            onClick = { onSelectTab(MainTab.SCAN) },
            icon = {
                Icon(
                    imageVector = if (activeTab == MainTab.SCAN) {
                        Icons.Rounded.DocumentScanner
                    } else Icons.Outlined.DocumentScanner,
                    contentDescription = copy.tabScan
                )
            },
            label = { Text(copy.tabScan) },
            modifier = Modifier.testTag("rail_tab_scan")
        )
        NavigationRailItem(
            selected = activeTab == MainTab.HISTORY,
            onClick = { onSelectTab(MainTab.HISTORY) },
            icon = {
                Icon(
                    imageVector = if (activeTab == MainTab.HISTORY) {
                        Icons.Rounded.History
                    } else Icons.Outlined.History,
                    contentDescription = copy.tabHistory
                )
            },
            label = { Text(copy.tabHistory) },
            modifier = Modifier.testTag("rail_tab_history")
        )
        NavigationRailItem(
            selected = activeTab == MainTab.GUIDE,
            onClick = { onSelectTab(MainTab.GUIDE) },
            icon = {
                Icon(
                    imageVector = if (activeTab == MainTab.GUIDE) {
                        Icons.Rounded.MenuBook
                    } else Icons.Outlined.MenuBook,
                    contentDescription = copy.tabGuide
                )
            },
            label = { Text(copy.tabGuide) },
            modifier = Modifier.testTag("rail_tab_guide")
        )
    }
}

private fun createTempCameraUri(context: Context): Uri {
    val dir = File(context.cacheDir, "cam").apply { mkdirs() }
    val file = File(dir, "shot_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

private fun shareDiagnosis(
    context: Context,
    diagnosis: DiagnosisResult,
    copy: LocalizedCopy
) {
    val text = if (diagnosis.healthy) {
        buildString {
            append(copy.healthy)
            if (diagnosis.crop.isNotBlank()) append(" — ${diagnosis.crop}")
            append("\n")
            append(diagnosis.diseaseName.ifBlank { copy.healthyMsg })
            append("\n(${copy.conf}: ${diagnosis.confidence}%)")
        }
    } else {
        buildString {
            append(diagnosis.diseaseName.ifBlank { copy.problem })
            if (diagnosis.crop.isNotBlank()) append(" (${diagnosis.crop})")
            append("\n\n")
            if (diagnosis.organic.isNotBlank()) append("${copy.organic}: ${diagnosis.organic}\n")
            if (diagnosis.chemical.isNotBlank()) append("${copy.chemical}: ${diagnosis.chemical}\n")
            if (diagnosis.dose.isNotBlank()) append("${copy.dose}: ${diagnosis.dose}\n")
            if (diagnosis.quantity.isNotBlank()) append("${copy.qty}: ${diagnosis.quantity}\n")
            if (diagnosis.shop.isNotBlank()) append("${copy.shop}: ${diagnosis.shop}\n")
            if (diagnosis.price.isNotBlank()) append("${copy.price}: ${diagnosis.price}\n")
            append("\n${copy.conf}: ${diagnosis.confidence}%")
            append("\n${copy.helplineTitle}: ${copy.helplineNumber}")
        }
    }
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val chooser = Intent.createChooser(sendIntent, copy.shareChooserTitle)
    runCatching { context.startActivity(chooser) }
}
