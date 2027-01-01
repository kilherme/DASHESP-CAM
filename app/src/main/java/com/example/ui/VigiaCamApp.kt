package com.example.ui

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.screens.CameraScreen
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.LocalDashcamAccents
import com.example.ui.theme.VigiaCamTheme

@Composable
fun VigiaCamApp(
    viewModel: DashcamViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val snackbarHostState = remember { SnackbarHostState() }

    // Keep screen awake while continuously recording
    DisposableEffect(uiState.isRecording) {
        val window = (view.context as? Activity)?.window
        if (uiState.isRecording) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.dismissSnackbar()
    }

    val forceDark = uiState.currentTab == AppTab.CAMERA || uiState.activePlayerClip != null

    VigiaCamTheme(
        themeMode = uiState.settings.themeMode,
        forceDarkChrome = forceDark,
    ) {
        val accents = LocalDashcamAccents.current
        val activeClip = uiState.activePlayerClip

        if (activeClip != null) {
            VideoPlayerScreen(
                clip = activeClip,
                onBack = { viewModel.closePlayer() },
                onToggleProtect = { viewModel.toggleClipProtection(it) },
                onShare = { viewModel.shareClip(context, it) },
                onDelete = { viewModel.deleteClip(it) },
            )
            return@VigiaCamTheme
        }

        // Navigate back to Camera tab from secondary tabs
        BackHandler(enabled = uiState.currentTab != AppTab.CAMERA) {
            viewModel.selectTab(AppTab.CAMERA)
        }

        val navItems = remember {
            listOf(
                NavItem(
                    tab = AppTab.CAMERA,
                    labelRes = R.string.nav_camera,
                    selectedIcon = Icons.Rounded.Videocam,
                    unselectedIcon = Icons.Outlined.Videocam,
                    testTag = "nav_camera_tab"
                ),
                NavItem(
                    tab = AppTab.GALLERY,
                    labelRes = R.string.nav_gallery,
                    selectedIcon = Icons.Rounded.VideoLibrary,
                    unselectedIcon = Icons.Outlined.VideoLibrary,
                    testTag = "nav_gallery_tab"
                ),
                NavItem(
                    tab = AppTab.SETTINGS,
                    labelRes = R.string.nav_settings,
                    selectedIcon = Icons.Rounded.Settings,
                    unselectedIcon = Icons.Outlined.Settings,
                    testTag = "nav_settings_tab"
                )
            )
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            windowInsets = WindowInsets.navigationBars,
                        ) {
                            navItems.forEach { item ->
                                val selected = uiState.currentTab == item.tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(item.tab) },
                                    icon = {
                                        if (item.tab == AppTab.GALLERY && uiState.storageStats.criticalClips > 0) {
                                            BadgedBox(
                                                badge = {
                                                    Badge(containerColor = accents.amber, contentColor = MaterialTheme.colorScheme.onSecondary) {
                                                        Text("${uiState.storageStats.criticalClips}")
                                                    }
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                    contentDescription = stringResource(item.labelRes)
                                                )
                                            }
                                        } else {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = stringResource(item.labelRes)
                                            )
                                        }
                                    },
                                    label = { Text(stringResource(item.labelRes)) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = accents.cyan,
                                        selectedTextColor = accents.cyan,
                                        indicatorColor = accents.cyanContainer,
                                    ),
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            windowInsets = WindowInsets.navigationBars,
                        ) {
                            Spacer(Modifier.weight(1f))
                            navItems.forEach { item ->
                                val selected = uiState.currentTab == item.tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(item.tab) },
                                    icon = {
                                        if (item.tab == AppTab.GALLERY && uiState.storageStats.criticalClips > 0) {
                                            BadgedBox(
                                                badge = {
                                                    Badge(containerColor = accents.amber, contentColor = MaterialTheme.colorScheme.onSecondary) {
                                                        Text("${uiState.storageStats.criticalClips}")
                                                    }
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                    contentDescription = stringResource(item.labelRes)
                                                )
                                            }
                                        } else {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = stringResource(item.labelRes)
                                            )
                                        }
                                    },
                                    label = { Text(stringResource(item.labelRes)) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = accents.cyan,
                                        selectedTextColor = accents.cyan,
                                        indicatorColor = accents.cyanContainer,
                                    ),
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                            Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.width(1.dp))
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        Crossfade(targetState = uiState.currentTab, label = "tab_crossfade") { tab ->
                            when (tab) {
                                AppTab.CAMERA -> CameraScreen(
                                    uiState = uiState,
                                    onBindPhoneCameras = viewModel::bindPhoneCameras,
                                    onUnbindPhoneCameras = viewModel::unbindPhoneCameras,
                                    onAudioPermissionChanged = viewModel::onAudioPermissionResult,
                                    onToggleRecording = viewModel::toggleRecording,
                                    onLockCurrentClip = viewModel::lockCurrentSegmentManually,
                                    onToggleAudio = viewModel::setAudioEnabled,
                                    onSetPreviewLayout = viewModel::setPreviewLayout,
                                    onCycleSegmentDuration = viewModel::cycleSegmentDuration,
                                    onCycleCaptureResolution = viewModel::cycleCaptureResolution,
                                    onRetryEspCam = viewModel::startEspCamStream,
                                    onOpenSettings = { viewModel.selectTab(AppTab.SETTINGS) },
                                    onOpenGallery = { viewModel.selectTab(AppTab.GALLERY) },
                                    onOpenLatestClip = viewModel::openPlayer,
                                )

                                AppTab.GALLERY -> GalleryScreen(
                                    uiState = uiState,
                                    onFilterSelected = viewModel::setGalleryFilter,
                                    onPlayClip = { viewModel.openPlayer(it.id) },
                                    onToggleProtect = viewModel::toggleClipProtection,
                                    onShareClip = { viewModel.shareClip(context, it) },
                                    onDeleteClip = viewModel::deleteClip,
                                )

                                AppTab.SETTINGS -> SettingsScreen(
                                    uiState = uiState,
                                    onSetCameraType = viewModel::setCameraInputType,
                                    onSetRearCameraEnabled = viewModel::setRearCameraEnabled,
                                    onSaveEspCamUrl = viewModel::saveEspCamUrl,
                                    onTestEspCamConnection = viewModel::testEspCamConnection,
                                    onSetAutoLock = viewModel::setAutoLockEnabled,
                                    onSelectSensitivity = viewModel::applySensitivityPreset,
                                    onSetImpactThreshold = viewModel::setImpactThreshold,
                                    onResetSensorPeak = viewModel::resetSensorPeak,
                                    onSetStorageLimitMb = viewModel::setStorageLimitMb,
                                    onSetSegmentDuration = viewModel::setSegmentDurationSeconds,
                                    onSetCaptureResolution = viewModel::setCaptureResolution,
                                    onCleanupUnprotected = viewModel::deleteAllUnprotected,
                                    onSetAudioEnabled = viewModel::setAudioEnabled,
                                    onSetAutoStart = viewModel::setAutoStartRecording,
                                    onSetThemeMode = viewModel::setThemeMode,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class NavItem(
    val tab: AppTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)
