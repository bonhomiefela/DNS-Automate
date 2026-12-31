package dev.bonhomiefela.dnsautomate

import android.app.Application
import dev.bonhomiefela.dnsautomate.data.db.AppDatabase
import dev.bonhomiefela.dnsautomate.data.prefs.SettingsDataStore
import dev.bonhomiefela.dnsautomate.data.repository.DnsConfigRepository
import dev.bonhomiefela.dnsautomate.engine.privatedns.PrivateDnsController
import dev.bonhomiefela.dnsautomate.engine.shizuku.ShizukuManager
import dev.bonhomiefela.dnsautomate.system.InstalledAppsProvider
import dev.bonhomiefela.dnsautomate.system.PermissionStatusChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DnsAutomateApp : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var database: AppDatabase
        private set
    lateinit var settingsStore: SettingsDataStore
        private set
    lateinit var repository: DnsConfigRepository
        private set
    lateinit var privateDnsController: PrivateDnsController
        private set
    lateinit var shizukuManager: ShizukuManager
        private set
    lateinit var permissionChecker: PermissionStatusChecker
        private set
    lateinit var installedAppsProvider: InstalledAppsProvider
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        settingsStore = SettingsDataStore(this)
        repository = DnsConfigRepository(database, settingsStore)
        privateDnsController = PrivateDnsController(this)
        shizukuManager = ShizukuManager(this)
        permissionChecker = PermissionStatusChecker(this, shizukuManager)
        installedAppsProvider = InstalledAppsProvider(this)

        shizukuManager.registerListeners()

        applicationScope.launch(Dispatchers.IO) {
            repository.ensurePresetsSeeded()
        }
    }

    override fun onTerminate() {
        shizukuManager.unregisterListeners()
        super.onTerminate()
    }
}
