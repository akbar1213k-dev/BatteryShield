package com.warden.batteryshield.service

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.warden.batteryshield.BlockingActivity
import com.warden.batteryshield.MainActivity
import com.warden.batteryshield.R
import com.warden.batteryshield.core.BatteryEngine
import com.warden.batteryshield.core.WardenController
import com.warden.batteryshield.ui.overlay.BlockOverlayContent
import com.warden.batteryshield.ui.overlay.rememberBlockInfo

class WardenService : Service(), WardenController.Host {

    companion object {
        private const val NOTIF_ID = 42
        private const val CHANNEL_ID = "batteryshield"
        private const val POLL_MS = 2000L
    }

    private lateinit var windowManager: WindowManager
    private lateinit var mainHandler: Handler
    private var watchdogThread: HandlerThread? = null
    private var watchdogHandler: Handler? = null

    private var overlayView: View? = null

    private var lastTickAt = 0L
    private var lastFallbackAt = 0L
    private var overlayOwners: ServiceComposeOwners? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent?.action != Intent.ACTION_BATTERY_CHANGED) return
            applyBatteryIntent(intent)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        mainHandler = Handler(Looper.getMainLooper())
        WardenController.attachHost(this)
        startAsForeground()
        registerBatteryReceiver()

        lastTickAt = SystemClock.elapsedRealtime()
        watchdogThread = HandlerThread("batteryshield-watchdog").also { it.start() }
        watchdogHandler = Handler(watchdogThread!!.looper).also { scheduleTick() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                unregisterReceiver(batteryReceiver)
            } else {
                @Suppress("DEPRECATION")
                unregisterReceiver(batteryReceiver)
            }
        }
        watchdogHandler?.removeCallbacksAndMessages(null)
        watchdogThread?.quitSafely()
        removeOverlay()
        WardenController.attachHost(null)
        super.onDestroy()
    }

    private fun startAsForeground() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notif_channel_warden),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.notif_warden_title))
            .setContentText(getString(R.string.notif_warden_text))
            .setContentIntent(pi)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        startForeground(NOTIF_ID, notification)
    }

    private fun registerBatteryReceiver() {
        val initial = registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        if (initial != null) {
            applyBatteryIntent(initial)
            mainHandler.postDelayed({ WardenController.onBatteryStateChanged() }, 200)
        }
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            batteryReceiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun applyBatteryIntent(intent: Intent) {
        val level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1)
        val status = intent.getIntExtra(
            android.os.BatteryManager.EXTRA_STATUS,
            android.os.BatteryManager.BATTERY_STATUS_UNKNOWN
        )
        if (level < 0 || scale <= 0) return
        val pct = (100 * level / scale).coerceIn(0, 100)
        val charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
                status == android.os.BatteryManager.BATTERY_STATUS_FULL
        BatteryEngine.update(pct, charging)
    }

    // ---------- watchdog ----------

    private fun scheduleTick() {
        watchdogHandler?.postDelayed({ tick() }, POLL_MS)
    }

    private fun tick() {
        val nowAt = SystemClock.elapsedRealtime()
        val pkg = lastForegroundPackage()
        WardenController.onForeground(pkg)
        WardenController.reevaluate()
        lastTickAt = nowAt
        scheduleTick()
    }

    private fun lastForegroundPackage(): String? {
        return runCatching {
            if (!PermissionUtils.hasUsageStats(this)) return null
            val um = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val end = System.currentTimeMillis()
            val start = end - 6000
            val events = um.queryEvents(start, end)
            var pkg: String? = null
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                when (event.eventType) {
                    UsageEvents.Event.MOVE_TO_FOREGROUND,
                    UsageEvents.Event.ACTIVITY_RESUMED -> pkg = event.packageName
                    UsageEvents.Event.MOVE_TO_BACKGROUND,
                    UsageEvents.Event.ACTIVITY_PAUSED -> pkg = null
                }
            }
            pkg
        }.getOrNull()
    }

    // ---------- Host ----------

    override fun showBlocker(info: WardenController.BlockInfo) {
        mainHandler.post {
            if (overlayView == null) {
                if (!addOverlay()) launchBlockingFallback()
            }
        }
    }

    override fun hideBlocker() {
        mainHandler.post {
            removeOverlay()
            BlockingActivity.current?.finish()
        }
    }

    private fun addOverlay(): Boolean {
        val owners = ServiceComposeOwners()
        val compose = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(owners)
            setViewTreeViewModelStoreOwner(owners)
            setViewTreeSavedStateRegistryOwner(owners)
            setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    BlockOverlayContent(info = rememberBlockInfo())
                }
            }
        }
        val flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.FILL
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }
        compose.systemUiVisibility =
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        return try {
            windowManager.addView(compose, lp)
            overlayView = compose
            overlayOwners = owners
            owners.activate()
            WardenController.hostIssue = null
            true
        } catch (e: Exception) {
            owners.teardown()
            WardenController.hostIssue = "Overlay gagal: ${e.message}"
            false
        }
    }

    private fun launchBlockingFallback() {
        val now = System.currentTimeMillis()
        if (now - lastFallbackAt < 1500) return
        lastFallbackAt = now
        val intent = Intent(this, BlockingActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            )
        }
        runCatching { startActivity(intent) }.onFailure {
            WardenController.hostIssue = "Fallback gagal: ${it.message}"
        }
    }

    private fun removeOverlay() {
        overlayView?.let { view ->
            overlayOwners?.teardown()
            overlayOwners = null
            runCatching { windowManager.removeView(view) }
            overlayView = null
        }
    }
}

private class ServiceComposeOwners : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val vmStore = ViewModelStore()
    private val savedController = SavedStateRegistryController.create(this)

    init {
        savedController.performRestore(null)
    }

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = vmStore
    override val savedStateRegistry: SavedStateRegistry get() = savedController.savedStateRegistry

    fun activate() {
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    fun teardown() {
        savedController.performSave(android.os.Bundle())
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
    }
}

object PermissionUtils {
    fun hasUsageStats(context: Context): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (e: Exception) {
            false
        }
    }

    fun canDrawOverlays(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }

    fun isAccessibilityEnabled(context: Context, serviceClass: Class<*>): Boolean {
        val expected = android.content.ComponentName(context, serviceClass).flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: ""
        return enabled.split(':').contains(expected)
    }
}