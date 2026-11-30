package com.example.herdmanagementmobile.data.repository

import com.example.herdmanagementmobile.data.local.dao.AnimalDao
import com.example.herdmanagementmobile.data.local.dao.EventDao
import com.example.herdmanagementmobile.domain.listing.AnimalOrigin
import com.example.herdmanagementmobile.domain.listing.DescriptionFacts
import com.example.herdmanagementmobile.domain.listing.ListingDescriptionWriter
import com.example.herdmanagementmobile.domain.model.EventType
import kotlinx.coroutines.flow.first
import com.example.herdmanagementmobile.data.local.dao.InquiryDao
import com.example.herdmanagementmobile.data.local.dao.SyncDao
import com.example.herdmanagementmobile.data.local.dao.ListingDao
import com.example.herdmanagementmobile.data.local.entity.InquiryEntity
import com.example.herdmanagementmobile.data.local.entity.ListingEntity
import com.example.herdmanagementmobile.data.local.relation.ListingWithAnimal
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkListingMapper
import com.example.herdmanagementmobile.data.sync.SyncManager
import com.example.herdmanagementmobile.domain.model.Inquiry
import com.example.herdmanagementmobile.domain.model.JarmarkStatus
import com.example.herdmanagementmobile.domain.model.Listing
import com.example.herdmanagementmobile.domain.model.ListingDraft
import com.example.herdmanagementmobile.domain.model.ListingStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repozytorium ogłoszeń sprzedażowych w modelu offline-first.
 *
 * Zmiany są zapisywane w bazie lokalnej i kolejkowane do synchronizacji. Wynik
 * weryfikacji IRZplus oraz zapytania kupujących są pobierane synchronizacją.
 */
@Singleton
class ListingRepository @Inject constructor(
    private val listingDao: ListingDao,
    private val inquiryDao: InquiryDao,
    private val syncDao: SyncDao,
    private val animalDao: AnimalDao,
    private val eventDao: EventDao,
    private val syncManager: SyncManager,
) {
    fun observeAll(): Flow<List<ListingWithAnimal>> = listingDao.observeWithAnimal()

    fun observeById(id: Long): Flow<Listing?> =
        listingDao.observeById(id).map { it?.toDomain() }

    fun observeInquiries(listingId: Long): Flow<List<Inquiry>> =
        inquiryDao.observeForListing(listingId).map { list -> list.map(InquiryEntity::toDomain) }

    fun observeInquiryCount(): Flow<Int> = inquiryDao.observeCount()

    /** Zwraca dane z lokalnej karty zwierzęcia do wstępnego wypełnienia formularza (wymaganie F13). */
    suspend fun draftFor(animalId: Long): ListingDraft? {
        val animal = animalDao.getById(animalId) ?: return null
        val existing = listingDao.getActiveForAnimal(animalId)
        return ListingDraft(
            animalId = animal.id,
            earTag = animal.earTag,
            name = animal.name,
            breed = animal.breed,
            suggestedDescription = ListingDescriptionWriter.write(
                DescriptionFacts(
                    earTag = animal.earTag,
                    sex = animal.sex,
                    breed = animal.breed,
                    birthDate = animal.birthDate,
                    motherEarTag = animal.motherEarTag,
                    origin = originOf(animalId),
                ),
                LocalDate.now(),
            ),
            existingListingId = existing?.id,
            suggestedTitle = JarmarkListingMapper.suggestTitle(
                animal.sex, animal.breed, animal.birthDate, LocalDate.now(),
            ),
            suggestedPurpose = JarmarkListingMapper.suggestPurpose(animal.breed),
        )
    }

    suspend fun activeListingFor(animalId: Long): Listing? =
        listingDao.getActiveForAnimal(animalId)?.toDomain()

    suspend fun create(listing: Listing): Long {
        val id = listingDao.insert(ListingEntity.fromDomain(listing).copy(id = 0L))
        syncManager.enqueueListingCreate(listing.copy(id = id))
        return id
    }

    suspend fun update(listing: Listing) {
        // Zmiana treści unieważnia odznakę weryfikacji, zgodnie z logiką backendu.
        val edited = listing.copy(irzVerified = false, irzVerifiedAt = null, irzMessage = null)
        // Stan publikacji w jarmark.pl jest brany z bazy — mógł zmienić się w tle podczas edycji.
        val jarmark = listingDao.getById(listing.id)?.jarmark ?: edited.jarmark
        listingDao.update(ListingEntity.fromDomain(edited).withJarmark(jarmark))
        syncManager.enqueueListingUpdate(edited)
    }

    /**
     * Publikuje ogłoszenie; wywoływane wyłącznie po potwierdzeniu użytkownika (wymaganie F12).
     *
     * Publikacja oznacza wystawienie w jarmark.pl ([onJarmark]), ale do portalu ogłoszenie
     * trafia dopiero wtedy, gdy backend ponownie potwierdzi dane w IRZplus — wysyłkę do
     * portalu kolejkuje [com.example.herdmanagementmobile.data.sync.SyncWorker] po udanej
     * publikacji. Do tego czasu ogłoszenie ma w portalu stan „wysyłanie”.
     */
    suspend fun publish(id: Long, onJarmark: Boolean) {
        val current = listingDao.getById(id) ?: return
        val jarmark = if (onJarmark) {
            current.jarmark.copy(status = JarmarkStatus.SENDING, message = null)
        } else {
            current.jarmark
        }
        listingDao.update(
            current.copy(
                status = ListingStatus.PUBLISHED,
                publishedAt = current.publishedAt ?: LocalDateTime.now(),
            ).withJarmark(jarmark),
        )
        syncManager.enqueueListingPublish(id)
    }

    /**
     * Wystawia opublikowane ogłoszenie w jarmark.pl. Wysyłka odbywa się w tle przez kolejkę
     * offline; do tego czasu ogłoszenie ma stan „wysyłanie”.
     */
    suspend fun publishOnJarmark(id: Long) {
        val current = listingDao.getById(id) ?: return
        listingDao.update(
            current.withJarmark(current.jarmark.copy(status = JarmarkStatus.SENDING, message = null)),
        )
        syncManager.enqueueJarmarkPublish(id)
    }

    suspend fun withdraw(id: Long) {
        removeFromJarmark(id)
        changeStatus(id, ListingStatus.WITHDRAWN) { syncManager.enqueueListingWithdraw(id) }
    }

    /** Oznacza sprzedaż; jarmark.pl nie ma stanu „sprzedane”, więc ogłoszenie jest tam usuwane. */
    suspend fun markSold(id: Long) {
        removeFromJarmark(id)
        changeStatus(id, ListingStatus.SOLD) { syncManager.enqueueListingSold(id) }
    }

    /** Kolejkuje usunięcie ogłoszenia z jarmark.pl, jeżeli zostało tam wystawione. */
    private suspend fun removeFromJarmark(id: Long) {
        val current = listingDao.getById(id) ?: return
        val state = current.jarmark
        val remoteId = state.listingId?.takeIf { state.existsRemotely } ?: return
        listingDao.update(current.withJarmark(state.copy(status = JarmarkStatus.REMOVING, message = null)))
        syncManager.enqueueJarmarkRemove(id, remoteId, state.version)
    }

    /** Zleca weryfikację ogłoszenia w rejestrze IRZplus (wymaganie F14). */
    suspend fun requestVerification(id: Long) {
        syncManager.enqueueListingVerify(id)
    }

    /**
     * Usuwa ogłoszenie lokalnie (wraz z zapytaniami) i kolejkuje usunięcie na serwerze.
     * Mapowania zapytań są usuwane jawnie (zob. [SyncDao.deleteInquiryMappingsForListing]).
     */
    suspend fun delete(id: Long) {
        // Identyfikator w portalu trafia do wpisu kolejki, bo wiersz zaraz zniknie z bazy.
        listingDao.getById(id)?.jarmark?.takeIf { it.existsRemotely }?.let { state ->
            syncManager.enqueueJarmarkRemove(null, state.listingId!!, state.version)
        }
        syncDao.deleteInquiryMappingsForListing(id)
        listingDao.deleteById(id)
        syncManager.enqueueListingDelete(id)
    }

    private suspend fun changeStatus(
        id: Long,
        status: ListingStatus,
        enqueue: suspend () -> Unit,
    ) {
        val current = listingDao.getById(id) ?: return
        listingDao.update(
            current.copy(
                status = status,
                publishedAt = current.publishedAt
                    ?: LocalDateTime.now().takeIf { status == ListingStatus.PUBLISHED },
            ),
        )
        enqueue()
    }

    /** Pochodzenie sztuki z jej zdarzeń: ostatnie urodzenie albo przybycie do gospodarstwa. */
    private suspend fun originOf(animalId: Long): AnimalOrigin {
        // Zdarzenia są posortowane od najnowszego — liczy się ostatnie wejście do stada.
        val entry = eventDao.observeForAnimal(animalId).first()
            .firstOrNull { it.type == EventType.BIRTH || it.type == EventType.ARRIVAL }
        return when (entry?.type) {
            EventType.BIRTH -> AnimalOrigin.BornHere
            EventType.ARRIVAL -> AnimalOrigin.Arrived(entry.eventDate)
            else -> AnimalOrigin.Unknown
        }
    }
}
