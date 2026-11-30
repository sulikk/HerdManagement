package com.example.herdmanagementmobile.data.remote.dto

import com.example.herdmanagementmobile.domain.model.Inquiry
import com.example.herdmanagementmobile.domain.model.JarmarkPublication
import com.example.herdmanagementmobile.domain.model.Listing
import com.example.herdmanagementmobile.domain.model.ListingDraft
import com.example.herdmanagementmobile.domain.model.ListingStatus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDateTime

@Serializable
data class ListingDto(
    val id: Long = 0L,
    @SerialName("animal_id") val animalId: Long,
    val price: Double,
    val description: String? = null,
    @SerialName("photo_uri") val photoUri: String? = null,
    val status: String = "draft",
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("irz_verified") val irzVerified: Boolean = false,
    @SerialName("irz_verified_at") val irzVerifiedAt: String? = null,
    @SerialName("irz_message") val irzMessage: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val title: String? = null,
    val purpose: String? = null,
    @SerialName("health_documents") val healthDocuments: String? = null,
    @SerialName("weight_kg") val weightKg: Double? = null,
    @SerialName("jarmark_listing_id") val jarmarkListingId: String? = null,
    @SerialName("jarmark_version") val jarmarkVersion: String? = null,
    @SerialName("jarmark_status") val jarmarkStatus: String? = null,
    @SerialName("jarmark_published_at") val jarmarkPublishedAt: String? = null,
    @SerialName("jarmark_expires_at") val jarmarkExpiresAt: String? = null,
    @SerialName("jarmark_message") val jarmarkMessage: String? = null,
)

/** Treść żądań POST i PUT; status i odznaka weryfikacji są ustalane przez backend. */
@Serializable
data class ListingWriteDto(
    @SerialName("animal_id") val animalId: Long,
    val price: Double,
    val description: String? = null,
    @SerialName("photo_uri") val photoUri: String? = null,
    val title: String? = null,
    val purpose: String? = null,
    @SerialName("health_documents") val healthDocuments: String? = null,
    @SerialName("weight_kg") val weightKg: Double? = null,
)

/**
 * Stan publikacji w jarmark.pl przekazywany do backendu (`PATCH /listings/{id}/jarmark`).
 * Endpoint zastępuje cały stan: pole pominięte (`null`) zostaje wyzerowane, dlatego
 * usunięcie ogłoszenia z portalu czyści również stan zapisany na serwerze.
 */
@Serializable
data class JarmarkStateDto(
    @SerialName("jarmark_listing_id") val listingId: String?,
    @SerialName("jarmark_version") val version: String?,
    @SerialName("jarmark_status") val status: String?,
    @SerialName("jarmark_published_at") val publishedAt: String?,
    @SerialName("jarmark_expires_at") val expiresAt: String?,
    @SerialName("jarmark_message") val message: String?,
)

fun JarmarkPublication.toStateDto(): JarmarkStateDto = JarmarkStateDto(
    listingId = listingId,
    version = version,
    status = status,
    publishedAt = publishedAt?.localToUtc(),
    expiresAt = expiresAt?.localToUtc(),
    message = message,
)

@Serializable
data class ListingDraftDto(
    @SerialName("animal_id") val animalId: Long,
    @SerialName("ear_tag") val earTag: String,
    val name: String? = null,
    @SerialName("birth_date") val birthDate: String? = null,
    val breed: String? = null,
    val sex: String = "female",
    @SerialName("herd_id") val herdId: String? = null,
    @SerialName("suggested_description") val suggestedDescription: String,
    @SerialName("existing_listing_id") val existingListingId: Long? = null,
)

/** Odpowiedź `POST /listings/{id}/verify` z wynikiem porównania z rejestrem (wymaganie F14). */
@Serializable
data class ListingVerificationDto(
    @SerialName("listing_id") val listingId: Long,
    @SerialName("irz_verified") val irzVerified: Boolean,
    @SerialName("irz_verified_at") val irzVerifiedAt: String? = null,
    val message: String? = null,
    val discrepancies: List<String> = emptyList(),
)

@Serializable
data class InquiryDto(
    val id: Long = 0L,
    @SerialName("listing_id") val listingId: Long,
    val buyer: String,
    val contact: String? = null,
    val message: String,
    @SerialName("created_at") val createdAt: String? = null,
)

fun ListingDto.toDomain(): Listing = Listing(
    id = id,
    animalId = animalId,
    price = price,
    description = description,
    photoUri = photoUri,
    status = ListingStatus.valueOf(status.uppercase()),
    publishedAt = publishedAt.utcToLocal(),
    irzVerified = irzVerified,
    irzVerifiedAt = irzVerifiedAt.utcToLocal(),
    irzMessage = irzMessage,
    createdAt = createdAt.utcToLocal() ?: LocalDateTime.now(),
    title = title,
    purpose = purpose,
    healthDocuments = healthDocuments,
    weightKg = weightKg,
    jarmark = JarmarkPublication(
        listingId = jarmarkListingId,
        version = jarmarkVersion,
        status = jarmarkStatus,
        publishedAt = jarmarkPublishedAt.utcToLocal(),
        expiresAt = jarmarkExpiresAt.utcToLocal(),
        message = jarmarkMessage,
    ),
)

fun Listing.toWriteDto(): ListingWriteDto = ListingWriteDto(
    animalId = animalId,
    price = price,
    description = description,
    photoUri = photoUri,
    title = title,
    purpose = purpose,
    healthDocuments = healthDocuments,
    weightKg = weightKg,
)

fun ListingDraftDto.toDomain(): ListingDraft = ListingDraft(
    animalId = animalId,
    earTag = earTag,
    name = name,
    breed = breed,
    suggestedDescription = suggestedDescription,
    existingListingId = existingListingId,
)

fun InquiryDto.toDomain(): Inquiry = Inquiry(
    id = id,
    listingId = listingId,
    buyer = buyer,
    contact = contact,
    message = message,
    createdAt = createdAt.utcToLocal() ?: LocalDateTime.now(),
)
