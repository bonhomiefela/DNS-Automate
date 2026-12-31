package dev.bonhomiefela.dnsautomate.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.bonhomiefela.dnsautomate.domain.AppRule
import dev.bonhomiefela.dnsautomate.domain.DnsProfile
import dev.bonhomiefela.dnsautomate.domain.DnsProtocol

@Entity(tableName = "dns_profiles")
data class DnsProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val protocol: String,
    val hostname: String? = null,
    val dohUrl: String? = null,
    /** Comma-separated bootstrap / plain DNS IP list. */
    val ipAddressesCsv: String = "",
    val port: Int? = null,
    val isBuiltIn: Boolean = false
) {
    fun toDomain(): DnsProfile = DnsProfile(
        id = id,
        name = name,
        protocol = runCatching { DnsProtocol.valueOf(protocol) }
            .getOrDefault(DnsProtocol.SYSTEM_DEFAULT),
        hostname = hostname,
        dohUrl = dohUrl,
        ipAddresses = ipAddressesCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
        port = port,
        isBuiltIn = isBuiltIn
    )

    companion object {
        fun fromDomain(profile: DnsProfile): DnsProfileEntity = DnsProfileEntity(
            id = profile.id,
            name = profile.name,
            protocol = profile.protocol.name,
            hostname = profile.hostname?.trim()?.takeIf { it.isNotEmpty() },
            dohUrl = profile.dohUrl?.trim()?.takeIf { it.isNotEmpty() },
            ipAddressesCsv = profile.ipAddresses.map { it.trim() }.filter { it.isNotEmpty() }
                .joinToString(","),
            port = profile.port,
            isBuiltIn = profile.isBuiltIn
        )
    }
}

@Entity(
    tableName = "app_rules",
    foreignKeys = [
        ForeignKey(
            entity = DnsProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profileId")]
)
data class AppRuleEntity(
    @PrimaryKey val packageName: String,
    val profileId: String,
    val enabled: Boolean = true,
    val notes: String = ""
) {
    fun toDomain(): AppRule = AppRule(
        packageName = packageName,
        profileId = profileId,
        enabled = enabled,
        notes = notes
    )

    companion object {
        fun fromDomain(rule: AppRule): AppRuleEntity = AppRuleEntity(
            packageName = rule.packageName,
            profileId = rule.profileId,
            enabled = rule.enabled,
            notes = rule.notes
        )
    }
}

@Entity(
    tableName = "switch_events",
    indices = [Index("timestampMillis")]
)
data class SwitchEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMillis: Long,
    val engineMode: String,
    val packageName: String?,
    val profileName: String,
    val detail: String,
    val success: Boolean
)
