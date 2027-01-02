package com.pwnall.pwnger

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

private const val STORE = "AndroidKeyStore"
private const val NONCE = 12

/**
  * The database password, encrypted with a key from the phone's secure hardware. The key never leaves it, works only
  * after a fingerprint, and adding a new fingerprint to the phone destroys it. [name] is that of the key and of the file.
 */
class Finger(private val app: Context, private val name: String) {
    private val file = File(app.noBackupFilesDir, name)

    /** The password is saved: the fingerprint can be used to sign in. */
    var on by mutableStateOf(file.exists())
        private set

    /**
     * Saves the password. `null` means success, otherwise what got in the way. [may] is asked once more when the key is ready,
     * as in [password].
     */
    suspend fun keep(screen: Activity, password: String, may: () -> Boolean): Int? {
        val lock = try {
            withContext(Dispatchers.IO) { Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) } }
        } catch (_: GeneralSecurityException) {
            return R.string.finger_none
        } catch (_: ProviderException) {
            return R.string.finger_none
        } catch (_: IllegalStateException) {
            return R.string.finger_none
        }
        if (!may()) return R.string.finger_off
        val open = confirm(screen, lock, R.string.cancel) ?: return R.string.finger_failed
        val secret = password.toByteArray()
        try {
            withContext(Dispatchers.IO) {
                // Through a neighbouring file: an interrupted write must not pass for a password.
                val half = File(file.path + ".new")
                half.writeBytes(open.iv + open.doFinal(secret))
                if (!half.renameTo(file)) throw IOException()
                // Here: whoever closes the page now cancels all that follows.
                on = true
            }
        } catch (_: GeneralSecurityException) {
            return R.string.finger_failed
        } catch (_: ProviderException) {
            return R.string.finger_failed
        } catch (_: IOException) {
            forget()
            return R.string.finger_failed
        } finally {
            secret.fill(0)
        }
        return null
    }

    /**
     * The password after a fingerprint; whoever asked for it must wipe it. Without a fingerprint `null`; if the key is gone,
     * `on` turns off. [may] is asked once more when the key is ready: that takes time on some phones.
     */
    suspend fun password(screen: Activity, may: () -> Boolean): ByteArray? {
        val (cipher, sealed) = try {
            withContext(Dispatchers.IO) {
                val all = file.readBytes()
                val key = KeyStore.getInstance(STORE).run { load(null); getKey(name, null) } ?: throw InvalidKeyException()
                val open = Cipher.getInstance("AES/GCM/NoPadding")
                open.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, all.copyOf(NONCE)))
                open to all.copyOfRange(NONCE, all.size)
            }
        } catch (_: GeneralSecurityException) {
            return forget().let { null }
        } catch (_: IOException) {
            return forget().let { null }
        } catch (_: IllegalArgumentException) {
            return forget().let { null }
        } catch (_: ProviderException) {
            // The secure hardware is busy or failing: the key is most likely intact.
            return null
        }
        if (!may()) return null
        val open = confirm(screen, cipher, R.string.by_password) ?: return null
        return try {
            withContext(Dispatchers.IO) { open.doFinal(sealed) }
        } catch (_: GeneralSecurityException) {
            forget().let { null }
        } catch (_: ProviderException) {
            null
        }
    }

    fun forget() {
        file.delete()
        on = false
        try {
            KeyStore.getInstance(STORE).run { load(null); deleteEntry(name) }
        } catch (_: GeneralSecurityException) {
            // Without the file this key no longer opens anything.
        } catch (_: IOException) {
        } catch (_: ProviderException) {
        }
    }

    private fun key(): SecretKey = try {
        key(app.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE))
    } catch (_: ProviderException) {
        // The separate secure chip exists but refused: the protected part of the processor will keep the key too.
        key(false)
    }

    private fun key(strongBox: Boolean): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
        val spec = KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .setIsStrongBoxBacked(strongBox)
        // Before Android 11 a key without a validity time asks for a fingerprint on every use anyway.
        if (Build.VERSION.SDK_INT >= 30) spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        init(spec.build())
        generateKey()
    }

    /** The system fingerprint dialog. `null` means the person refused or was not recognized. */
    private suspend fun confirm(screen: Activity, cipher: Cipher, refuse: Int): Cipher? = suspendCancellableCoroutine { go ->
        val stop = CancellationSignal()
        go.invokeOnCancellation { stop.cancel() }
        fun done(cipher: Cipher?) {
            if (go.isActive) go.resume(cipher)
        }
        val prompt = BiometricPrompt.Builder(screen)
            .setTitle(screen.getString(R.string.finger_ask))
            .setNegativeButton(screen.getString(refuse), screen.mainExecutor) { _, _ -> done(null) }
            .setConfirmationRequired(false)
        if (Build.VERSION.SDK_INT >= 30) prompt.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        prompt.build().authenticate(BiometricPrompt.CryptoObject(cipher), stop, screen.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = done(cipher)

            override fun onAuthenticationError(code: Int, text: CharSequence?) = done(null)
        })
    }
}
