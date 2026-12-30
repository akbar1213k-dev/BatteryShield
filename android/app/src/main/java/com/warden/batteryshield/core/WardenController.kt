package com.warden.batteryshield.core

import android.content.Context
import com.warden.batteryshield.data.AppCatalog
import com.warden.batteryshield.data.BlockedApp
import com.warden.batteryshield.data.SettingsRepository
import com.warden.batteryshield.data.WardenSettings

data class TraceLine(val label: String, val value: String)

object WardenController {

    data class BlockInfo(
        val packageName: String,
        val label: String,
        val reason: String,
    )

    /**
     * Implemented by the foreground service that owns the overlay windows.
     * Methods may be invoked from any thread; hop to main inside the implementation.
     */
    interface Host {
        fun showBlocker(info: BlockInfo)
        fun hideBlocker()
    }

    val batteryLevel: Int
        get() = BatteryEngine.displayedLevel()

    val realBatteryLevel: Int
        get() = BatteryEngine.currentLevel

    val batteryCharging: Boolean
        get() = BatteryEngine.effectivelyCharging()

    val isSimulating: Boolean
        get() = BatteryEngine.simulationLevel != null

    val isBatteryTriggerActive: Boolean
        get() = settings.batteryTriggerEnabled && BatteryEngine.isLow(settings.batteryThresholdPct)

    @Volatile private var host: Host? = null
    @Volatile var settings: WardenSettings = WardenSettings()
        private set

    private var repository: SettingsRepository? = null
    private val criticalPackages = mutableSetOf<String>()
    private val appCache = HashMap<String, BlockedApp?>()
    private var foregroundPkg: String? = null
    @Volatile private var bypassPkg: String? = null
    @Volatile private var prompting = false
    @Volatile var hostIssue: String? = null

    @Synchronized
    fun init(context: Context, repo: SettingsRepository) {
        if (repository != null) return
        repository = repo
        criticalPackages.clear()
        criticalPackages.addAll(AppCatalog.CRITICAL_PACKAGES)
        criticalPackages.add(context.packageName)
        AppCatalog.currentLauncher(context)?.let { criticalPackages.add(it) }
        refresh()
    }

    @Synchronized
    fun onBatteryStateChanged() {
        refresh()
        if (bypassPkg != null && !isBatteryTriggerActive) bypassPkg = null
        val pkg = foregroundPkg ?: return
        applyDecision(decisionFor(pkg, cachedApp(pkg)))
    }

    @Synchronized
    fun refresh() {
        repository?.let {
            val s = it.snapshot()
            if (s.apps != settings.apps) appCache.clear()
            settings = s
        }
    }

    val currentForeground: String?
        get() = foregroundPkg

    val isHostAttached: Boolean
        get() = host != null

    fun attachHost(newHost: Host?) {
        synchronized(this) { host = newHost }
    }

    @Synchronized
    fun onForeground(pkg: String?) {
        if (pkg.isNullOrBlank()) return
        refresh()
        if (bypassPkg != null && pkg != bypassPkg) bypassPkg = null
        foregroundPkg = pkg
        applyDecision(decisionFor(pkg, cachedApp(pkg)))
    }

    /** Allow [pkg] through the battery block until the user leaves that app. */
    @Synchronized
    fun grantBypass(pkg: String) {
        bypassPkg = pkg
        foregroundPkg = pkg
        applyDecision(decisionFor(pkg, cachedApp(pkg)))
    }

    @Synchronized
    fun cancelBypass() {
        bypassPkg = null
    }

    val bypassedPackage: String?
        get() = bypassPkg

    /** While a bypass PIN/biometric prompt is on screen, suppress the overlay. */
    @Synchronized
    fun setPrompting(active: Boolean) {
        prompting = active
        val pkg = foregroundPkg
        if (pkg != null) applyDecision(decisionFor(pkg, cachedApp(pkg)))
    }

    @Synchronized
    fun setSimulation(level: Int?) {
        BatteryEngine.setSimulation(level)
    }

    /** Toggle the simulation used by the Dashboard test button. */
    @Synchronized
    fun toggleSimulation() {
        BatteryEngine.setSimulation(
            if (BatteryEngine.simulationLevel == null) settings.batteryThresholdPct else null
        )
    }

    @Synchronized
    fun getBlockInfo(): BlockInfo {
        val cfg = settings
        val pkg = foregroundPkg ?: ""
        val app = cachedApp(pkg)
        return BlockInfo(
            packageName = pkg,
            label = app?.label ?: pkg.substringAfterLast('.'),
            reason = if (cfg.batteryTriggerEnabled && BatteryEngine.isLow(cfg.batteryThresholdPct)) {
                "Baterai ≤ ${cfg.batteryThresholdPct}%"
            } else {
                "Blokir aktif"
            },
        )
    }

    @Synchronized
    fun isCurrentlyBlockedPkg(pkg: String): Boolean {
        return decisionFor(pkg, cachedApp(pkg)) == DecisionKind.BLOCK
    }

    private fun cachedApp(pkg: String): BlockedApp? = appCache.getOrPut(pkg) {
        settings.apps.firstOrNull { it.packageName == pkg }
    }

    private enum class DecisionKind { NONE, BLOCK }

    @Synchronized
    private fun decisionFor(pkg: String, app: BlockedApp?): DecisionKind {
        if (pkg in criticalPackages) return DecisionKind.NONE
        if (pkg == bypassPkg) return DecisionKind.NONE
        if (!(settings.batteryTriggerEnabled && BatteryEngine.isLow(settings.batteryThresholdPct))) {
            return DecisionKind.NONE
        }
        if (app?.isBlocked != true) return DecisionKind.NONE
        return DecisionKind.BLOCK
    }

    private fun applyDecision(decision: DecisionKind) {
        val h = host ?: return
        if (prompting) {
            h.hideBlocker()
            return
        }
        when (decision) {
            DecisionKind.NONE -> h.hideBlocker()
            DecisionKind.BLOCK -> h.showBlocker(getBlockInfo())
        }
    }

    @Synchronized
    fun currentTrace(): List<TraceLine> {
        val pkg = foregroundPkg
        return if (pkg.isNullOrBlank()) {
            listOf(
                TraceLine("App terdeteksi", "— (ketika membuka app blokir tetap tampil)"),
                TraceLine("Level baterai", batteryDisplayLabel()),
                TraceLine("Charging", if (BatteryEngine.charging) "Ya" else "Tidak"),
                TraceLine("Simulasi", if (isSimulating) "AKTIF" else "OFF"),
                TraceLine("BatteryShield", if (settings.batteryTriggerEnabled) "ON" else "OFF"),
                TraceLine("Ambang", "${settings.batteryThresholdPct}%"),
                TraceLine("Perisai aktif", if (isBatteryTriggerActive) "Ya" else "Tidak"),
            )
        } else {
            val app = cachedApp(pkg)
            listOf(
                TraceLine("App terdeteksi", app?.label ?: pkg),
                TraceLine("isBlocked", if (app?.isBlocked == true) "Ya" else "Tidak"),
                TraceLine("Level baterai", batteryDisplayLabel()),
                TraceLine("Charging", if (BatteryEngine.charging) "Ya" else "Tidak"),
                TraceLine("Simulasi", if (isSimulating) "AKTIF" else "OFF"),
                TraceLine("Ambang", "${settings.batteryThresholdPct}%"),
                TraceLine("Keputusan", decisionFor(pkg, app).name),
            ) + (hostIssue?.let { listOf(TraceLine("Overlay error", it)) } ?: emptyList())
        }
    }

    private fun batteryDisplayLabel(): String {
        val sim = BatteryEngine.simulationLevel
        val base = if (sim != null) {
            "${BatteryEngine.displayedLevel()}% (simulasi)"
        } else {
            "${BatteryEngine.displayedLevel()}%"
        }
        return base
    }
}