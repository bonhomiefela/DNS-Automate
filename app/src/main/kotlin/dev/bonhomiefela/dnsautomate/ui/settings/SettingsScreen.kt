package dev.bonhomiefela.dnsautomate.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.bonhomiefela.dnsautomate.domain.AppSettings

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onToggleApplyUniversalOnStop: (Boolean) -> Unit,
    onChangeDebounceMs: (Long) -> Unit,
    onToggleIpv6Vpn: (Boolean) -> Unit,
    onToggleDynamicColors: (Boolean) -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onShowWarnings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Automation Behavior",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                SettingSwitchRow(
                    title = "Apply Universal DNS on Stop",
                    subtitle = "When pausing automation or stopping Local VPN, apply your selected Universal DNS globally.",
                    checked = settings.applyUniversalOnStop,
                    onCheckedChange = onToggleApplyUniversalOnStop
                )
                Column {
                    Text(
                        text = "App Switch Debounce: ${settings.switchDebounceMs} ms",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Delay before switching Private DNS to avoid flapping during rapid app switches.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = settings.switchDebounceMs.toFloat(),
                        onValueChange = { onChangeDebounceMs(it.toLong()) },
                        valueRange = 0f..1000f,
                        steps = 9
                    )
                }
                SettingSwitchRow(
                    title = "Enable IPv6 Virtual DNS (VPN Mode)",
                    subtitle = "Captures IPv6 DNS queries via fd00:111:222::1 in Local VPN mode.",
                    checked = settings.enableIpv6Vpn,
                    onCheckedChange = onToggleIpv6Vpn
                )
                SettingSwitchRow(
                    title = "Material You Dynamic Colors",
                    subtitle = "Adapt app colors to your wallpaper on Android 12+.",
                    checked = settings.useDynamicColors,
                    onCheckedChange = onToggleDynamicColors
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Backup & Restore (JSON)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Export or import your DNS profiles, per-app rules, and universal/default preferences as a JSON file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = onExportJson, modifier = Modifier.weight(1f)) {
                        Text("Export JSON")
                    }
                    OutlinedButton(onClick = onImportJson, modifier = Modifier.weight(1f)) {
                        Text("Import JSON")
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Safety & Notices",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "100% local. Zero telemetry. AccessibilityService only listens to foreground package changes and never reads screen content.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onShowWarnings) {
                    Text("Review DNS Switching Warnings")
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
