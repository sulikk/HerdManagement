package com.example.herdmanagementmobile.ui.screens.round

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.herdmanagementmobile.data.repository.AnimalRepository
import com.example.herdmanagementmobile.data.repository.EventRepository
import com.example.herdmanagementmobile.data.repository.TreatmentRepository
import com.example.herdmanagementmobile.domain.round.RoundEntry
import com.example.herdmanagementmobile.domain.round.RoundRules
import com.example.herdmanagementmobile.domain.round.RoundScanResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import javax.inject.Inject

data class RoundState(
    val entries: List<RoundEntry> = emptyList(),
) {
    val actionableIds: List<Long> get() = RoundRules.actionableIds(entries.reversed())
    val inWithdrawal: Int get() = entries.count { it.actionable && it.withdrawalUntil != null }
    val skipped: Int get() = entries.count { !it.actionable }
}

/**
 * Obchód: hodowca skanuje kolejne kolczyki (aparatem albo NFC), a aplikacja zbiera je
 * w listę, na której wykona jedną akcję dla całej grupy — leczenie albo ubycie.
 *
 * Lista kolczyków jest zapisywana w [SavedStateHandle], więc obchód przetrwa wyjście
 * do formularza akcji grupowej i zamknięcie procesu w tle.
 */
@HiltViewModel
class RoundViewModel @Inject constructor(
    private val handle: SavedStateHandle,
    private val animals: AnimalRepository,
    private val events: EventRepository,
    private val treatments: TreatmentRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(RoundState())
    val state: StateFlow<RoundState> = _state.asStateFlow()

    /** Kolejne odczyty z aparatu przychodzą szybko — dopisywanie musi być sekwencyjne. */
    private val mutex = Mutex()

    init {
        val saved = handle.get<ArrayList<String>>(KEY_TAGS).orEmpty()
        if (saved.isNotEmpty()) viewModelScope.launch { rebuild(saved) }
    }

    /**
     * Dopisuje zeskanowany kolczyk na górę listy; kolczyk już obecny nie jest dublowany.
     * Pomijanie powtórzeń z kolejnych klatek aparatu należy do ekranu.
     */
    suspend fun onScanned(earTag: String): RoundScanResult = mutex.withLock {
        if (_state.value.entries.any { it.earTag == earTag }) {
            return RoundScanResult.Duplicate(earTag)
        }
        val entry = classify(earTag)
        _state.update { it.copy(entries = listOf(entry) + it.entries) }
        persist()
        RoundScanResult.Added(entry)
    }

    fun remove(earTag: String) {
        _state.update { s -> s.copy(entries = s.entries.filterNot { it.earTag == earTag }) }
        persist()
    }

    fun clear() {
        _state.update { RoundState() }
        persist()
    }

    /** Odświeża stan sztuk po akcji grupowej (np. po ubyciu sztuki są już poza stadem). */
    fun refresh() {
        val tags = _state.value.entries.map { it.earTag }.reversed()
        viewModelScope.launch { mutex.withLock { rebuild(tags) } }
    }

    private suspend fun rebuild(tagsInScanOrder: List<String>) {
        val entries = tagsInScanOrder.map { classify(it) }.reversed()
        _state.update { it.copy(entries = entries) }
    }

    private suspend fun classify(earTag: String): RoundEntry {
        val animal = animals.getByEarTag(earTag)
        return RoundRules.entryFor(
            earTag = earTag,
            animal = animal,
            events = animal?.let { events.forAnimal(it.id) }.orEmpty(),
            treatments = animal?.let { treatments.forAnimal(it.id) }.orEmpty(),
            today = LocalDate.now(),
        )
    }

    private fun persist() {
        handle[KEY_TAGS] = ArrayList(_state.value.entries.map { it.earTag }.reversed())
    }

    private companion object {
        const val KEY_TAGS = "round_tags"
    }
}
