package com.example.herdmanagementmobile.domain.model

import com.example.herdmanagementmobile.domain.text.plural
import kotlin.math.abs

/** Opisy terminów z poprawną odmianą, np. „Został 1 dzień”, „Zostały 2 dni”, „Termin dziś”. */
object DeadlineText {

    fun days(count: Long): String = if (count == 1L) "dzień" else "dni"

    fun months(count: Long): String = plural(count, "miesiąc", "miesiące", "miesięcy")

    fun years(count: Int): String = plural(count, "rok", "lata", "lat")

    fun remainVerb(count: Long): String = plural(count, "Został", "Zostały", "Zostało")

    fun timeLeft(daysLeft: Long): String = when {
        daysLeft == 0L -> "Termin dziś"
        daysLeft < 0 -> overdue(daysLeft)
        else -> "${remainVerb(daysLeft)} $daysLeft ${days(daysLeft)}"
    }

    fun overdue(daysLeft: Long): String {
        val late = abs(daysLeft)
        return "Po terminie o $late ${days(late)}"
    }
}
