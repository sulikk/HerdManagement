package com.example.herdmanagementmobile.ui.navigation

sealed class Route(val path: String) {
    data object AnimalList : Route("animals")

    data object AnimalDetail : Route("animals/{animalId}") {
        const val ARG = "animalId"
        fun build(animalId: Long): String = "animals/$animalId"
    }

    /**
     * Formularz zwierzęcia. Podanie `animalId` oznacza edycję, a `earTag` — nową sztukę
     * z numerem wpisanym z góry (np. po zeskanowaniu kolczyka spoza stada).
     */
    data object AnimalForm : Route("animals/form?animalId={animalId}&earTag={earTag}") {
        const val ARG = "animalId"
        const val ARG_EAR_TAG = "earTag"
        fun build(animalId: Long? = null, earTag: String? = null): String = when {
            animalId != null -> "animals/form?animalId=$animalId"
            earTag != null -> "animals/form?earTag=$earTag"
            else -> "animals/form"
        }
    }

    data object EventForm : Route("animals/{animalId}/events/new") {
        const val ARG_ANIMAL = "animalId"
        fun build(animalId: Long): String = "animals/$animalId/events/new"
    }

    data object TreatmentForm : Route("animals/{animalId}/treatments/new") {
        const val ARG_ANIMAL = "animalId"
        fun build(animalId: Long): String = "animals/$animalId/treatments/new"
    }

    data object Scanner : Route("scanner") {
        const val RESULT_EAR_TAG = "scanned_ear_tag"
    }

    data object Nfc : Route("nfc")

    /** Obchód: seryjne skanowanie kolczyków i akcja wykonywana na całej grupie. */
    data object Round : Route("round")

    /** Leczenie (np. szczepienie) zapisywane jednocześnie dla grupy sztuk z obchodu. */
    data object GroupTreatment : Route("round/treatment?ids={ids}") {
        const val ARG_IDS = "ids"
        fun build(animalIds: List<Long>): String = "round/treatment?ids=${animalIds.joinToString(",")}"
    }

    /** Ubycie grupy sztuk do jednej siedziby (np. kilka byków do jednego skupu). */
    data object GroupDeparture : Route("round/departure?ids={ids}") {
        const val ARG_IDS = "ids"
        fun build(animalIds: List<Long>): String = "round/departure?ids=${animalIds.joinToString(",")}"
    }

    data object Compliance : Route("compliance")

    data object Settings : Route("settings")

    data object Statistics : Route("statistics")

    data object Assistant : Route("assistant")

    data object Listings : Route("listings")

    data object ListingDetail : Route("listings/{listingId}") {
        const val ARG = "listingId"
        fun build(listingId: Long): String = "listings/$listingId"
    }

    /**
     * Formularz ogłoszenia wywoływany w kontekście zwierzęcia, co umożliwia wstępne
     * wypełnienie pól. Podanie `listingId` oznacza edycję.
     */
    data object ListingForm : Route("animals/{animalId}/listings/form?listingId={listingId}") {
        const val ARG_ANIMAL = "animalId"
        const val ARG_LISTING = "listingId"
        fun build(animalId: Long, listingId: Long? = null): String =
            if (listingId == null) {
                "animals/$animalId/listings/form"
            } else {
                "animals/$animalId/listings/form?listingId=$listingId"
            }
    }
}

/** Odczytuje listę identyfikatorów zwierząt z argumentu trasy grupowej (`1,2,3`). */
fun parseAnimalIds(raw: String?): List<Long> =
    raw.orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }.distinct()
