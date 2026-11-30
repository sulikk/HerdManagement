package com.example.herdmanagementmobile.ui.screens.listings

import com.example.herdmanagementmobile.data.local.relation.ListingWithAnimal
import com.example.herdmanagementmobile.domain.model.ListingStatus
import com.example.herdmanagementmobile.domain.search.POLISH_COLLATOR
import com.example.herdmanagementmobile.domain.search.foldForSearch

/** Grupy ogłoszeń prezentowane jako zakładki, odpowiadające etapom cyklu życia ogłoszenia. */
enum class ListingGroup(val label: String) {
    DRAFTS("Szkice"),
    PUBLISHED("Opublikowane"),
    CLOSED("Sprzedane"),
    ;

    fun accepts(status: ListingStatus): Boolean = when (this) {
        // Wycofane ogłoszenie wraca do szkiców — można je poprawić i wystawić ponownie.
        DRAFTS -> status == ListingStatus.DRAFT || status == ListingStatus.WITHDRAWN
        PUBLISHED -> status == ListingStatus.PUBLISHED
        // Zamknięte są wyłącznie ogłoszenia rozliczone sprzedażą.
        CLOSED -> status == ListingStatus.SOLD
    }
}

enum class ListingSortField(val label: String) {
    NEWEST("Najnowsze"),
    PRICE("Cena"),
    EAR_TAG("Kolczyk"),
}

data class ListingSort(
    val field: ListingSortField = ListingSortField.NEWEST,
    val ascending: Boolean = false,
) {
    /**
     * Wybór aktywnego kryterium odwraca kierunek; wybór innego ustawia jego kierunek
     * domyślny (malejąco dla daty, rosnąco dla pozostałych).
     */
    fun select(next: ListingSortField): ListingSort =
        if (next == field) {
            copy(ascending = !ascending)
        } else {
            ListingSort(next, ascending = next != ListingSortField.NEWEST)
        }
}

data class ListingFilter(
    val query: String = "",
    val sort: ListingSort = ListingSort(),
    /** Ogranicza listę do ogłoszeń z odznaką „dane potwierdzone w IRZplus” (wymaganie F14). */
    val verifiedOnly: Boolean = false,
)

/** Filtruje i sortuje ogłoszenia w obrębie jednej zakładki. */
fun List<ListingWithAnimal>.applyFilter(filter: ListingFilter): List<ListingWithAnimal> =
    asSequence()
        .filter { !filter.verifiedOnly || it.irzVerified }
        .filter { it.matches(filter.query) }
        .sortedWith(filter.sort.comparator())
        .toList()

private fun ListingWithAnimal.matches(query: String): Boolean {
    val needle = query.foldForSearch()
    if (needle.isEmpty()) return true
    return earTag.foldForSearch().contains(needle) ||
        animalName?.foldForSearch()?.contains(needle) == true ||
        breed?.foldForSearch()?.contains(needle) == true
}

private fun ListingSort.comparator(): Comparator<ListingWithAnimal> {
    val byValue: Comparator<ListingWithAnimal> = when (field) {
        ListingSortField.NEWEST -> compareBy { it.createdAt }
        ListingSortField.PRICE -> compareBy { it.price }
        ListingSortField.EAR_TAG -> compareBy(POLISH_COLLATOR) { it.earTag }
    }
    // Numer kolczyka zapewnia stabilną kolejność przy równych wartościach.
    return (if (ascending) byValue else byValue.reversed())
        .thenBy(POLISH_COLLATOR) { it.earTag }
}
