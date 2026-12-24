package com.example.util

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object SecurityHelper {

    private const val SECURE_PREFS_NAME = "scanpro_secure_prefs"
    private const val HASH_ITERATIONS = 120_000
    private const val HASH_KEY_LENGTH = 256

    /**
     * Provides hardware-backed AES-256 encrypted SharedPreferences for API keys and tokens.
     */
    fun getSecurePrefs(context: Context): SharedPreferences {
        val app = context.applicationContext
        fun create(): SharedPreferences {
            val masterKey = MasterKey.Builder(app)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                app,
                SECURE_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
        return try {
            create()
        } catch (_: Exception) {
            // Keystore/file corrupt: encrypted file reset karke dobara try karein (purani keys user ko dobara daalni hongi).
            try {
                app.deleteSharedPreferences(SECURE_PREFS_NAME)
                create()
            } catch (_: Exception) {
                // Aakhri fallback: kuch devices/emulators par Keystore kaam nahi karta.
                app.getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE)
            }
        }
    }

    /**
     * Generates a cryptographically strong PBKDF2 hash using salt.
     */
    fun hashPin(pin: String, salt: ByteArray): String {
        val spec = PBEKeySpec(pin.toCharArray(), salt, HASH_ITERATIONS, HASH_KEY_LENGTH)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val hash = factory.generateSecret(spec).encoded
        return Base64.encodeToString(hash, Base64.NO_WRAP)
    }

    /**
     * Generates a random 16-byte cryptographic salt.
     */
    fun generateSalt(): ByteArray {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        return salt
    }

    /**
     * Timing-attack safe comparison between candidate PIN and stored hash.
     */
    fun verifyPin(candidatePin: String, saltBase64: String, expectedHashBase64: String): Boolean {
        if (candidatePin.isBlank() || saltBase64.isBlank() || expectedHashBase64.isBlank()) return false
        val salt = runCatching { Base64.decode(saltBase64, Base64.NO_WRAP) }.getOrNull() ?: return false
        val computedHash = hashPin(candidatePin, salt)
        return MessageDigest.isEqual(
            computedHash.toByteArray(Charsets.UTF_8),
            expectedHashBase64.toByteArray(Charsets.UTF_8)
        )
    }
}
