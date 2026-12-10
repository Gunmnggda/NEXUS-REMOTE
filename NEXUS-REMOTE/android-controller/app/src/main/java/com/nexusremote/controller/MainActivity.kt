package com.nexusremote.controller

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nexusremote.controller.ui.navigation.NexusRoutes
import com.nexusremote.controller.ui.screens.*
import com.nexusremote.controller.ui.theme.NexusColors
import com.nexusremote.controller.ui.theme.NexusGlassTheme
import com.nexusremote.controller.ui.viewmodel.NexusControllerViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: NexusControllerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NexusGlassTheme {
                val navController = rememberNavController()
                val token by viewModel.token.collectAsState()
                val needsSetup by viewModel.needsSetup.collectAsState()
                val devices by viewModel.devices.collectAsState()
                val selectedId by viewModel.selectedDeviceId.collectAsState()
                val wsConnected by viewModel.wsConnected.collectAsState()
                val activePairing by viewModel.activePairing.collectAsState()
                val pendingPairings by viewModel.pendingPairings.collectAsState()
                val sessions by viewModel.sessions.collectAsState()
                val auditLogs by viewModel.auditLogs.collectAsState()
                val statusMsg by viewModel.statusMessage.collectAsState()

                val selectedDevice = devices.find { it.id == selectedId } ?: devices.firstOrNull()
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route

                val snackbarHostState = remember { SnackbarHostState() }
                val mainTabs = listOf(
                    Triple(NexusRoutes.DASHBOARD, "Beranda", Icons.Rounded.Dashboard),
                    Triple(NexusRoutes.DEVICE_MANAGER, "Perangkat", Icons.Rounded.Devices),
                    Triple(NexusRoutes.APP_LOCKER, "Kunci App", Icons.Rounded.Lock),
                    Triple(NexusRoutes.REMOTE_CONTROL, "Kendali", Icons.Rounded.Tune),
                    Triple(NexusRoutes.SETTINGS, "Setelan", Icons.Rounded.Settings)
                )

                LaunchedEffect(statusMsg, token) {
                    val msg = statusMsg
                    if (token != null && !msg.isNullOrBlank()) {
                        snackbarHostState.showSnackbar(msg)
                    }
                }

                LaunchedEffect(token) {
                    if (token != null && currentRoute == NexusRoutes.AUTH) {
                        navController.navigate(NexusRoutes.DASHBOARD) {
                            popUpTo(NexusRoutes.AUTH) { inclusive = true }
                        }
                    } else if (token == null && currentRoute != NexusRoutes.SPLASH && currentRoute != NexusRoutes.AUTH) {
                        navController.navigate(NexusRoutes.AUTH) {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFF0D2247), NexusColors.CanvasDeep)
                            )
                        )
                ) {
                    Scaffold(
                        containerColor = Color.Transparent,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            if (token != null && mainTabs.any { it.first == currentRoute }) {
                                NavigationBar(containerColor = Color(0xCC0B1222)) {
                                    mainTabs.forEach { (route, label, icon) ->
                                        NavigationBarItem(
                                            selected = currentRoute == route,
                                            onClick = {
                                                navController.navigate(route) {
                                                    popUpTo(NexusRoutes.DASHBOARD) { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            },
                                            icon = { Icon(icon, contentDescription = label) },
                                            label = { Text(label, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                        }
                    ) { padding ->
                        NavHost(
                            navController = navController,
                            startDestination = NexusRoutes.SPLASH,
                            modifier = Modifier.padding(padding).fillMaxSize()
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
                                    needsSetup = needsSetup,
                                    statusMessage = statusMsg,
                                    onSetupPasscode = viewModel::setupPasscode,
                                    onLogin = viewModel::login
                                )
                            }

                            composable(NexusRoutes.DASHBOARD) {
                                DashboardScreen(
                                    devices = devices,
                                    selectedDeviceId = selectedId,
                                    wsConnected = wsConnected,
                                    onSelectDevice = viewModel::selectDevice,
                                    onNavigate = { route -> navController.navigate(route) },
                                    onRequestAddDevice = viewModel::generatePairing
                                )
                            }

                            composable(NexusRoutes.DEVICE_MANAGER) {
                                DeviceManagerScreen(
                                    devices = devices,
                                    selectedDeviceId = selectedId,
                                    activePairing = activePairing,
                                    pendingPairings = pendingPairings,
                                    onSelectDevice = viewModel::selectDevice,
                                    onGeneratePairing = viewModel::generatePairing,
                                    onApprovePairing = viewModel::approvePairing,
                                    onRejectPairing = viewModel::rejectPairing,
                                    onRevokeDevice = viewModel::revokeDevice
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

                            composable(NexusRoutes.REMOTE_CONTROL) {
                                RemoteControlScreen(
                                    device = selectedDevice,
                                    onCommand = { action, pkg ->
                                        selectedDevice?.let {
                                            viewModel.sendCommand(it.id, action, packageName = pkg)
                                        }
                                    }
                                )
                            }

                            composable(NexusRoutes.SETTINGS) {
                                SettingsScreen(
                                    selectedDevice = selectedDevice,
                                    sessions = sessions,
                                    auditLogs = auditLogs,
                                    onUpdateEmergencyPin = viewModel::updateEmergencyPin,
                                    onEmergencyDisconnectAll = viewModel::emergencyDisconnectAll,
                                    onRefreshSecurity = viewModel::refreshSecurity,
                                    onLogout = viewModel::logout
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
