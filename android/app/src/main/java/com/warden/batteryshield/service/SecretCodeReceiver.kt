package com.warden.batteryshield.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.warden.batteryshield.MainActivity

/**
 * Opens the app when the user dials the secret code *#*#2580#*#* while the
 * launcher icon is hidden. Not all dialers broadcast SECRET_CODE; the ongoing
 * notification tap is the reliable fallback.
 */
class SecretCodeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "android.provider.Telephony.SECRET_CODE") return
        val launch = Intent(context, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        runCatching { context.startActivity(launch) }
    }
}