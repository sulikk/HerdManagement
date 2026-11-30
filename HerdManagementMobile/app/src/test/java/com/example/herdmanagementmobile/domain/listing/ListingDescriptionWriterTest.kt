package com.example.herdmanagementmobile.domain.listing

import com.example.herdmanagementmobile.domain.model.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ListingDescriptionWriterTest {

    private val today = LocalDate.of(2026, 11, 25)

    private fun facts(
        sex: Sex = Sex.FEMALE,
        breed: String? = "HO",
        birthDate: LocalDate? = LocalDate.of(2025, 5, 12),
        mother: String? = null,
        origin: AnimalOrigin = AnimalOrigin.Unknown,
    ) = DescriptionFacts("PL005412381105", sex, breed, birthDate, mother, origin)

    @Test
    fun `jalowka urodzona w stadzie ma pelny opis`() {
        val text = ListingDescriptionWriter.write(
            facts(mother = "PL005412381013", origin = AnimalOrigin.BornHere),
            today,
        )
        assertEquals(
            "Sprzedam jałówkę rasy holsztyńsko-fryzyjskiej (HF) w wieku 18 miesięcy (ur. 12.05.2025).\n\n" +
                "Urodzona i odchowana w naszym gospodarstwie, po matce PL005412381013 z naszego stada.\n\n" +
                "Polecam na remont stada mlecznego.\n\n" +
                "Oznakowana kolczykiem PL005412381105, zarejestrowana w systemie IRZplus. Przy sprzedaży " +
                "wydajemy paszport bydła i zgłaszamy przemieszczenie.\n\n" +
                "Zapraszam do obejrzenia na miejscu po wcześniejszym kontakcie. Pomagamy przy załadunku, " +
                "transport do uzgodnienia.",
            text,
        )
    }

    @Test
    fun `byczek miesny kupiony podaje date przybycia i opas`() {
        val text = ListingDescriptionWriter.write(
            facts(
                sex = Sex.MALE,
                breed = "LM",
                birthDate = LocalDate.of(2026, 3, 1),
                origin = AnimalOrigin.Arrived(LocalDate.of(2026, 4, 10)),
            ),
            today,
        )
        assertTrue(text.startsWith("Sprzedam byczka rasy limousine w wieku 8 miesięcy (ur. 01.03.2026)."))
        assertTrue(text.contains("W naszym gospodarstwie od 10.04.2026."))
        assertTrue(text.contains("dalszego opasu"))
        assertTrue(text.contains("Oznakowany kolczykiem"))
    }

    @Test
    fun `krowa liczy wiek w latach`() {
        val text = ListingDescriptionWriter.write(
            facts(birthDate = LocalDate.of(2021, 2, 1)),
            today,
        )
        assertTrue(text.startsWith("Sprzedam krowę rasy holsztyńsko-fryzyjskiej (HF) w wieku 5 lat"))
    }

    @Test
    fun `cielę ma rodzaj nijaki`() {
        val text = ListingDescriptionWriter.write(
            facts(birthDate = LocalDate.of(2026, 9, 1), origin = AnimalOrigin.BornHere),
            today,
        )
        assertTrue(text.contains("Urodzone i odchowane"))
        assertTrue(text.contains("Oznakowane kolczykiem"))
    }

    @Test
    fun `brak rasy i daty nie psuje zdania`() {
        val text = ListingDescriptionWriter.write(facts(breed = null, birthDate = null), today)
        assertTrue(text.startsWith("Sprzedam krowę.\n\n"))
        assertFalse(text.contains("null"))
    }

    @Test
    fun `nieznany kod rasy jest przepisywany`() {
        val text = ListingDescriptionWriter.write(facts(breed = "XX", birthDate = null), today)
        assertTrue(text.startsWith("Sprzedam krowę rasy XX."))
    }

    @Test
    fun `wiek w dopelniaczu`() {
        assertEquals("kilku tygodni", ListingDescriptionWriter.ageGenitive(0))
        assertEquals("1 miesiąca", ListingDescriptionWriter.ageGenitive(1))
        assertEquals("23 miesięcy", ListingDescriptionWriter.ageGenitive(23))
        assertEquals("2 lat", ListingDescriptionWriter.ageGenitive(24))
    }
}
