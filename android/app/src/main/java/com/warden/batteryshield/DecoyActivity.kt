package com.warden.batteryshield

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings

/**
 * Invisible target for the disabled launcher alias. Any leftover home-screen
 * shortcut that still points to the alias lands here and is redirected to the
 * device's general Settings screen, so it never reveals the app.
 */
class DecoyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            startActivity(
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        finish()
    }
}