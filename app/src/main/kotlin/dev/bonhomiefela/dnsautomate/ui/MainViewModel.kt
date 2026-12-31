package dev.bonhomiefela.dnsautomate.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.bonhomiefela.dnsautomate.DnsAutomateApp
import dev.bonhomiefela.dnsautomate.domain.AppRule
import dev.bonhomiefela.dnsautomate.domain.AppSettings
import dev.bonhomiefela.dnsautomate.domain.DnsProfile
import dev.bonhomiefela.dnsautomate.domain.EngineMode
import dev.bonhomiefela.dnsautomate.domain.LiveLogBus
import dev.bonhomiefela.dnsautomate.domain.LiveLogEntry
import dev.bonhomiefela.dnsautomate.domain.LogEntryType
import dev.bonhomiefela.dnsautomate.engine.privatedns.ApplyResult
import dev.bonhomiefela.dnsautomate.engine.shizuku.ShizukuStatus
import dev.bonhomiefela.dnsautomate.engine.vpn.DnsAutomateVpnService
import dev.bonhomiefela.dnsautomate.system.InstalledAppInfo
import dev.bonhomiefela.dnsautomate.system.PermissionHealth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as DnsAutomateApp
    private val repo = app.repository
    private val settingsStore = app.settingsStore

    val settings: StateFlow<AppSettings> = repo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val profiles: StateFlow<List<DnsProfile>> = repo.profilesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val rules: StateFlow<List<AppRule>> = repo.rulesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val liveLogs: StateFlow<List<LiveLogEntry>> = LiveLogBus.entries
    val activeAppPackage: StateFlow<String?> = LiveLogBus.activeAppPackage
    val activeProfileName: StateFlow<String?> = LiveLogBus.activeProfileName
    val vpnRunning: StateFlow<Boolean> = LiveLogBus.vpnRunning
    val accessibilityRunning: StateFlow<Boolean> = LiveLogBus.accessibilityRunning
    val shizukuStatus: StateFlow<ShizukuStatus> = app.shizukuManager.status

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _permissionHealth = MutableStateFlow(app.permissionChecker.checkAll())
    val permissionHealth: StateFlow<PermissionHealth> = _permissionHealth.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _showWarningDialog = MutableStateFlow(false)
    val showWarningDialog: StateFlow<Boolean> = _showWarningDialog.asStateFlow()

    private var pendingStartAfterWarning = false
    private var pendingVpnConsentLauncher: ((Intent) -> Unit)? = null

    init {
        app.shizukuManager.onPermissionGrantedCallback = {
            refreshPermissions()
            grantViaShizuku()
        }
        viewModelScope.launch {
            repo.ensurePresetsSeeded()
            loadInstalledApps(settingsStore.getSettings().showSystemApps)
        }
    }

    fun attachVpnConsentLauncher(launcher: (Intent) -> Unit) {
        pendingVpnConsentLauncher = launcher
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun showMessage(message: String) {
        _statusMessage.value = message
    }

    fun refreshPermissions() {
        _permissionHealth.value = app.permissionChecker.checkAll()
    }

    fun loadInstalledApps(includeSystemApps: Boolean) {
        viewModelScope.launch {
            _isLoadingApps.value = true
            _installedApps.value = app.installedAppsProvider.getInstalledApps(includeSystemApps)
            _isLoadingApps.value = false
        }
    }

    fun getAppLabel(packageName: String): String = app.installedAppsProvider.getAppLabel(packageName)
    fun getAppIcon(packageName: String) = app.installedAppsProvider.loadAppIcon(packageName)
    fun adbGrantCommand(): String = app.permissionChecker.adbGrantCommand()
    fun oemBatteryGuide(): Pair<String, List<String>> = app.permissionChecker.oemBatteryGuide()

    // ---- Warnings & Opt-in ----

    fun requestShowWarnings() {
        pendingStartAfterWarning = false
        _showWarningDialog.value = true
    }

    fun dismissWarningDialog() {
        pendingStartAfterWarning = false
        _showWarningDialog.value = false
    }

    fun acknowledgeWarnings() {
        viewModelScope.launch {
            settingsStore.setWarningsAcknowledged(true)
            _showWarningDialog.value = false
            if (pendingStartAfterWarning) {
                pendingStartAfterWarning = false
                toggleAutomation(true)
            }
        }
    }

    // ---- Engine & Automation Controls ----

    fun setEngineMode(mode: EngineMode) {
        viewModelScope.launch {
            val current = settingsStore.getSettings()
            if (current.engineMode == mode) return@launch

            if (current.isAutomationEnabled && current.engineMode == EngineMode.LOCAL_VPN) {
                DnsAutomateVpnService.stop(app)
            }
            settingsStore.setAutomationEnabled(false)
            settingsStore.setEngineMode(mode)
            LiveLogBus.emit(
                type = LogEntryType.SYSTEM_EVENT,
                engineMode = mode,
                detail = "Switched engine mode to ${if (mode == EngineMode.PRIVATE_DNS) "Private DNS Auto-Switcher" else "Local Per-App VPN"}."
            )
            refreshPermissions()
        }
    }

    fun toggleAutomation(enable: Boolean) {
        viewModelScope.launch {
            val current = settingsStore.getSettings()
            if (enable && !current.hasAcknowledgedWarnings) {
                pendingStartAfterWarning = true
                _showWarningDialog.value = true
                return@launch
            }

            if (enable) {
                when (current.engineMode) {
                    EngineMode.PRIVATE_DNS -> startPrivateDnsAutomation(current)
                    EngineMode.LOCAL_VPN -> startLocalVpn()
                }
            } else {
                stopAutomation(current)
            }
        }
    }

    private suspend fun startPrivateDnsAutomation(current: AppSettings) {
        refreshPermissions()
        val health = _permissionHealth.value
        if (!health.hasWriteSecureSettings) {
            _statusMessage.value = "Grant WRITE_SECURE_SETTINGS via Shizuku (or ADB) in Setup first."
            return
        }
        if (!health.isAccessibilityEnabled) {
            _statusMessage.value = "Enable the Accessibility App Monitor in Setup to detect app switches."
            return
        }

        if (settingsStore.getPrivateDnsSnapshot() == null) {
            settingsStore.savePrivateDnsSnapshot(app.privateDnsController.readSnapshot())
        }
        settingsStore.setAutomationEnabled(true)

        if (!current.perAppSwitchingEnabled) {
            applyProfileImmediately(current.universalProfileId, "Universal DNS locked")
        } else {
            _statusMessage.value = "Per-app Private DNS switching is active."
        }
        LiveLogBus.emit(
            type = LogEntryType.SYSTEM_EVENT,
            engineMode = EngineMode.PRIVATE_DNS,
            detail = if (current.perAppSwitchingEnabled) {
                "Private DNS auto-switching enabled."
            } else {
                "Private DNS locked to Universal DNS."
            }
        )
    }

    private fun startLocalVpn() {
        val prepareIntent = VpnService.prepare(app)
        if (prepareIntent != null) {
            val launcher = pendingVpnConsentLauncher
            if (launcher != null) {
                launcher(prepareIntent)
            } else {
                _statusMessage.value = "Please grant VPN consent to start Local VPN."
            }
            return
        }
        DnsAutomateVpnService.start(app)
    }

    fun onVpnConsentGranted() {
        DnsAutomateVpnService.start(app)
        refreshPermissions()
    }

    private suspend fun stopAutomation(current: AppSettings) {
        settingsStore.setAutomationEnabled(false)
        if (current.engineMode == EngineMode.LOCAL_VPN) {
            DnsAutomateVpnService.stop(app)
        } else {
            if (current.applyUniversalOnStop) {
                applyProfileImmediately(current.universalProfileId, "Stopped → Universal DNS applied")
            } else {
                val snap = settingsStore.getPrivateDnsSnapshot()
                if (snap != null) {
                    app.privateDnsController.restoreSnapshot(snap)
                    settingsStore.clearPrivateDnsSnapshot()
                }
            }
            LiveLogBus.emit(
                type = LogEntryType.SYSTEM_EVENT,
                engineMode = EngineMode.PRIVATE_DNS,
                detail = "Private DNS auto-switching paused."
            )
        }
    }

    fun setPerAppSwitchingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setPerAppSwitchingEnabled(enabled)
            val current = settingsStore.getSettings()
            if (!enabled) {
                val universal = repo.getUniversalProfile()
                if (current.engineMode == EngineMode.PRIVATE_DNS &&
                    _permissionHealth.value.hasWriteSecureSettings
                ) {
                    app.privateDnsController.applyProfile(universal)
                }
                LiveLogBus.updateActiveContext(null, universal.name)
                LiveLogBus.emit(
                    type = LogEntryType.SYSTEM_EVENT,
                    engineMode = current.engineMode,
                    profileName = universal.name,
                    detail = "Per-app switching disabled. Locked all apps to Universal DNS: ${universal.name}"
                )
                _statusMessage.value = "Locked to Universal DNS: ${universal.name}"
            } else {
                LiveLogBus.emit(
                    type = LogEntryType.SYSTEM_EVENT,
                    engineMode = current.engineMode,
                    detail = "Per-app DNS switching enabled."
                )
            }
        }
    }

    fun setDefaultProfile(profileId: String) {
        viewModelScope.launch { settingsStore.setDefaultProfileId(profileId) }
    }

    fun setUniversalProfile(profileId: String) {
        viewModelScope.launch {
            settingsStore.setUniversalProfileId(profileId)
            val current = settingsStore.getSettings()
            if (!current.perAppSwitchingEnabled &&
                current.engineMode == EngineMode.PRIVATE_DNS &&
                _permissionHealth.value.hasWriteSecureSettings
            ) {
                applyProfileImmediately(profileId, "Universal DNS updated")
            }
        }
    }

    fun setApplyUniversalOnStop(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setApplyUniversalOnStop(enabled) }
    }

    fun setSwitchDebounceMs(ms: Long) {
        viewModelScope.launch { settingsStore.setSwitchDebounceMs(ms) }
    }

    fun setEnableIpv6Vpn(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setEnableIpv6Vpn(enabled) }
    }

    fun setUseDynamicColors(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setUseDynamicColors(enabled) }
    }

    fun setShowSystemApps(show: Boolean) {
        viewModelScope.launch {
            settingsStore.setShowSystemApps(show)
            loadInstalledApps(show)
        }
    }

    private suspend fun applyProfileImmediately(profileId: String, label: String) {
        val profile = repo.getProfileById(profileId) ?: repo.getUniversalProfile()
        val result = app.privateDnsController.applyProfile(profile)
        LiveLogBus.updateActiveContext(null, profile.name)
        when (result) {
            is ApplyResult.Applied -> _statusMessage.value = "$label: ${profile.name}"
            is ApplyResult.Unchanged -> _statusMessage.value = "Already using ${profile.name}"
            is ApplyResult.Failed -> _statusMessage.value = result.reason
        }
    }

    // ---- App Rules & Profiles ----

    fun setAppRule(packageName: String, profileId: String, enabled: Boolean = true) {
        viewModelScope.launch {
            repo.setAppRule(AppRule(packageName = packageName, profileId = profileId, enabled = enabled))
        }
    }

    fun removeAppRule(packageName: String) {
        viewModelScope.launch { repo.removeAppRule(packageName) }
    }

    fun saveProfile(profile: DnsProfile, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val result = repo.upsertProfile(profile)
            onResult(result.exceptionOrNull()?.message)
        }
    }

    fun deleteProfile(id: String) {
        viewModelScope.launch { repo.deleteCustomProfile(id) }
    }

    fun clearLogs() {
        viewModelScope.launch { repo.clearPersistedEvents() }
    }

    // ---- Shizuku Actions ----

    fun requestShizukuPermission() {
        app.shizukuManager.requestPermission()
        refreshPermissions()
    }

    fun grantViaShizuku() {
        viewModelScope.launch {
            val res = app.shizukuManager.grantWriteSecureSettingsViaShizuku()
            refreshPermissions()
            _statusMessage.value = if (res.isSuccess) {
                "WRITE_SECURE_SETTINGS granted via Shizuku!"
            } else {
                "Shizuku grant failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun buildBatteryOptimizationIntent(): Intent {
        return Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${app.packageName}")
        )
    }

    // ---- JSON Import / Export ----

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            val result = runCatching {
                val json = repo.exportJson()
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open output file")
                }
            }
            _statusMessage.value = if (result.isSuccess) {
                "Configuration exported successfully."
            } else {
                "Export failed: ${result.exceptionOrNull()?.message}"
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            val result = runCatching {
                val raw = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Unable to read selected file")
                }
                repo.importJson(raw).getOrThrow()
            }
            _statusMessage.value = if (result.isSuccess) {
                val (pCount, rCount) = result.getOrThrow()
                "Imported $pCount profiles and $rCount app rules."
            } else {
                "Import failed: ${result.exceptionOrNull()?.message}"
            }
        }
    }

    override fun onCleared() {
        app.shizukuManager.onPermissionGrantedCallback = null
        super.onCleared()
    }
}
