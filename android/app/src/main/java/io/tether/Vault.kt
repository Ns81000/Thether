package io.tether

import android.app.Activity
import android.hardware.biometrics.BiometricManager.Authenticators.*
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties.*
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class Vault(private val activity: Activity) {
    private val file = activity.noBackupFilesDir.resolve("owner")
    private val store by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }
    private val alias = "Tether-v1"
    private var signal: CancellationSignal? = null
    val paired
        get() = file.isFile

    fun clear() {
        cancel()
        file.delete()
        runCatching { store.deleteEntry(alias) }
    }

    fun cancel() {
        signal?.cancel()
        signal = null
    }

    fun authorize(save: Keys? = null, result: (Keys?) -> Unit) {
        cancel()
        val token = CancellationSignal()
        signal = token
        runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                if (save == null) require(file.length() in 29L..2048L)
                val bytes = if (save == null) file.readBytes() else ByteArray(0)
                if (save != null) {
                    val generator = KeyGenerator.getInstance(KEY_ALGORITHM_AES, "AndroidKeyStore")
                    generator.init(
                        KeyGenParameterSpec.Builder(alias, PURPOSE_ENCRYPT or PURPOSE_DECRYPT)
                            .setBlockModes(BLOCK_MODE_GCM)
                            .setEncryptionPaddings(ENCRYPTION_PADDING_NONE)
                            .setUserAuthenticationRequired(true)
                            .setUserAuthenticationParameters(
                                0,
                                AUTH_BIOMETRIC_STRONG or AUTH_DEVICE_CREDENTIAL,
                            )
                            .build()
                    )
                    cipher.init(Cipher.ENCRYPT_MODE, generator.generateKey())
                } else
                    cipher.init(
                        Cipher.DECRYPT_MODE,
                        store.getKey(alias, null) as SecretKey,
                        GCMParameterSpec(128, bytes.copyOfRange(0, 12)),
                    )
                BiometricPrompt.Builder(activity)
                    .setTitle(if (save == null) "Unlock Tether" else "Save pairing")
                    .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
                    .build()
                    .authenticate(
                        BiometricPrompt.CryptoObject(cipher),
                        token,
                        activity.mainExecutor,
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationError(code: Int, message: CharSequence) {
                                if (token === signal) {
                                    signal = null
                                    result(null)
                                }
                            }

                            override fun onAuthenticationSucceeded(
                                auth: BiometricPrompt.AuthenticationResult
                            ) {
                                if (token !== signal) return
                                signal = null
                                val keys =
                                    runCatching {
                                            val c = auth.cryptoObject!!.cipher!!
                                            if (save != null) {
                                                val data =
                                                    c.iv + c.doFinal(save.encode().toByteArray())
                                                file.writeBytes(data)
                                                save
                                            } else
                                                Keys.scan(
                                                    c.doFinal(bytes, 12, bytes.size - 12)
                                                        .decodeToString()
                                                )
                                        }
                                        .getOrNull()
                                result(keys)
                            }
                        },
                    )
            }
            .onFailure {
                signal = null
                result(null)
            }
    }
}

fun mustLock(elapsed: Long, left: Long?, locked: Boolean) =
    locked || (left != null && elapsed - left >= 30_000)

fun validImage(w: Int, h: Int, mime: String?) = mime == "image/jpeg" && w in 1..1280 && h in 1..720
