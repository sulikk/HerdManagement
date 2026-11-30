package com.example.herdmanagementmobile.data.remote.jarmark

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import retrofit2.HttpException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Błąd API jarmark.pl w formacie `{"code": "...", "message": "...", "details": {...}}`.
 *
 * @property httpCode kod HTTP odpowiedzi, decydujący o ponawianiu (zob. classifySyncError).
 */
class JarmarkApiException(
    val httpCode: Int,
    val code: String?,
    message: String,
) : Exception(message)

/** Wynik kontroli ogłoszenia (`integrity-check`). */
data class IntegrityResult(val passed: Boolean, val outcome: String, val reasons: List<String>)

/** Wynik publikacji. */
data class PublishResult(val status: String, val publishedAt: String?, val expiresAt: String?)

/**
 * Klient API ogłoszeń jarmark.pl.
 *
 * Każde wywołanie otrzymuje aktualny token od [JarmarkAuthManager]; odpowiedź 401
 * powoduje jednokrotne odświeżenie tokenu i ponowienie żądania. Błędy HTTP są
 * zamieniane na [JarmarkApiException] z komunikatem portalu.
 */
@Singleton
class JarmarkClient @Inject constructor(
    private val api: JarmarkApi,
    private val auth: JarmarkAuthManager,
    private val json: Json,
) {
    @Volatile
    private var taxonomyVersion: String? = null

    /** Bieżąca wersja taksonomii dla `supply_listing` (dziś `supply-v1`). */
    suspend fun taxonomyVersion(forceRefresh: Boolean = false): String {
        if (!forceRefresh) taxonomyVersion?.let { return it }
        val items = authorized { api.recordTypes(it) }["items"]?.jsonArray.orEmpty()
        val version = items.map { it.jsonObject }
            .firstOrNull { it.string("id") == JarmarkConfig.RECORD_TYPE }
            ?.string("taxonomy_version")
            ?: throw JarmarkApiException(200, null, "Portal nie udostępnia typu ogłoszeń ${JarmarkConfig.RECORD_TYPE}.")
        taxonomyVersion = version
        return version
    }

    /**
     * Tworzy szkic ogłoszenia. Nieaktualna wersja taksonomii (409 TAXONOMY_VERSION_STALE)
     * jest pobierana ponownie, a żądanie powtarzane jeden raz.
     *
     * @param buildBody buduje treść dla podanej wersji taksonomii.
     * @return para (identyfikator ogłoszenia, wersja).
     */
    suspend fun createDraft(buildBody: (String) -> JsonObject): Pair<String, String> {
        val response = try {
            authorized { api.createListing(it, buildBody(taxonomyVersion())) }
        } catch (e: JarmarkApiException) {
            if (e.code != "TAXONOMY_VERSION_STALE") throw e
            authorized { api.createListing(it, buildBody(taxonomyVersion(forceRefresh = true))) }
        }
        return response.requireString("listing_id") to response.requireString("version")
    }

    /** Aktualizuje szkic; zwraca nową wersję. */
    suspend fun patchDraft(listingId: String, body: JsonObject): String =
        authorized { api.patchListing(it, listingId, body) }.requireString("version")

    /** Zwraca aktualną wersję szkicu lub `null`, gdy ogłoszenie nie istnieje. */
    suspend fun currentVersion(listingId: String): String? = try {
        authorized { api.draft(it, listingId) }.string("version")
    } catch (e: JarmarkApiException) {
        if (e.httpCode == 404) null else throw e
    }

    /**
     * Szuka szkicu o podanym tytule wśród własnych ogłoszeń. Tworzenie szkicu nie ma klucza
     * idempotencji, dlatego po zerwanym połączeniu trzeba sprawdzić, czy szkic już powstał.
     */
    suspend fun findDraftByTitle(title: String): String? {
        val items = authorized { api.ownListings(it) }["items"]?.jsonArray.orEmpty()
        return items.map { it.jsonObject }.firstOrNull {
            it.string("title") == title && it.string("publication_status") == "DRAFT"
        }?.string("listing_id")
    }

    suspend fun integrityCheck(listingId: String): IntegrityResult {
        val response = authorized { api.integrityCheck(it, listingId) }
        val outcome = response.string("outcome") ?: "UNKNOWN"
        val reasons = response["reason_codes"]?.jsonArray.orEmpty().map { element ->
            val reason = element.jsonObject
            listOfNotNull(reason.string("field"), reason.string("detail") ?: reason.string("code"))
                .joinToString(": ")
        }
        return IntegrityResult(passed = outcome == "PASSED", outcome = outcome, reasons = reasons)
    }

    /**
     * Publikuje ogłoszenie. Ten sam [idempotencyKey] przy ponowieniu gwarantuje, że
     * zerwane połączenie nie spowoduje podwójnej publikacji.
     */
    suspend fun publish(listingId: String, idempotencyKey: String): PublishResult {
        val body = buildJsonObject { put("term_days", JarmarkConfig.TERM_DAYS) }
        val listing = authorized { api.publish(it, idempotencyKey, listingId, body) }["listing"]?.jsonObject
            ?: throw JarmarkApiException(200, null, "Portal nie zwrócił stanu publikacji.")
        return PublishResult(
            status = listing.string("publication_status") ?: "UNKNOWN",
            publishedAt = listing.string("published_at"),
            expiresAt = listing.string("expires_at"),
        )
    }

    /**
     * Usuwa ogłoszenie. Przy nieaktualnej wersji pobiera bieżącą i ponawia; ogłoszenie
     * nieistniejące (404) jest traktowane jako już usunięte.
     */
    suspend fun delete(listingId: String, knownVersion: String?) {
        val version = knownVersion ?: currentVersion(listingId) ?: return
        try {
            authorized { api.delete(it, listingId, version) }
        } catch (e: JarmarkApiException) {
            when (e.httpCode) {
                404 -> return
                409, 412, 422 -> {
                    val fresh = currentVersion(listingId) ?: return
                    authorized { api.delete(it, listingId, fresh) }
                }
                else -> throw e
            }
        }
    }

    /** Wykonuje wywołanie z tokenem; po 401 odświeża token i ponawia raz. */
    private suspend fun <T> authorized(call: suspend (String) -> T): T {
        val token = auth.accessToken()
        return try {
            call("Bearer $token")
        } catch (e: HttpException) {
            if (e.code() != 401) throw e.toJarmarkError()
            val renewed = auth.refreshAfterUnauthorized(token)
            try {
                call("Bearer $renewed")
            } catch (retry: HttpException) {
                throw retry.toJarmarkError()
            }
        }
    }

    private fun HttpException.toJarmarkError(): JarmarkApiException {
        val body = runCatching { response()?.errorBody()?.string() }.getOrNull().orEmpty()
        val parsed = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        val code = parsed?.string("code")
        val detail = parsed?.string("message")
        val fields = parsed?.get("details")?.let { runCatching { it.jsonObject["fields"] as? JsonArray }.getOrNull() }
            ?.joinToString(", ") { it.toString().trim('"') }
        val message = when {
            code() == 401 -> "Sesja jarmark.pl wygasła. Zaloguj się ponownie."
            code() == 429 -> rateLimitMessage(response()?.headers()?.get("Retry-After"))
            detail != null -> listOfNotNull(detail, fields?.let { "($it)" }).joinToString(" ")
            else -> "jarmark.pl: HTTP ${code()}"
        }
        return JarmarkApiException(code(), code, message)
    }

    /**
     * Portal pozwala na 10 utworzeń, 10 kontroli i 10 publikacji na godzinę. Komunikat
     * podaje godzinę, po której można spróbować ponownie (nagłówek `Retry-After`).
     */
    private fun rateLimitMessage(retryAfter: String?): String {
        val seconds = retryAfter?.trim()?.toLongOrNull()
        val base = "Wykorzystano godzinny limit operacji jarmark.pl (10 na godzinę)."
        if (seconds == null) return "$base Spróbuj ponownie później."
        val at = java.time.LocalTime.now().plusSeconds(seconds)
            .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
        return "$base Spróbuj ponownie po $at."
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull

    private fun JsonObject.requireString(key: String): String =
        string(key) ?: throw JarmarkApiException(200, null, "Brak pola $key w odpowiedzi jarmark.pl.")
}
