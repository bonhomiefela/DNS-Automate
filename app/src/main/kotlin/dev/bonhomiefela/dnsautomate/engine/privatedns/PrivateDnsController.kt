package dev.bonhomiefela.dnsautomate.engine.privatedns

import android.content.ContentResolver
import android.content.Context
import android.provider.Settings
import dev.bonhomiefela.dnsautomate.domain.DnsProfile
import dev.bonhomiefela.dnsautomate.domain.DnsProtocol
import dev.bonhomiefela.dnsautomate.domain.PrivateDnsSnapshot

sealed interface ApplyResult {
    data class Applied(val mode: String, val specifier: String?) : ApplyResult
    data class Unchanged(val mode: String, val specifier: String?) : ApplyResult
    data class Failed(val reason: String, val isPermissionError: Boolean = false) : ApplyResult
}

/**
 * Reads and updates Android's global Private DNS settings:
 *  - `private_dns_mode`: `"off"`, `"opportunistic"`, or `"hostname"`
 *  - `private_dns_specifier`: DoT hostname when mode is `"hostname"`
 */
class PrivateDnsController(
    private val settingsReader: (String) -> String?,
    private val settingsWriter: (String, String?) -> Unit
) {
    constructor(context: Context) : this(
        settingsReader = { key -> readGlobal(context.contentResolver, key) },
        settingsWriter = { key, value -> writeGlobal(context.contentResolver, key, value) }
    )

    fun readSnapshot(): PrivateDnsSnapshot = PrivateDnsSnapshot(
        mode = settingsReader(KEY_PRIVATE_DNS_MODE),
        specifier = settingsReader(KEY_PRIVATE_DNS_SPECIFIER)
    )

    fun applyProfile(profile: DnsProfile): ApplyResult {
        val (targetMode, targetSpecifier) = mapProfileToSettings(profile)
            ?: return ApplyResult.Failed(
                reason = "Profile '${profile.name}' (${profile.protocol}) has no DoT hostname for Private DNS mode."
            )
        return applyRaw(targetMode, targetSpecifier)
    }

    fun restoreSnapshot(snapshot: PrivateDnsSnapshot): ApplyResult {
        val mode = snapshot.mode ?: MODE_OPPORTUNISTIC
        val specifier = if (mode == MODE_HOSTNAME) snapshot.specifier else null
        return applyRaw(mode, specifier)
    }

    fun applyRaw(targetMode: String, targetSpecifier: String?): ApplyResult {
        val current = readSnapshot()
        val sameMode = current.mode == targetMode
        val sameSpecifier = targetMode != MODE_HOSTNAME || current.specifier == targetSpecifier
        if (sameMode && sameSpecifier) {
            return ApplyResult.Unchanged(targetMode, targetSpecifier)
        }

        return try {
            if (targetMode == MODE_HOSTNAME && !targetSpecifier.isNullOrBlank()) {
                settingsWriter(KEY_PRIVATE_DNS_SPECIFIER, targetSpecifier.trim())
            }
            settingsWriter(KEY_PRIVATE_DNS_MODE, targetMode)
            ApplyResult.Applied(targetMode, targetSpecifier?.trim())
        } catch (se: SecurityException) {
            ApplyResult.Failed(
                reason = "Missing WRITE_SECURE_SETTINGS permission. Grant it via Shizuku or ADB.",
                isPermissionError = true
            )
        } catch (t: Throwable) {
            ApplyResult.Failed(reason = t.message ?: t.javaClass.simpleName)
        }
    }

    companion object {
        const val KEY_PRIVATE_DNS_MODE = "private_dns_mode"
        const val KEY_PRIVATE_DNS_SPECIFIER = "private_dns_specifier"

        const val MODE_OFF = "off"
        const val MODE_OPPORTUNISTIC = "opportunistic"
        const val MODE_HOSTNAME = "hostname"

        fun mapProfileToSettings(profile: DnsProfile): Pair<String, String?>? = when (profile.protocol) {
            DnsProtocol.SYSTEM_DEFAULT -> MODE_OPPORTUNISTIC to null
            DnsProtocol.OFF -> MODE_OFF to null
            DnsProtocol.DOT, DnsProtocol.DOH, DnsProtocol.PLAIN_UDP -> {
                val host = profile.hostname?.trim()?.takeIf { it.isNotEmpty() }
                if (host != null) MODE_HOSTNAME to host else null
            }
        }

        private fun readGlobal(resolver: ContentResolver, key: String): String? =
            runCatching { Settings.Global.getString(resolver, key) }.getOrNull()

        private fun writeGlobal(resolver: ContentResolver, key: String, value: String?) {
            Settings.Global.putString(resolver, key, value)
        }
    }
}
