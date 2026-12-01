package com.example.herdmanagementmobile.domain.text

/**
 * Wybiera formę rzeczownika po liczebniku zgodnie z polską gramatyką:
 * 1 [one], 2–4 [few] (poza 12–14), pozostałe [many].
 *
 * Przykład: `plural(5, "sztuka", "sztuki", "sztuk")` → `"sztuk"`.
 */
fun plural(count: Long, one: String, few: String, many: String): String {
    val last = count % 10
    val lastTwo = count % 100
    return when {
        count == 1L -> one
        last in 2..4 && lastTwo !in 12..14 -> few
        else -> many
    }
}

fun plural(count: Int, one: String, few: String, many: String): String =
    plural(count.toLong(), one, few, many)

fun sztuk(count: Int): String = plural(count, "sztuka", "sztuki", "sztuk")

fun zgloszen(count: Int): String = plural(count, "zgłoszenie", "zgłoszenia", "zgłoszeń")

fun ogloszen(count: Int): String = plural(count, "ogłoszenie", "ogłoszenia", "ogłoszeń")
