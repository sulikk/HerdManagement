package com.example.herdmanagementmobile.data.remote.jarmark

import com.example.herdmanagementmobile.BuildConfig

/**
 * Stałe integracji z portalem ogłoszeń jarmark.pl.
 *
 * Logowanie odbywa się na serwerze OAuth my.soft.house (authorization_code + PKCE),
 * a ogłoszenia obsługuje API pod adresem api.soft.house — domena jarmark.pl nie
 * przekazuje wywołań API. Identyfikator klienta pochodzi z jednorazowej rejestracji
 * aplikacji (Dynamic Client Registration) i jest odczytywany z `local.properties`.
 */
object JarmarkConfig {
    const val AUTH_BASE_URL = "https://my.soft.house/"
    const val API_BASE_URL = "https://api.soft.house/api/v1/jarmark/"
    const val ISSUER = "https://my.soft.house"
    const val PUBLIC_LISTING_URL = "https://jarmark.pl/handel/"

    /** Adres powrotu zarejestrowany w my.soft.house; obsługiwany przez MainActivity. */
    const val REDIRECT_URI = "com.example.herdmanagementmobile://oauth/callback"
    const val REDIRECT_SCHEME = "com.example.herdmanagementmobile"

    /** Zakres `email` jest wymagany — API odczytuje potwierdzony adres konta. */
    const val SCOPE = "openid profile email"

    const val RECORD_TYPE = "supply_listing"
    const val SCHEMA_VERSION = "supply_listing.v3"

    /** Kategoria „Zwierzęta gospodarskie” w dziale Zaopatrzenie. */
    const val LIVESTOCK_CATEGORY = "SUP18"

    /** Okres publikacji ogłoszenia w dniach. */
    const val TERM_DAYS = 30

    val clientId: String get() = BuildConfig.JARMARK_CLIENT_ID

    /** Integracja jest dostępna wyłącznie w kompilacji z zarejestrowanym klientem. */
    val isConfigured: Boolean get() = clientId.isNotBlank()

    fun publicUrl(listingId: String): String = PUBLIC_LISTING_URL + listingId
}
