package com.example.herdmanagementmobile.domain.listing

import com.example.herdmanagementmobile.domain.model.Sex
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter

/** Pochodzenie sztuki w stadzie, ustalane na podstawie zdarzeń z karty zwierzęcia. */
sealed interface AnimalOrigin {
    /** Urodzona w gospodarstwie (zdarzenie urodzenia). */
    data object BornHere : AnimalOrigin

    /** Kupiona — w gospodarstwie od dnia przybycia. */
    data class Arrived(val date: LocalDate) : AnimalOrigin

    data object Unknown : AnimalOrigin
}

/** Fakty z ewidencji, z których powstaje propozycja opisu ogłoszenia. */
data class DescriptionFacts(
    val earTag: String,
    val sex: Sex,
    val breed: String?,
    val birthDate: LocalDate?,
    val motherEarTag: String?,
    val origin: AnimalOrigin,
)

/**
 * Pisze propozycję opisu ogłoszenia w stylu typowym dla ogłoszeń rolniczych.
 *
 * Opis zawiera wyłącznie fakty z ewidencji (rasa, wiek, pochodzenie, kolczyk) oraz
 * neutralne formuły handlowe. Nie przypisuje zwierzęciu cech, których aplikacja nie
 * zna (stan zdrowia, charakter, wydajność) — rolnik dopisuje je sam w formularzu.
 */
object ListingDescriptionWriter {

    private val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    /** Nazwy ras w dopełniaczu („rasy …”) dla kodów stosowanych w ewidencji. */
    private val BREED_GENITIVE = mapOf(
        "HO" to "holsztyńsko-fryzyjskiej (HF)",
        "HF" to "holsztyńsko-fryzyjskiej (HF)",
        "RW" to "holsztyńsko-fryzyjskiej czerwono-białej (RW)",
        "JE" to "jersey",
        "SM" to "simentalskiej",
        "MO" to "montbéliarde",
        "PC" to "polskiej czerwonej",
        "LM" to "limousine",
        "CH" to "charolaise",
        "AA" to "aberdeen angus",
        "HH" to "hereford",
        "BB" to "belgijskiej biało-błękitnej",
    )

    private val DAIRY = setOf("HO", "HF", "RW", "JE", "PC")
    private val BEEF = setOf("LM", "CH", "AA", "HH", "BB", "MM")
    private val DUAL = setOf("SM", "MO")

    /** Rodzaj gramatyczny rzeczownika, od którego zależą końcówki („urodzona”, „urodzony”). */
    private enum class Gender { FEMININE, MASCULINE, NEUTER }

    private data class Noun(val accusative: String, val gender: Gender, val kind: Kind)

    private enum class Kind { CALF, HEIFER, COW, BULL_CALF, BULL, OTHER }

    fun write(facts: DescriptionFacts, today: LocalDate): String {
        val months = facts.birthDate?.let { Period.between(it, today).toTotalMonths().coerceAtLeast(0) }
        val noun = nounFor(facts.sex, months)
        val code = facts.breed?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }

        val paragraphs = listOfNotNull(
            introduction(noun, code, facts.breed, months, facts.birthDate),
            origin(noun, facts),
            purpose(noun, code),
            "Oznakowan${ending(noun.gender)} kolczykiem ${facts.earTag}, zarejestrowan${ending(noun.gender)} " +
                "w systemie IRZplus. Przy sprzedaży wydajemy paszport bydła i zgłaszamy przemieszczenie.",
            "Zapraszam do obejrzenia na miejscu po wcześniejszym kontakcie. Pomagamy przy " +
                "załadunku, transport do uzgodnienia.",
        )
        return paragraphs.joinToString("\n\n")
    }

    private fun introduction(
        noun: Noun,
        code: String?,
        rawBreed: String?,
        months: Long?,
        birthDate: LocalDate?,
    ): String = buildString {
        append("Sprzedam ").append(noun.accusative)
        when {
            code == "MM" -> append(" (mieszaniec mięsny)")
            code != null -> append(" rasy ").append(BREED_GENITIVE[code] ?: rawBreed!!.trim())
        }
        months?.let { append(" w wieku ").append(ageGenitive(it)) }
        birthDate?.let { append(" (ur. ").append(it.format(dateFormat)).append(")") }
        append(".")
    }

    private fun origin(noun: Noun, facts: DescriptionFacts): String? {
        val end = ending(noun.gender)
        return when (val origin = facts.origin) {
            AnimalOrigin.BornHere -> buildString {
                append("Urodzon").append(end).append(" i odchowan").append(end)
                append(" w naszym gospodarstwie")
                facts.motherEarTag?.takeIf { it.isNotBlank() }?.let {
                    append(", po matce ").append(it).append(" z naszego stada")
                }
                append(".")
            }

            is AnimalOrigin.Arrived -> "W naszym gospodarstwie od ${origin.date.format(dateFormat)}."
            AnimalOrigin.Unknown -> null
        }
    }

    private fun purpose(noun: Noun, code: String?): String? = when {
        code in BEEF -> when (noun.kind) {
            Kind.BULL_CALF -> "Typ mięsny — dobry materiał do dalszego opasu."
            Kind.CALF -> "Typ mięsny — do dalszego chowu lub opasu."
            Kind.BULL -> "Typ mięsny — do opasu lub jako buhaj do krycia."
            Kind.HEIFER, Kind.COW -> "Typ mięsny — do chowu mamek lub dalszej hodowli."
            Kind.OTHER -> "Typ mięsny."
        }

        code in DAIRY -> when (noun.kind) {
            Kind.CALF, Kind.HEIFER -> "Polecam na remont stada mlecznego."
            Kind.COW -> "Krowa z hodowli mlecznej, do dalszego użytkowania."
            Kind.BULL_CALF, Kind.BULL -> "Rasa mleczna — sztuka przeznaczona do opasu."
            Kind.OTHER -> null
        }

        code in DUAL -> "Rasa o użytkowaniu mięsno-mlecznym — sprawdzi się zarówno w hodowli, " +
            "jak i w opasie."

        else -> null
    }

    private fun nounFor(sex: Sex, months: Long?): Noun = when {
        sex == Sex.MALE && months != null && months < 12 -> Noun("byczka", Gender.MASCULINE, Kind.BULL_CALF)
        sex == Sex.MALE -> Noun("byka", Gender.MASCULINE, Kind.BULL)
        sex == Sex.FEMALE && months != null && months < 6 -> Noun("cielę (jałóweczkę)", Gender.NEUTER, Kind.CALF)
        sex == Sex.FEMALE && months != null && months < 24 -> Noun("jałówkę", Gender.FEMININE, Kind.HEIFER)
        sex == Sex.FEMALE -> Noun("krowę", Gender.FEMININE, Kind.COW)
        else -> Noun("sztukę bydła", Gender.FEMININE, Kind.OTHER)
    }

    private fun ending(gender: Gender): String = when (gender) {
        Gender.FEMININE -> "a"
        Gender.MASCULINE -> "y"
        Gender.NEUTER -> "e"
    }

    /**
     * Wiek w dopełniaczu po „w wieku”: „kilku tygodni” (poniżej miesiąca — dokładniejszy
     * wiek w tygodniach nie jest prowadzony), „1 miesiąca”, „8 miesięcy”, „3 lat”.
     */
    internal fun ageGenitive(totalMonths: Long): String = when {
        totalMonths == 0L -> "kilku tygodni"
        totalMonths == 1L -> "1 miesiąca"
        totalMonths < 24 -> "$totalMonths miesięcy"
        else -> "${totalMonths / 12} lat"
    }
}
