package com.example.herdmanagementmobile.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.herdmanagementmobile.domain.model.Inquiry
import com.example.herdmanagementmobile.domain.model.JarmarkPublication
import com.example.herdmanagementmobile.domain.model.Listing
import com.example.herdmanagementmobile.domain.model.ListingStatus
import java.time.LocalDateTime

@Entity(
    tableName = "listings",
    foreignKeys = [
        ForeignKey(
            entity = AnimalEntity::class,
            parentColumns = ["id"],
            childColumns = ["animalId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("animalId")],
)
data class ListingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val animalId: Long,
    val price: Double,
    val description: String?,
    val photoUri: String? = null,
    val status: ListingStatus = ListingStatus.DRAFT,
    val publishedAt: LocalDateTime? = null,
    val irzVerified: Boolean,
    val irzVerifiedAt: LocalDateTime? = null,
    val irzMessage: String? = null,
    val createdAt: LocalDateTime,
    // Kolumny dodane w wersji 6 bazy (MIGRATION_5_6) — treść wymagana przez jarmark.pl.
    val title: String? = null,
    val purpose: String? = null,
    val healthDocuments: String? = null,
    val weightKg: Double? = null,
    // Stan publikacji w jarmark.pl (zob. JarmarkPublication).
    val jarmarkListingId: String? = null,
    val jarmarkVersion: String? = null,
    val jarmarkStatus: String? = null,
    val jarmarkPublishedAt: LocalDateTime? = null,
    val jarmarkExpiresAt: LocalDateTime? = null,
    val jarmarkMessage: String? = null,
    val jarmarkIdempotencyKey: String? = null,
) {
    val jarmark: JarmarkPublication
        get() = JarmarkPublication(
            listingId = jarmarkListingId,
            version = jarmarkVersion,
            status = jarmarkStatus,
            publishedAt = jarmarkPublishedAt,
            expiresAt = jarmarkExpiresAt,
            message = jarmarkMessage,
            idempotencyKey = jarmarkIdempotencyKey,
        )

    fun withJarmark(state: JarmarkPublication): ListingEntity = copy(
        jarmarkListingId = state.listingId,
        jarmarkVersion = state.version,
        jarmarkStatus = state.status,
        jarmarkPublishedAt = state.publishedAt,
        jarmarkExpiresAt = state.expiresAt,
        jarmarkMessage = state.message,
        jarmarkIdempotencyKey = state.idempotencyKey,
    )

    fun toDomain(): Listing = Listing(
        id = id,
        animalId = animalId,
        price = price,
        description = description,
        photoUri = photoUri,
        status = status,
        publishedAt = publishedAt,
        irzVerified = irzVerified,
        irzVerifiedAt = irzVerifiedAt,
        irzMessage = irzMessage,
        createdAt = createdAt,
        title = title,
        purpose = purpose,
        healthDocuments = healthDocuments,
        weightKg = weightKg,
        jarmark = jarmark,
    )

    companion object {
        fun fromDomain(listing: Listing): ListingEntity = ListingEntity(
            id = listing.id,
            animalId = listing.animalId,
            price = listing.price,
            description = listing.description,
            photoUri = listing.photoUri,
            status = listing.status,
            publishedAt = listing.publishedAt,
            irzVerified = listing.irzVerified,
            irzVerifiedAt = listing.irzVerifiedAt,
            irzMessage = listing.irzMessage,
            createdAt = listing.createdAt,
            title = listing.title,
            purpose = listing.purpose,
            healthDocuments = listing.healthDocuments,
            weightKg = listing.weightKg,
        ).withJarmark(listing.jarmark)
    }
}

@Entity(
    tableName = "inquiries",
    foreignKeys = [
        ForeignKey(
            entity = ListingEntity::class,
            parentColumns = ["id"],
            childColumns = ["listingId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("listingId")],
)
data class InquiryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val listingId: Long,
    val buyer: String,
    val contact: String?,
    val message: String,
    val createdAt: LocalDateTime,
) {
    fun toDomain(): Inquiry = Inquiry(
        id = id,
        listingId = listingId,
        buyer = buyer,
        contact = contact,
        message = message,
        createdAt = createdAt,
    )

    companion object {
        fun fromDomain(inquiry: Inquiry): InquiryEntity = InquiryEntity(
            id = inquiry.id,
            listingId = inquiry.listingId,
            buyer = inquiry.buyer,
            contact = inquiry.contact,
            message = inquiry.message,
            createdAt = inquiry.createdAt,
        )
    }
}
