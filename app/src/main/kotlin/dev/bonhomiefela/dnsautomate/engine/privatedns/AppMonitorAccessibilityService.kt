package dev.bonhomiefela.dnsautomate.engine.privatedns

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import dev.bonhomiefela.dnsautomate.DnsAutomateApp
import dev.bonhomiefela.dnsautomate.domain.EngineMode
import dev.bonhomiefela.dnsautomate.domain.LiveLogBus
import dev.bonhomiefela.dnsautomate.domain.LogEntryType
import dev.bonhomiefela.dnsautomate.domain.RuleResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Monitors foreground app changes via TYPE_WINDOW_STATE_CHANGED ONLY.
 * `canRetrieveWindowContent="false"` guarantees it never reads screen content or keystrokes.
 */
class AppMonitorAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var debounceJob: Job? = null
    private var lastHandledPackage: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        LiveLogBus.setAccessibilityRunning(true)
        LiveLogBus.emit(
            type = LogEntryType.SYSTEM_EVENT,
            engineMode = EngineMode.PRIVATE_DNS,
            detail = "Foreground app monitor connected."
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return

        if (RuleResolver.shouldIgnoreForegroundPackage(packageName, this.packageName)) return
        if (packageName == lastHandledPackage) return

        val app = application as DnsAutomateApp
        debounceJob?.cancel()
        debounceJob = serviceScope.launch {
            val settings = app.settingsStore.getSettings()
            if (!settings.isAutomationEnabled || settings.engineMode != EngineMode.PRIVATE_DNS) {
                return@launch
            }
            if (settings.switchDebounceMs > 0) {
                delay(settings.switchDebounceMs)
            }
            lastHandledPackage = packageName
            handleForegroundAppChanged(app, packageName)
        }
    }

    private suspend fun handleForegroundAppChanged(app: DnsAutomateApp, packageName: String) {
        val decision = app.repository.resolveForPackage(
            packageName = packageName,
            engineMode = EngineMode.PRIVATE_DNS
        )
        val appLabel = app.installedAppsProvider.getAppLabel(packageName)
        val result = app.privateDnsController.applyProfile(decision.profile)

        LiveLogBus.updateActiveContext(packageName, decision.profile.name)

        when (result) {
            is ApplyResult.Applied -> {
                val detail = buildString {
                    append("Switched Private DNS → ${result.mode}")
                    if (!result.specifier.isNullOrBlank()) append(" (${result.specifier})")
                    if (decision.warning != null) append(" · ${decision.warning}")
                }
                app.repository.recordSwitchEvent(
                    engineMode = EngineMode.PRIVATE_DNS,
                    packageName = packageName,
                    appLabel = appLabel,
                    profileName = decision.profile.name,
                    detail = detail,
                    success = true
                )
            }
            is ApplyResult.Unchanged -> {
                // Avoid spamming logs when switching between apps that share the same DNS
            }
            is ApplyResult.Failed -> {
                app.repository.recordSwitchEvent(
                    engineMode = EngineMode.PRIVATE_DNS,
                    packageName = packageName,
                    appLabel = appLabel,
                    profileName = decision.profile.name,
                    detail = result.reason,
                    success = false
                )
            }
        }
    }

    override fun onInterrupt() {
        // Nothing to interrupt
    }

    override fun onDestroy() {
        LiveLogBus.setAccessibilityRunning(false)
        debounceJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }
}
