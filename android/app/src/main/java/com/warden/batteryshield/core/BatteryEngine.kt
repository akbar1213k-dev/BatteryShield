package com.warden.batteryshield.core

/**
 * Live battery state used by [WardenController] to decide whether the
 * BatteryShield trigger is active. Fed by the ACTION_BATTERY_CHANGED
 * receiver in the foreground service and by the watchdog poll loop.
 *
 * Per project decision, there is NO hysteresis: the moment the level rises
 * back above the threshold the block is released immediately.
 *
 * A simulation level can be forced (from the Dashboard test button) so the
 * trigger can be exercised regardless of the real battery or charger state.
 */
object BatteryEngine {

    @Volatile var currentLevel: Int = 100
        private set

    @Volatile var charging: Boolean = false
        private set

    @Volatile var simulationLevel: Int? = null
        private set

    /** Level shown to the UI / decisions; simulated value wins while active. */
    fun displayedLevel(): Int = simulationLevel ?: currentLevel

    /** False only when we are reading the real battery and it is charging. */
    fun effectivelyCharging(): Boolean = simulationLevel == null && charging

    fun update(level: Int, isCharging: Boolean) {
        val prevLow = isLow()
        currentLevel = level.coerceIn(0, 100)
        charging = isCharging
        val nowLow = isLow()
        if (prevLow != nowLow) {
            WardenController.onBatteryStateChanged()
        }
    }

    /**
     * Toggle simulation: while active the effective level equals the given
     * [level] (ignoring the real battery and the charger), which is enough to
     * trigger the block when `level <= threshold`.
     */
    fun setSimulation(level: Int?) {
        val prevLow = isLow()
        simulationLevel = level?.coerceIn(0, 100)
        val nowLow = isLow()
        if (prevLow != nowLow) {
            WardenController.onBatteryStateChanged()
        }
    }

    fun isLow(thresholdPct: Int): Boolean {
        val sim = simulationLevel
        return if (sim != null) {
            sim <= thresholdPct.coerceIn(1, 100)
        } else {
            !charging && displayedLevel() <= thresholdPct.coerceIn(1, 100)
        }
    }

    fun isLow(): Boolean = isLow(WardenController.settings.batteryThresholdPct)
}