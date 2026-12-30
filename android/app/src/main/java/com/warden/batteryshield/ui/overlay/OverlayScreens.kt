package com.warden.batteryshield.ui.overlay

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.warden.batteryshield.UnlockActivity
import com.warden.batteryshield.core.WardenController
import kotlinx.coroutines.delay

private val Green = Color(0xFF22C55E)
private val Amber = Color(0xFFFBBF24)

/**
 * Live block info used by both the overlay window and the fallback activity.
 */
@Composable
fun rememberBlockInfo(): State<WardenController.BlockInfo?> =
    produceState<WardenController.BlockInfo?>(null) {
        value = WardenController.getBlockInfo()
        while (true) {
            delay(500)
            value = WardenController.getBlockInfo()
        }
    }

/**
 * Full-screen blocker shown by [com.warden.batteryshield.service.WardenService]
 * and the fallback [com.warden.batteryshield.BlockingActivity].
 */
@Composable
fun BlockOverlayContent(info: State<WardenController.BlockInfo?>) {
    val current = info.value ?: return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050508))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(shape = CircleShape, color = Color.White) {
                Box(modifier = Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                    Text("🛡", fontSize = 36.sp)
                }
            }
            Spacer(Modifier.height(24.dp))
            Text("Baterai rendah", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "\"${current.label}\" diblokir karena ${current.reason.lowercase()}.",
                color = Color(0xFF9CA3AF),
                textAlign = TextAlign.Center,
                fontSize = 15.sp
            )
            Spacer(Modifier.height(28.dp))

            Text(
                "Isi daya dulu.",
                color = Amber,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = batteryStatusLine(),
                color = Color(0xFF9CA3AF),
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(32.dp))
            Text(
                text = "Blokir dilepas otomatis begitu level naik di atas ambang.",
                color = Color(0xFF4B5563),
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )

            if (WardenController.settings.pinSet) {
                val context = LocalContext.current
                Spacer(Modifier.height(24.dp))
                OutlinedButton(onClick = {
                    WardenController.setPrompting(true)
                    val intent = Intent(context, UnlockActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        putExtra(UnlockActivity.EXTRA_PACKAGE, current.packageName)
                    }
                    runCatching { context.startActivity(intent) }
                        .onFailure { WardenController.setPrompting(false) }
                }) {
                    Text("Buka sementara (PIN)")
                }
            }
        }
    }
}

private fun batteryStatusLine(): String {
    val sim = WardenController.isSimulating
    val level = WardenController.batteryLevel
    val charging = WardenController.batteryCharging
    val real = if (sim) " (sebenarnya ${WardenController.realBatteryLevel}%)" else ""
    return if (sim) {
        "Simulasi: level efektif $level%$real. Charging membuka kunci."
    } else {
        "Level kini $level%${if (charging) " · charging" else ""}."
    }
}