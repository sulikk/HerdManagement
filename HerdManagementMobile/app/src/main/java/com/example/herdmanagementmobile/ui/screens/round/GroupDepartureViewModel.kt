package com.example.herdmanagementmobile.ui.screens.round

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.herdmanagementmobile.data.repository.AnimalRepository
import com.example.herdmanagementmobile.data.repository.EventRepository
import com.example.herdmanagementmobile.data.repository.TreatmentRepository
import com.example.herdmanagementmobile.domain.model.Animal
import com.example.herdmanagementmobile.domain.model.AnimalEvent
import com.example.herdmanagementmobile.domain.model.ComplianceItem
import com.example.herdmanagementmobile.domain.model.EventType
import com.example.herdmanagementmobile.domain.model.Treatment
import com.example.herdmanagementmobile.domain.model.Withdrawal
import com.example.herdmanagementmobile.domain.validation.EventConflicts
import com.example.herdmanagementmobile.domain.validation.HoldingNumber
import com.example.herdmanagementmobile.ui.navigation.Route
import com.example.herdmanagementmobile.ui.navigation.parseAnimalIds
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class DepartureCandidate(
    val animal: Animal,
    /** `false`, gdy sztuka już opuściła gospodarstwo — ubycia nie można zgłosić drugi raz. */
    val inHerd: Boolean,
    val treatments: List<Treatment>,
)

data class GroupDepartureState(
    val candidates: List<DepartureCandidate> = emptyList(),
    val eventDate: LocalDate = LocalDate.now(),
    val partnerHolding: String = "",
    val notes: String = "",
    val partnerError: String? = null,
    val dateError: String? = null,
    val isSaving: Boolean = false,
    val saveError: String? = null,
) {
    val departing: List<Animal> get() = candidates.filter { it.inHerd }.map { it.animal }
    val skipped: List<Animal> get() = candidates.filterNot { it.inHerd }.map { it.animal }

    /** Sztuki w karencji w dniu ubycia, z datą jej końca. */
    val inWithdrawal: List<Pair<Animal, LocalDate>>
        get() = candidates.filter { it.inHerd }.mapNotNull { c ->
            Withdrawal.activeUntil(c.treatments, eventDate)?.let { c.animal to it }
        }

    val deadline: LocalDate get() = eventDate.plusDays(ComplianceItem.REPORTING_DAYS)
}

/**
 * Ubycie grupy sztuk z obchodu do jednej siedziby stada — np. kilku byków sprzedanych
 * do jednego skupu. Dla każdej sztuki powstaje osobne zdarzenie (i osobne zgłoszenie
 * do IRZplus), a sztuki już rozliczone są pomijane.
 */
@HiltViewModel
class GroupDepartureViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val animals: AnimalRepository,
    private val events: EventRepository,
    private val treatments: TreatmentRepository,
) : ViewModel() {

    private val ids = parseAnimalIds(savedStateHandle.get<String>(Route.GroupDeparture.ARG_IDS))

    private val _state = MutableStateFlow(GroupDepartureState())
    val state: StateFlow<GroupDepartureState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val candidates = ids.mapNotNull { id ->
                val animal = animals.getById(id) ?: return@mapNotNull null
                val history: List<AnimalEvent> = events.forAnimal(id)
                DepartureCandidate(
                    animal = animal,
                    inHerd = EventConflicts.detect(EventType.DEPARTURE, history) == null,
                    treatments = treatments.forAnimal(id),
                )
            }
            _state.update { it.copy(candidates = candidates) }
        }
    }

    fun onDateChange(date: LocalDate) = _state.update { it.copy(eventDate = date, dateError = null) }
    fun onNotesChange(value: String) = _state.update { it.copy(notes = value) }
    fun onPartnerHoldingChange(value: String) =
        _state.update { it.copy(partnerHolding = value.uppercase(), partnerError = null) }

    fun validate(): Boolean {
        val s = _state.value
        if (s.departing.isEmpty()) return false
        if (s.eventDate.isAfter(LocalDate.now())) {
            _state.update { it.copy(dateError = "Data ubycia nie może być z przyszłości.") }
            return false
        }
        if (!HoldingNumber.isValidHolding(s.partnerHolding)) {
            _state.update { it.copy(partnerError = "Podaj numer siedziby, do której trafiają sztuki (PL + 9 cyfr).") }
            return false
        }
        return true
    }

    /** @param submitToIrz `true`, gdy hodowca potwierdził zgłoszenie do IRZplus. */
    fun save(submitToIrz: Boolean, onSuccess: (count: Int) -> Unit) {
        if (!validate()) return
        val s = _state.value
        viewModelScope.launch {
            _state.update { it.copy(isSaving = true, saveError = null) }
            try {
                s.departing.forEach { animal ->
                    events.add(
                        AnimalEvent(
                            animalId = animal.id,
                            type = EventType.DEPARTURE,
                            eventDate = s.eventDate,
                            notes = s.notes.ifBlank { null },
                            partnerHoldingNumber = s.partnerHolding,
                        ),
                        submitToIrz = submitToIrz,
                    )
                }
                onSuccess(s.departing.size)
            } catch (e: Exception) {
                _state.update { it.copy(isSaving = false, saveError = "Nie udało się zapisać ubycia.") }
            }
        }
    }
}
