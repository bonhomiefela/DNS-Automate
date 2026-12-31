package dev.bonhomiefela.dnsautomate.system

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import dev.bonhomiefela.dnsautomate.engine.privatedns.AppMonitorAccessibilityService
import dev.bonhomiefela.dnsautomate.engine.shizuku.ShizukuManager
import dev.bonhomiefela.dnsautomate.engine.shizuku.ShizukuStatus

data class PermissionHealth(
    val shizukuStatus: ShizukuStatus,
    val hasWriteSecureSettings: Boolean,
    val isAccessibilityEnabled: Boolean,
    val isVpnConsentGranted: Boolean,
    val isIgnoringBatteryOptimizations: Boolean,
    val hasNotificationPermission: Boolean
) {
    val isPrivateDnsReady: Boolean
        get() = hasWriteSecureSettings && isAccessibilityEnabled
}

class PermissionStatusChecker(
    private val context: Context,
    private val shizukuManager: ShizukuManager
) {
    fun checkAll(): PermissionHealth {
        val shizuku = shizukuManager.refreshStatus()
        return PermissionHealth(
            shizukuStatus = shizuku,
            hasWriteSecureSettings = hasWriteSecureSettings(),
            isAccessibilityEnabled = isAccessibilityServiceEnabled(),
            isVpnConsentGranted = isVpnPrepared(),
            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations(),
            hasNotificationPermission = hasPostNotifications()
        )
    }

    fun hasWriteSecureSettings(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED

    fun isAccessibilityServiceEnabled(): Boolean {
        val expected = ComponentName(context, AppMonitorAccessibilityService::class.java)
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val enabledServices = am?.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        ) ?: emptyList()

        if (enabledServices.any {
                val info = it.resolveInfo.serviceInfo
                info.packageName == expected.packageName && info.name == expected.className
            }
        ) {
            return true
        }

        val raw = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return raw.split(':').any {
            val cn = ComponentName.unflattenFromString(it)
            cn == expected
        }
    }

    fun isVpnPrepared(): Boolean = VpnService.prepare(context) == null

    fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun hasPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun adbGrantCommand(): String =
        "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"

    fun oemBatteryGuide(): Pair<String, List<String>> {
        val manufacturer = Build.MANUFACTURER.lowercase()
        return when {
            "xiaomi" in manufacturer || "redmi" in manufacturer || "poco" in manufacturer ->
                "Xiaomi / MIUI / HyperOS" to listOf(
                    "Enable Autostart for DNS Automate in App Info.",
                    "Set Battery Saver to \"No restrictions\".",
                    "Lock DNS Automate in the Recents screen so it stays awake."
                )
            "samsung" in manufacturer ->
                "Samsung One UI" to listOf(
                    "Set Battery usage to \"Unrestricted\" in App Info → Battery.",
                    "Add DNS Automate to \"Never sleeping apps\" under Device care → Battery → Background usage limits.",
                    "Disable \"Put unused apps to sleep\" for this app."
                )
            "oneplus" in manufacturer ->
                "OnePlus / OxygenOS" to listOf(
                    "Set Battery optimization to \"Don't optimize\".",
                    "Enable \"Allow background activity\" and \"Auto-launch\".",
                    "Lock the app in Recents."
                )
            "oppo" in manufacturer || "realme" in manufacturer ->
                "Oppo / Realme / ColorOS" to listOf(
                    "Enable \"Allow background activity\" and \"Allow auto-launch\".",
                    "Turn off \"Suspend execution for cached apps\" or battery saver limits for DNS Automate."
                )
            "vivo" in manufacturer || "iqoo" in manufacturer ->
                "Vivo / iQOO / FuntouchOS" to listOf(
                    "Set Background power consumption management to \"Don't restrict\".",
                    "Enable \"Autostart\" for DNS Automate."
                )
            else ->
                "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} / Android" to listOf(
                    "Allow \"Ignore battery optimizations\" above (Unrestricted battery mode).",
                    "Avoid force-stopping the app; use the in-app Pause/Stop toggle instead.",
                    "Keep the Accessibility service enabled if using Private DNS auto-switching."
                )
        }
    }
}
