package com.example.herdmanagementmobile.ui.screens.treatments

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.herdmanagementmobile.data.repository.AnimalRepository
import com.example.herdmanagementmobile.data.repository.TreatmentRepository
import com.example.herdmanagementmobile.domain.model.Animal
import com.example.herdmanagementmobile.domain.model.Treatment
import com.example.herdmanagementmobile.ui.navigation.Route
import com.example.herdmanagementmobile.ui.navigation.parseAnimalIds
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

data class TreatmentFormState(
    val drug: String = "",
    val dose: String = "",
    val vet: String = "",
    val treatmentDate: LocalDate = LocalDate.now(),
    val withdrawalUntil: LocalDate? = null,
    val notes: String = "",
    val isSaving: Boolean = false,
    val drugError: String? = null,
    val dateError: String? = null,
    val withdrawalError: String? = null,
    val saveError: String? = null,
) {
    /** Czas trwania karencji w dniach, liczony od dnia zabiegu. */
    val withdrawalDays: Long?
        get() = withdrawalUntil?.let { ChronoUnit.DAYS.between(treatmentDate, it) }
}

/**
 * Formularz leczenia jednej sztuki albo — z obchodu — całej grupy (np. szczepienie).
 * W trybie grupowym ten sam wpis trafia do dokumentacji leczenia każdej sztuki.
 */
@HiltViewModel
class TreatmentFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val treatmentRepository: TreatmentRepository,
    animalRepository: AnimalRepository,
) : ViewModel() {

    /** Tryb grupowy: trasa obchodu przekazuje listę identyfikatorów zamiast jednego. */
    val isGroup: Boolean = savedStateHandle.contains(Route.GroupTreatment.ARG_IDS)

    private val animalIds: List<Long> = if (isGroup) {
        parseAnimalIds(savedStateHandle.get<String>(Route.GroupTreatment.ARG_IDS))
    } else {
        listOfNotNull(savedStateHandle.get<Long>(Route.TreatmentForm.ARG_ANIMAL)?.takeIf { it > 0 })
    }

    private val _state = MutableStateFlow(TreatmentFormState())
    val state: StateFlow<TreatmentFormState> = _state.asStateFlow()

    private val _members = MutableStateFlow<List<Animal>>(emptyList())

    val members: StateFlow<List<Animal>> = _members.asStateFlow()

    init {
        if (isGroup) {
            viewModelScope.launch {
                _members.value = animalIds.mapNotNull { animalRepository.getById(it) }
            }
        }
    }

    fun onDrugChange(value: String) = _state.update { it.copy(drug = value, drugError = null) }
    fun onDoseChange(value: String) = _state.update { it.copy(dose = value) }
    fun onVetChange(value: String) = _state.update { it.copy(vet = value) }
    fun onDateChange(value: LocalDate) =
        _state.update { it.copy(treatmentDate = value, dateError = null, withdrawalError = null) }
    fun onWithdrawalChange(value: LocalDate?) =
        _state.update { it.copy(withdrawalUntil = value, withdrawalError = null) }
    fun onNotesChange(value: String) = _state.update { it.copy(notes = value) }

    /** Zapisuje leczenie; [onSuccess] dostaje liczbę sztuk, dla których je zapisano. */
    fun save(onSuccess: (count: Int) -> Unit) {
        if (animalIds.isEmpty()) return
        val s = _state.value
        if (s.drug.isBlank()) {
            _state.update { it.copy(drugError = "Podaj nazwę leku") }
            return
        }
        if (s.treatmentDate.isAfter(LocalDate.now())) {
            _state.update { it.copy(dateError = "Data zabiegu nie może być z przyszłości.") }
            return
        }
        // Karencja liczona jest od dnia zabiegu.
        if (s.withdrawalUntil != null && s.withdrawalUntil.isBefore(s.treatmentDate)) {
            _state.update {
                it.copy(withdrawalError = "Karencja nie może kończyć się przed dniem zabiegu.")
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isSaving = true, saveError = null) }
            try {
                val count = treatmentRepository.addForGroup(
                    animalIds,
                    Treatment(
                        animalId = animalIds.first(),
                        drug = s.drug.trim(),
                        dose = s.dose.ifBlank { null },
                        vet = s.vet.ifBlank { null },
                        treatmentDate = s.treatmentDate,
                        withdrawalUntil = s.withdrawalUntil,
                        notes = s.notes.ifBlank { null },
                    ),
                )
                onSuccess(count)
            } catch (e: Exception) {
                _state.update { it.copy(saveError = e.message ?: "Błąd zapisu", isSaving = false) }
            }
        }
    }
}
