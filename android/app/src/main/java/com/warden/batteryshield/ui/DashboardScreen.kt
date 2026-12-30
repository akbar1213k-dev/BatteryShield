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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warden.batteryshield.core.WardenController
import com.warden.batteryshield.data.SettingsRepository
import com.warden.batteryshield.data.WardenSettings
import kotlinx.coroutines.delay

private data class LiveBattery(
    val simulating: Boolean,
    val level: Int,
    val charging: Boolean,
)

@Composable
fun DashboardScreen(settings: WardenSettings, repo: SettingsRepository) {
    var askPinToDisable by remember { mutableStateOf(false) }
    val live: State<LiveBattery> = produceState(LiveBattery(false, 100, false)) {
        while (true) {
            value = LiveBattery(
                WardenController.isSimulating,
                WardenController.batteryLevel,
                WardenController.batteryCharging,
            )
            delay(1000)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                "BatteryShield",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                "Gagalkan penggunaan app saat baterai kritis.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            StatusCard(
                title = if (WardenController.isBatteryTriggerActive) "Perisai baterai AKTIF" else "Perisai baterai standby",
                color = if (WardenController.isBatteryTriggerActive) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.secondary,
                content = if (WardenController.isBatteryTriggerActive) {
                    "Baterai ${live.value.level}% ≤ ambang — app terpilih diblokir sekarang."
                } else {
                    "Blokir aktif otomatis saat baterai mencapai ambang (default 15%)."
                }
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (settings.batteryTriggerEnabled) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                )
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("BatteryShield", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Blokir app yang sudah di-set diblokir saat baterai menyentuh ambang.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.batteryTriggerEnabled,
                            onCheckedChange = { enabled ->
                                if (!enabled && settings.pinSet) {
                                    askPinToDisable = true
                                } else {
                                    repo.setBatteryTrigger(enabled)
                                }
                            }
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Level kini",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = if (live.value.simulating) {
                                "${live.value.level}% · simulasi"
                            } else {
                                "${live.value.level}%${if (live.value.charging) " · charging" else ""}"
                            },
                            fontWeight = FontWeight.Bold,
                            color = if (live.value.simulating) Color(0xFFFBBF24)
                            else MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "Ambang: ${settings.batteryThresholdPct}%",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Slider(
                        value = settings.batteryThresholdPct.toFloat(),
                        onValueChange = { repo.setBatteryThreshold(it.toInt()) },
                        valueRange = 5f..50f,
                        steps = 8
                    )
                    Text(
                        text = if (settings.batteryTriggerEnabled) {
                            if (live.value.simulating) {
                                if (live.value.charging) {
                                    "Simulasi aktif, tetapi charger terpasang — kunci dibuka otomatis."
                                } else {
                                    "AKTIF — simulasi sedang memaksa level di bawah ambang, app diblokir sekarang."
                                }
                            } else if (live.value.charging) {
                                "Aktif — sedang charging, blokir otomatis dijeda sementara."
                            } else if (live.value.level <= settings.batteryThresholdPct) {
                                "AKTIF — level di bawah ambang, app diblokir sekarang."
                            } else {
                                "Aktif — blokir mulai saat baterai menyentuh ${settings.batteryThresholdPct}%."
                            }
                        } else {
                            "Nonaktif. Nyalakan untuk memicu blokir saat baterai rendah."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (live.value.simulating) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                )
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (live.value.simulating) "SIMULASI AKTIF" else "Uji simulasi",
                                fontWeight = FontWeight.SemiBold,
                                color = if (live.value.simulating) MaterialTheme.colorScheme.onTertiaryContainer
                                else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                if (live.value.simulating) {
                                    "Level efektif dipaksa ${settings.batteryThresholdPct}% — blokir berjalan saat tidak charging."
                                } else {
                                    "Tekan untuk mensimulasikan baterai menyentuh ambang ${settings.batteryThresholdPct}%. Blokir akan aktif walau daya masih penuh."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { WardenController.toggleSimulation() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (live.value.simulating) "Hentikan simulasi" else "Simulasi baterai ≤ ambang")
                    }
                }
            }
        }
    }

    if (askPinToDisable) {
        VerifyPinDialog(
            repo = repo,
            title = "Matikan BatteryShield",
            onDismiss = { askPinToDisable = false },
            onVerified = {
                repo.setBatteryTrigger(false)
                askPinToDisable = false
            }
        )
    }
}

@Composable
private fun StatusCard(title: String, color: Color, content: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, color = color)
                Spacer(Modifier.height(4.dp))
                Text(content, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}