package com.warden.batteryshield.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.sp
import com.warden.batteryshield.data.AppCatalog
import com.warden.batteryshield.data.BlockedApp
import com.warden.batteryshield.data.SettingsRepository
import com.warden.batteryshield.data.WardenSettings

@Composable
fun AppsScreen(settings: WardenSettings, repo: SettingsRepository) {
    var query by remember { mutableStateOf("") }
    var confirmSelectAll by remember { mutableStateOf(false) }
    val allPackages = settings.apps.map { it.packageName }
    val blockedCount = settings.apps.count { it.isBlocked }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Aplikasi", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Nyalakan blokir untuk aplikasi yang ingin dibatasi saat baterai menyentuh ambang. Yang diblokir tampil di atas.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Cari aplikasi") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "$blockedCount dari ${settings.apps.size} diblokir",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = { repo.setAllBlocked(allPackages, false) },
                enabled = blockedCount > 0
            ) { Text("Kosongkan") }
            TextButton(onClick = { confirmSelectAll = true }) { Text("Pilih semua") }
        }
        Spacer(Modifier.height(4.dp))

        val filtered = settings.apps
            .filter {
                it.label.contains(query.trim(), ignoreCase = true) ||
                    it.packageName.contains(query.trim(), ignoreCase = true) ||
                    query.isBlank()
            }
            .sortedWith(
                compareByDescending<BlockedApp> { it.isBlocked }
                    .thenBy { it.label.lowercase() }
            )

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.packageName }) { app ->
                AppRow(
                    app = app,
                    onBlockChanged = { blocked ->
                        repo.toggleApp(app.packageName, blocked)
                    }
                )
            }
        }
    }

    if (confirmSelectAll) {
        AlertDialog(
            onDismissRequest = { confirmSelectAll = false },
            title = { Text("Blokir semua aplikasi?") },
            text = {
                Text(
                    "Semua ${settings.apps.size} aplikasi di katalog akan diblokir saat baterai mencapai ambang, " +
                        "termasuk telepon, pesan, dan kamera. Aplikasi sistem kritis tetap dikecualikan otomatis."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    repo.setAllBlocked(allPackages, true)
                    confirmSelectAll = false
                }) { Text("Blokir semua") }
            },
            dismissButton = {
                TextButton(onClick = { confirmSelectAll = false }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun AppRow(
    app: BlockedApp,
    onBlockChanged: (Boolean) -> Unit,
) {
    val social = AppCatalog.knownSocial(app.packageName)
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (app.isBlocked) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, end = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(app.label, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f, fill = false))
                    if (social) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "medsos",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 11.sp
                        )
                    }
                }
                Text(
                    app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Switch(checked = app.isBlocked, onCheckedChange = onBlockChanged)
        }
    }
}