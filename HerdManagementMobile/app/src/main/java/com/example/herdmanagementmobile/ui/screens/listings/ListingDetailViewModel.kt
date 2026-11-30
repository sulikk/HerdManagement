package com.example.herdmanagementmobile.ui.screens.listings

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkAccount
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkAuthManager
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkListingInput
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkListingMapper
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkLoginState
import com.example.herdmanagementmobile.data.settings.FarmSettingsRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.herdmanagementmobile.data.repository.AnimalRepository
import com.example.herdmanagementmobile.data.repository.ListingRepository
import com.example.herdmanagementmobile.domain.model.Animal
import com.example.herdmanagementmobile.domain.model.Listing
import com.example.herdmanagementmobile.ui.navigation.Route
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Ogłoszenie wraz z danymi zwierzęcia, którego dotyczy. */
data class ListingDetail(
    val listing: Listing,
    val animal: Animal?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ListingDetailViewModel @Inject constructor(
    private val repository: ListingRepository,
    animalRepository: AnimalRepository,
    farmSettings: FarmSettingsRepository,
    private val jarmarkAuth: JarmarkAuthManager,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val listingId: Long = checkNotNull(savedStateHandle[Route.ListingDetail.ARG])

    val detail: StateFlow<ListingDetail?> = repository.observeById(listingId)
        .flatMapLatest { listing ->
            if (listing == null) {
                flowOf(null)
            } else {
                animalRepository.observeById(listing.animalId)
                    .combine(flowOf(listing)) { animal, current -> ListingDetail(current, animal) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)


    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val jarmarkConfigured: Boolean get() = jarmarkAuth.isConfigured

    val jarmarkAccount: StateFlow<JarmarkAccount?> = jarmarkAuth.account
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val jarmarkLogin: StateFlow<JarmarkLoginState> = jarmarkAuth.loginState

    /**
     * Dane brakujące do wystawienia w jarmark.pl. Lista jest wyliczana na bieżąco, aby
     * rolnik wiedział, co uzupełnić, zanim spróbuje wysłać ogłoszenie.
     */
    val jarmarkMissing: StateFlow<List<String>> = detail
        .combine(farmSettings.settings) { current, settings ->
            val animal = current?.animal ?: return@combine emptyList()
            val listing = current.listing
            JarmarkListingMapper.missingFields(
                JarmarkListingInput(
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
                ),
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun dismissMessage() = _message.update { null }

    /**
     * Publikuje ogłoszenie po potwierdzeniu w oknie dialogowym (wymaganie F12). Publikacja
     * to wystawienie w jarmark.pl — poprzedzone ponownym sprawdzeniem danych w IRZplus.
     * Tylko w wersji bez skonfigurowanego portalu ogłoszenie pozostaje w aplikacji.
     */
    fun publish() = viewModelScope.launch {
        repository.publish(listingId, onJarmark = jarmarkConfigured)
        _message.update {
            if (jarmarkConfigured) "Sprawdzanie w IRZplus i wystawianie w jarmark.pl…"
            else "Ogłoszenie wysłane do publikacji."
        }
    }

    fun publishOnJarmark() = viewModelScope.launch {
        repository.publishOnJarmark(listingId)
        _message.update { "Wysyłanie ogłoszenia do jarmark.pl…" }
    }

    suspend fun beginJarmarkLogin(): Uri = jarmarkAuth.beginLogin()

    fun acknowledgeJarmarkLogin() = jarmarkAuth.acknowledgeLoginState()

    fun withdraw() = viewModelScope.launch {
        repository.withdraw(listingId)
        _message.update { "Ogłoszenie wycofane." }
    }

    fun markSold() = viewModelScope.launch {
        repository.markSold(listingId)
        _message.update {
            "Oznaczono jako sprzedane. Pamiętaj o zgłoszeniu ubycia do IRZplus w ciągu 7 dni."
        }
    }

    /** Zleca weryfikację danych w rejestrze IRZplus (wymaganie F14); wynik jest pobierany synchronizacją. */
    fun verify() = viewModelScope.launch {
        repository.requestVerification(listingId)
        _message.update { "Wysłano do sprawdzenia w IRZplus. Odznaka pojawi się po odpowiedzi rejestru." }
    }

    fun delete(onDeleted: () -> Unit) = viewModelScope.launch {
        repository.delete(listingId)
        onDeleted()
    }
}
