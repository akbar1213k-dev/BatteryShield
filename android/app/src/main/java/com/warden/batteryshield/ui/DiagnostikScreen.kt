package com.warden.batteryshield.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warden.batteryshield.CrashLog
import com.warden.batteryshield.core.TraceLine
import com.warden.batteryshield.core.WardenController
import com.warden.batteryshield.data.WardenSettings
import com.warden.batteryshield.service.PermissionUtils
import com.warden.batteryshield.service.WardenAccessibilityService
import kotlinx.coroutines.delay

private data class DiagUiState(
    val overlayOk: Boolean,
    val a11yOk: Boolean,
    val serviceOk: Boolean,
    val foreground: String?,
    val catalogCount: Int,
    val trace: List<TraceLine>,
    val crash: String?,
)

@Composable
fun DiagnostikScreen(settings: WardenSettings) {
    val context = LocalContext.current
    val state: State<DiagUiState> = produceState(
        initialValue = DiagUiState(false, false, false, null, 0, emptyList(), null)
    ) {
        while (true) {
            value = DiagUiState(
                overlayOk = PermissionUtils.canDrawOverlays(context),
                a11yOk = PermissionUtils.isAccessibilityEnabled(
                    context, WardenAccessibilityService::class.java
                ),
                serviceOk = WardenController.isHostAttached,
                foreground = WardenController.currentForeground,
                catalogCount = settings.apps.size,
                trace = WardenController.currentTrace(),
                crash = CrashLog.read(context),
            )
            delay(1500)
        }
    }
    val s = state.value

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Diagnostik", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Kesehatan sistem pengawasan & alasan blokir.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DiagRow("Layanan pengawasan", s.serviceOk, "Berjalan", "Mati")
                    DiagRow("Izin statistik penggunaan", PermissionUtils.hasUsageStats(context), "Aktif", "Belum")
                    DiagRow("Izin overlay", s.overlayOk, "Aktif", "Belum")
                    DiagRow("Layanan aksesibilitas", s.a11yOk, "Aktif", "Belum")
                    DiagRow("App dalam katalog", true, "${s.catalogCount} app", null)
                    DiagRow("App terdeteksi kini", s.foreground != null, s.foreground ?: "belum ada", s.foreground ?: "belum ada")
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Kenapa (belum) diblokir?", fontWeight = FontWeight.SemiBold)
                    if (s.trace.isEmpty()) {
                        Text("Mengumpulkan data…", style = MaterialTheme.typography.bodySmall)
                    } else {
                        s.trace.forEach { line ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    line.label,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    line.value,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        s.crash?.let { crash ->
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Crash terakhir",
                                modifier = Modifier.weight(1f),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                            val clipboard = LocalContext.current.getSystemService(
                                Context.CLIPBOARD_SERVICE
                            ) as android.content.ClipboardManager
                            var copied by remember { mutableStateOf(false) }
                            TextButton(onClick = {
                                clipboard.setPrimaryClip(
                                    android.content.ClipData.newPlainText("BatteryShield crash", crash)
                                )
                                copied = true
                            }) {
                                Text(
                                    if (copied) "Tersalin" else "Salin",
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        Text(
                            crash.take(1200),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 20
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagRow(label: String, ok: Boolean, okText: String?, badText: String?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        val text = if (ok) okText else badText
        if (text != null) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (ok) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error
            )
        }
    }
}