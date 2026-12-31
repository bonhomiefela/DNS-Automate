package dev.bonhomiefela.dnsautomate.system

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean
)

/**
 * Fetches installed applications via PackageManager without requiring any runtime permission prompt
 * (backed by QUERY_ALL_PACKAGES in AndroidManifest.xml).
 */
class InstalledAppsProvider(private val context: Context) {

    private val labelCache = ConcurrentHashMap<String, String>()
    private val pm: PackageManager = context.packageManager

    suspend fun getInstalledApps(includeSystemApps: Boolean): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
            val packages = runCatching {
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
            }.getOrDefault(emptyList())

            packages
                .asSequence()
                .filter { it.packageName != context.packageName }
                .filter { app ->
                    if (includeSystemApps) true
                    else {
                        val isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                        val hasLauncher = pm.getLaunchIntentForPackage(app.packageName) != null
                        !isSystem || hasLauncher
                    }
                }
                .map { app ->
                    val label = runCatching { app.loadLabel(pm).toString() }
                        .getOrDefault(app.packageName)
                    labelCache[app.packageName] = label
                    InstalledAppInfo(
                        packageName = app.packageName,
                        label = label,
                        isSystemApp = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    )
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
                .toList()
        }

    fun getAppLabel(packageName: String): String =
        labelCache.getOrPut(packageName) {
            runCatching {
                val info = pm.getApplicationInfo(packageName, 0)
                info.loadLabel(pm).toString()
            }.getOrDefault(packageName)
        }

    fun loadAppIcon(packageName: String): Drawable? =
        runCatching { pm.getApplicationIcon(packageName) }.getOrNull()
}
