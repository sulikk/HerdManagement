package com.example.herdmanagementmobile.data.remote.jarmark

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Proof Key for Code Exchange (RFC 7636), metoda S256.
 *
 * Aplikacja mobilna jest klientem publicznym bez sekretu, dlatego kod autoryzacji jest
 * powiązany z jednorazowym `code_verifier`: przechwycony kod jest bezużyteczny bez
 * weryfikatora, który nie opuszcza urządzenia aż do wymiany kodu na tokeny.
 */
object Pkce {
    private val random = SecureRandom()

    /** 32 losowe bajty w BASE64URL bez dopełnienia — 43 znaki z dozwolonego alfabetu. */
    fun newVerifier(): String = randomToken(32)

    /** `BASE64URL(SHA-256(code_verifier))` bez dopełnienia. */
    fun challengeOf(verifier: String): String =
        base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    /** Losowy parametr `state` chroniący przed atakiem CSRF na adres powrotu. */
    fun newState(): String = randomToken(16)

    private fun randomToken(bytes: Int): String =
        base64Url(ByteArray(bytes).also(random::nextBytes))

    private fun base64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
