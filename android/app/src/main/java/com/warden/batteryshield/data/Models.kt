package com.warden.batteryshield.data

data class BlockedApp(
    val packageName: String,
    val label: String = "",
    val isBlocked: Boolean = false,
)

data class WardenSettings(
    val apps: List<BlockedApp> = emptyList(),
    val batteryTriggerEnabled: Boolean = false,
    val batteryThresholdPct: Int = 15,
    val pinSet: Boolean = false,
    val biometricEnabled: Boolean = false,
    val launcherVisible: Boolean = true,
    val loaded: Boolean = false,
)
