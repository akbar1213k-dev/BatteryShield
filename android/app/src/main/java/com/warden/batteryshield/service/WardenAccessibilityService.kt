package com.warden.batteryshield.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import com.warden.batteryshield.core.WardenController

class WardenAccessibilityService : AccessibilityService() {

    private var lastPkg: String? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (pkg == lastPkg) return
        lastPkg = pkg
        WardenController.onForeground(pkg)
    }

    override fun onInterrupt() = Unit
}