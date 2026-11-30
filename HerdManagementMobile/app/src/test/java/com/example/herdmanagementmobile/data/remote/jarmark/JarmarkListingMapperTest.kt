package com.example.herdmanagementmobile.data.remote.jarmark

import com.example.herdmanagementmobile.domain.model.Sex
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class JarmarkListingMapperTest {

    private val today = LocalDate.of(2026, 11, 18)

    private val cow = JarmarkListingInput(
        title = "Krowa HO, 4 lata",
        description = "Zdrowa, spokojna krowa.",
        priceZl = 8500.0,
        earTag = "PL005412381013",
        breed = "HO",
        sex = Sex.FEMALE,
        birthDate = LocalDate.of(2022, 3, 14),
        purpose = "mleczne",
        healthDocuments = "paszport bydła",
        weightKg = 620.0,
        locationLabel = "gm. Sejny, woj. podlaskie",
        contactRoute = "telefon 600 100 200",
    )

    private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content

    private fun specs(body: JsonObject): Map<String, JsonObject> =
        body.getValue("attributes").jsonObject.getValue("specification_values").jsonArray
            .map { it.jsonObject }
            .associateBy { it.str("key") }

    @Test
    fun `tresc zawiera dokladnie pola z przewodnika integracji`() {
        val body = JarmarkListingMapper.build(cow, "supply-v1", today)

        // Schemat portalu odrzuca nieznane pola (additionalProperties: false).
        assertEquals(
            setOf(
                "record_type", "schema_version", "taxonomy_version", "locale", "title_i18n",
                "description_i18n", "intent", "price_mode", "price_min_minor", "price_currency",
                "availability_state", "location_label", "attributes", "private_facts",
            ),
            body.keys,
        )
        assertEquals(
            setOf(
                "trade_method", "lot_type", "supply_role", "product_type_id", "material_origin",
                "quantity_range", "unit_price_basis", "price_validity", "fulfilment_mode",
                "lead_time", "specification_values", "claim_evidence_level", "supply_state",
            ),
            body.getValue("attributes").jsonObject.keys,
        )
    }

    @Test
    fun `naglowek ogloszenia i kategoria zwierzat gospodarskich`() {
        val body = JarmarkListingMapper.build(cow, "supply-v1", today)

        assertEquals("supply_listing", body.str("record_type"))
        assertEquals("supply_listing.v3", body.str("schema_version"))
        assertEquals("supply-v1", body.str("taxonomy_version"))
        assertEquals("SUP18", body.getValue("attributes").jsonObject.str("product_type_id"))
        assertEquals("Krowa HO, 4 lata", body.getValue("title_i18n").jsonObject.str("pl"))
    }

    @Test
    fun `cena w groszach i jako liczba calkowita za sztuke`() {
        val body = JarmarkListingMapper.build(cow, "supply-v1", today)

        assertEquals(850_000L, body.getValue("price_min_minor").jsonPrimitive.long)
        val unitPrice = body.getValue("attributes").jsonObject.getValue("unit_price_basis").jsonObject
        assertEquals("8500", unitPrice.getValue("value").toString())
        assertEquals("PLN/pcs", unitPrice.str("normalized_unit"))
    }

    @Test
    fun `cena z groszami nie traci grosza przez blad zmiennoprzecinkowy`() {
        // 0.29 * 100 = 28.999999999999996 — obcięcie zamiast zaokrąglenia dałoby 28 gr.
        val body = JarmarkListingMapper.build(cow.copy(priceZl = 1234.29), "supply-v1", today)
        assertEquals(123_429L, body.getValue("price_min_minor").jsonPrimitive.long)
    }

    @Test
    fun `cechy zwierzecia wymagane przez zasady portalu`() {
        val specs = specs(JarmarkListingMapper.build(cow, "supply-v1", today))

        assertEquals("bydło", specs.getValue("species").str("value"))
        assertEquals("holsztyńsko-fryzyjska (HF)", specs.getValue("breed").str("value"))
        assertEquals("samica", specs.getValue("sex").str("value"))
        assertEquals("2022-03-14", specs.getValue("birth_date").str("value"))
        assertEquals("PL005412381013", specs.getValue("animal_id").str("value"))
        assertEquals("mleczne", specs.getValue("purpose").str("value"))
        assertEquals("paszport bydła", specs.getValue("health_documents").str("value"))
        assertEquals(620, specs.getValue("weight_kg").getValue("value").jsonPrimitive.int)
        assertEquals("kg", specs.getValue("weight_kg").str("unit"))
    }

    @Test
    fun `masa jest opcjonalna i bez niej cecha nie jest wysylana`() {
        val specs = specs(JarmarkListingMapper.build(cow.copy(weightKg = null), "supply-v1", today))
        assertFalse("weight_kg" in specs)
    }

    @Test
    fun `kontakt trafia do informacji prywatnych a waznosc ceny to 30 dni`() {
        val body = JarmarkListingMapper.build(cow, "supply-v1", today)

        val contact = body.getValue("private_facts").jsonObject.getValue("contact_route").jsonObject
        assertEquals("telefon 600 100 200", contact.str("value"))
        assertEquals(
            "2026-12-18T23:59:59Z",
            body.getValue("attributes").jsonObject.str("price_validity"),
        )
    }

    @Test
    fun `edycja szkicu niesie oczekiwana wersje zamiast wersji taksonomii`() {
        val patch = JarmarkListingMapper.buildPatch(cow, "v1:abc==", today)

        assertEquals("v1:abc==", patch.str("expected_version"))
        assertFalse("taxonomy_version" in patch)
        assertTrue("attributes" in patch)
    }

    @Test
    fun `brakujace dane sa wymienione zrozumiale dla rolnika`() {
        val missing = JarmarkListingMapper.missingFields(
            cow.copy(breed = null, purpose = " ", locationLabel = null, contactRoute = ""),
        )
        assertEquals(
            listOf(
                "rasa (na karcie zwierzęcia)",
                "użytkowanie",
                "lokalizacja (w ustawieniach)",
                "kontakt (w ustawieniach)",
            ),
            missing,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `niepelne ogloszenie nie jest budowane`() {
        JarmarkListingMapper.build(cow.copy(title = ""), "supply-v1", today)
    }

    @Test
    fun `nieznany kod rasy przechodzi bez zmian`() {
        assertEquals("Holsztyńsko-fryzyjska", JarmarkListingMapper.breedLabel("Holsztyńsko-fryzyjska"))
        assertEquals("limousine (LM)", JarmarkListingMapper.breedLabel("lm"))
    }

    @Test
    fun `podpowiedz uzytkowania wynika z rasy`() {
        assertEquals("mleczne", JarmarkListingMapper.suggestPurpose("HO"))
        assertEquals("mięsne", JarmarkListingMapper.suggestPurpose("LM"))
        assertEquals("kombinowane", JarmarkListingMapper.suggestPurpose("SM"))
        assertEquals(null, JarmarkListingMapper.suggestPurpose("XYZ"))
    }

    @Test
    fun `tytul zalezy od plci i wieku`() {
        assertEquals("Krowa HO, 4 lata", JarmarkListingMapper.suggestTitle(Sex.FEMALE, "HO", LocalDate.of(2022, 3, 14), today))
        assertEquals("Jałówka SM, 1 rok", JarmarkListingMapper.suggestTitle(Sex.FEMALE, "SM", LocalDate.of(2025, 9, 1), today))
        assertEquals("Byczek LM, 8 mies.", JarmarkListingMapper.suggestTitle(Sex.MALE, "LM", LocalDate.of(2026, 3, 10), today))
        assertEquals("Byk CH, 2 lata", JarmarkListingMapper.suggestTitle(Sex.MALE, "CH", LocalDate.of(2024, 11, 11), today))
    }

    @Test
    fun `odmiana slowa lat`() {
        assertEquals("kilka tygodni", JarmarkListingMapper.ageLabel(0))
        assertEquals("1 rok", JarmarkListingMapper.ageLabel(12))
        assertEquals("3 lata", JarmarkListingMapper.ageLabel(40))
        assertEquals("5 lat", JarmarkListingMapper.ageLabel(60))
        assertEquals("12 lat", JarmarkListingMapper.ageLabel(144))
        assertEquals("22 lata", JarmarkListingMapper.ageLabel(264))
    }
}
