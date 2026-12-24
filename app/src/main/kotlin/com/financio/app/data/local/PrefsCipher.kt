package com.financio.app.data.local

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts the few financial values kept in SharedPreferences (planned items, home value, person
 * rules) with an AES-GCM key from the Android Keystore, separate from the database key. A value is
 * stored as `enc1:<iv>:<ciphertext>`. Anything without that prefix is legacy plaintext and is read as
 * is (and re-written encrypted on the next save). A value that cannot be decrypted - for example the
 * key is gone after a restore onto another device - reads as null: treated as empty, never a crash.
 */
object PrefsCipher {
    private const val ALIAS = "financio_prefs_key"
    private const val PREFIX = "enc1:"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private val keyStore: KeyStore by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }

    fun isEncrypted(value: String) = value.startsWith(PREFIX)

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return PREFIX + Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
    }

    /** Plaintext for a stored value: decrypted if encrypted, as is if legacy, null if unreadable. */
    fun decryptOrLegacy(stored: String): String? {
        if (!isEncrypted(stored)) return stored
        return runCatching {
            val parts = stored.removePrefix(PREFIX).split(":")
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrNull()
    }

    /** If the Keystore itself fails, the value is kept readable rather than lost. */
    fun encryptOrPlain(plain: String): String = runCatching { encrypt(plain) }.getOrDefault(plain)

    private fun key() =
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey ?: run {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generator.generateKey()
        }
}
