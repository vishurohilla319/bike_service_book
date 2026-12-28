package com.mybikeservicebook.app.util

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object PasswordHasher {
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val ITERATIONS = 100_000
    private const val SALT_BYTES = 16
    private const val KEY_BITS = 256
    private const val PREFIX = "\$pbkdf2\$"

    fun hash(password: String): String {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val derived = deriveKey(password, salt, ITERATIONS)
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val hashB64 = Base64.encodeToString(derived, Base64.NO_WRAP)
        return "$PREFIX$ITERATIONS\$$saltB64\$$hashB64"
    }

    fun verify(password: String, storedHash: String): Boolean {
        if (!storedHash.startsWith(PREFIX)) return false
        val parts = storedHash.split("$")
        if (parts.size != 5) return false
        val iterations = parts[2].toIntOrNull() ?: return false
        val salt = runCatching { Base64.decode(parts[3], Base64.DEFAULT) }.getOrNull() ?: return false
        val expected = runCatching { Base64.decode(parts[4], Base64.DEFAULT) }.getOrNull() ?: return false
        val actual = deriveKey(password, salt, iterations)
        return MessageDigest.isEqual(actual, expected)
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
