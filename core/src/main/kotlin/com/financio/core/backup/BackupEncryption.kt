package com.financio.core.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Thrown when a password-protected backup cannot be opened: wrong password, or the file was altered. */
class BackupDecryptionException(message: String) : Exception(message)

/**
 * Password-protected back-up file: PBKDF2-HMAC-SHA256 turns the password into a 256-bit key, AES-256-GCM
 * encrypts and authenticates the JSON. A wrong password and a modified file both fail the GCM tag check.
 */
object BackupEncryption {
    private const val FORMAT = "financio-encrypted-backup"
    private const val DEFAULT_ITERATIONS = 600_000
    private const val MAX_ITERATIONS = 5_000_000
    private const val MIN_PASSWORD_LENGTH = 8
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Envelope(val format: String, val version: Int, val kdf: String, val iterations: Int, val salt: String, val iv: String, val data: String)

    fun isPasswordAcceptable(password: String): Boolean = password.length >= MIN_PASSWORD_LENGTH

    fun isEncrypted(content: String): Boolean =
        content.trimStart().startsWith("{") && runCatching { json.decodeFromString(Envelope.serializer(), content).format == FORMAT }.getOrDefault(false)

    fun encrypt(plain: String, password: String, iterations: Int = DEFAULT_ITERATIONS, random: SecureRandom = SecureRandom()): String {
        require(isPasswordAcceptable(password)) { "Wachtwoord is te kort" }
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, iv))
        val encoder = Base64.getEncoder()
        val envelope = Envelope(FORMAT, 1, "PBKDF2WithHmacSHA256", iterations, encoder.encodeToString(salt), encoder.encodeToString(iv), encoder.encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8))))
        return json.encodeToString(Envelope.serializer(), envelope)
    }

    /** @throws BackupDecryptionException for a wrong password or a damaged file */
    fun decrypt(content: String, password: String): String {
        val envelope = runCatching { json.decodeFromString(Envelope.serializer(), content) }.getOrNull()
            ?.takeIf { it.format == FORMAT && it.version == 1 && it.iterations in 1..MAX_ITERATIONS }
            ?: throw BackupDecryptionException("Dit is geen geldig versleuteld back-upbestand.")
        try {
            val decoder = Base64.getDecoder()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(password, decoder.decode(envelope.salt), envelope.iterations), GCMParameterSpec(128, decoder.decode(envelope.iv)))
            return String(cipher.doFinal(decoder.decode(envelope.data)), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            throw BackupDecryptionException("Verkeerd wachtwoord, of het bestand is beschadigd.")
        } catch (e: IllegalArgumentException) {
            throw BackupDecryptionException("Dit is geen geldig versleuteld back-upbestand.")
        }
    }

    private fun key(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
