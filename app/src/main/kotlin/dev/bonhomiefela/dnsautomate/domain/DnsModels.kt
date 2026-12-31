package dev.bonhomiefela.dnsautomate.domain

import kotlinx.serialization.Serializable

@Serializable
enum class DnsProtocol {
    /** Device / network default DNS (Private DNS: opportunistic). */
    SYSTEM_DEFAULT,
    /** Turns Private DNS off (useful for captive portals / banking / Wi-Fi logins). */
    OFF,
    /** Standard DNS over UDP/TCP port 53 (Local VPN mode). */
    PLAIN_UDP,
    /** DNS-over-TLS on port 853 (supported in BOTH Private DNS & Local VPN modes). */
    DOT,
    /** DNS-over-HTTPS RFC 8484 wire format (Local VPN mode). */
    DOH
}

@Serializable
enum class EngineMode {
    /** Mode A: Switches Android system Private DNS on foreground app changes. */
    PRIVATE_DNS,
    /** Mode B: Runs a local DNS-only VpnService routing per app UID. */
    LOCAL_VPN
}

@Serializable
data class DnsProfile(
    val id: String,
    val name: String,
    val protocol: DnsProtocol,
    val hostname: String? = null,
    val dohUrl: String? = null,
    val ipAddresses: List<String> = emptyList(),
    val port: Int? = null,
    val isBuiltIn: Boolean = false
) {
    /** Whether this profile can be applied directly via Android Private DNS (Mode A). */
    val supportsPrivateDns: Boolean
        get() = when (protocol) {
            DnsProtocol.SYSTEM_DEFAULT, DnsProtocol.OFF -> true
            DnsProtocol.DOT -> !hostname.isNullOrBlank()
            DnsProtocol.DOH, DnsProtocol.PLAIN_UDP -> !hostname.isNullOrBlank()
        }

    /** Short subtitle for UI chips and cards. */
    fun displaySubtitle(): String = when (protocol) {
        DnsProtocol.SYSTEM_DEFAULT -> "Automatic (System Default)"
        DnsProtocol.OFF -> "Private DNS Off"
        DnsProtocol.DOT -> hostname?.takeIf { it.isNotBlank() } ?: "DoT (unconfigured)"
        DnsProtocol.DOH -> dohUrl?.takeIf { it.isNotBlank() } ?: "DoH (unconfigured)"
        DnsProtocol.PLAIN_UDP -> ipAddresses.firstOrNull() ?: "Plain DNS (unconfigured)"
    }

    /** Validation error message or null if valid. */
    fun validate(): String? = when (protocol) {
        DnsProtocol.SYSTEM_DEFAULT, DnsProtocol.OFF -> null
        DnsProtocol.DOT -> {
            val h = hostname?.trim().orEmpty()
            when {
                h.isEmpty() -> "Hostname is required for DNS-over-TLS"
                h.contains("://") || h.contains("/") || h.contains(" ") ->
                    "Enter hostname only (no https:// or spaces)"
                !h.contains(".") -> "Enter a valid domain hostname"
                else -> null
            }
        }
        DnsProtocol.DOH -> {
            val u = dohUrl?.trim().orEmpty()
            when {
                u.isEmpty() -> "HTTPS URL is required for DNS-over-HTTPS"
                !u.startsWith("https://") -> "DoH URL must start with https://"
                else -> null
            }
        }
        DnsProtocol.PLAIN_UDP -> {
            if (ipAddresses.none { it.isNotBlank() }) "At least one IP address is required"
            else null
        }
    }
}

@Serializable
data class AppRule(
    val packageName: String,
    val profileId: String,
    val enabled: Boolean = true,
    val notes: String = ""
)

data class ResolvedDecision(
    val profile: DnsProfile,
    val source: ResolutionSource,
    val warning: String? = null
)

enum class ResolutionSource {
    APP_RULE,
    UNIVERSAL_LOCK,
    DEFAULT_FALLBACK,
    COMPATIBILITY_FALLBACK
}

enum class LogEntryType {
    PRIVATE_DNS_SWITCH,
    VPN_DNS_QUERY,
    SYSTEM_EVENT,
    ERROR
}

data class LiveLogEntry(
    val id: Long,
    val timestampMillis: Long,
    val type: LogEntryType,
    val engineMode: EngineMode,
    val packageName: String? = null,
    val appLabel: String? = null,
    val domain: String? = null,
    val queryType: String? = null,
    val profileName: String? = null,
    val detail: String = "",
    val latencyMs: Long? = null,
    val success: Boolean = true
)

data class AppSettings(
    val engineMode: EngineMode = EngineMode.PRIVATE_DNS,
    val isAutomationEnabled: Boolean = false,
    /** True = switch DNS per app; False = lock all apps to universalProfileId. */
    val perAppSwitchingEnabled: Boolean = true,
    /** Fallback profile when an app has no rule (used in per-app mode). */
    val defaultProfileId: String = "preset_system_auto",
    /** Single DNS applied to all apps when per-app switching is OFF or on stop. */
    val universalProfileId: String = "preset_system_auto",
    /** Apply universalProfileId when automation/VPN is stopped. */
    val applyUniversalOnStop: Boolean = true,
    /** User explicitly acknowledged network-drop & cache-persistence warnings. */
    val hasAcknowledgedWarnings: Boolean = false,
    /** Debounce delay (ms) for foreground app switching in Mode A. */
    val switchDebounceMs: Long = 250L,
    /** Route IPv6 virtual DNS server in Local VPN mode. */
    val enableIpv6Vpn: Boolean = true,
    /** Use Material You dynamic colors on Android 12+. */
    val useDynamicColors: Boolean = true,
    /** Include system / non-launcher apps in the per-app list. */
    val showSystemApps: Boolean = false
)

data class PrivateDnsSnapshot(
    val mode: String?,
    val specifier: String?
)
