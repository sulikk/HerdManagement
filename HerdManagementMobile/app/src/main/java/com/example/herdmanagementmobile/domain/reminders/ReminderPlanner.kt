package com.example.herdmanagementmobile.domain.reminders

import com.example.herdmanagementmobile.domain.model.Animal
import com.example.herdmanagementmobile.domain.model.ComplianceItem
import com.example.herdmanagementmobile.domain.model.DeadlineText
import com.example.herdmanagementmobile.domain.model.EventType
import com.example.herdmanagementmobile.domain.model.IrzStatus
import com.example.herdmanagementmobile.domain.model.Treatment
import com.example.herdmanagementmobile.domain.model.label
import java.time.LocalDate

/** Zgłoszenie do IRZplus, które wymaga działania hodowcy. */
data class DeadlineReminder(
    val animalId: Long,
    val animalLabel: String,
    val type: EventType,
    val daysLeft: Long,
    val rejected: Boolean,
) {
    /** Jedna linia powiadomienia, np. „Urodzenie · Kropka — zostały 2 dni”. */
    val line: String
        get() = "${type.label()} · $animalLabel — " +
            if (rejected) "odrzucone przez rejestr" else DeadlineText.timeLeft(daysLeft).lowercase()
}

/** Karencja, która kończy się dziś — od jutra mleko i mięso mogą wrócić do obrotu. */
data class WithdrawalEndReminder(
    val animalId: Long,
    val animalLabel: String,
    val drug: String,
)

data class Reminders(
    val deadlines: List<DeadlineReminder>,
    val withdrawalEnds: List<WithdrawalEndReminder>,
) {
    val isEmpty: Boolean get() = deadlines.isEmpty() && withdrawalEnds.isEmpty()
}

/**
 * Wybiera, o czym przypomnieć danego dnia: zgłoszenia niewysłane z terminem w ciągu
 * [ComplianceItem.URGENT_THRESHOLD] dni lub po terminie, zgłoszenia odrzucone oraz
 * karencje kończące się dziś. Zgłoszenia czekające na odpowiedź rejestru są pomijane.
 */
object ReminderPlanner {

    fun plan(
        compliance: List<ComplianceItem>,
        treatments: List<Treatment>,
        animals: List<Animal>,
        today: LocalDate,
    ): Reminders {
        val deadlines = compliance
            .filter { item ->
                when (item.irzStatus) {
                    IrzStatus.REJECTED -> true
                    IrzStatus.PENDING -> item.urgency(today) != ComplianceItem.Urgency.ON_TIME
                    else -> false
                }
            }
            .map { item ->
                DeadlineReminder(
                    animalId = item.animalId,
                    animalLabel = label(item.animalName, item.earTag),
                    type = item.type,
                    daysLeft = item.daysLeft(today),
                    rejected = item.irzStatus == IrzStatus.REJECTED,
                )
            }
            // Najpierw odrzucone i najbardziej spóźnione.
            .sortedWith(compareByDescending<DeadlineReminder> { it.rejected }.thenBy { it.daysLeft })

        val byId = animals.associateBy { it.id }
        val withdrawalEnds = treatments
            .filter { it.withdrawalUntil == today }
            .mapNotNull { treatment ->
                val animal = byId[treatment.animalId] ?: return@mapNotNull null
                WithdrawalEndReminder(animal.id, label(animal.name, animal.earTag), treatment.drug)
            }
            // Dwa leki kończące się tego samego dnia to jedno przypomnienie o sztuce.
            .distinctBy { it.animalId }

        return Reminders(deadlines, withdrawalEnds)
    }

    /** Imię z końcówką kolczyka („Kropka (…81105)”) albo sam kolczyk. */
    fun label(name: String?, earTag: String): String =
        name?.takeIf { it.isNotBlank() }?.let { "$it (…${earTag.takeLast(5)})" } ?: earTag
}

