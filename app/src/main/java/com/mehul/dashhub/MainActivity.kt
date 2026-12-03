package com.mehul.dashhub

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

class MainActivity : FragmentActivity() {
    private var locked by mutableStateOf(true)
    private var everUnlocked by mutableStateOf(false)
    private var stoppedAt = 0L
    private var prompting = false
    private var incoming by mutableStateOf<String?>(null)

    private fun readLink(i: Intent?) {
        val d = i?.data
        if (i?.action == Intent.ACTION_VIEW && d?.scheme == "https") incoming = d.toString()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readLink(intent)
    }
    private lateinit var settings: AppSettings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { th, e ->
            runCatching { java.io.File(filesDir, "crash.txt").writeText(e.stackTraceToString().take(3000)) }
            prev?.uncaughtException(th, e)
        }
        settings = AppSettings(applicationContext)
        // Blocks screenshots, screen recording and the recent-apps preview.
        if (settings.blockScreens) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        // Ignore taps when another app draws on top (overlay attacks).
        window.decorView.filterTouchesWhenObscured = true
        readLink(intent)
        val store = CardStore(applicationContext)
        val live = Live(applicationContext)
        setContent {
            HubTheme {
                Box(Modifier.fillMaxSize()) {
                    if (everUnlocked) DashApp(store, settings, live, incoming) { incoming = null }
                    if (locked) LockScreen(onUnlock = { authenticate() })
                }
            }
        }
        authenticate()
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        // Lock again if the app was in the background longer than the chosen delay.
        if (settings.lockEnabled && stoppedAt > 0 &&
            SystemClock.elapsedRealtime() - stoppedAt > settings.lockDelaySec * 1000L
        ) {
            locked = true
            authenticate()
        }
    }

    private fun unlock() {
        prompting = false
        locked = false
        everUnlocked = true
    }

    private fun authenticate() {
        if (prompting) return
        if (!settings.lockEnabled) { unlock(); return }
        val auth = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        // If the phone has no screen lock at all, there is nothing to check against.
        if (BiometricManager.from(this).canAuthenticate(auth) != BiometricManager.BIOMETRIC_SUCCESS) {
            unlock()
            return
        }
        prompting = true
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Dashboard Hub")
            .setAllowedAuthenticators(auth)
            .build()
        BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = unlock()
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { prompting = false }
            },
        ).authenticate(info)
    }
}
