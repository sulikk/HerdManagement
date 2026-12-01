package com.example.herdmanagementmobile.domain.model

import java.time.LocalDate
import java.time.LocalDateTime

enum class EventType { BIRTH, ARRIVAL, DEPARTURE, DEATH }

enum class IrzStatus { PENDING, SUBMITTED, CONFIRMED, REJECTED }

data class AnimalEvent(
    val id: Long = 0L,
    val animalId: Long,
    val type: EventType,
    val eventDate: LocalDate,
    val notes: String? = null,
    /** Numer siedziby stada kontrahenta: pochodzenia (przybycie) lub przeznaczenia (ubycie). */
    val partnerHoldingNumber: String? = null,
    val irzStatus: IrzStatus = IrzStatus.PENDING,
    val irzSubmittedAt: LocalDateTime? = null,
    val irzMessage: String? = null,
    val irzDocumentNumber: String? = null,
)

/** Zdarzenia opisujące faktyczny stan stada — bez zgłoszeń odrzuconych przez IRZplus. */
fun List<AnimalEvent>.withoutRejected(): List<AnimalEvent> =
    filter { it.irzStatus != IrzStatus.REJECTED }

/** Usunąć można tylko zdarzenie, którego rejestr nie przyjął (niezgłoszone albo odrzucone). */
val IrzStatus.allowsRemoval: Boolean
    get() = this == IrzStatus.PENDING || this == IrzStatus.REJECTED
