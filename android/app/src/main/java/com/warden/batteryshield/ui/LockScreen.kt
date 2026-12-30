package com.warden.batteryshield.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.warden.batteryshield.core.LockManager
import com.warden.batteryshield.data.SettingsRepository
import kotlinx.coroutines.launch

const val PIN_LENGTH = 4

@Composable
fun LockGate(
    pinSet: Boolean,
    loaded: Boolean,
    biometricEnabled: Boolean,
    repo: SettingsRepository,
    content: @Composable () -> Unit,
) {
    when {
        !loaded -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            )
        }
        !pinSet -> FirstRunPinScreen(repo = repo)
        !LockManager.unlocked -> LockScreen(repo = repo, biometricEnabled = biometricEnabled)
        else -> content()
    }
}

/**
 * Mandatory first-run PIN creation. The user must set their own 4-digit PIN
 * before the app can be used for the first time.
 */
@Composable
fun FirstRunPinScreen(repo: SettingsRepository) {
    val scope = rememberCoroutineScope()
    var first by remember { mutableStateOf<String?>(null) }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun submit(value: String) {
        val saved = first
        if (saved == null) {
            first = value
            pin = ""
            error = null
            return
        }
        if (saved == value) {
            busy = true
            scope.launch {
                repo.setPin(value).join()
                LockManager.unlock()
            }
        } else {
            error = "PIN tidak sama. Ulangi dari awal."
            first = null
            pin = ""
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("🔐", fontSize = 40.sp)
            Spacer(Modifier.height(12.dp))
            Text("Buat PIN", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                error ?: if (first == null) "Masukkan 4 angka PIN baru" else "Ulangi PIN yang sama",
                color = if (error != null) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(PIN_LENGTH) { index ->
                    Surface(
                        shape = CircleShape,
                        color = if (index < pin.length) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(16.dp)
                    ) {}
                }
            }

            Spacer(Modifier.height(32.dp))
            PinKeypad(
                onDigit = { digit ->
                    if (!busy && pin.length < PIN_LENGTH) {
                        error = null
                        val next = pin + digit
                        pin = next
                        if (next.length == PIN_LENGTH) submit(next)
                    }
                },
                onBackspace = { if (!busy) pin = pin.dropLast(1) }
            )
            Spacer(Modifier.height(20.dp))
            Text(
                "PIN wajib dimasukkan setiap kali membuka aplikasi.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun LockScreen(
    repo: SettingsRepository,
    biometricEnabled: Boolean,
    lockApp: Boolean = true,
    onUnlocked: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun succeed() {
        if (lockApp) LockManager.unlock()
        onUnlocked()
    }

    fun submit(value: String) {
        if (busy) return
        busy = true
        scope.launch {
            if (repo.verifyPin(value)) {
                succeed()
            } else {
                error = "PIN salah"
            }
            pin = ""
            busy = false
        }
    }

    fun tryBiometric() {
        val activity = context.findFragmentActivity()
        if (activity == null || !biometricAvailable(context)) {
            error = "Sidik jari tidak tersedia"
            return
        }
        BiometricPrompt(
            activity,
            androidx.core.content.ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    succeed()
                }

                override fun onAuthenticationError(code: Int, msg: CharSequence) {
                    if (code != BiometricPrompt.ERROR_USER_CANCELED &&
                        code != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        code != BiometricPrompt.ERROR_CANCELED
                    ) {
                        error = msg.toString()
                    }
                }
            }
        ).authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Buka Sistem Baterai")
                .setSubtitle("Verifikasi untuk melanjutkan")
                .setNegativeButtonText("Gunakan PIN")
                .build()
        )
    }

    LaunchedEffect(Unit) {
        if (biometricEnabled && biometricAvailable(context)) tryBiometric()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("🔒", fontSize = 40.sp)
            Spacer(Modifier.height(12.dp))
            Text("Masukkan PIN", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                error ?: "4 angka untuk membuka",
                color = if (error != null) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(24.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(PIN_LENGTH) { index ->
                    Surface(
                        shape = CircleShape,
                        color = if (index < pin.length) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(16.dp)
                    ) {}
                }
            }

            Spacer(Modifier.height(32.dp))
            PinKeypad(
                onDigit = {
                    if (pin.length < PIN_LENGTH && !busy) {
                        error = null
                        pin += it
                        if (pin.length == PIN_LENGTH) submit(pin)
                    }
                },
                onBackspace = { if (!busy) pin = pin.dropLast(1) }
            )

            if (biometricEnabled && biometricAvailable(context)) {
                Spacer(Modifier.height(20.dp))
                TextButton(onClick = { tryBiometric() }) {
                    Text("Gunakan sidik jari")
                }
            }
        }
    }
}

@Composable
fun PinKeypad(onDigit: (Char) -> Unit, onBackspace: () -> Unit) {
    val rows = listOf("123", "456", "789")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                row.forEach { digit -> KeypadKey(digit.toString()) { onDigit(digit) } }
            }
            Spacer(Modifier.height(14.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Spacer(Modifier.size(64.dp))
            KeypadKey("0") { onDigit('0') }
            KeypadKey("⌫") { onBackspace() }
        }
    }
}

@Composable
private fun KeypadKey(label: String, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.size(64.dp),
        onClick = onClick
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Dialog that asks for the current PIN before running [onVerified]. */
@Composable
fun VerifyPinDialog(
    repo: SettingsRepository,
    title: String,
    onDismiss: () -> Unit,
    onVerified: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun verify(value: String) {
        if (busy) return
        busy = true
        scope.launch {
            if (repo.verifyPin(value)) onVerified() else error = "PIN salah"
            pin = ""
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        if (it.length <= PIN_LENGTH && it.all { c -> c.isDigit() }) {
                            error = null
                            pin = it
                            if (it.length == PIN_LENGTH) verify(it)
                        }
                    },
                    label = { Text("PIN $PIN_LENGTH angka") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { verify(pin) }, enabled = pin.length == PIN_LENGTH) {
                Text("Lanjut")
            }
        },
        dismissButton = {
            if (biometricAvailable(context)) {
                TextButton(onClick = {
                    val activity = context.findFragmentActivity() ?: return@TextButton
                    BiometricPrompt(
                        activity,
                        androidx.core.content.ContextCompat.getMainExecutor(activity),
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                onVerified()
                            }
                        }
                    ).authenticate(
                        BiometricPrompt.PromptInfo.Builder()
                            .setTitle(title)
                            .setNegativeButtonText("Batal")
                            .build()
                    )
                }) { Text("Sidik jari") }
            }
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

/** Dialog to create a new PIN (entered twice). */
@Composable
fun SetPinDialog(
    onDismiss: () -> Unit,
    onSet: (String) -> Unit,
) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Buat PIN") },
        text = {
            Column {
                OutlinedTextField(
                    value = first,
                    onValueChange = {
                        if (it.length <= PIN_LENGTH && it.all { c -> c.isDigit() }) {
                            error = null
                            first = it
                        }
                    },
                    label = { Text("PIN baru") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = second,
                    onValueChange = {
                        if (it.length <= PIN_LENGTH && it.all { c -> c.isDigit() }) {
                            error = null
                            second = it
                        }
                    },
                    label = { Text("Ulangi PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    first.length != PIN_LENGTH -> error = "PIN harus $PIN_LENGTH angka"
                    first != second -> error = "Ulangi tidak sama"
                    else -> onSet(first)
                }
            }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

fun biometricAvailable(context: Context): Boolean =
    BiometricManager.from(context)
        .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
        BiometricManager.BIOMETRIC_SUCCESS

fun Context.findFragmentActivity(): FragmentActivity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is FragmentActivity) return ctx
        ctx = ctx.baseContext
    }
    return null
}