package com.warden.batteryshield

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.fragment.app.FragmentActivity
import com.warden.batteryshield.core.WardenController
import com.warden.batteryshield.data.SettingsRepository
import com.warden.batteryshield.ui.LockScreen

/**
 * Transparent prompt shown from the block overlay so the user can enter their
 * PIN or fingerprint to temporarily bypass the battery block.
 */
class UnlockActivity : FragmentActivity() {

    companion object {
        const val EXTRA_PACKAGE = "extra_package"
    }

    private val repository: SettingsRepository
        get() = (application as WardenApplication).repository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val targetPkg = intent.getStringExtra(EXTRA_PACKAGE)
        val biometric = repository.snapshot().biometricEnabled
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                LockScreen(
                    repo = repository,
                    biometricEnabled = biometric,
                    lockApp = false,
                    onUnlocked = {
                        if (!targetPkg.isNullOrBlank()) {
                            val needLaunch = targetPkg != WardenController.currentForeground
                            WardenController.grantBypass(targetPkg)
                            if (needLaunch) launchTarget(targetPkg)
                        }
                        finish()
                    }
                )
            }
        }
    }

    /**
     * If the PIN prompt was opened from the launcher/another screen, bring
     * the bypassed app back to the foreground so the bypass applies to it.
     */
    private fun launchTarget(pkg: String) {
        val launch = packageManager.getLaunchIntentForPackage(pkg) ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(launch) }
    }

    override fun onPause() {
        // Leaving the prompt (e.g. pressing Home) must bring the lock overlay
        // back immediately instead of leaving the device unlocked.
        if (!isFinishing) WardenController.setPrompting(false)
        super.onPause()
    }

    override fun onDestroy() {
        WardenController.setPrompting(false)
        super.onDestroy()
    }
}
