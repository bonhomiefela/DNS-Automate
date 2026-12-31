package dev.bonhomiefela.dnsautomate.ui.home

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.bonhomiefela.dnsautomate.domain.AppRule
import dev.bonhomiefela.dnsautomate.domain.AppSettings
import dev.bonhomiefela.dnsautomate.domain.DnsProfile
import dev.bonhomiefela.dnsautomate.domain.EngineMode
import dev.bonhomiefela.dnsautomate.system.PermissionHealth
import dev.bonhomiefela.dnsautomate.ui.components.DnsWarningsCard
import dev.bonhomiefela.dnsautomate.ui.components.ProfilePickerDialog
import dev.bonhomiefela.dnsautomate.ui.components.StatusPill

@Composable
fun HomeScreen(
    settings: AppSettings,
    profiles: List<DnsProfile>,
    rules: List<AppRule>,
    permissionHealth: PermissionHealth,
    activeAppLabel: String?,
    activeProfileName: String?,
    vpnRunning: Boolean,
    accessibilityRunning: Boolean,
    onToggleAutomation: (Boolean) -> Unit,
    onSelectEngineMode: (EngineMode) -> Unit,
    onTogglePerAppSwitching: (Boolean) -> Unit,
    onSelectDefaultProfile: (String) -> Unit,
    onSelectUniversalProfile: (String) -> Unit,
    onOpenSetup: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowWarnings: () -> Unit
) {
    var pickingDefault by remember { mutableStateOf(false) }
    var pickingUniversal by remember { mutableStateOf(false) }

    val profilesById = remember(profiles) { profiles.associateBy { it.id } }
    val defaultProfile = profilesById[settings.defaultProfileId]
    val universalProfile = profilesById[settings.universalProfileId]
    val isActive = if (settings.engineMode == EngineMode.LOCAL_VPN) {
        vpnRunning || settings.isAutomationEnabled
    } else {
        settings.isAutomationEnabled
    }

    val needsSetup = when (settings.engineMode) {
        EngineMode.PRIVATE_DNS -> !permissionHealth.isPrivateDnsReady
        EngineMode.LOCAL_VPN -> !permissionHealth.isVpnConsentGranted
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "DNS Automate",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Dual-engine per-app DNS switcher",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row {
                IconButton(onClick = onShowWarnings) {
                    Icon(Icons.Filled.Info, contentDescription = "Warnings & Tips")
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings")
                }
            }
        }

        // Master Status Card
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.elevatedCardColors(
                containerColor = if (isActive) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.Shield, contentDescription = null)
                        Column {
                            Text(
                                text = if (isActive) "Active" else "Paused",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when {
                                    !isActive && settings.applyUniversalOnStop ->
                                        "Universal DNS: ${universalProfile?.name ?: "Automatic"}"
                                    !settings.perAppSwitchingEnabled ->
                                        "Locked to Universal DNS"
                                    settings.engineMode == EngineMode.PRIVATE_DNS ->
                                        "Private DNS auto-switching"
                                    else ->
                                        "Local VPN per-app routing"
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Switch(
                        checked = isActive,
                        onCheckedChange = onToggleAutomation
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(
                        text = "${rules.count { it.enabled }} app rules",
                        isPositive = rules.any { it.enabled }
                    )
                    if (settings.engineMode == EngineMode.PRIVATE_DNS) {
                        StatusPill(
                            text = if (accessibilityRunning) "Monitor on" else "Monitor off",
                            isPositive = accessibilityRunning
                        )
                    } else {
                        StatusPill(
                            text = if (vpnRunning) "VPN connected" else "VPN stopped",
                            isPositive = vpnRunning
                        )
                    }
                    StatusPill(
                        text = if (permissionHealth.isIgnoringBatteryOptimizations) "Unrestricted" else "Battery opt.",
                        isPositive = permissionHealth.isIgnoringBatteryOptimizations
                    )
                }

                if (isActive && (!activeAppLabel.isNullOrBlank() || !activeProfileName.isNullOrBlank())) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                        )
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            if (!activeAppLabel.isNullOrBlank()) {
                                Text(
                                    text = "Last App: $activeAppLabel",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            Text(
                                text = "Active DNS: ${activeProfileName ?: "Unknown"}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Setup Warning Banner
        if (needsSetup || !permissionHealth.isIgnoringBatteryOptimizations) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (needsSetup) "Setup Required" else "Battery Optimization Active",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (needsSetup) {
                                if (settings.engineMode == EngineMode.PRIVATE_DNS) {
                                    "Complete Shizuku & Accessibility setup to enable Private DNS switching."
                                } else {
                                    "Grant VPN permission to start per-app DNS routing."
                                }
                            } else {
                                "Disable battery optimization so Android won't kill DNS Automate in the background."
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Button(onClick = onOpenSetup, modifier = Modifier.padding(start = 8.dp)) {
                        Icon(Icons.Filled.Build, contentDescription = null)
                    }
                }
            }
        }

        // Engine Selector
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Engine Mode",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = settings.engineMode == EngineMode.PRIVATE_DNS,
                        onClick = { onSelectEngineMode(EngineMode.PRIVATE_DNS) },
                        label = { Text("Private DNS (Shizuku)") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = settings.engineMode == EngineMode.LOCAL_VPN,
                        onClick = { onSelectEngineMode(EngineMode.LOCAL_VPN) },
                        label = { Text("Local VPN") },
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    text = if (settings.engineMode == EngineMode.PRIVATE_DNS) {
                        "Switches Android system Private DNS when you open each app. Keeps VPN slot free. Requires Shizuku / WRITE_SECURE_SETTINGS."
                    } else {
                        "Local DNS-only tunnel supporting simultaneous per-app DNS (UDP, DoT & DoH) without ADB or Shizuku. Uses Android's single VPN slot."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Per-App Switching vs Universal DNS Lock
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null)
                        Column {
                            Text(
                                text = "Per-App Auto Switching",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (settings.perAppSwitchingEnabled) {
                                    "Switching automatically per app rule"
                                } else {
                                    "Stopped — Universal DNS stays active for all apps"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = settings.perAppSwitchingEnabled,
                        onCheckedChange = onTogglePerAppSwitching
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { pickingUniversal = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Universal DNS", style = MaterialTheme.typography.labelSmall)
                            Text(
                                universalProfile?.name ?: "Automatic",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { pickingDefault = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Default Fallback", style = MaterialTheme.typography.labelSmall)
                            Text(
                                defaultProfile?.name ?: "Automatic",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Persistent reminder card when user hasn't acknowledged warnings yet
        if (!settings.hasAcknowledgedWarnings) {
            DnsWarningsCard()
        }

        Spacer(Modifier.height(8.dp))
    }

    if (pickingDefault) {
        ProfilePickerDialog(
            title = "Default Fallback DNS",
            profiles = profiles,
            selectedProfileId = settings.defaultProfileId,
            onSelect = { id ->
                if (id != null) onSelectDefaultProfile(id)
                pickingDefault = false
            },
            onDismiss = { pickingDefault = false }
        )
    }

    if (pickingUniversal) {
        ProfilePickerDialog(
            title = "Universal DNS (All Apps)",
            profiles = profiles,
            selectedProfileId = settings.universalProfileId,
            onSelect = { id ->
                if (id != null) onSelectUniversalProfile(id)
                pickingUniversal = false
            },
            onDismiss = { pickingUniversal = false }
        )
    }
}
