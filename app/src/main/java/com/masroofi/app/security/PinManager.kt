package com.masroofi.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.KeyGenerator
import javax.crypto.spec.PBEKeySpec

/**
 * App-lock PIN. The PIN itself is never stored: we store HMAC_keystore(PBKDF2(pin, salt)). Because the HMAC key is
 * non-exportable (Android Keystore), copying the preferences file off the device is not enough to brute-force the PIN.
 * Wrong attempts trigger an increasing lockout.
 */
class PinManager(
    context: Context,
    /** monotonic time since boot: moving the phone clock back cannot shorten a lockout */
    private val elapsed: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    private val bootCount: () -> Int = { runCatching { android.provider.Settings.Global.getInt(context.contentResolver, "boot_count", -1) }.getOrDefault(-1) }
) {
    private val prefs = context.getSharedPreferences("masroofi_security", Context.MODE_PRIVATE)
    private val alias = "masroofi_pin_hmac"

    val isPinSet: Boolean get() = prefs.contains("pin_hash")
    var biometricEnabled: Boolean
        get() = prefs.getBoolean("biometric", false)
        set(v) { prefs.edit().putBoolean("biometric", v).apply() }
    var lockEnabled: Boolean
        get() = prefs.getBoolean("lock_enabled", false) && isPinSet
        set(v) { prefs.edit().putBoolean("lock_enabled", v).apply() }
    var secureScreen: Boolean
        get() = prefs.getBoolean("secure_screen", true)
        set(v) { prefs.edit().putBoolean("secure_screen", v).apply() }
    var lockTimeoutSeconds: Int
        get() = prefs.getInt("lock_timeout", 30)
        set(v) { prefs.edit().putInt("lock_timeout", v).apply() }

    private fun hmacKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN).build())
        return g.generateKey()
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val pbkdf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).encoded
        return Mac.getInstance("HmacSHA256").apply { init(hmacKey()) }.doFinal(pbkdf)
    }

    fun setPin(pin: String) {
        require(pin.length in 4..8 && pin.all { it.isDigit() }) { "الرمز من 4 إلى 8 أرقام" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString("pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pin_hash", Base64.encodeToString(derive(pin, salt), Base64.NO_WRAP))
            .putInt("fails", 0).putLong("lock_until_el", 0).apply()
    }

    sealed class Result { object Ok : Result(); data class Wrong(val remaining: Int) : Result(); data class Locked(val seconds: Long) : Result() }

    fun verify(pin: String): Result {
        val now = elapsed()
        val boot = bootCount()
        val until = prefs.getLong("lock_until_el", 0)
        if (until > 0) {
            if (prefs.getInt("lock_boot", boot) != boot) {
                // the phone restarted while locked out: the wait starts over (rebooting must not be a way around it)
                val len = prefs.getLong("lock_len", 60_000L)
                prefs.edit().putLong("lock_until_el", now + len).putInt("lock_boot", boot).apply()
                return Result.Locked(len / 1000)
            }
            if (now < until) return Result.Locked((until - now) / 1000 + 1)
        }
        val salt = Base64.decode(prefs.getString("pin_salt", null) ?: return Result.Wrong(0), Base64.NO_WRAP)
        val expected = Base64.decode(prefs.getString("pin_hash", null) ?: return Result.Wrong(0), Base64.NO_WRAP)
        val ok = MessageDigest.isEqual(expected, derive(pin, salt))
        if (ok) { prefs.edit().putInt("fails", 0).putLong("lock_until_el", 0).apply(); return Result.Ok }
        val fails = prefs.getInt("fails", 0) + 1
        val lock = when { fails >= 10 -> 15 * 60_000L; fails >= 7 -> 5 * 60_000L; fails >= 5 -> 60_000L; fails >= 3 -> 15_000L; else -> 0L }
        prefs.edit().putInt("fails", fails).putLong("lock_until_el", if (lock > 0) now + lock else 0).putLong("lock_len", lock).putInt("lock_boot", boot).apply()
        return if (lock > 0) Result.Locked(lock / 1000) else Result.Wrong(3 - fails)
    }

    fun clear() {
        prefs.edit().clear().apply()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias) }
    }
}
