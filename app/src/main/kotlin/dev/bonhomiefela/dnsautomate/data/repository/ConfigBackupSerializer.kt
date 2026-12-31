package dev.bonhomiefela.dnsautomate.data.repository

import dev.bonhomiefela.dnsautomate.domain.AppRule
import dev.bonhomiefela.dnsautomate.domain.AppSettings
import dev.bonhomiefela.dnsautomate.domain.DnsProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BackupPayload(
    val version: Int = 1,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val profiles: List<DnsProfile> = emptyList(),
    val rules: List<AppRule> = emptyList(),
    val defaultProfileId: String? = null,
    val universalProfileId: String? = null,
    val perAppSwitchingEnabled: Boolean = true,
    val applyUniversalOnStop: Boolean = true,
    val switchDebounceMs: Long = 250L,
    val enableIpv6Vpn: Boolean = true
)

class ConfigBackupSerializer {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(
        profiles: List<DnsProfile>,
        rules: List<AppRule>,
        settings: AppSettings
    ): String {
        val payload = BackupPayload(
            profiles = profiles,
            rules = rules,
            defaultProfileId = settings.defaultProfileId,
            universalProfileId = settings.universalProfileId,
            perAppSwitchingEnabled = settings.perAppSwitchingEnabled,
            applyUniversalOnStop = settings.applyUniversalOnStop,
            switchDebounceMs = settings.switchDebounceMs,
            enableIpv6Vpn = settings.enableIpv6Vpn
        )
        return json.encodeToString(payload)
    }

    fun decode(rawJson: String): Result<BackupPayload> = runCatching {
        val parsed = json.decodeFromString<BackupPayload>(rawJson)
        val invalidProfile = parsed.profiles.firstOrNull { it.validate() != null }
        if (invalidProfile != null) {
            throw IllegalArgumentException(
                "Invalid profile '${invalidProfile.name}': ${invalidProfile.validate()}"
            )
        }
        val profileIds = parsed.profiles.map { it.id }.toSet()
        val dedupedProfiles = parsed.profiles.distinctBy { it.id }
        val validRules = parsed.rules
            .filter { it.packageName.isNotBlank() && it.profileId in profileIds }
            .distinctBy { it.packageName }
        parsed.copy(
            profiles = dedupedProfiles,
            rules = validRules
        )
    }
}
