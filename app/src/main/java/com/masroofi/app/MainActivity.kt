package com.masroofi.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import com.masroofi.app.ui.AppRoot
import com.masroofi.app.ui.AppViewModel

/** FragmentActivity (not ComponentActivity) because BiometricPrompt needs it. */
class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()
    private var lockedState by mutableStateOf(false)
    private var stoppedAt = 0L

    private val pin get() = (application as MasroofiApp).container.pin

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applySecureFlag()
        // locked unless THIS process was unlocked: a saved Bundle (which survives process death) can never unlock the app
        lockedState = pin.lockEnabled && !(application as MasroofiApp).sessionUnlocked
        setContent {
            val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
            AppRoot(
                vm = vm, locked = lockedState && pin.lockEnabled, onUnlocked = { lockedState = false; (application as MasroofiApp).sessionUnlocked = true },
                biometric = if (pin.biometricEnabled && canBiometric()) ({ promptBiometric() }) else null,
                onSecureChanged = { applySecureFlag() },
                requestNotificationPermission = {
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            )
        }
    }

        override fun onStop() { super.onStop(); stoppedAt = System.currentTimeMillis() }

    override fun onStart() {
        super.onStart()
        applySecureFlag()
        if (stoppedAt > 0 && pin.lockEnabled && System.currentTimeMillis() - stoppedAt >= pin.lockTimeoutSeconds * 1000L) { lockedState = true; (application as MasroofiApp).sessionUnlocked = false }
        stoppedAt = 0
        vm.autoCheckUpdate()          // at most once per 10 minutes, only while the app is open
        // if the user already granted notification access but Android has not (re)bound the listener, ask it to reconnect
        runCatching {
            if (androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName))
                android.service.notification.NotificationListenerService.requestRebind(android.content.ComponentName(this, com.masroofi.app.notification.MasroofiNotificationListener::class.java))
        }
    }

    private fun applySecureFlag() {
        if (pin.secureScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun canBiometric() = BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    private fun promptBiometric() {
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { lockedState = false; (application as MasroofiApp).sessionUnlocked = true }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder().setTitle("فتح مصروفي").setSubtitle("استخدم بصمتك أو وجهك").setNegativeButtonText("استخدام الرمز")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).build()
        )
    }
}
