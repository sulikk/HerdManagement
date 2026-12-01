package com.example.herdmanagementmobile.domain.model

import java.time.LocalDate

/**
 * Reguły okresu karencji — czasu po podaniu leku, w którym mleko i mięso zwierzęcia
 * nie mogą trafić do obrotu.
 *
 * Data „karencja do” jest **włącznie**: w tym dniu karencja jeszcze trwa. Przy
 * bezpieczeństwie żywności wątpliwość rozstrzyga się na korzyść ostrożności.
 */
object Withdrawal {

    /** Czy karencja kończąca się [until] trwa jeszcze w dniu [on]. */
    fun isActive(until: LocalDate?, on: LocalDate): Boolean = until != null && !until.isBefore(on)

    /**
     * Najpóźniejszy koniec karencji trwającej w dniu [on] spośród leczeń zwierzęcia
     * albo `null`, gdy w tym dniu żadna karencja nie trwa.
     */
    fun activeUntil(treatments: List<Treatment>, on: LocalDate): LocalDate? =
        treatments.mapNotNull { it.withdrawalUntil }
            .filter { isActive(it, on) }
            .maxOrNull()
}
