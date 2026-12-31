package dev.bonhomiefela.dnsautomate.data.repository

import dev.bonhomiefela.dnsautomate.data.db.AppDatabase
import dev.bonhomiefela.dnsautomate.data.db.AppRuleEntity
import dev.bonhomiefela.dnsautomate.data.db.DnsProfileEntity
import dev.bonhomiefela.dnsautomate.data.db.SwitchEventEntity
import dev.bonhomiefela.dnsautomate.data.model.Presets
import dev.bonhomiefela.dnsautomate.data.prefs.SettingsDataStore
import dev.bonhomiefela.dnsautomate.domain.AppRule
import dev.bonhomiefela.dnsautomate.domain.AppSettings
import dev.bonhomiefela.dnsautomate.domain.DnsProfile
import dev.bonhomiefela.dnsautomate.domain.DnsProtocol
import dev.bonhomiefela.dnsautomate.domain.EngineMode
import dev.bonhomiefela.dnsautomate.domain.LiveLogBus
import dev.bonhomiefela.dnsautomate.domain.LogEntryType
import dev.bonhomiefela.dnsautomate.domain.ResolvedDecision
import dev.bonhomiefela.dnsautomate.domain.RuleResolver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class DnsConfigRepository(
    private val database: AppDatabase,
    val settingsStore: SettingsDataStore,
    private val backupSerializer: ConfigBackupSerializer = ConfigBackupSerializer(),
    private val ruleResolver: RuleResolver = RuleResolver()
) {
    private val profileDao = database.profileDao()
    private val ruleDao = database.appRuleDao()
    private val switchEventDao = database.switchEventDao()

    val profilesFlow: Flow<List<DnsProfile>> =
        profileDao.observeAll().map { list -> list.map { it.toDomain() } }

    val rulesFlow: Flow<List<AppRule>> =
        ruleDao.observeAll().map { list -> list.map { it.toDomain() } }

    val settingsFlow: Flow<AppSettings> = settingsStore.settingsFlow

    val persistedEventsFlow: Flow<List<SwitchEventEntity>> = switchEventDao.observeRecent()

    suspend fun ensurePresetsSeeded() {
        if (profileDao.count() == 0) {
            profileDao.upsertAll(Presets.defaultProfiles.map { DnsProfileEntity.fromDomain(it) })
        }
    }

    suspend fun getProfiles(): List<DnsProfile> {
        ensurePresetsSeeded()
        return profileDao.getAll().map { it.toDomain() }
    }

    suspend fun getRules(): List<AppRule> = ruleDao.getAll().map { it.toDomain() }

    suspend fun getProfileById(id: String): DnsProfile? =
        profileDao.getById(id)?.toDomain()

    suspend fun upsertProfile(profile: DnsProfile): Result<Unit> {
        val error = profile.validate()
        if (error != null) return Result.failure(IllegalArgumentException(error))
        profileDao.upsert(DnsProfileEntity.fromDomain(profile))
        return Result.success(Unit)
    }

    suspend fun deleteCustomProfile(id: String) {
        profileDao.deleteCustom(id)
        val settings = settingsStore.getSettings()
        if (settings.defaultProfileId == id) {
            settingsStore.setDefaultProfileId(Presets.SYSTEM_AUTO_ID)
        }
        if (settings.universalProfileId == id) {
            settingsStore.setUniversalProfileId(Presets.SYSTEM_AUTO_ID)
        }
    }

    suspend fun setAppRule(rule: AppRule) {
        ruleDao.upsert(AppRuleEntity.fromDomain(rule))
    }

    suspend fun removeAppRule(packageName: String) {
        ruleDao.delete(packageName)
    }

    suspend fun resolveForPackage(
        packageName: String?,
        engineMode: EngineMode? = null
    ): ResolvedDecision {
        ensurePresetsSeeded()
        val settings = settingsStore.getSettings()
        val profiles = profileDao.getAll().map { it.toDomain() }.associateBy { it.id }
        val rules = ruleDao.getAll().map { it.toDomain() }.associateBy { it.packageName }
        val fallbackAuto = Presets.defaultProfiles.first()
        val defaultProfile = profiles[settings.defaultProfileId] ?: fallbackAuto
        val universalProfile = profiles[settings.universalProfileId] ?: defaultProfile
        return ruleResolver.resolve(
            packageName = packageName,
            rulesByPackage = rules,
            profilesById = profiles,
            defaultProfile = defaultProfile,
            universalProfile = universalProfile,
            perAppSwitchingEnabled = settings.perAppSwitchingEnabled,
            engineMode = engineMode ?: settings.engineMode
        )
    }

    suspend fun getUniversalProfile(): DnsProfile {
        ensurePresetsSeeded()
        val settings = settingsStore.getSettings()
        return profileDao.getById(settings.universalProfileId)?.toDomain()
            ?: Presets.defaultProfiles.first { it.protocol == DnsProtocol.SYSTEM_DEFAULT }
    }

    suspend fun recordSwitchEvent(
        engineMode: EngineMode,
        packageName: String?,
        appLabel: String?,
        profileName: String,
        detail: String,
        success: Boolean
    ) {
        val now = System.currentTimeMillis()
        switchEventDao.insert(
            SwitchEventEntity(
                timestampMillis = now,
                engineMode = engineMode.name,
                packageName = packageName,
                profileName = profileName,
                detail = detail,
                success = success
            )
        )
        switchEventDao.pruneOld()
        LiveLogBus.emit(
            type = if (success) LogEntryType.PRIVATE_DNS_SWITCH else LogEntryType.ERROR,
            engineMode = engineMode,
            packageName = packageName,
            appLabel = appLabel,
            profileName = profileName,
            detail = detail,
            success = success
        )
    }

    suspend fun exportJson(): String {
        val profiles = getProfiles()
        val rules = rulesFlow.first()
        val settings = settingsStore.getSettings()
        return backupSerializer.encode(profiles, rules, settings)
    }

    suspend fun importJson(rawJson: String): Result<Pair<Int, Int>> {
        val decoded = backupSerializer.decode(rawJson).getOrElse { return Result.failure(it) }
        val existingPresets = Presets.defaultProfiles.associateBy { it.id }
        val mergedProfiles = buildList {
            // Keep built-in presets always available
            existingPresets.values.forEach { preset ->
                val incoming = decoded.profiles.find { it.id == preset.id }
                add(incoming ?: preset)
            }
            decoded.profiles.filter { it.id !in existingPresets }.forEach { add(it) }
        }
        profileDao.upsertAll(mergedProfiles.map { DnsProfileEntity.fromDomain(it) })
        val validIds = mergedProfiles.map { it.id }.toSet()
        val validRules = decoded.rules.filter { it.profileId in validIds }
        ruleDao.clearAll()
        ruleDao.upsertAll(validRules.map { AppRuleEntity.fromDomain(it) })

        val current = settingsStore.getSettings()
        settingsStore.applyBackupSettings(
            current.copy(
                defaultProfileId = decoded.defaultProfileId?.takeIf { it in validIds }
                    ?: current.defaultProfileId,
                universalProfileId = decoded.universalProfileId?.takeIf { it in validIds }
                    ?: current.universalProfileId,
                perAppSwitchingEnabled = decoded.perAppSwitchingEnabled,
                applyUniversalOnStop = decoded.applyUniversalOnStop,
                switchDebounceMs = decoded.switchDebounceMs,
                enableIpv6Vpn = decoded.enableIpv6Vpn
            )
        )
        return Result.success(mergedProfiles.size to validRules.size)
    }

    suspend fun clearPersistedEvents() {
        switchEventDao.clearAll()
        LiveLogBus.clear()
    }
}
