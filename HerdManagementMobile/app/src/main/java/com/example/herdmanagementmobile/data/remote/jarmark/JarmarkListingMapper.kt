package com.example.herdmanagementmobile.data.remote.jarmark

import com.example.herdmanagementmobile.domain.model.Sex
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate
import java.time.Period
import kotlin.math.roundToLong

/** Dane potrzebne do wystawienia zwierzęcia w jarmark.pl, zebrane z ogłoszenia, karty i ustawień. */
data class JarmarkListingInput(
    val title: String?,
    val description: String?,
    val priceZl: Double,
    val earTag: String,
    val breed: String?,
    val sex: Sex,
    val birthDate: LocalDate?,
    val purpose: String?,
    val healthDocuments: String?,
    val weightKg: Double?,
    val locationLabel: String?,
    val contactRoute: String?,
)

/**
 * Przekształca ogłoszenie w treść `supply_listing` portalu jarmark.pl (schemat
 * `supply_listing.v3`, kategoria SUP18 „Zwierzęta gospodarskie”).
 *
 * Schemat portalu jest ścisły — każde nieznane pole kończy się błędem 422 — dlatego
 * obiekt zawiera wyłącznie pola opisane w przewodniku integracji. Zasady portalu
 * wymagają w ogłoszeniu ze zwierzęciem cech: gatunek, rasa, płeć, data urodzenia,
 * numer identyfikacyjny, użytkowanie i dokumenty zdrowia; [missingFields] sprawdza je
 * przed wysłaniem, aby rolnik dostał zrozumiały komunikat zamiast kodu błędu.
 */
object JarmarkListingMapper {

    /** Rozwinięcia kodów ras bydła stosowanych w ewidencji (ICAR / PFHBiPM). */
    private val BREEDS = mapOf(
        "HO" to "holsztyńsko-fryzyjska (HF)",
        "HF" to "holsztyńsko-fryzyjska (HF)",
        "RW" to "holsztyńsko-fryzyjska czerwono-biała (RW)",
        "JE" to "jersey (JE)",
        "SM" to "simentalska (SM)",
        "MO" to "montbéliarde (MO)",
        "PC" to "polska czerwona (PC)",
        "LM" to "limousine (LM)",
        "CH" to "charolaise (CH)",
        "AA" to "aberdeen angus (AA)",
        "HH" to "hereford (HH)",
        "BB" to "belgijska biało-błękitna (BB)",
        "MM" to "mieszaniec mięsny",
    )

    private val DAIRY = setOf("HO", "HF", "RW", "JE", "PC")
    private val BEEF = setOf("LM", "CH", "AA", "HH", "BB", "MM")
    private val DUAL = setOf("SM", "MO")

    fun breedLabel(breed: String?): String? {
        val value = breed?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return BREEDS[value.uppercase()] ?: value
    }

    /** Podpowiedź kierunku użytkowania na podstawie rasy; rolnik może ją zmienić. */
    fun suggestPurpose(breed: String?): String? = when (breed?.trim()?.uppercase()) {
        in DAIRY -> "mleczne"
        in BEEF -> "mięsne"
        in DUAL -> "kombinowane"
        else -> null
    }

    fun sexLabel(sex: Sex): String = when (sex) {
        Sex.FEMALE -> "samica"
        Sex.MALE -> "samiec"
        Sex.OTHER -> "nieokreślona"
    }

    /** Proponowany tytuł, np. „Krowa HO, 5 lat” albo „Byczek LM, 8 mies.”. */
    fun suggestTitle(sex: Sex, breed: String?, birthDate: LocalDate?, today: LocalDate): String {
        val months = birthDate?.let { Period.between(it, today).toTotalMonths().coerceAtLeast(0) }
        val noun = when {
            sex == Sex.MALE && months != null && months < 12 -> "Byczek"
            sex == Sex.MALE -> "Byk"
            sex == Sex.FEMALE && months != null && months < 6 -> "Cielę (jałóweczka)"
            sex == Sex.FEMALE && months != null && months < 24 -> "Jałówka"
            sex == Sex.FEMALE -> "Krowa"
            else -> "Bydło"
        }
        val parts = buildList {
            add(listOfNotNull(noun, breed?.trim()?.takeIf { it.isNotEmpty() }).joinToString(" "))
            months?.let { add(ageLabel(it)) }
        }
        return parts.joinToString(", ")
    }

    /** Wiek w formie „8 mies.”, „1 rok”, „3 lata”, „5 lat”. */
    fun ageLabel(totalMonths: Long): String {
        if (totalMonths == 0L) return "kilka tygodni"
        if (totalMonths < 12) return "$totalMonths mies."
        val years = totalMonths / 12
        val word = when {
            years == 1L -> "rok"
            years % 10 in 2..4 && years % 100 !in 12..14 -> "lata"
            else -> "lat"
        }
        return "$years $word"
    }

    /** Zwraca nazwy brakujących danych; pusta lista oznacza, że ogłoszenie można wysłać. */
    fun missingFields(input: JarmarkListingInput): List<String> = buildList {
        if (input.title.isNullOrBlank()) add("tytuł ogłoszenia")
        if (input.priceZl <= 0) add("cena")
        if (input.breed.isNullOrBlank()) add("rasa (na karcie zwierzęcia)")
        if (input.birthDate == null) add("data urodzenia (na karcie zwierzęcia)")
        if (input.sex == Sex.OTHER) add("płeć (na karcie zwierzęcia)")
        if (input.purpose.isNullOrBlank()) add("użytkowanie")
        if (input.healthDocuments.isNullOrBlank()) add("dokumenty zdrowia")
        if (input.locationLabel.isNullOrBlank()) add("lokalizacja (w ustawieniach)")
        if (input.contactRoute.isNullOrBlank()) add("kontakt (w ustawieniach)")
    }

    /**
     * Buduje treść ogłoszenia dla `POST /listings`.
     *
     * @param taxonomyVersion bieżąca wersja taksonomii z `GET /taxonomy/record-types`.
     * @param today data, od której liczona jest ważność ceny ([JarmarkConfig.TERM_DAYS] dni).
     */
    fun build(input: JarmarkListingInput, taxonomyVersion: String, today: LocalDate): JsonObject {
        require(missingFields(input).isEmpty()) { "Niepełne dane ogłoszenia: ${missingFields(input)}" }
        return buildJsonObject {
            put("record_type", JarmarkConfig.RECORD_TYPE)
            put("schema_version", JarmarkConfig.SCHEMA_VERSION)
            put("taxonomy_version", taxonomyVersion)
            put("locale", "pl-PL")
            content(input, today).forEach { (key, value) -> put(key, value) }
        }
    }

    /**
     * Buduje treść edycji szkicu dla `PATCH /listings/{id}`: pola identyfikujące schemat,
     * wersję oczekiwaną przez serwer oraz całą treść ogłoszenia.
     */
    fun buildPatch(input: JarmarkListingInput, expectedVersion: String, today: LocalDate): JsonObject {
        require(missingFields(input).isEmpty()) { "Niepełne dane ogłoszenia: ${missingFields(input)}" }
        return buildJsonObject {
            put("record_type", JarmarkConfig.RECORD_TYPE)
            put("schema_version", JarmarkConfig.SCHEMA_VERSION)
            put("expected_version", expectedVersion)
            content(input, today).forEach { (key, value) -> put(key, value) }
        }
    }

    private fun content(input: JarmarkListingInput, today: LocalDate): JsonObject = buildJsonObject {
        putJsonObject("title_i18n") { put("pl", input.title!!.trim()) }
        putJsonObject("description_i18n") { put("pl", descriptionOf(input)) }
        put("intent", "sell")
        put("price_mode", "negotiable")
        put("price_min_minor", (input.priceZl * 100).roundToLong())
        put("price_currency", "PLN")
        put("availability_state", "available")
        put("location_label", input.locationLabel!!.trim())
        put("attributes", attributes(input, today))
        putJsonObject("private_facts") {
            putJsonObject("contact_route") { put("value", input.contactRoute!!.trim()) }
        }
    }

    private fun attributes(input: JarmarkListingInput, today: LocalDate): JsonObject = buildJsonObject {
        put("trade_method", "negotiable")
        put("lot_type", "one_off")
        put("supply_role", "raw_material")
        put("product_type_id", JarmarkConfig.LIVESTOCK_CATEGORY)
        put("material_origin", "PL")
        putJsonObject("quantity_range") {
            put("value", 1)
            put("unit", "szt.")
            put("normalized_value", 1)
            put("normalized_unit", "pcs")
        }
        putJsonObject("unit_price_basis") {
            put("value", number(input.priceZl))
            put("unit", "PLN/szt.")
            put("normalized_value", number(input.priceZl))
            put("normalized_unit", "PLN/pcs")
        }
        put("price_validity", "${today.plusDays(JarmarkConfig.TERM_DAYS.toLong())}T23:59:59Z")
        putJsonArray("fulfilment_mode") { add("collection") }
        putJsonObject("lead_time") {
            put("value", 0)
            put("unit", "dni")
            put("normalized_value", 0)
            put("normalized_unit", "days")
        }
        put("specification_values", specification(input))
        put("claim_evidence_level", "seller_declaration")
        put("supply_state", "active")
    }

    private fun specification(input: JarmarkListingInput): JsonArray = buildJsonArray {
        fun spec(key: String, label: String, value: JsonPrimitive, unit: String? = null) =
            addJsonObject {
                put("key", key)
                put("label", label)
                put("value", value)
                unit?.let { put("unit", it) }
            }
        spec("species", "Gatunek", JsonPrimitive("bydło"))
        spec("breed", "Rasa", JsonPrimitive(breedLabel(input.breed)))
        spec("sex", "Płeć", JsonPrimitive(sexLabel(input.sex)))
        spec("birth_date", "Data urodzenia", JsonPrimitive(input.birthDate.toString()))
        spec("animal_id", "Numer identyfikacyjny (kolczyk)", JsonPrimitive(input.earTag))
        spec("purpose", "Użytkowanie", JsonPrimitive(input.purpose!!.trim()))
        spec("health_documents", "Dokumenty zdrowia", JsonPrimitive(input.healthDocuments!!.trim()))
        input.weightKg?.takeIf { it > 0 }?.let {
            spec("weight_kg", "Masa", number(it), unit = "kg")
        }
    }

    /** Opis ogłoszenia; gdy rolnik go nie podał, powstaje z cech zwierzęcia. */
    private fun descriptionOf(input: JarmarkListingInput): String =
        input.description?.trim()?.takeIf { it.isNotEmpty() }
            ?: listOfNotNull(
                breedLabel(input.breed)?.replaceFirstChar(Char::uppercaseChar),
                "ur. ${input.birthDate}",
                "kolczyk ${input.earTag}",
            ).joinToString(", ") + "."

    /** Liczba całkowita bez części ułamkowej („8500”, nie „8500.0”). */
    private fun number(value: Double): JsonPrimitive =
        if (value % 1.0 == 0.0) JsonPrimitive(value.toLong()) else JsonPrimitive(value)
}
