package com.example.herdmanagementmobile.domain.round

import com.example.herdmanagementmobile.domain.model.Animal
import com.example.herdmanagementmobile.domain.model.AnimalEvent
import com.example.herdmanagementmobile.domain.model.Treatment
import com.example.herdmanagementmobile.domain.model.Withdrawal
import com.example.herdmanagementmobile.domain.stats.HerdStatistics
import java.time.LocalDate

enum class RoundStatus {
    /** Sztuka jest w stadzie — obejmują ją akcje grupowe. */
    IN_HERD,

    /** Sztuka jest w ewidencji, ale już ją rozliczono (ubycie, padnięcie). */
    LEFT_HERD,

    UNKNOWN,
}

/**
 * Pozycja listy obchodu: zeskanowany kolczyk wraz z tym, co o sztuce wie ewidencja.
 *
 * @property withdrawalUntil koniec trwającej karencji albo `null`.
 */
data class RoundEntry(
    val earTag: String,
    val animal: Animal?,
    val status: RoundStatus,
    val withdrawalUntil: LocalDate? = null,
) {
    val actionable: Boolean get() = status == RoundStatus.IN_HERD && animal != null
}

/** Wynik dopisania kolczyka do obchodu — steruje sygnałem i komunikatem. */
sealed interface RoundScanResult {
    data class Added(val entry: RoundEntry) : RoundScanResult

    /** Ten kolczyk jest już na liście (np. aparat odczytał go drugi raz). */
    data class Duplicate(val earTag: String) : RoundScanResult
}

object RoundRules {

    /** Klasyfikuje zeskanowany kolczyk na podstawie karty, zdarzeń i leczeń sztuki. */
    fun entryFor(
        earTag: String,
        animal: Animal?,
        events: List<AnimalEvent>,
        treatments: List<Treatment>,
        today: LocalDate,
    ): RoundEntry {
        if (animal == null) return RoundEntry(earTag, null, RoundStatus.UNKNOWN)
        val status = if (HerdStatistics.isInHerd(events)) RoundStatus.IN_HERD else RoundStatus.LEFT_HERD
        return RoundEntry(
            earTag = earTag,
            animal = animal,
            status = status,
            withdrawalUntil = Withdrawal.activeUntil(treatments, today),
        )
    }

    /** Identyfikatory sztuk, które obejmie akcja grupowa, w kolejności skanowania. */
    fun actionableIds(entries: List<RoundEntry>): List<Long> =
        entries.filter { it.actionable }.mapNotNull { it.animal?.id }
}
