package dev.bonhomiefela.dnsautomate.ui.setup

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.bonhomiefela.dnsautomate.engine.shizuku.ShizukuManager
import dev.bonhomiefela.dnsautomate.engine.shizuku.ShizukuStatus
import dev.bonhomiefela.dnsautomate.system.PermissionHealth
import dev.bonhomiefela.dnsautomate.ui.components.DnsWarningsCard
import dev.bonhomiefela.dnsautomate.ui.components.StatusPill

@Composable
fun SetupWizardScreen(
    health: PermissionHealth,
    adbCommand: String,
    oemBatteryGuide: Pair<String, List<String>>,
    onRefresh: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onGrantViaShizuku: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onPrepareVpn: () -> Unit,
    onCopiedNotice: (String) -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Setup & Permissions",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            OutlinedButton(onClick = onRefresh) { Text("Refresh") }
        }

        // Mandatory Warnings
        DnsWarningsCard()

        // 1. Shizuku Setup (Mandatory primary flow for Mode A)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "1. Shizuku Setup (Private DNS Mode)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    StatusPill(
                        text = when (health.shizukuStatus) {
                            ShizukuStatus.READY -> "Ready"
                            ShizukuStatus.PERMISSION_DENIED -> "Needs Auth"
                            ShizukuStatus.NOT_RUNNING -> "Not Running"
                            ShizukuStatus.NOT_INSTALLED -> "Not Installed"
                        },
                        isPositive = health.shizukuStatus == ShizukuStatus.READY
                    )
                }
                Text(
                    text = "Shizuku grants WRITE_SECURE_SETTINGS directly on-device without a PC or root (using Android Wireless Debugging).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (health.shizukuStatus) {
                        ShizukuStatus.NOT_INSTALLED -> {
                            Button(onClick = {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://shizuku.rikka.app/")
                                )
                                runCatching { context.startActivity(intent) }
                            }) {
                                Text("Install Shizuku")
                            }
                        }
                        ShizukuStatus.NOT_RUNNING -> {
                            Button(onClick = {
                                val launch = context.packageManager.getLaunchIntentForPackage(
                                    ShizukuManager.SHIZUKU_PACKAGE
                                )
                                if (launch != null) context.startActivity(launch)
                            }) {
                                Text("Open Shizuku")
                            }
                        }
                        ShizukuStatus.PERMISSION_DENIED -> {
                            Button(onClick = onRequestShizukuPermission) {
                                Text("Authorize Shizuku")
                            }
                        }
                        ShizukuStatus.READY -> {
                            Button(
                                onClick = onGrantViaShizuku,
                                enabled = !health.hasWriteSecureSettings
                            ) {
                                Text(
                                    if (health.hasWriteSecureSettings) "Permission Granted"
                                    else "Grant WRITE_SECURE_SETTINGS"
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. WRITE_SECURE_SETTINGS status + ADB fallback
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "2. WRITE_SECURE_SETTINGS",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    StatusPill(
                        text = if (health.hasWriteSecureSettings) "Granted" else "Missing",
                        isPositive = health.hasWriteSecureSettings
                    )
                }
                if (!health.hasWriteSecureSettings) {
                    Text(
                        text = "Granted automatically via Shizuku above, or run this one-time ADB command from a PC:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = adbCommand,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                    OutlinedButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("ADB Command", adbCommand))
                        onCopiedNotice("ADB command copied to clipboard.")
                    }) {
                        Text("Copy ADB Command")
                    }
                }
            }
        }

        // 3. Accessibility Service
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "3. Foreground App Monitor",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    StatusPill(
                        text = if (health.isAccessibilityEnabled) "Enabled" else "Off",
                        isPositive = health.isAccessibilityEnabled
                    )
                }
                Text(
                    text = "Only detects app switches (TYPE_WINDOW_STATE_CHANGED). Screen content reading is disabled.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                }) {
                    Text("Open Accessibility Settings")
                }
            }
        }

        // 4. Local VPN Consent (Mode B)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "4. Local VPN Consent (VPN Mode)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    StatusPill(
                        text = if (health.isVpnConsentGranted) "Granted" else "Not Yet",
                        isPositive = health.isVpnConsentGranted
                    )
                }
                Text(
                    text = "Needed only for Local Per-App DNS VPN mode (no ADB or Shizuku required).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onPrepareVpn) {
                    Text("Grant / Start VPN Consent")
                }
            }
        }

        // 5. Battery Optimization & Keep-Awake Guide
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "5. Battery Optimization & Keep-Awake",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    StatusPill(
                        text = if (health.isIgnoringBatteryOptimizations) "Unrestricted" else "Optimized",
                        isPositive = health.isIgnoringBatteryOptimizations
                    )
                }
                Text(
                    text = "Allow DNS Automate to bypass battery optimization so Android doesn't kill the switching service or VPN in the background.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRequestBatteryOptimization,
                        enabled = !health.isIgnoringBatteryOptimizations
                    ) {
                        Text(
                            if (health.isIgnoringBatteryOptimizations) "Already Unrestricted"
                            else "Disable Battery Opt."
                        )
                    }
                    OutlinedButton(onClick = {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${context.packageName}")
                        )
                        runCatching { context.startActivity(intent) }
                    }) {
                        Text("App Info")
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Keep-Awake Tips for ${oemBatteryGuide.first}:",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                oemBatteryGuide.second.forEach { tip ->
                    Text(
                        text = "• $tip",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}
