package dev.bonhomiefela.dnsautomate.ui.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.bonhomiefela.dnsautomate.domain.DnsProfile
import dev.bonhomiefela.dnsautomate.domain.DnsProtocol
import dev.bonhomiefela.dnsautomate.ui.components.StatusPill
import java.util.UUID

@Composable
fun ProfilesScreen(
    profiles: List<DnsProfile>,
    onSaveProfile: (DnsProfile, (String?) -> Unit) -> Unit,
    onDeleteProfile: (String) -> Unit
) {
    var editingProfile by remember { mutableStateOf<DnsProfile?>(null) }
    var creatingNew by remember { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { creatingNew = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Add DNS Profile")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "DNS Profiles",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Configure presets (e.g., enter your personal NextDNS ID like abc123.dns.nextdns.io) or create custom DoT/DoH/UDP profiles.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(profiles, key = { it.id }) { profile ->
                    ProfileCard(
                        profile = profile,
                        onEdit = { editingProfile = profile },
                        onDelete = { onDeleteProfile(profile.id) }
                    )
                }
            }
        }
    }

    if (creatingNew || editingProfile != null) {
        ProfileEditorDialog(
            initial = editingProfile,
            onSave = { profile, onError ->
                onSaveProfile(profile) { err ->
                    if (err == null) {
                        creatingNew = false
                        editingProfile = null
                    } else {
                        onError(err)
                    }
                }
            },
            onDismiss = {
                creatingNew = false
                editingProfile = null
            }
        )
    }
}

@Composable
private fun ProfileCard(
    profile: DnsProfile,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = profile.displaySubtitle(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(text = profile.protocol.name, isPositive = true)
                    StatusPill(
                        text = if (profile.supportsPrivateDns) "Both Modes" else "VPN Only",
                        isPositive = profile.supportsPrivateDns
                    )
                }
            }
            if (!profile.isBuiltIn) {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete")
                }
            }
        }
    }
}

@Composable
private fun ProfileEditorDialog(
    initial: DnsProfile?,
    onSave: (DnsProfile, (String) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var protocol by remember { mutableStateOf(initial?.protocol ?: DnsProtocol.DOT) }
    var hostname by remember { mutableStateOf(initial?.hostname.orEmpty()) }
    var dohUrl by remember { mutableStateOf(initial?.dohUrl.orEmpty()) }
    var ips by remember { mutableStateOf(initial?.ipAddresses?.joinToString(", ").orEmpty()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New DNS Profile" else "Edit DNS Profile") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorMsg = null },
                    label = { Text("Profile Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(DnsProtocol.DOT, DnsProtocol.DOH, DnsProtocol.PLAIN_UDP).forEach { proto ->
                        FilterChip(
                            selected = protocol == proto,
                            onClick = { protocol = proto; errorMsg = null },
                            label = { Text(proto.name) }
                        )
                    }
                }
                if (protocol == DnsProtocol.DOT || protocol == DnsProtocol.DOH) {
                    OutlinedTextField(
                        value = hostname,
                        onValueChange = { hostname = it; errorMsg = null },
                        label = { Text("DoT Hostname (for Private DNS & DoT)") },
                        placeholder = { Text("e.g., abc123.dns.nextdns.io") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (protocol == DnsProtocol.DOH) {
                    OutlinedTextField(
                        value = dohUrl,
                        onValueChange = { dohUrl = it; errorMsg = null },
                        label = { Text("DoH HTTPS URL") },
                        placeholder = { Text("https://dns.nextdns.io/abc123") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = ips,
                    onValueChange = { ips = it; errorMsg = null },
                    label = { Text("Server / Bootstrap IPs (comma-separated)") },
                    placeholder = { Text("1.1.1.1, 1.0.0.1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    if (trimmedName.isEmpty()) {
                        errorMsg = "Name is required"
                        return@Button
                    }
                    val profile = DnsProfile(
                        id = initial?.id ?: "custom_${UUID.randomUUID().toString().take(8)}",
                        name = trimmedName,
                        protocol = protocol,
                        hostname = hostname.trim().takeIf { it.isNotEmpty() },
                        dohUrl = dohUrl.trim().takeIf { it.isNotEmpty() },
                        ipAddresses = ips.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                        port = if (protocol == DnsProtocol.PLAIN_UDP) 53 else 853,
                        isBuiltIn = false
                    )
                    onSave(profile) { err -> errorMsg = err }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
