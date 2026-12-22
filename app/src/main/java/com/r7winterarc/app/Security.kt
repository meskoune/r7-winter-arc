package com.r7winterarc.app

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Sécurité locale, logique pure testable sur JVM (aucune dépendance Android).
 * Mot de passe : jamais en clair, hash PBKDF2 salé. Aucune donnée biométrique ici :
 * l'empreinte est uniquement l'authentification locale d'Android (BiometricPrompt).
 */
object Passwords {
    const val MIN_LENGTH = 4
    const val ITERATIONS = 60_000
    private const val SALT_BYTES = 16
    private const val KEY_BITS = 256

    /** Codes d'erreur de validation, traduits par l'interface. */
    fun validate(password: String, confirmation: String): String? = when {
        password.length < MIN_LENGTH -> "tooShort"
        password != confirmation -> "mismatch"
        else -> null
    }

    fun newSalt(): String {
        val bytes = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(bytes)
        return Base64.getEncoder().encodeToString(bytes)
    }

    fun hash(password: String, saltBase64: String, iterations: Int = ITERATIONS): String {
        val salt = Base64.getDecoder().decode(saltBase64)
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        val derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return Base64.getEncoder().encodeToString(derived)
    }

    fun verify(password: String, saltBase64: String, expectedHashBase64: String, iterations: Int = ITERATIONS): Boolean {
        if (saltBase64.isBlank() || expectedHashBase64.isBlank()) return false
        return try {
            val actual = Base64.getDecoder().decode(hash(password, saltBase64, iterations))
            val expected = Base64.getDecoder().decode(expectedHashBase64)
            MessageDigest.isEqual(actual, expected)
        } catch (e: Exception) { false }
    }
}

/** Validation des habitudes personnalisées (« je décide mes habitudes »). Logique pure. */
object CustomHabits {
    const val MAX = 7
    /** Retourne (habitudes nettoyées, code d'erreur ou null). Au moins 1, 7 max, pas de doublons. */
    fun validate(raw: List<String>): Pair<List<String>, String?> {
        val cleaned = raw.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return cleaned to "empty"
        if (cleaned.size > MAX) return cleaned to "tooMany"
        val seen = mutableSetOf<String>()
        for (h in cleaned) {
            if (!seen.add(h.lowercase())) return cleaned to "duplicate"
        }
        return cleaned to null
    }
}

/** Décisions de démarrage liées à la sécurité / migration v2.0 → v2.1. Logique pure. */
object SecurityGate {
    enum class Screen { ONBOARDING, CREATE_PASSWORD, LOCK, APP }
    fun screen(onboarded: Boolean, hasPassword: Boolean, lockEnabled: Boolean, unlocked: Boolean): Screen = when {
        !onboarded -> Screen.ONBOARDING
        !hasPassword -> Screen.CREATE_PASSWORD   // migration v2.0 : création demandée une fois, données conservées
        lockEnabled && !unlocked -> Screen.LOCK
        else -> Screen.APP
    }
}
