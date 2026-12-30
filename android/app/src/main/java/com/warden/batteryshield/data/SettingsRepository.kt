package com.warden.batteryshield.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "batteryshield")

class SettingsRepository(private val context: Context) {

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private object Key {
        val apps = stringPreferencesKey("apps")
        val batteryTrigger = booleanPreferencesKey("battery_trigger")
        val batteryThreshold = intPreferencesKey("battery_threshold")
        val pinHash = stringPreferencesKey("pin_hash")
        val pinSalt = stringPreferencesKey("pin_salt")
        val biometricEnabled = booleanPreferencesKey("biometric_enabled")
        val launcherVisible = booleanPreferencesKey("launcher_visible")
    }

    private val latest = AtomicReference<WardenSettings?>(null)

    val settings: Flow<WardenSettings> = context.dataStore.data
        .map { prefs -> decode(prefs) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), WardenSettings())

    fun snapshot(): WardenSettings =
        latest.get() ?: if (isMainThread()) {
            WardenSettings()
        } else {
            kotlinx.coroutines.runBlocking { settings.first() }.also { latest.set(it) }
        }

    /** Reads the persisted settings straight from DataStore (no stale initial value). */
    suspend fun loadSnapshot(): WardenSettings =
        decode(context.dataStore.data.first()).also { latest.set(it) }

    fun setLauncherVisible(visible: Boolean) = scope.launch {
        context.dataStore.edit { it[Key.launcherVisible] = visible }
    }

    private fun isMainThread(): Boolean {
        val t = Thread.currentThread()
        return t === android.os.Looper.getMainLooper().thread
    }

    init {
        scope.launch {
            settings.collect { latest.set(it) }
        }
    }

    fun setBatteryTrigger(enabled: Boolean) = scope.launch {
        context.dataStore.edit { it[Key.batteryTrigger] = enabled }
    }

    fun setBatteryThreshold(pct: Int) = scope.launch {
        context.dataStore.edit { it[Key.batteryThreshold] = pct.coerceIn(5, 50) }
    }

    fun saveApps(apps: List<BlockedApp>) = scope.launch {
        context.dataStore.edit { it[Key.apps] = encodeApps(apps) }
    }

    fun setAllBlocked(packages: Collection<String>, blocked: Boolean) = scope.launch {
        val prefs = context.dataStore.data.first()
        val current = decode(prefs).apps
        val target = packages.toSet()
        val updated = current.map {
            if (it.packageName in target) it.copy(isBlocked = blocked) else it
        }
        context.dataStore.edit { it[Key.apps] = encodeApps(updated) }
    }

    fun setPin(pin: String) = scope.launch {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val saltB64 = Base64.getEncoder().encodeToString(salt)
        val hashB64 = hash(pin, saltB64)
        context.dataStore.edit {
            it[Key.pinSalt] = saltB64
            it[Key.pinHash] = hashB64
        }
    }

    suspend fun verifyPin(pin: String): Boolean {
        val prefs = context.dataStore.data.first()
        val salt = prefs[Key.pinSalt] ?: return false
        val expected = prefs[Key.pinHash] ?: return false
        val actual = hash(pin, salt)
        return constantTimeEquals(expected, actual)
    }

    fun clearPin() = scope.launch {
        context.dataStore.edit {
            it.remove(Key.pinHash)
            it.remove(Key.pinSalt)
            it.remove(Key.biometricEnabled)
        }
    }

    fun setBiometricEnabled(enabled: Boolean) = scope.launch {
        context.dataStore.edit { it[Key.biometricEnabled] = enabled }
    }

    fun toggleApp(packageName: String, blocked: Boolean) = scope.launch {
        val prefs = context.dataStore.data.first()
        val base = decode(prefs).apps
        var found = false
        val apps = base.map {
            if (it.packageName == packageName) {
                found = true
                it.copy(isBlocked = blocked)
            } else it
        }
        val result = if (found) apps else apps + BlockedApp(
            packageName = packageName,
            label = AppCatalog.labelFor(context, packageName),
            isBlocked = blocked,
        )
        context.dataStore.edit { it[Key.apps] = encodeApps(result) }
    }

    private fun decode(prefs: Preferences): WardenSettings {
        val apps = decodeApps(prefs[Key.apps] ?: "")
        val appCatalog = AppCatalog.queryAll(context)
        val mergedApps = if (apps.isEmpty()) {
            appCatalog
        } else {
            appCatalog.map { catalogEntry ->
                apps.firstOrNull { it.packageName == catalogEntry.packageName } ?: catalogEntry
            }
        }
        return WardenSettings(
            apps = mergedApps,
            batteryTriggerEnabled = prefs[Key.batteryTrigger] ?: false,
            batteryThresholdPct = (prefs[Key.batteryThreshold] ?: 15).coerceIn(5, 50),
            pinSet = prefs[Key.pinHash] != null,
            biometricEnabled = prefs[Key.biometricEnabled] ?: false,
            launcherVisible = prefs[Key.launcherVisible] ?: true,
            loaded = true,
        )
    }

    private fun hash(pin: String, saltB64: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(saltB64.toByteArray(Charsets.UTF_8))
        digest.update(pin.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(digest.digest())
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }

    private fun encodeApps(apps: List<BlockedApp>): String = buildString {
        apps.forEach { a ->
            if (length > 0) append(";")
            append(url(a.packageName)).append("::").append(url(a.label))
                .append("::").append(if (a.isBlocked) "1" else "0")
        }
    }

    private fun decodeApps(raw: String): List<BlockedApp> {
        if (raw.isBlank()) return emptyList()
        return raw.split(";").mapNotNull { entry ->
            val parts = entry.split("::")
            if (parts.size < 3) return@mapNotNull null
            BlockedApp(
                packageName = unurl(parts[0]),
                label = unurl(parts[1]),
                isBlocked = parts[2] == "1",
            )
        }
    }

    private fun url(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun unurl(s: String) = URLDecoder.decode(s, "UTF-8")
}