package com.example.herdmanagementmobile.ui.screens.listings

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.herdmanagementmobile.data.repository.ListingRepository
import com.example.herdmanagementmobile.domain.model.Listing
import com.example.herdmanagementmobile.ui.navigation.Route
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ListingFormState(
    val earTag: String = "",
    val animalName: String? = null,
    val breed: String? = null,
    val price: String = "",
    val description: String = "",
    val title: String = "",
    val purpose: String = "",
    val healthDocuments: String = DEFAULT_HEALTH_DOCUMENTS,
    val weight: String = "",
    /** Ogłoszenie jest już wystawione w jarmark.pl — edycja nie zmienia go w portalu. */
    val liveOnJarmark: Boolean = false,
    val priceError: String? = null,
    val weightError: String? = null,
    val editing: Boolean = false,
    val saving: Boolean = false,
    val blockedByExisting: Boolean = false,
    val error: String? = null,
)

/** Kierunki użytkowania proponowane w formularzu (wartość cechy `purpose` w jarmark.pl). */
val PURPOSE_OPTIONS = listOf("mleczne", "mięsne", "kombinowane", "hodowlane")

const val DEFAULT_HEALTH_DOCUMENTS = "paszport bydła, świadectwo zdrowia na żądanie"

@HiltViewModel
class ListingFormViewModel @Inject constructor(
    private val repository: ListingRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val animalId: Long = checkNotNull(savedStateHandle[Route.ListingForm.ARG_ANIMAL])
    private val listingId: Long? = savedStateHandle.get<Long>(Route.ListingForm.ARG_LISTING)
        ?.takeIf { it > 0 }

    private val _state = MutableStateFlow(ListingFormState(editing = listingId != null))
    val state: StateFlow<ListingFormState> = _state.asStateFlow()

    init {
        viewModelScope.launch { prefill() }
    }

    /** Wypełnia formularz danymi karty zwierzęcia z bazy lokalnej (wymaganie F13). */
    private suspend fun prefill() {
        val draft = repository.draftFor(animalId)
        if (draft == null) {
            _state.update { it.copy(error = "Nie znaleziono zwierzęcia.") }
            return
        }

        val existing = listingId?.let { repository.activeListingFor(animalId) }
        _state.update {
            it.copy(
                earTag = draft.earTag,
                animalName = draft.name,
                breed = draft.breed,
                description = existing?.description ?: draft.suggestedDescription,
                price = existing?.price?.let(::formatPlainPrice).orEmpty(),
                title = existing?.title ?: draft.suggestedTitle.orEmpty(),
                purpose = existing?.purpose ?: draft.suggestedPurpose.orEmpty(),
                healthDocuments = existing?.healthDocuments ?: DEFAULT_HEALTH_DOCUMENTS,
                weight = existing?.weightKg?.let(::formatPlainPrice).orEmpty(),
                liveOnJarmark = existing?.jarmark?.isLive == true,
                // Zwierzę może mieć tylko jedno aktywne ogłoszenie.
                blockedByExisting = listingId == null && draft.existingListingId != null,
            )
        }
    }

    fun onPriceChange(value: String) =
        _state.update { it.copy(price = value, priceError = null) }

    fun onDescriptionChange(value: String) = _state.update { it.copy(description = value) }

    fun onTitleChange(value: String) = _state.update { it.copy(title = value) }

    fun onPurposeChange(value: String) = _state.update { it.copy(purpose = value) }

    fun onHealthDocumentsChange(value: String) = _state.update { it.copy(healthDocuments = value) }

    fun onWeightChange(value: String) = _state.update { it.copy(weight = value, weightError = null) }

    fun dismissError() = _state.update { it.copy(error = null) }

    /** Zapisuje ogłoszenie jako szkic; publikacja wymaga odrębnej decyzji (wymaganie F12). */
    fun save(onSaved: (Long) -> Unit) {
        val current = _state.value
        val price = current.price.replace(',', '.').trim().toDoubleOrNull()
        if (price == null || price <= 0) {
            _state.update { it.copy(priceError = "Podaj cenę większą od zera.") }
            return
        }
        val weightText = current.weight.replace(',', '.').trim()
        val weight = weightText.toDoubleOrNull()
        if (weightText.isNotEmpty() && (weight == null || weight <= 0)) {
            _state.update { it.copy(weightError = "Podaj masę w kilogramach albo zostaw puste.") }
            return
        }

        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            runCatching {
                if (listingId != null) {
                    val existing = repository.activeListingFor(animalId)
                        ?: error("Ogłoszenie zniknęło z bazy.")
                    repository.update(current.applyTo(existing, price, weight))
                    listingId
                } else {
                    repository.create(current.applyTo(Listing(animalId = animalId, price = price), price, weight))
                }
            }.onSuccess { id ->
                _state.update { it.copy(saving = false) }
                onSaved(id)
            }.onFailure { error ->
                _state.update {
                    it.copy(saving = false, error = error.message ?: "Nie udało się zapisać ogłoszenia.")
                }
            }
        }
    }

    private fun ListingFormState.applyTo(listing: Listing, price: Double, weight: Double?): Listing =
        listing.copy(
            price = price,
            description = description.ifBlank { null },
            title = title.trim().ifBlank { null },
            purpose = purpose.trim().ifBlank { null },
            healthDocuments = healthDocuments.trim().ifBlank { null },
            weightKg = weight,
        )

    private fun formatPlainPrice(value: Double): String =
        if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
}
