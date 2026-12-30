package com.warden.batteryshield

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.warden.batteryshield.core.LockManager
import com.warden.batteryshield.core.WardenController
import com.warden.batteryshield.service.PermissionUtils
import com.warden.batteryshield.service.WardenService
import com.warden.batteryshield.ui.theme.WardenApp

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ensureService()
        setContent {
            WardenApp()
        }
    }

    override fun onResume() {
        super.onResume()
        ensureService()
    }

    override fun onStop() {
        val app = application as? WardenApplication
        if (app?.repository?.snapshot()?.pinSet == true) {
            LockManager.lock()
        }
        super.onStop()
    }

    private fun ensureService() {
        if (WardenController.isHostAttached) return
        if (PermissionUtils.canDrawOverlays(this)) {
            startWardenService(this)
        }
    }
}

fun startWardenService(context: Context) {
    val intent = Intent(context, WardenService::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
    } else {
        context.startService(intent)
    }
}