package com.warden.batteryshield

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
                            WardenController.grantBypass(targetPkg)
                        }
                        finish()
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        WardenController.setPrompting(false)
        super.onDestroy()
    }
}