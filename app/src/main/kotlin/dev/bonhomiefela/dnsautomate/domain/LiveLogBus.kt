package dev.bonhomiefela.dnsautomate.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/**
 * In-memory reactive ring buffer for live DNS query logs (VPN) and Private DNS switches.
 */
object LiveLogBus {
    private const val MAX_ENTRIES = 300
    private val nextId = AtomicLong(1L)

    private val _entries = MutableStateFlow<List<LiveLogEntry>>(emptyList())
    val entries: StateFlow<List<LiveLogEntry>> = _entries.asStateFlow()

    private val _activeAppPackage = MutableStateFlow<String?>(null)
    val activeAppPackage: StateFlow<String?> = _activeAppPackage.asStateFlow()

    private val _activeProfileName = MutableStateFlow<String?>(null)
    val activeProfileName: StateFlow<String?> = _activeProfileName.asStateFlow()

    private val _vpnRunning = MutableStateFlow(false)
    val vpnRunning: StateFlow<Boolean> = _vpnRunning.asStateFlow()

    private val _accessibilityRunning = MutableStateFlow(false)
    val accessibilityRunning: StateFlow<Boolean> = _accessibilityRunning.asStateFlow()

    fun emit(
        type: LogEntryType,
        engineMode: EngineMode,
        packageName: String? = null,
        appLabel: String? = null,
        domain: String? = null,
        queryType: String? = null,
        profileName: String? = null,
        detail: String = "",
        latencyMs: Long? = null,
        success: Boolean = true
    ) {
        val entry = LiveLogEntry(
            id = nextId.getAndIncrement(),
            timestampMillis = System.currentTimeMillis(),
            type = type,
            engineMode = engineMode,
            packageName = packageName,
            appLabel = appLabel,
            domain = domain,
            queryType = queryType,
            profileName = profileName,
            detail = detail,
            latencyMs = latencyMs,
            success = success
        )
        _entries.update { current ->
            buildList(capacity = minOf(current.size + 1, MAX_ENTRIES)) {
                add(entry)
                addAll(current.take(MAX_ENTRIES - 1))
            }
        }
    }

    fun updateActiveContext(packageName: String?, profileName: String?) {
        _activeAppPackage.value = packageName
        _activeProfileName.value = profileName
    }

    fun setVpnRunning(running: Boolean) {
        _vpnRunning.value = running
    }

    fun setAccessibilityRunning(running: Boolean) {
        _accessibilityRunning.value = running
    }

    fun clear() {
        _entries.value = emptyList()
    }
}
