package com.example.herdmanagementmobile.domain.model

import java.time.LocalDateTime

/**
 * Status ogłoszenia sprzedażowego. Rozdzielenie [DRAFT] i [PUBLISHED] realizuje
 * wymaganie F12 — publikacja wymaga odrębnej decyzji użytkownika.
 */
enum class ListingStatus { DRAFT, PUBLISHED, SOLD, WITHDRAWN }

/**
 * Ogłoszenie sprzedażowe. Dane zwierzęcia nie są kopiowane — ogłoszenie odwołuje się
 * do karty zwierzęcia, która stanowi jedyne źródło tych danych.
 */
data class Listing(
    val id: Long = 0L,
    val animalId: Long,
    val price: Double,
    val description: String? = null,
    val photoUri: String? = null,
    val status: ListingStatus = ListingStatus.DRAFT,
    val publishedAt: LocalDateTime? = null,
    /** Odznaka „dane potwierdzone w IRZplus” (wymaganie F14). */
    val irzVerified: Boolean = false,
    val irzVerifiedAt: LocalDateTime? = null,
    /** Przyczyna braku odznaki weryfikacji, prezentowana użytkownikowi. */
    val irzMessage: String? = null,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    /** Tytuł ogłoszenia w portalu jarmark.pl. */
    val title: String? = null,
    /** Kierunek użytkowania zwierzęcia, np. „mleczne” (wymagany przez jarmark.pl). */
    val purpose: String? = null,
    /** Dokumenty zdrowia dostępne przy sprzedaży (wymagane przez jarmark.pl). */
    val healthDocuments: String? = null,
    val weightKg: Double? = null,
    val jarmark: JarmarkPublication = JarmarkPublication(),
) {
    val isEditable: Boolean get() = status != ListingStatus.SOLD
    val acceptsInquiries: Boolean get() = status == ListingStatus.PUBLISHED
}

/**
 * Stan ogłoszenia w portalu jarmark.pl.
 *
 * [status] przyjmuje wartości zwracane przez API portalu (`DRAFT`, `ACTIVE`,
 * `AWAITING_ENTITLEMENT`, `REMOVED`, …) oraz wartości lokalne [JarmarkStatus.SENDING]
 * i [JarmarkStatus.NEEDS_CHANGES]. [idempotencyKey] nie opuszcza urządzenia: jest
 * generowany raz na publikację i zapisywany przed wysłaniem żądania, aby ponowienie po
 * zerwaniu połączenia nie utworzyło drugiej publikacji.
 */
data class JarmarkPublication(
    val listingId: String? = null,
    val version: String? = null,
    val status: String? = null,
    val publishedAt: LocalDateTime? = null,
    val expiresAt: LocalDateTime? = null,
    val message: String? = null,
    val idempotencyKey: String? = null,
) {
    val isLive: Boolean get() = status == JarmarkStatus.ACTIVE
    val isInProgress: Boolean get() = status == JarmarkStatus.SENDING || status == JarmarkStatus.REMOVING

    /** Ogłoszenie istnieje w portalu i wymaga usunięcia przy wycofaniu lub sprzedaży. */
    val existsRemotely: Boolean get() = listingId != null && status != JarmarkStatus.REMOVED
}

/** Wartości [JarmarkPublication.status]. */
object JarmarkStatus {
    const val SENDING = "SENDING"
    const val REMOVING = "REMOVING"
    const val NEEDS_CHANGES = "NEEDS_CHANGES"
    const val FAILED = "FAILED"
    const val DRAFT = "DRAFT"
    const val ACTIVE = "ACTIVE"
    const val AWAITING_ENTITLEMENT = "AWAITING_ENTITLEMENT"
    const val REMOVED = "REMOVED"
}

/** Zapytanie kupującego dotyczące ogłoszenia; tworzone po stronie serwera i pobierane synchronizacją. */
data class Inquiry(
    val id: Long = 0L,
    val listingId: Long,
    val buyer: String,
    val contact: String? = null,
    val message: String,
    val createdAt: LocalDateTime = LocalDateTime.now(),
)

/** Dane karty zwierzęcia służące do wstępnego wypełnienia formularza ogłoszenia (wymaganie F13). */
data class ListingDraft(
    val animalId: Long,
    val earTag: String,
    val name: String? = null,
    val breed: String? = null,
    val suggestedDescription: String,
    val existingListingId: Long? = null,
    val suggestedTitle: String? = null,
    val suggestedPurpose: String? = null,
)
