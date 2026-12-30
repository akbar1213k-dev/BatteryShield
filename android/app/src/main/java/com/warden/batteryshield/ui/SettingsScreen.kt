package com.warden.batteryshield.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warden.batteryshield.data.AppCatalog
import com.warden.batteryshield.data.SettingsRepository
import com.warden.batteryshield.data.WardenSettings
import com.warden.batteryshield.service.PermissionUtils
import com.warden.batteryshield.service.WardenAccessibilityService

@Composable
fun SettingsScreen(settings: WardenSettings, repo: SettingsRepository) {
    val context = LocalContext.current
    var notifGranted by remember {
        mutableStateOf(hasNotificationPermission(context))
    }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notifGranted = granted }

    var showSetPin by remember { mutableStateOf(false) }
    var changeStage by remember { mutableStateOf(0) }
    var showClearPin by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Pengaturan", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Izin yang dibutuhkan agar blokir baterai berjalan andal.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            Text("Izin yang dibutuhkan", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        }

        item {
            PermissionRow(
                title = "Statistik penggunaan",
                desc = "Deteksi app yang sedang dibuka (watchdog).",
                ok = PermissionUtils.hasUsageStats(context),
                actionLabel = if (PermissionUtils.hasUsageStats(context)) "Aktif" else "Izinkan",
                onAction = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            )
            PermissionRow(
                title = "Tampilkan di atas app lain",
                desc = "Layar blokir.",
                ok = PermissionUtils.canDrawOverlays(context),
                actionLabel = if (PermissionUtils.canDrawOverlays(context)) "Aktif" else "Izinkan",
                onAction = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                }
            )
            PermissionRow(
                title = "Layanan aksesibilitas",
                desc = "Deteksi pergantian layar secara instan.",
                ok = PermissionUtils.isAccessibilityEnabled(context, WardenAccessibilityService::class.java),
                actionLabel = if (PermissionUtils.isAccessibilityEnabled(context, WardenAccessibilityService::class.java)) "Aktif"
                else "Aktifkan",
                onAction = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            )
            PermissionRow(
                title = "Notifikasi",
                desc = "Status layanan berjalan. (Android 13+)",
                ok = notifGranted,
                actionLabel = if (notifGranted) "Aktif" else "Izinkan",
                onAction = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        notifGranted = true
                    }
                }
            )
            PermissionRow(
                title = "Hemat baterai",
                desc = "Cegah layanan dimatikan sistem.",
                ok = isIgnoringBattery(context),
                actionLabel = if (isIgnoringBattery(context)) "Aktif" else "Izinkan",
                onAction = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                }
            )
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(18.dp)) {
                    Text("Keamanan", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (settings.pinSet) {
                            "PIN aktif. Diperlukan saat membuka app, mematikan BatteryShield, dan buka sementara dari layar blokir."
                        } else {
                            "Belum ada PIN. App, tombol matikan, dan bypass layar blokir tidak terkunci."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    if (!settings.pinSet) {
                        OutlinedButton(onClick = { showSetPin = true }) {
                            Text("Aktifkan PIN 4 angka")
                        }
                    } else {
                        Row(Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { changeStage = 1 },
                                modifier = Modifier.weight(1f)
                            ) { Text("Ganti PIN") }
                            Spacer(Modifier.width(12.dp))
                            OutlinedButton(
                                onClick = { showClearPin = true },
                                modifier = Modifier.weight(1f)
                            ) { Text("Matikan PIN") }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Gunakan sidik jari")
                                Text(
                                    if (biometricAvailable(context)) "Masuk cepat tanpa mengetik PIN."
                                    else "Tidak tersedia di perangkat ini.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.biometricEnabled,
                                enabled = biometricAvailable(context),
                                onCheckedChange = { repo.setBiometricEnabled(it) }
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(18.dp)) {
                    Text("Penyamaran", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Nama app: \"Sistem Baterai\". App selalu tersembunyi dari launcher — " +
                            "tidak ada ikon sama sekali. Buka dengan mendial *#*#2580#*#* atau " +
                            "mengetuk notifikasi \"Sistem Baterai\" yang sedang berjalan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(18.dp)) {
                    Text("Cara kerja", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "1. Pilih app yang ingin diblokir di tab Aplikasi.\n" +
                            "2. Nyalakan BatteryShield di Beranda dan set ambang (default 15%).\n" +
                            "3. Saat level baterai menyentuh ambang, app terpilih langsung diblokir.\n" +
                            "4. Blokir terlepas otomatis begitu level naik di atas ambang, atau saat charging.\n" +
                            "5. Untuk menguji, gunakan tombol Simulasi di Beranda — level efektif dipaksa di bawah ambang tanpa menguras daya.\n" +
                            "6. Batas jujur Android: mematikan layanan dari setelan bisa membobol; BatteryShield dirancang untuk menghalangi kebiasaan, bukan melawan tekad.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    TextButton(
                        onClick = { repo.saveApps(AppCatalog.queryAll(context)) }
                    ) {
                        Text("Sinkronkan katalog aplikasi")
                    }
                }
            }
        }
    }

    if (showSetPin) {
        SetPinDialog(
            onDismiss = { showSetPin = false },
            onSet = {
                repo.setPin(it)
                showSetPin = false
            }
        )
    }
    if (changeStage == 1) {
        VerifyPinDialog(
            repo = repo,
            title = "Verifikasi PIN lama",
            onDismiss = { changeStage = 0 },
            onVerified = { changeStage = 2 }
        )
    }
    if (changeStage == 2) {
        SetPinDialog(
            onDismiss = { changeStage = 0 },
            onSet = {
                repo.setPin(it)
                changeStage = 0
            }
        )
    }
    if (showClearPin) {
        VerifyPinDialog(
            repo = repo,
            title = "Matikan PIN",
            onDismiss = { showClearPin = false },
            onVerified = {
                repo.clearPin()
                showClearPin = false
            }
        )
    }
}

@Composable
private fun PermissionRow(
    title: String,
    desc: String,
    ok: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (ok) MaterialTheme.colorScheme.surface
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold,
                    color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                Text(desc, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

private fun hasNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
}

private fun isIgnoringBattery(context: Context): Boolean {
    val pm = context.packageManager
    val app = runCatching { pm.getApplicationInfo(context.packageName, 0) }
        .getOrNull() ?: return false
    val pm2 = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
    return pm2.isIgnoringBatteryOptimizations(app.packageName)
}