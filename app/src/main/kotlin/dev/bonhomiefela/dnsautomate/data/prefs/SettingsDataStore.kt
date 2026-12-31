package dev.bonhomiefela.dnsautomate.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.bonhomiefela.dnsautomate.data.model.Presets
import dev.bonhomiefela.dnsautomate.domain.AppSettings
import dev.bonhomiefela.dnsautomate.domain.EngineMode
import dev.bonhomiefela.dnsautomate.domain.PrivateDnsSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "dns_automate_prefs")

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val ENGINE_MODE = stringPreferencesKey("engine_mode")
        val AUTOMATION_ENABLED = booleanPreferencesKey("automation_enabled")
        val PER_APP_SWITCHING = booleanPreferencesKey("per_app_switching_enabled")
        val DEFAULT_PROFILE_ID = stringPreferencesKey("default_profile_id")
        val UNIVERSAL_PROFILE_ID = stringPreferencesKey("universal_profile_id")
        val APPLY_UNIVERSAL_ON_STOP = booleanPreferencesKey("apply_universal_on_stop")
        val ACK_WARNINGS = booleanPreferencesKey("has_acknowledged_warnings")
        val DEBOUNCE_MS = longPreferencesKey("switch_debounce_ms")
        val ENABLE_IPV6_VPN = booleanPreferencesKey("enable_ipv6_vpn")
        val DYNAMIC_COLORS = booleanPreferencesKey("use_dynamic_colors")
        val SHOW_SYSTEM_APPS = booleanPreferencesKey("show_system_apps")
        val SNAPSHOT_MODE = stringPreferencesKey("snapshot_private_dns_mode")
        val SNAPSHOT_SPECIFIER = stringPreferencesKey("snapshot_private_dns_specifier")
        val HAS_SNAPSHOT = booleanPreferencesKey("has_private_dns_snapshot")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            engineMode = prefs[Keys.ENGINE_MODE]
                ?.let { runCatching { EngineMode.valueOf(it) }.getOrNull() }
                ?: EngineMode.PRIVATE_DNS,
            isAutomationEnabled = prefs[Keys.AUTOMATION_ENABLED] ?: false,
            perAppSwitchingEnabled = prefs[Keys.PER_APP_SWITCHING] ?: true,
            defaultProfileId = prefs[Keys.DEFAULT_PROFILE_ID] ?: Presets.SYSTEM_AUTO_ID,
            universalProfileId = prefs[Keys.UNIVERSAL_PROFILE_ID] ?: Presets.SYSTEM_AUTO_ID,
            applyUniversalOnStop = prefs[Keys.APPLY_UNIVERSAL_ON_STOP] ?: true,
            hasAcknowledgedWarnings = prefs[Keys.ACK_WARNINGS] ?: false,
            switchDebounceMs = prefs[Keys.DEBOUNCE_MS] ?: 250L,
            enableIpv6Vpn = prefs[Keys.ENABLE_IPV6_VPN] ?: true,
            useDynamicColors = prefs[Keys.DYNAMIC_COLORS] ?: true,
            showSystemApps = prefs[Keys.SHOW_SYSTEM_APPS] ?: false
        )
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun setEngineMode(mode: EngineMode) {
        context.dataStore.edit { it[Keys.ENGINE_MODE] = mode.name }
    }

    suspend fun setAutomationEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTOMATION_ENABLED] = enabled }
    }

    suspend fun setPerAppSwitchingEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PER_APP_SWITCHING] = enabled }
    }

    suspend fun setDefaultProfileId(profileId: String) {
        context.dataStore.edit { it[Keys.DEFAULT_PROFILE_ID] = profileId }
    }

    suspend fun setUniversalProfileId(profileId: String) {
        context.dataStore.edit { it[Keys.UNIVERSAL_PROFILE_ID] = profileId }
    }

    suspend fun setApplyUniversalOnStop(enabled: Boolean) {
        context.dataStore.edit { it[Keys.APPLY_UNIVERSAL_ON_STOP] = enabled }
    }

    suspend fun setWarningsAcknowledged(acknowledged: Boolean) {
        context.dataStore.edit { it[Keys.ACK_WARNINGS] = acknowledged }
    }

    suspend fun setSwitchDebounceMs(ms: Long) {
        context.dataStore.edit { it[Keys.DEBOUNCE_MS] = ms.coerceIn(0L, 2000L) }
    }

    suspend fun setEnableIpv6Vpn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ENABLE_IPV6_VPN] = enabled }
    }

    suspend fun setUseDynamicColors(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLORS] = enabled }
    }

    suspend fun setShowSystemApps(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_SYSTEM_APPS] = show }
    }

    suspend fun savePrivateDnsSnapshot(snapshot: PrivateDnsSnapshot) {
        context.dataStore.edit {
            it[Keys.HAS_SNAPSHOT] = true
            if (snapshot.mode != null) it[Keys.SNAPSHOT_MODE] = snapshot.mode
            else it.remove(Keys.SNAPSHOT_MODE)
            if (snapshot.specifier != null) it[Keys.SNAPSHOT_SPECIFIER] = snapshot.specifier
            else it.remove(Keys.SNAPSHOT_SPECIFIER)
        }
    }

    suspend fun getPrivateDnsSnapshot(): PrivateDnsSnapshot? {
        val prefs = context.dataStore.data.first()
        if (prefs[Keys.HAS_SNAPSHOT] != true) return null
        return PrivateDnsSnapshot(
            mode = prefs[Keys.SNAPSHOT_MODE],
            specifier = prefs[Keys.SNAPSHOT_SPECIFIER]
        )
    }

    suspend fun clearPrivateDnsSnapshot() {
        context.dataStore.edit {
            it[Keys.HAS_SNAPSHOT] = false
            it.remove(Keys.SNAPSHOT_MODE)
            it.remove(Keys.SNAPSHOT_SPECIFIER)
        }
    }

    suspend fun applyBackupSettings(settings: AppSettings) {
        context.dataStore.edit {
            it[Keys.ENGINE_MODE] = settings.engineMode.name
            it[Keys.PER_APP_SWITCHING] = settings.perAppSwitchingEnabled
            it[Keys.DEFAULT_PROFILE_ID] = settings.defaultProfileId
            it[Keys.UNIVERSAL_PROFILE_ID] = settings.universalProfileId
            it[Keys.APPLY_UNIVERSAL_ON_STOP] = settings.applyUniversalOnStop
            it[Keys.DEBOUNCE_MS] = settings.switchDebounceMs.coerceIn(0L, 2000L)
            it[Keys.ENABLE_IPV6_VPN] = settings.enableIpv6Vpn
            it[Keys.DYNAMIC_COLORS] = settings.useDynamicColors
            it[Keys.SHOW_SYSTEM_APPS] = settings.showSystemApps
        }
    }
}
