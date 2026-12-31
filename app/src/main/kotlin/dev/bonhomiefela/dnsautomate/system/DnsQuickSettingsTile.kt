package dev.bonhomiefela.dnsautomate.system

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.bonhomiefela.dnsautomate.DnsAutomateApp
import dev.bonhomiefela.dnsautomate.MainActivity
import dev.bonhomiefela.dnsautomate.domain.EngineMode
import dev.bonhomiefela.dnsautomate.domain.LiveLogBus
import dev.bonhomiefela.dnsautomate.domain.LogEntryType
import dev.bonhomiefela.dnsautomate.engine.vpn.DnsAutomateVpnService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Quick Settings tile to toggle DNS Automate ON/OFF from the notification shade.
 */
class DnsQuickSettingsTile : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        val app = application as DnsAutomateApp

        tileScope.launch {
            val settings = app.settingsStore.getSettings()
            if (!settings.hasAcknowledgedWarnings) {
                openMainApp()
                return@launch
            }

            if (settings.isAutomationEnabled) {
                app.settingsStore.setAutomationEnabled(false)
                if (settings.engineMode == EngineMode.LOCAL_VPN) {
                    DnsAutomateVpnService.stop(this@DnsQuickSettingsTile)
                } else if (settings.applyUniversalOnStop) {
                    val universal = app.repository.getUniversalProfile()
                    app.privateDnsController.applyProfile(universal)
                    LiveLogBus.emit(
                        type = LogEntryType.SYSTEM_EVENT,
                        engineMode = EngineMode.PRIVATE_DNS,
                        profileName = universal.name,
                        detail = "Paused via tile. Applied Universal DNS: ${universal.name}"
                    )
                }
            } else {
                when (settings.engineMode) {
                    EngineMode.LOCAL_VPN -> {
                        if (VpnService.prepare(this@DnsQuickSettingsTile) != null) {
                            openMainApp()
                            return@launch
                        }
                        DnsAutomateVpnService.start(this@DnsQuickSettingsTile)
                    }
                    EngineMode.PRIVATE_DNS -> {
                        if (!app.permissionChecker.checkAll().isPrivateDnsReady) {
                            openMainApp()
                            return@launch
                        }
                        app.settingsStore.setAutomationEnabled(true)
                        if (!settings.perAppSwitchingEnabled) {
                            val universal = app.repository.getUniversalProfile()
                            app.privateDnsController.applyProfile(universal)
                        }
                    }
                }
            }
            refreshTileState()
        }
    }

    private fun refreshTileState() {
        val app = application as DnsAutomateApp
        tileScope.launch {
            val settings = app.settingsStore.getSettings()
            val tile = qsTile ?: return@launch
            val active = if (settings.engineMode == EngineMode.LOCAL_VPN) {
                LiveLogBus.vpnRunning.value || settings.isAutomationEnabled
            } else {
                settings.isAutomationEnabled
            }

            tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = "DNS Automate"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = when {
                    !active -> "Paused"
                    !settings.perAppSwitchingEnabled -> "Universal DNS"
                    settings.engineMode == EngineMode.LOCAL_VPN -> "VPN Per-App"
                    else -> "Private DNS"
                }
            }
            tile.updateTile()
        }
    }

    private fun openMainApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pi)
        } else {
            startActivityAndCollapseLegacy(intent)
        }
    }

    @Suppress("DEPRECATION")
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    private fun startActivityAndCollapseLegacy(intent: Intent) {
        startActivityAndCollapse(intent)
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }
}
