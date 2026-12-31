package dev.bonhomiefela.dnsautomate.ui.apps

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bonhomiefela.dnsautomate.domain.AppRule
import dev.bonhomiefela.dnsautomate.domain.DnsProfile
import dev.bonhomiefela.dnsautomate.system.InstalledAppInfo
import dev.bonhomiefela.dnsautomate.ui.components.ProfilePickerDialog

private enum class AppFilter { ALL, CONFIGURED, UNCONFIGURED }

@Composable
fun AppRulesScreen(
    apps: List<InstalledAppInfo>,
    isLoading: Boolean,
    rules: List<AppRule>,
    profiles: List<DnsProfile>,
    showSystemApps: Boolean,
    loadIcon: (String) -> Drawable?,
    onToggleShowSystemApps: (Boolean) -> Unit,
    onSetRule: (String, String) -> Unit,
    onRemoveRule: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(AppFilter.ALL) }
    var selectedApp by remember { mutableStateOf<InstalledAppInfo?>(null) }

    val rulesByPkg = remember(rules) { rules.associateBy { it.packageName } }
    val profilesById = remember(profiles) { profiles.associateBy { it.id } }

    val filtered = remember(apps, rulesByPkg, query, filter) {
        apps.filter { app ->
            val matchesQuery = query.isBlank() ||
                app.label.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true)
            val hasRule = rulesByPkg.containsKey(app.packageName)
            val matchesFilter = when (filter) {
                AppFilter.ALL -> true
                AppFilter.CONFIGURED -> hasRule
                AppFilter.UNCONFIGURED -> !hasRule
            }
            matchesQuery && matchesFilter
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Per-App DNS Rules",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search apps (e.g., WhatsApp, YouTube, Chrome)") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = filter == AppFilter.ALL,
                onClick = { filter = AppFilter.ALL },
                label = { Text("All") }
            )
            FilterChip(
                selected = filter == AppFilter.CONFIGURED,
                onClick = { filter = AppFilter.CONFIGURED },
                label = { Text("Custom (${rulesByPkg.size})") }
            )
            FilterChip(
                selected = showSystemApps,
                onClick = { onToggleShowSystemApps(!showSystemApps) },
                label = { Text("System") }
            )
        }

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    val rule = rulesByPkg[app.packageName]
                    val profile = rule?.let { profilesById[it.profileId] }
                    AppRuleRow(
                        app = app,
                        profile = profile,
                        loadIcon = loadIcon,
                        onClick = { selectedApp = app }
                    )
                }
            }
        }
    }

    selectedApp?.let { app ->
        val currentRule = rulesByPkg[app.packageName]
        ProfilePickerDialog(
            title = "DNS for ${app.label}",
            profiles = profiles,
            selectedProfileId = currentRule?.profileId,
            allowResetToDefault = true,
            onSelect = { profileId ->
                if (profileId == null) onRemoveRule(app.packageName)
                else onSetRule(app.packageName, profileId)
                selectedApp = null
            },
            onDismiss = { selectedApp = null }
        )
    }
}

@Composable
private fun AppRuleRow(
    app: InstalledAppInfo,
    profile: DnsProfile?,
    loadIcon: (String) -> Drawable?,
    onClick: () -> Unit
) {
    val iconBitmap = remember(app.packageName) {
        loadIcon(app.packageName)?.toBitmapOrNull(96)
    }

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap.asImageBitmap(),
                    contentDescription = app.label,
                    modifier = Modifier.size(40.dp)
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            AssistChip(
                onClick = onClick,
                label = {
                    Text(
                        text = profile?.name ?: "Default",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }
}

private fun Drawable.toBitmapOrNull(sizePx: Int): Bitmap? = runCatching {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    bmp
}.getOrNull()
