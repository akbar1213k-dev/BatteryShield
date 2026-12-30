package com.warden.batteryshield.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.warden.batteryshield.WardenApplication
import com.warden.batteryshield.data.WardenSettings
import com.warden.batteryshield.ui.DashboardScreen
import com.warden.batteryshield.ui.AppsScreen
import com.warden.batteryshield.ui.DiagnostikScreen
import com.warden.batteryshield.ui.LockGate
import com.warden.batteryshield.ui.SettingsScreen

@Composable
fun WardenApp() {
    val context = LocalContext.current
    val app = remember { context.applicationContext as WardenApplication }
    val settings by app.repository.settings.collectAsState(initial = WardenSettings())

    var tab by rememberSaveable { mutableIntStateOf(0) }

    WardenTheme {
        LockGate(
            pinSet = settings.pinSet,
            loaded = settings.loaded,
            biometricEnabled = settings.biometricEnabled,
            repo = app.repository,
        ) {
            Scaffold(
                bottomBar = {
                    WardenBottomBar(tab) { tab = it }
                }
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    when (tab) {
                        0 -> DashboardScreen(settings, app.repository)
                        1 -> AppsScreen(settings, app.repository)
                        2 -> DiagnostikScreen(settings)
                        else -> SettingsScreen(settings, app.repository)
                    }
                }
            }
        }
    }
}

@Composable
private fun WardenBottomBar(current: Int, onSelect: (Int) -> Unit) {
val items = listOf(
            "💠" to "Beranda",
            "📱" to "Aplikasi",
            "🛠" to "Diagnostik",
            "⚙" to "Pengaturan",
        )
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
            items.forEachIndexed { index, (icon, label) ->
                NavigationBarItem(
                    selected = current == index,
                    onClick = { onSelect(index) },
                    icon = {
                        Text(icon, modifier = Modifier.size(20.dp))
                    },
                    label = { Text(label, maxLines = 1, fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                )
            }
        }
}