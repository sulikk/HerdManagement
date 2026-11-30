package com.example.herdmanagementmobile.data.remote.jarmark

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** Sesja konta jarmark.pl zapisana na urządzeniu. */
@Serializable
data class JarmarkSession(
    val accessToken: String,
    val refreshToken: String?,
    /** Chwila wygaśnięcia tokenu dostępu (sekundy epoki Unix). */
    val expiresAt: Long,
    val email: String? = null,
)

/** Parametry rozpoczętego logowania, potrzebne po powrocie z przeglądarki. */
@Serializable
data class PendingLogin(
    val state: String,
    val verifier: String,
    val startedAt: Long,
)

private val Context.jarmarkDataStore by preferencesDataStore(name = "jarmark_auth")

/**
 * Przechowuje tokeny jarmark.pl zaszyfrowane kluczem AES-GCM z Android Keystore.
 *
 * Klucz jest generowany w sprzętowym magazynie urządzenia i nie da się go odczytać —
 * kopia pliku DataStore (np. z kopii zapasowej) nie ujawnia tokenów. Tokeny dostępu
 * i odświeżania są zapisywane razem jednym wpisem, co spełnia wymóg atomowości zapisu
 * przy rotacji tokenu odświeżania.
 */
@Singleton
class JarmarkTokenStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json,
) {
    private val sessionKey = stringPreferencesKey("session")
    private val pendingKey = stringPreferencesKey("pending_login")

    val session: Flow<JarmarkSession?> = context.jarmarkDataStore.data.map { prefs ->
        prefs[sessionKey]?.let { decode<JarmarkSession>(it) }
    }

    suspend fun current(): JarmarkSession? = session.first()

    suspend fun save(session: JarmarkSession) {
        val encrypted = encrypt(json.encodeToString(session))
        context.jarmarkDataStore.edit { it[sessionKey] = encrypted }
    }

    suspend fun clear() {
        context.jarmarkDataStore.edit {
            it.remove(sessionKey)
            it.remove(pendingKey)
        }
    }

    suspend fun savePending(pending: PendingLogin) {
        val encrypted = encrypt(json.encodeToString(pending))
        context.jarmarkDataStore.edit { it[pendingKey] = encrypted }
    }

    /** Zwraca i usuwa parametry logowania — kod autoryzacji jest jednorazowy. */
    suspend fun takePending(): PendingLogin? {
        var value: String? = null
        context.jarmarkDataStore.edit {
            value = it[pendingKey]
            it.remove(pendingKey)
        }
        return value?.let { decode<PendingLogin>(it) }
    }

    /** Odszyfrowuje wpis; uszkodzony lub zaszyfrowany utraconym kluczem wpis jest pomijany. */
    private inline fun <reified T> decode(stored: String): T? =
        runCatching { json.decodeFromString<T>(decrypt(stored)) }.getOrNull()

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val payload = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(payload)
    }

    private fun decrypt(stored: String): String {
        val payload = Base64.getDecoder().decode(stored)
        val iv = payload.copyOfRange(0, IV_BYTES)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
        return String(cipher.doFinal(payload, IV_BYTES, payload.size - IV_BYTES), Charsets.UTF_8)
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "jarmark_tokens"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
