package dev.bonhomiefela.dnsautomate

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.bonhomiefela.dnsautomate.ui.MainViewModel
import dev.bonhomiefela.dnsautomate.ui.apps.AppRulesScreen
import dev.bonhomiefela.dnsautomate.ui.components.WarningsAcknowledgementDialog
import dev.bonhomiefela.dnsautomate.ui.home.HomeScreen
import dev.bonhomiefela.dnsautomate.ui.log.ActivityLogScreen
import dev.bonhomiefela.dnsautomate.ui.profiles.ProfilesScreen
import dev.bonhomiefela.dnsautomate.ui.settings.SettingsScreen
import dev.bonhomiefela.dnsautomate.ui.setup.SetupWizardScreen
import dev.bonhomiefela.dnsautomate.ui.theme.DnsAutomateTheme

private enum class Route(val path: String, val label: String, val icon: ImageVector?) {
    HOME("home", "Home", Icons.Filled.Home),
    APPS("apps", "Apps", Icons.Filled.Apps),
    PROFILES("profiles", "Profiles", Icons.Filled.Dns),
    LOG("log", "Live Log", Icons.Filled.History),
    SETUP("setup", "Setup", Icons.Filled.Build),
    SETTINGS("settings", "Settings", null)
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val profiles by viewModel.profiles.collectAsStateWithLifecycle()
            val rules by viewModel.rules.collectAsStateWithLifecycle()
            val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
            val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
            val permissionHealth by viewModel.permissionHealth.collectAsStateWithLifecycle()
            val liveLogs by viewModel.liveLogs.collectAsStateWithLifecycle()
            val activeAppPackage by viewModel.activeAppPackage.collectAsStateWithLifecycle()
            val activeProfileName by viewModel.activeProfileName.collectAsStateWithLifecycle()
            val vpnRunning by viewModel.vpnRunning.collectAsStateWithLifecycle()
            val accessibilityRunning by viewModel.accessibilityRunning.collectAsStateWithLifecycle()
            val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
            val showWarningDialog by viewModel.showWarningDialog.collectAsStateWithLifecycle()

            val vpnConsentLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    viewModel.onVpnConsentGranted()
                }
                viewModel.refreshPermissions()
            }

            val exportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/json")
            ) { uri ->
                if (uri != null) viewModel.exportBackupToUri(uri)
            }

            val importLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) viewModel.importBackupFromUri(uri)
            }

            LaunchedEffect(Unit) {
                viewModel.attachVpnConsentLauncher { intent ->
                    vpnConsentLauncher.launch(intent)
                }
            }

            val snackbarHostState = remember { SnackbarHostState() }
            LaunchedEffect(statusMessage) {
                statusMessage?.let { msg ->
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearStatusMessage()
                }
            }

            DnsAutomateTheme(useDynamicColors = settings.useDynamicColors) {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route

                val navItems = remember {
                    listOf(Route.HOME, Route.APPS, Route.PROFILES, Route.LOG, Route.SETUP)
                }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        NavigationBar {
                            navItems.forEach { item ->
                                NavigationBarItem(
                                    selected = currentRoute == item.path,
                                    onClick = {
                                        navController.navigate(item.path) {
                                            popUpTo(Route.HOME.path) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(item.icon!!, contentDescription = item.label) },
                                    label = { Text(item.label) }
                                )
                            }
                        }
                    }
                ) { paddingValues ->
                    NavHost(
                        navController = navController,
                        startDestination = Route.HOME.path,
                        modifier = Modifier.padding(paddingValues)
                    ) {
                        composable(Route.HOME.path) {
                            HomeScreen(
                                settings = settings,
                                profiles = profiles,
                                rules = rules,
                                permissionHealth = permissionHealth,
                                activeAppLabel = activeAppPackage?.let { viewModel.getAppLabel(it) },
                                activeProfileName = activeProfileName,
                                vpnRunning = vpnRunning,
                                accessibilityRunning = accessibilityRunning,
                                onToggleAutomation = viewModel::toggleAutomation,
                                onSelectEngineMode = viewModel::setEngineMode,
                                onTogglePerAppSwitching = viewModel::setPerAppSwitchingEnabled,
                                onSelectDefaultProfile = viewModel::setDefaultProfile,
                                onSelectUniversalProfile = viewModel::setUniversalProfile,
                                onOpenSetup = { navController.navigate(Route.SETUP.path) },
                                onOpenSettings = { navController.navigate(Route.SETTINGS.path) },
                                onShowWarnings = viewModel::requestShowWarnings
                            )
                        }
                        composable(Route.APPS.path) {
                            AppRulesScreen(
                                apps = installedApps,
                                isLoading = isLoadingApps,
                                rules = rules,
                                profiles = profiles,
                                showSystemApps = settings.showSystemApps,
                                loadIcon = viewModel::getAppIcon,
                                onToggleShowSystemApps = viewModel::setShowSystemApps,
                                onSetRule = { pkg, id -> viewModel.setAppRule(pkg, id, true) },
                                onRemoveRule = viewModel::removeAppRule
                            )
                        }
                        composable(Route.PROFILES.path) {
                            ProfilesScreen(
                                profiles = profiles,
                                onSaveProfile = viewModel::saveProfile,
                                onDeleteProfile = viewModel::deleteProfile
                            )
                        }
                        composable(Route.LOG.path) {
                            ActivityLogScreen(
                                entries = liveLogs,
                                onClear = viewModel::clearLogs
                            )
                        }
                        composable(Route.SETUP.path) {
                            SetupWizardScreen(
                                health = permissionHealth,
                                adbCommand = viewModel.adbGrantCommand(),
                                oemBatteryGuide = viewModel.oemBatteryGuide(),
                                onRefresh = viewModel::refreshPermissions,
                                onRequestShizukuPermission = viewModel::requestShizukuPermission,
                                onGrantViaShizuku = viewModel::grantViaShizuku,
                                onRequestBatteryOptimization = {
                                    runCatching {
                                        startActivity(viewModel.buildBatteryOptimizationIntent())
                                    }.onFailure {
                                        runCatching {
                                            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                        }
                                    }
                                },
                                onPrepareVpn = {
                                    val prepare = VpnService.prepare(this@MainActivity)
                                    if (prepare != null) vpnConsentLauncher.launch(prepare)
                                    else viewModel.refreshPermissions()
                                },
                                onCopiedNotice = { msg ->
                                    viewModel.showMessage(msg)
                                }
                            )
                        }
                        composable(Route.SETTINGS.path) {
                            SettingsScreen(
                                settings = settings,
                                onToggleApplyUniversalOnStop = viewModel::setApplyUniversalOnStop,
                                onChangeDebounceMs = viewModel::setSwitchDebounceMs,
                                onToggleIpv6Vpn = viewModel::setEnableIpv6Vpn,
                                onToggleDynamicColors = viewModel::setUseDynamicColors,
                                onExportJson = { exportLauncher.launch("dns-automate-backup.json") },
                                onImportJson = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                                onShowWarnings = viewModel::requestShowWarnings
                            )
                        }
                    }
                }

                if (showWarningDialog) {
                    WarningsAcknowledgementDialog(
                        alreadyAcknowledged = settings.hasAcknowledgedWarnings,
                        onConfirm = viewModel::acknowledgeWarnings,
                        onDismiss = viewModel::dismissWarningDialog
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }
}
