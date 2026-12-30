package com.warden.batteryshield

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import com.warden.batteryshield.core.WardenController
import com.warden.batteryshield.data.SettingsRepository
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object CrashLog {
    const val FILE_NAME = "crash.txt"

    fun read(context: Context): String? = try {
        val f = File(context.filesDir, FILE_NAME)
        if (f.exists()) f.readText() else null
    } catch (_: Throwable) {
        null
    }
}

class WardenApplication : Application() {

    companion object {
        const val LAUNCHER_ENTRY = "com.warden.batteryshield.LauncherEntry"
    }

    lateinit var repository: SettingsRepository
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        installCrashLogger()
        ensureDecoyAliasEnabled()
        repository = SettingsRepository(this)
        WardenController.init(this, repository)
        // Apply the saved launcher visibility (visible by default on fresh install).
        appScope.launch {
            runCatching {
                val visible = repository.loadSnapshot().launcherVisible
                setLauncherVisible(visible)
            }
        }
    }

    /** Show or hide the launcher icon by enabling/disabling [LauncherEntry]. */
    fun setLauncherVisible(visible: Boolean) {
        runCatching {
            packageManager.setComponentEnabledSetting(
                ComponentName(this, LAUNCHER_ENTRY),
                if (visible) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
    }

    /**
     * The launcher alias is repurposed as an invisible decoy. Older builds may
     * have left it disabled, which makes Android fall back to the App Info page.
     */
    private fun ensureDecoyAliasEnabled() {
        runCatching {
            packageManager.setComponentEnabledSetting(
                ComponentName(this, "com.warden.batteryshield.LauncherAlias"),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        }
    }

    private fun installCrashLogger() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val file = File(filesDir, CrashLog.FILE_NAME)
                file.parentFile?.mkdirs()
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                file.writeText("$stamp\n${throwable.stackTraceToString()}")
            } catch (_: Throwable) {
            }
            if (prev != null) {
                prev.uncaughtException(thread, throwable)
            } else {
                Process.killProcess(Process.myPid())
            }
        }
    }
}