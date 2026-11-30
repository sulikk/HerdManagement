package com.example.herdmanagementmobile.data.remote.jarmark

import com.example.herdmanagementmobile.data.local.dao.AnimalDao
import com.example.herdmanagementmobile.data.local.dao.ListingDao
import com.example.herdmanagementmobile.data.local.entity.ListingEntity
import com.example.herdmanagementmobile.data.remote.dto.utcToLocal
import com.example.herdmanagementmobile.data.settings.FarmSettingsRepository
import com.example.herdmanagementmobile.domain.model.JarmarkPublication
import com.example.herdmanagementmobile.domain.model.JarmarkStatus
import com.example.herdmanagementmobile.domain.model.ListingStatus
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Publikuje ogłoszenia w jarmark.pl i usuwa je z portalu. Wywoływany przez SyncWorker,
 * dzięki czemu operacje wykonane bez zasięgu czekają w kolejce offline.
 *
 * Publikacja przebiega w krokach: szkic → kontrola (`integrity-check`) → publikacja.
 * Wynik każdego kroku jest zapisywany w bazie lokalnej przed kolejnym, więc ponowienie
 * po zerwanym połączeniu kontynuuje od miejsca przerwania:
 * - utworzony szkic nie jest tworzony drugi raz (identyfikator zapisany w Room, a po
 *   błędzie sieci szkic jest dodatkowo wyszukiwany po tytule),
 * - publikacja korzysta z klucza idempotencji zapisanego przed wysłaniem żądania.
 */
@Singleton
class JarmarkPublisher @Inject constructor(
    private val client: JarmarkClient,
    private val listingDao: ListingDao,
    private val animalDao: AnimalDao,
    private val farmSettings: FarmSettingsRepository,
) {
    /**
     * Publikuje ogłoszenie o identyfikatorze lokalnym [localId].
     *
     * @param retrying `true`, gdy poprzednia próba mogła przerwać się po utworzeniu szkicu.
     * @return `true`, gdy stan publikacji się zmienił i należy go przekazać do backendu.
     */
    suspend fun publish(localId: Long, retrying: Boolean): Boolean {
        var listing = listingDao.getById(localId) ?: return false
        val state = listing.jarmark
        if (state.status == JarmarkStatus.ACTIVE || state.status == JarmarkStatus.AWAITING_ENTITLEMENT) {
            return false
        }
        if (listing.status != ListingStatus.PUBLISHED) {
            save(listing, state.copy(status = JarmarkStatus.FAILED, message = "Najpierw opublikuj ogłoszenie w aplikacji."))
            return true
        }

        val input = inputFor(listing) ?: run {
            save(listing, state.copy(status = JarmarkStatus.FAILED, message = "Zwierzę zostało usunięte z ewidencji."))
            return true
        }
        val missing = JarmarkListingMapper.missingFields(input)
        if (missing.isNotEmpty()) {
            save(listing, state.copy(status = JarmarkStatus.NEEDS_CHANGES, message = "Uzupełnij: ${missing.joinToString(", ")}."))
            return true
        }
        val today = LocalDate.now()

        // Zapisany klucz oznacza, że żądanie publikacji mogło już dotrzeć do portalu.
        // Ponowienie tym samym kluczem zwraca wynik tamtej publikacji zamiast tworzyć nową.
        if (state.listingId != null && state.idempotencyKey != null) {
            return finishPublication(listing, state.listingId, state.idempotencyKey)
        }

        // 1. Szkic — utworzenie albo aktualizacja treści istniejącego szkicu.
        var remoteId = state.listingId?.takeIf { state.status != JarmarkStatus.REMOVED }
        if (remoteId == null && retrying) {
            remoteId = client.findDraftByTitle(input.title!!.trim())
        }
        val version = if (remoteId == null) {
            val (id, created) = client.createDraft { taxonomy -> JarmarkListingMapper.build(input, taxonomy, today) }
            remoteId = id
            created
        } else {
            val known = state.version ?: client.currentVersion(remoteId)
            if (known == null) {
                // Szkic zniknął z portalu — tworzony jest nowy.
                val (id, created) = client.createDraft { taxonomy -> JarmarkListingMapper.build(input, taxonomy, today) }
                remoteId = id
                created
            } else {
                patchWithFreshVersion(remoteId, known, input, today)
            }
        }
        listing = save(
            listing,
            JarmarkPublication(listingId = remoteId, version = version, status = JarmarkStatus.SENDING),
        )

        // 2. Kontrola ogłoszenia — publikacja jest możliwa wyłącznie po wyniku PASSED.
        val check = client.integrityCheck(remoteId)
        if (!check.passed) {
            val reasons = check.reasons.takeIf { it.isNotEmpty() }?.joinToString("; ") ?: check.outcome
            save(listing, listing.jarmark.copy(status = JarmarkStatus.NEEDS_CHANGES, message = "jarmark.pl prosi o poprawki: $reasons"))
            return true
        }

        // 3. Publikacja z kluczem idempotencji zapisanym przed wysłaniem żądania.
        val key = UUID.randomUUID().toString()
        listing = save(listing, listing.jarmark.copy(idempotencyKey = key))
        return finishPublication(listing, remoteId, key)
    }

    private suspend fun finishPublication(listing: ListingEntity, remoteId: String, key: String): Boolean {
        val result = client.publish(remoteId, key)
        save(
            listing,
            listing.jarmark.copy(
                status = result.status,
                publishedAt = result.publishedAt.utcToLocal(),
                expiresAt = result.expiresAt.utcToLocal(),
                idempotencyKey = null,
                message = when (result.status) {
                    JarmarkStatus.ACTIVE -> null
                    JarmarkStatus.AWAITING_ENTITLEMENT ->
                        "Ogłoszenie czeka na aktywację płatnej publikacji — skontaktuj się z operatorem jarmark.pl."
                    else -> "Stan publikacji: ${result.status}"
                },
            ),
        )
        return true
    }

    /**
     * Usuwa ogłoszenie z portalu (wycofanie, sprzedaż lub usunięcie w aplikacji). Portal nie
     * ma stanu „sprzedane”, dlatego sprzedaż również zdejmuje ogłoszenie.
     *
     * @return `true`, gdy zmienił się stan ogłoszenia lokalnego.
     */
    suspend fun remove(localId: Long?, remoteId: String, knownVersion: String?): Boolean {
        val listing = localId?.let { listingDao.getById(it) }
        val version = knownVersion ?: listing?.jarmarkVersion?.takeIf { listing.jarmarkListingId == remoteId }
        client.delete(remoteId, version)
        if (listing == null || listing.jarmarkListingId != remoteId) return false
        save(listing, JarmarkPublication(status = JarmarkStatus.REMOVED))
        return true
    }

    /**
     * Oznacza trwale nieudaną operację, aby rolnik zobaczył przyczynę na karcie ogłoszenia.
     * Klucz idempotencji jest usuwany — kolejna próba rolnika jest nową publikacją.
     */
    suspend fun markFailed(localId: Long, message: String) {
        val listing = listingDao.getById(localId) ?: return
        val state = listing.jarmark
        val status = when {
            state.status == JarmarkStatus.REMOVING -> JarmarkStatus.ACTIVE
            state.listingId != null && state.status == JarmarkStatus.SENDING -> JarmarkStatus.DRAFT
            else -> JarmarkStatus.FAILED
        }
        save(listing, state.copy(status = status, message = message, idempotencyKey = null))
    }

    private suspend fun patchWithFreshVersion(
        remoteId: String,
        known: String,
        input: JarmarkListingInput,
        today: LocalDate,
    ): String = try {
        client.patchDraft(remoteId, JarmarkListingMapper.buildPatch(input, known, today))
    } catch (e: JarmarkApiException) {
        // Wersja mogła się zmienić po stronie portalu — pobierana jest bieżąca i edycja ponawiana.
        if (e.httpCode !in setOf(409, 412)) throw e
        val fresh = client.currentVersion(remoteId) ?: throw e
        client.patchDraft(remoteId, JarmarkListingMapper.buildPatch(input, fresh, today))
    }

    private suspend fun inputFor(listing: ListingEntity): JarmarkListingInput? {
        val animal = animalDao.getById(listing.animalId)?.toDomain() ?: return null
        val settings = farmSettings.current()
        return JarmarkListingInput(
            title = listing.title,
            description = listing.description,
            priceZl = listing.price,
            earTag = animal.earTag,
            breed = animal.breed,
            sex = animal.sex,
            birthDate = animal.birthDate,
            purpose = listing.purpose,
            healthDocuments = listing.healthDocuments,
            weightKg = listing.weightKg,
            locationLabel = settings.locationLabel,
            contactRoute = settings.contactRoute,
        )
    }

    private suspend fun save(listing: ListingEntity, state: JarmarkPublication): ListingEntity {
        // Odczyt bieżącego wiersza chroni edycje treści wykonane w trakcie wysyłki.
        val current = listingDao.getById(listing.id) ?: listing
        val updated = current.withJarmark(state)
        listingDao.update(updated)
        return updated
    }
}
