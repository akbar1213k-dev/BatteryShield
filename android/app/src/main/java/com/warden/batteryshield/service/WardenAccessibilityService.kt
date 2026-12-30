package com.warden.batteryshield.service

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.warden.batteryshield.core.WardenController

class WardenAccessibilityService : AccessibilityService() {

    private var lastPkg: String? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: ""

        // While locked, swallow the notification shade / power dialog so the
        // user cannot escape through SystemUI. Close them immediately.
        if (WardenController.shouldConsumeKeys()) {
            if (pkg == "com.android.systemui" &&
                (cls.contains("NotificationShade") || cls.contains("StatusBar") ||
                    cls.contains("PowerMenu") || cls.contains("GlobalActions"))
            ) {
                dismissSystemUi()
                return
            }
        }

        if (pkg == packageName) return
        if (pkg == lastPkg) return
        lastPkg = pkg
        WardenController.onForeground(pkg)
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null) return false
        if (!WardenController.shouldConsumeKeys()) return false
        return when (event.keyCode) {
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_APP_SWITCH -> true
            // Allow Back only to close the PIN prompt itself.
            KeyEvent.KEYCODE_BACK -> !WardenController.isPrompting
            else -> false
        }
    }

    private fun dismissSystemUi() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)) return
        }
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    override fun onInterrupt() = Unit
}
