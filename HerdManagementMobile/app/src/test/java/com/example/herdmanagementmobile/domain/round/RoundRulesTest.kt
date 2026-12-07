package com.example.herdmanagementmobile.domain.round

import com.example.herdmanagementmobile.domain.model.Animal
import com.example.herdmanagementmobile.domain.model.AnimalEvent
import com.example.herdmanagementmobile.domain.model.EventType
import com.example.herdmanagementmobile.domain.model.IrzStatus
import com.example.herdmanagementmobile.domain.model.Treatment
import com.example.herdmanagementmobile.domain.model.Withdrawal
import com.example.herdmanagementmobile.ui.navigation.parseAnimalIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RoundRulesTest {

    private val today = LocalDate.of(2026, 11, 30)
    private val animal = Animal(id = 3, earTag = "PL005412381037", name = "Mućka")

    private fun event(id: Long, type: EventType, date: LocalDate, status: IrzStatus = IrzStatus.CONFIRMED) =
        AnimalEvent(id = id, animalId = 3, type = type, eventDate = date, irzStatus = status)

    @Test
    fun `nieznany kolczyk jest pomijany w akcjach`() {
        val entry = RoundRules.entryFor("PL007214965835", null, emptyList(), emptyList(), today)
        assertEquals(RoundStatus.UNKNOWN, entry.status)
        assertFalse(entry.actionable)
    }

    @Test
    fun `sztuka w stadzie bierze udzial w akcji`() {
        val entry = RoundRules.entryFor(
            animal.earTag, animal,
            listOf(event(1, EventType.ARRIVAL, today.minusYears(1))),
            emptyList(), today,
        )
        assertEquals(RoundStatus.IN_HERD, entry.status)
        assertTrue(entry.actionable)
        assertNull(entry.withdrawalUntil)
    }

    @Test
    fun `sztuka po ubyciu jest pominieta`() {
        val entry = RoundRules.entryFor(
            animal.earTag, animal,
            listOf(
                event(1, EventType.ARRIVAL, today.minusYears(1)),
                event(2, EventType.DEPARTURE, today.minusDays(3)),
            ),
            emptyList(), today,
        )
        assertEquals(RoundStatus.LEFT_HERD, entry.status)
        assertFalse(entry.actionable)
    }

    @Test
    fun `odrzucone ubycie nie wyprowadza sztuki ze stada`() {
        val entry = RoundRules.entryFor(
            animal.earTag, animal,
            listOf(
                event(1, EventType.ARRIVAL, today.minusYears(1)),
                event(2, EventType.DEPARTURE, today.minusDays(3), IrzStatus.REJECTED),
            ),
            emptyList(), today,
        )
        assertTrue(entry.actionable)
    }

    @Test
    fun `karencja jest widoczna na pozycji obchodu`() {
        val entry = RoundRules.entryFor(
            animal.earTag, animal, emptyList(),
            listOf(Treatment(animalId = 3, drug = "Synulox", treatmentDate = today, withdrawalUntil = today.plusDays(5))),
            today,
        )
        assertEquals(today.plusDays(5), entry.withdrawalUntil)
    }

    @Test
    fun `akcja obejmuje tylko sztuki ze stada w kolejnosci skanowania`() {
        val a = RoundEntry("A", Animal(id = 1, earTag = "A"), RoundStatus.IN_HERD)
        val b = RoundEntry("B", null, RoundStatus.UNKNOWN)
        val c = RoundEntry("C", Animal(id = 2, earTag = "C"), RoundStatus.IN_HERD)
        assertEquals(listOf(1L, 2L), RoundRules.actionableIds(listOf(a, b, c)))
    }

    @Test
    fun `karencja trwa takze w ostatnim dniu`() {
        assertTrue(Withdrawal.isActive(today, today))
        assertFalse(Withdrawal.isActive(today.minusDays(1), today))
        assertFalse(Withdrawal.isActive(null, today))
        val treatments = listOf(
            Treatment(animalId = 1, drug = "A", treatmentDate = today, withdrawalUntil = today.plusDays(2)),
            Treatment(animalId = 1, drug = "B", treatmentDate = today, withdrawalUntil = today.plusDays(9)),
            Treatment(animalId = 1, drug = "C", treatmentDate = today, withdrawalUntil = today.minusDays(1)),
        )
        assertEquals(today.plusDays(9), Withdrawal.activeUntil(treatments, today))
        assertNull(Withdrawal.activeUntil(treatments, today.plusDays(10)))
    }

    @Test
    fun `lista sztuk z trasy pomija smieci i duplikaty`() {
        assertEquals(listOf(4L, 7L), parseAnimalIds("4, 7,4,x,"))
        assertEquals(emptyList<Long>(), parseAnimalIds(null))
    }
}
