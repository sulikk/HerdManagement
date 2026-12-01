package com.example.herdmanagementmobile.domain.reminders

import com.example.herdmanagementmobile.domain.model.Animal
import com.example.herdmanagementmobile.domain.model.ComplianceItem
import com.example.herdmanagementmobile.domain.model.EventType
import com.example.herdmanagementmobile.domain.model.IrzStatus
import com.example.herdmanagementmobile.domain.model.Treatment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ReminderPlannerTest {

    private val today = LocalDate.of(2026, 11, 30)

    private fun item(
        eventId: Long,
        eventDate: LocalDate,
        status: IrzStatus = IrzStatus.PENDING,
        name: String? = null,
    ) = ComplianceItem(
        eventId = eventId,
        animalId = eventId,
        earTag = "PL0054123810${eventId.toString().padStart(2, '0')}",
        animalName = name,
        type = EventType.BIRTH,
        eventDate = eventDate,
        irzStatus = status,
    )

    private fun plan(
        compliance: List<ComplianceItem> = emptyList(),
        treatments: List<Treatment> = emptyList(),
        animals: List<Animal> = emptyList(),
    ) = ReminderPlanner.plan(compliance, treatments, animals, today)

    @Test
    fun `przypomina o niewyslanych z bliskim terminem i po terminie`() {
        val result = plan(
            listOf(
                item(1, today.minusDays(6)), // termin jutro
                item(2, today.minusDays(9)), // po terminie
                item(3, today.minusDays(1)), // jeszcze 6 dni — bez przypomnienia
            ),
        )
        assertEquals(listOf(2L, 1L), result.deadlines.map { it.animalId })
    }

    @Test
    fun `wyslane czekajace na rejestr nie wymagaja dzialania`() {
        val result = plan(listOf(item(1, today.minusDays(6), IrzStatus.SUBMITTED)))
        assertTrue(result.isEmpty)
    }

    @Test
    fun `odrzucone przypomina zawsze i na poczatku listy`() {
        val result = plan(
            listOf(
                item(1, today.minusDays(9)),
                item(2, today, IrzStatus.REJECTED),
            ),
        )
        assertEquals(listOf(2L, 1L), result.deadlines.map { it.animalId })
        assertTrue(result.deadlines.first().line.endsWith("odrzucone przez rejestr"))
    }

    @Test
    fun `linia podaje rodzaj, sztuke i czas`() {
        val reminder = plan(listOf(item(5, today.minusDays(5), name = "Kropka"))).deadlines.single()
        assertEquals("Urodzenie · Kropka (…81005) — zostały 2 dni", reminder.line)
    }

    @Test
    fun `koniec karencji tylko w jej ostatnim dniu`() {
        val krasula = Animal(id = 7, earTag = "PL005412381013", name = "Krasula")
        val result = plan(
            treatments = listOf(
                Treatment(animalId = 7, drug = "Synulox", treatmentDate = today.minusDays(7), withdrawalUntil = today),
                Treatment(animalId = 7, drug = "Inny", treatmentDate = today.minusDays(3), withdrawalUntil = today),
                Treatment(animalId = 7, drug = "Jutro", treatmentDate = today, withdrawalUntil = today.plusDays(1)),
            ),
            animals = listOf(krasula),
        )
        // Dwa leki kończące się dziś dają jedno przypomnienie o sztuce.
        assertEquals(1, result.withdrawalEnds.size)
        assertEquals("Krasula (…81013)", result.withdrawalEnds.single().animalLabel)
    }

    @Test
    fun `etykieta bez imienia to kolczyk`() {
        assertEquals("PL005412381013", ReminderPlanner.label(null, "PL005412381013"))
        assertEquals("PL005412381013", ReminderPlanner.label(" ", "PL005412381013"))
    }
}
