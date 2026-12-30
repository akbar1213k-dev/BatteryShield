package com.warden.batteryshield.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * In-memory unlock state for the app lock. Locked by default on every cold start,
 * and re-locked whenever the app leaves the foreground.
 */
object LockManager {
    var unlocked by mutableStateOf(false)
        private set

    fun unlock() {
        unlocked = true
    }

    fun lock() {
        unlocked = false
    }
}