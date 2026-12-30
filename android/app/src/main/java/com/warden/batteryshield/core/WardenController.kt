package com.warden.batteryshield.core

import android.content.Context
import android.os.SystemClock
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
        get() = isTriggerActive()

    @Volatile private var host: Host? = null
    @Volatile var settings: WardenSettings = WardenSettings()
        private set

    private var repository: SettingsRepository? = null
    private var ownPackage: String? = null
    private val criticalPackages = mutableSetOf<String>()
    private val appCache = HashMap<String, BlockedApp?>()
    private var foregroundPkg: String? = null
    @Volatile private var bypassPkg: String? = null
    private var bypassGraceUntil = 0L
    @Volatile private var prompting = false
    @Volatile var hostIssue: String? = null

    /**
     * Device-wide lock. Latched as soon as a blocked app is opened while the
     * battery shield is active. Once latched it stays active over every app
     * (including launcher and Settings) until the charger is connected, the
     * battery rises above the threshold, or a PIN bypass is granted.
     */
    private var locked = false
    private var lockTargetPkg: String? = null

    val isLocked: Boolean
        get() = locked

    val bypassedPackage: String?
        get() = bypassPkg

    val isPrompting: Boolean
        get() = prompting

    @Synchronized
    fun init(context: Context, repo: SettingsRepository) {
        if (repository != null) return
        repository = repo
        ownPackage = context.packageName
        criticalPackages.clear()
        criticalPackages.addAll(AppCatalog.CRITICAL_PACKAGES)
        AppCatalog.currentLauncher(context)?.let { criticalPackages.add(it) }
        refresh()
    }

    @Synchronized
    fun onBatteryStateChanged() {
        refresh()
        if (!isTriggerActive()) {
            // Charger connected or battery recovered: release everything.
            clearLockState()
            applyDecision(DecisionKind.NONE)
            return
        }
        foregroundPkg?.let { evaluateAndApply(it) }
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
        // Events coming from our own UI (blocker, PIN prompt) must never
        // change the foreground app or release the lock.
        if (ownPackage != null && pkg == ownPackage) return
        refresh()
        if (bypassPkg != null && pkg != bypassPkg) {
            // Ignore the brief launcher window while the bypassed app is
            // being brought back to the foreground after the PIN prompt.
            if (SystemClock.uptimeMillis() < bypassGraceUntil) return
            bypassPkg = null
        }
        foregroundPkg = pkg
        evaluateAndApply(pkg)
    }

    /**
     * Called periodically by the watchdog so the overlay is re-asserted even
     * if a window was removed by the system, and so settings changes apply.
     */
    @Synchronized
    fun reevaluate() {
        refresh()
        if (!isTriggerActive()) {
            if (locked || bypassPkg != null) {
                clearLockState()
                applyDecision(DecisionKind.NONE)
            }
            return
        }
        foregroundPkg?.let { evaluateAndApply(it) }
    }

    /** Allow [pkg] through the battery lock until the user leaves that app. */
    @Synchronized
    fun grantBypass(pkg: String) {
        bypassPkg = pkg
        bypassGraceUntil = SystemClock.uptimeMillis() + 2000L
        foregroundPkg = pkg
        applyDecision(decisionFor(pkg, cachedApp(pkg)))
    }

    @Synchronized
    fun cancelBypass() {
        bypassPkg = null
        foregroundPkg?.let { evaluateAndApply(it) }
    }

    /** While a bypass PIN/biometric prompt is on screen, suppress the overlay. */
    @Synchronized
    fun setPrompting(active: Boolean) {
        prompting = active
        foregroundPkg?.let { applyDecision(decisionFor(it, cachedApp(it))) }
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
        val pkg = if (locked) (lockTargetPkg ?: foregroundPkg ?: "") else (foregroundPkg ?: "")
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

    /**
     * True while the device is locked and the accessibility service should
     * swallow Home / Recents / Back keys so the user cannot leave the blocker.
     */
    @Synchronized
    fun shouldConsumeKeys(): Boolean = locked && isTriggerActive()

    private fun isTriggerActive(): Boolean =
        settings.batteryTriggerEnabled && BatteryEngine.isLow(settings.batteryThresholdPct)

    private fun clearLockState() {
        locked = false
        lockTargetPkg = null
        bypassPkg = null
        bypassGraceUntil = 0L
    }

    private fun evaluateAndApply(pkg: String) {
        if (!isTriggerActive()) {
            clearLockState()
            applyDecision(DecisionKind.NONE)
            return
        }
        val app = cachedApp(pkg)
        val decision = decisionFor(pkg, app)
        if (decision == DecisionKind.BLOCK && !locked) {
            locked = true
            lockTargetPkg = pkg
        }
        applyDecision(decision)
    }

    private fun cachedApp(pkg: String): BlockedApp? = appCache.getOrPut(pkg) {
        settings.apps.firstOrNull { it.packageName == pkg }
    }

    private enum class DecisionKind { NONE, BLOCK }

    @Synchronized
    private fun decisionFor(pkg: String, app: BlockedApp?): DecisionKind {
        if (!isTriggerActive()) return DecisionKind.NONE
        if (pkg == bypassPkg) return DecisionKind.NONE
        // Once locked, the whole device is blocked regardless of which app
        // (launcher, Settings, SystemUI, etc.) is in the foreground.
        if (locked) return DecisionKind.BLOCK
        if (pkg in criticalPackages) return DecisionKind.NONE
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
                TraceLine("Perisai aktif", if (isTriggerActive()) "Ya" else "Tidak"),
                TraceLine("Terkunci", if (locked) "Ya" else "Tidak"),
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
                TraceLine("Terkunci", if (locked) "Ya (${lockTargetPkg ?: "-"})" else "Tidak"),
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
