package com.warden.batteryshield

import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.activity.OnBackPressedCallback
import com.warden.batteryshield.ui.overlay.BlockOverlayContent
import com.warden.batteryshield.ui.overlay.rememberBlockInfo

/**
 * Fallback full-screen blocker used when the overlay window cannot be added.
 * An activity does not require the overlay permission, so blocking always works.
 */
class BlockingActivity : ComponentActivity() {

    companion object {
        @Volatile var current: BlockingActivity? = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        current = this
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // swallow back so the blocker cannot be dismissed
            }
        })
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                BlockOverlayContent(info = rememberBlockInfo())
            }
        }
    }

    override fun onDestroy() {
        current?.let { if (it === this) current = null }
        super.onDestroy()
    }
}