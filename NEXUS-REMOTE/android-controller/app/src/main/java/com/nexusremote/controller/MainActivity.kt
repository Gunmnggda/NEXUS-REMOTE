package com.nexusremote.controller

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nexusremote.controller.ui.components.FloatingGlassHeader
import com.nexusremote.controller.ui.components.FloatingLiquidGlassDock
import com.nexusremote.controller.ui.components.NexusUpdateOverlayDialog
import com.nexusremote.controller.ui.components.NotificationCenterSheet
import com.nexusremote.controller.ui.navigation.NexusRoutes
import com.nexusremote.controller.ui.screens.AppManagerScreen
import com.nexusremote.controller.ui.screens.AuthScreen
import com.nexusremote.controller.ui.screens.DashboardScreen
import com.nexusremote.controller.ui.screens.DeviceManagerScreen
import com.nexusremote.controller.ui.screens.DeviceMonitorScreen
import com.nexusremote.controller.ui.screens.InfoScreen
import com.nexusremote.controller.ui.screens.LiveScreenScreen
import com.nexusremote.controller.ui.screens.RemoteControlScreen
import com.nexusremote.controller.ui.screens.SettingsScreen
import com.nexusremote.controller.ui.screens.SplashScreen
import com.nexusremote.controller.ui.theme.GlassBackgroundCanvas
import com.nexusremote.controller.ui.theme.NexusGlassTheme
import com.nexusremote.controller.ui.viewmodel.NexusControllerViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: NexusControllerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val glassConfig by viewModel.glassConfig.collectAsState()
            NexusGlassTheme(glassConfig = glassConfig) {
                val navController = rememberNavController()
                val token by viewModel.token.collectAsState()
                val devices by viewModel.devices.collectAsState()
                val selectedId by viewModel.selectedDeviceId.collectAsState()
                val wsConnected by viewModel.wsConnected.collectAsState()
                val activePairing by viewModel.activePairing.collectAsState()
                val pendingPairings by viewModel.pendingPairings.collectAsState()
                val auditLogs by viewModel.auditLogs.collectAsState()
                val statusMsg by viewModel.statusMessage.collectAsState()
                val lastCommandFeedback by viewModel.lastCommandFeedback.collectAsState()
                val telemetryRefreshing by viewModel.telemetryRefreshing.collectAsState()
                val unreadNotificationCount by viewModel.unreadNotificationCount.collectAsState()
                val serverBaseUrl by viewModel.serverBaseUrl.collectAsState()
                val updateState by viewModel.updateState.collectAsState()
                val currentUser by viewModel.currentUser.collectAsState()
                val savedUsername by viewModel.savedUsername.collectAsState()
                val authLoading by viewModel.authLoading.collectAsState()
                val liveSessionState by viewModel.liveSessionState.collectAsState()
                val reconnectingDeviceId by viewModel.reconnectingDeviceId.collectAsState()

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.checkForUpdatesOnResume()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                var showNotifications by remember { mutableStateOf(false) }

                val notifPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { /* Dihormati secara transparan */ }

                LaunchedEffect(token) {
                    if (token != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                val selectedDevice = devices.find { it.id == selectedId } ?: devices.firstOrNull()
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route

                val isLiveFullscreen = currentRoute == NexusRoutes.LIVE_SCREEN && liveSessionState.isFullscreen
                if (isLiveFullscreen) {
                    BackHandler { viewModel.exitLiveFullscreen() }
                }

                val showChrome = token != null &&
                    currentRoute != null &&
                    currentRoute != NexusRoutes.SPLASH &&
                    currentRoute != NexusRoutes.AUTH &&
                    !isLiveFullscreen

                val badgeCount = unreadNotificationCount + pendingPairings.size

                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(statusMsg, token) {
                    val msg = statusMsg
                    if (token != null && !msg.isNullOrBlank()) {
                        snackbarHostState.showSnackbar(msg)
                        viewModel.clearStatusMessage()
                    }
                }

                LaunchedEffect(token) {
                    if (token != null && currentRoute == NexusRoutes.AUTH) {
                        navController.navigate(NexusRoutes.DASHBOARD) {
                            popUpTo(NexusRoutes.AUTH) { inclusive = true }
                        }
                    } else if (
                        token == null &&
                        currentRoute != null &&
                        currentRoute != NexusRoutes.SPLASH &&
                        currentRoute != NexusRoutes.AUTH
                    ) {
                        navController.navigate(NexusRoutes.AUTH) {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                }

                val navigateTopLevel: (String) -> Unit = { route ->
                    navController.navigate(route) {
                        popUpTo(NexusRoutes.DASHBOARD) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }

                if (showNotifications) {
                    NotificationCenterSheet(
                        pendingPairings = pendingPairings,
                        auditLogs = auditLogs,
                        onApprovePairing = viewModel::approvePairing,
                        onRejectPairing = viewModel::rejectPairing,
                        onMarkAllRead = viewModel::markNotificationsRead,
                        onDismiss = {
                            viewModel.markNotificationsRead()
                            showNotifications = false
                        }
                    )
                }

                val navAnimMs = if (glassConfig.reducedAnimation) {
                    0
                } else {
                    (280f / glassConfig.animationSpeed.coerceIn(0.4f, 2.0f)).toInt().coerceIn(110, 620)
                }
                val liquidEase = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

                GlassBackgroundCanvas {
                    Scaffold(
                        containerColor = Color.Transparent,
                        snackbarHost = {
                            SnackbarHost(
                                hostState = snackbarHostState,
                                modifier = Modifier.padding(bottom = if (showChrome) 96.dp else 16.dp)
                            )
                        },
                        topBar = {
                            if (showChrome) {
                                FloatingGlassHeader(
                                    currentRoute = currentRoute,
                                    wsConnected = wsConnected,
                                    unreadCount = badgeCount,
                                    onOpenLiveScreen = { navigateTopLevel(NexusRoutes.LIVE_SCREEN) },
                                    onOpenNotifications = {
                                        viewModel.markNotificationsRead()
                                        showNotifications = true
                                    },
                                    onOpenSettings = { navigateTopLevel(NexusRoutes.SETTINGS) }
                                )
                            }
                        }
                    ) { padding ->
                        val isSplashRoute = currentRoute == null || currentRoute == NexusRoutes.SPLASH
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(if (isSplashRoute) Modifier else Modifier.padding(top = padding.calculateTopPadding()).displayCutoutPadding()),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            NavHost(
                                navController = navController,
                                startDestination = NexusRoutes.SPLASH,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (isSplashRoute) Modifier else Modifier.widthIn(max = 760.dp)),
                                enterTransition = {
                                    if (initialState.destination.route == NexusRoutes.SPLASH) {
                                        fadeIn(tween(560, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))) +
                                            scaleIn(
                                                tween(560, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
                                                initialScale = 0.96f,
                                            )
                                    } else {
                                        fadeIn(tween(navAnimMs, easing = liquidEase)) +
                                            slideInHorizontally(tween(navAnimMs, easing = liquidEase)) { it / 18 } +
                                            scaleIn(tween(navAnimMs, easing = liquidEase), initialScale = 0.985f)
                                    }
                                },
                                exitTransition = {
                                    if (initialState.destination.route == NexusRoutes.SPLASH) {
                                        fadeOut(tween(420, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
                                    } else {
                                        fadeOut(tween((navAnimMs * 0.75f).toInt(), easing = liquidEase)) +
                                            slideOutHorizontally(tween(navAnimMs, easing = liquidEase)) { -it / 24 }
                                    }
                                },
                                popEnterTransition = {
                                    fadeIn(tween(navAnimMs, easing = liquidEase)) +
                                        slideInHorizontally(tween(navAnimMs, easing = liquidEase)) { -it / 18 } +
                                        scaleIn(tween(navAnimMs, easing = liquidEase), initialScale = 0.985f)
                                },
                                popExitTransition = {
                                    fadeOut(tween((navAnimMs * 0.75f).toInt(), easing = liquidEase)) +
                                        slideOutHorizontally(tween(navAnimMs, easing = liquidEase)) { it / 24 }
                                }
                            ) {
                                composable(NexusRoutes.SPLASH) {
                                    SplashScreen(
                                        onFinished = {
                                            val next = if (token != null) NexusRoutes.DASHBOARD else NexusRoutes.AUTH
                                            navController.navigate(next) {
                                                popUpTo(NexusRoutes.SPLASH) { inclusive = true }
                                            }
                                        }
                                    )
                                }

                                composable(NexusRoutes.AUTH) {
                                    AuthScreen(
                                        serverBaseUrl = serverBaseUrl,
                                        savedUsername = savedUsername,
                                        authLoading = authLoading,
                                        statusMessage = statusMsg,
                                        updateState = updateState,
                                        onUpdateServerUrl = viewModel::updateServerBaseUrl,
                                        onLogin = viewModel::login,
                                        onRegister = viewModel::register,
                                        onOpenUpdateOverlay = viewModel::openUpdateOverlay,
                                        onOpenInstallPermission = viewModel::openInstallPermissionSettings
                                    )
                                }

                                composable(NexusRoutes.DASHBOARD) {
                                    DashboardScreen(
                                        devices = devices,
                                        selectedDeviceId = selectedId,
                                        wsConnected = wsConnected,
                                        auditLogs = auditLogs,
                                        updateState = updateState,
                                        reconnectingDeviceId = reconnectingDeviceId,
                                        onSelectDevice = viewModel::selectDevice,
                                        onNavigate = navigateTopLevel,
                                        onRequestAddDevice = viewModel::generatePairing,
                                        onOpenUpdateOverlay = viewModel::openUpdateOverlay,
                                        onReconnectDevice = viewModel::reconnectDevice
                                    )
                                }

                                composable(NexusRoutes.DEVICE_MANAGER) {
                                    DeviceManagerScreen(
                                        devices = devices,
                                        selectedDeviceId = selectedId,
                                        activePairing = activePairing,
                                        pendingPairings = pendingPairings,
                                        reconnectingDeviceId = reconnectingDeviceId,
                                        onSelectDevice = viewModel::selectDevice,
                                        onGeneratePairing = viewModel::generatePairing,
                                        onApprovePairing = viewModel::approvePairing,
                                        onRejectPairing = viewModel::rejectPairing,
                                        onRevokeDevice = viewModel::revokeDevice,
                                        onReconnectDevice = viewModel::reconnectDevice
                                    )
                                }

                                composable(NexusRoutes.APP_LOCKER) {
                                    AppManagerScreen(
                                        device = selectedDevice,
                                        auditLogs = auditLogs,
                                        onLockApps = { pkgs ->
                                            selectedDevice?.let { viewModel.sendCommand(it.id, "LOCK_APPS", pkgs) }
                                        },
                                        onUnlockApps = { pkgs ->
                                            selectedDevice?.let { viewModel.sendCommand(it.id, "UNLOCK_APPS", pkgs) }
                                        }
                                    )
                                }

                                composable(NexusRoutes.DEVICE_MONITOR) {
                                    DeviceMonitorScreen(
                                        device = selectedDevice,
                                        wsConnected = wsConnected,
                                        isRefreshing = telemetryRefreshing,
                                        reconnectingDeviceId = reconnectingDeviceId,
                                        onRefreshTelemetry = { devId, showToast ->
                                            viewModel.requestDeviceTelemetry(devId, showToast)
                                        },
                                        onUpdateConfig = viewModel::updateGlassConfig,
                                        onReconnectDevice = viewModel::reconnectDevice,
                                        onRequestGpsLocation = viewModel::requestGpsLocation,
                                        onOpenLocationSettings = { devId ->
                                            viewModel.sendCommand(devId, "OPEN_LOCATION_SETTINGS")
                                        },
                                        onCreateGeofence = viewModel::createGeofence,
                                        onToggleGeofence = viewModel::toggleGeofence,
                                        onDeleteGeofence = viewModel::deleteGeofence
                                    )
                                }

                                composable(NexusRoutes.REMOTE_CONTROL) {
                                    RemoteControlScreen(
                                        device = selectedDevice,
                                        lastFeedback = lastCommandFeedback,
                                        reconnectingDeviceId = reconnectingDeviceId,
                                        onCommand = { action, pkg ->
                                            selectedDevice?.let {
                                                viewModel.sendCommand(it.id, action, packageName = pkg)
                                            }
                                        },
                                        onOpenDeviceMonitor = { navigateTopLevel(NexusRoutes.DEVICE_MONITOR) },
                                        onOpenLiveScreen = { navigateTopLevel(NexusRoutes.LIVE_SCREEN) },
                                        onReconnectDevice = viewModel::reconnectDevice
                                    )
                                }

                                composable(NexusRoutes.LIVE_SCREEN) {
                                    LiveScreenScreen(
                                        device = selectedDevice,
                                        liveState = liveSessionState,
                                        reconnectingDeviceId = reconnectingDeviceId,
                                        onReconnectDevice = viewModel::reconnectDevice,
                                        onStartLiveScreen = viewModel::startLiveScreen,
                                        onStopLiveScreen = viewModel::stopLiveScreen,
                                        onAttachRenderer = viewModel::attachLiveRenderer,
                                        onDetachRenderer = viewModel::detachLiveRenderer,
                                        onSelectInputMode = viewModel::setLiveInputMode,
                                        onSelectQuality = viewModel::setLiveQualityPreference,
                                        onToggleFullscreen = viewModel::toggleLiveFullscreen,
                                        onExitFullscreen = viewModel::exitLiveFullscreen,
                                        onSendTap = viewModel::sendLiveTap,
                                        onSendDoubleTap = viewModel::sendLiveDoubleTap,
                                        onSendLongPress = viewModel::sendLiveLongPress,
                                        onSendSwipe = viewModel::sendLiveSwipe,
                                        onSendNavigation = viewModel::sendLiveNavigation,
                                        onSendTextInput = viewModel::sendLiveTextInput
                                    )
                                }

                                composable(NexusRoutes.SETTINGS) {
                                    SettingsScreen(
                                        selectedDevice = selectedDevice,
                                        updateState = updateState,
                                        currentUser = currentUser,
                                        onUpdateGlassConfig = viewModel::updateGlassConfig,
                                        onResetGlassConfig = viewModel::resetGlassConfig,
                                        onCheckForUpdates = { viewModel.checkForUpdates(autoDownload = false, forceShowOverlay = true, isManual = true) },
                                        onInstallUpdate = viewModel::openUpdateOverlay,
                                        onOpenInstallPermission = viewModel::openInstallPermissionSettings,
                                        onUpdateEmergencyPin = viewModel::updateEmergencyPin,
                                        onLogout = viewModel::logout
                                    )
                                }

                                composable(NexusRoutes.INFO) {
                                    InfoScreen(
                                        wsConnected = wsConnected,
                                        devicesCount = devices.size,
                                        updateState = updateState,
                                        onCheckForUpdates = { viewModel.checkForUpdates(autoDownload = false, forceShowOverlay = true, isManual = true) },
                                        onInstallUpdate = viewModel::openUpdateOverlay,
                                        onOpenInstallPermission = viewModel::openInstallPermissionSettings
                                    )
                                }
                            }

                            if (showChrome) {
                                Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                                    FloatingLiquidGlassDock(
                                        currentRoute = currentRoute,
                                        onNavigate = navigateTopLevel
                                    )
                                }
                            }

                            if (updateState.showOverlay && updateState.available != null) {
                                NexusUpdateOverlayDialog(
                                    updateState = updateState,
                                    onDismiss = viewModel::dismissUpdateOverlay,
                                    onUpdateNow = { viewModel.downloadAndInstallUpdate() },
                                    onOpenInstallPermission = viewModel::openInstallPermissionSettings
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
