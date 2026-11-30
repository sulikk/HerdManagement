package com.example.herdmanagementmobile.data.remote.jarmark

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** Brak ważnej sesji jarmark.pl — wymagane ponowne zalogowanie rolnika. */
class JarmarkAuthRequiredException(message: String = "Zaloguj się do jarmark.pl w ustawieniach.") :
    Exception(message)

/** Konto jarmark.pl połączone z aplikacją. */
data class JarmarkAccount(val email: String?)

/** Przebieg logowania prezentowany w interfejsie. */
sealed interface JarmarkLoginState {
    data object Idle : JarmarkLoginState
    data object InProgress : JarmarkLoginState
    data class Success(val email: String?) : JarmarkLoginState
    data class Failed(val message: String) : JarmarkLoginState
}

/**
 * Logowanie do jarmark.pl przepływem OAuth 2.0 authorization_code z PKCE.
 *
 * 1. [beginLogin] przygotowuje `code_verifier` i `state`, zapisuje je na urządzeniu
 *    i zwraca adres strony logowania otwieranej w przeglądarce systemowej (Custom Tabs).
 *    Aplikacja nie widzi hasła rolnika.
 * 2. Serwer przekierowuje na [JarmarkConfig.REDIRECT_URI]; [completeLogin] sprawdza
 *    `state` i `iss`, a następnie wymienia jednorazowy kod na tokeny.
 * 3. [accessToken] zwraca ważny token dostępu, odświeżając go w razie potrzeby. Token
 *    odświeżania jest rotacyjny, dlatego odświeżanie jest serializowane [refreshMutex] —
 *    dwa równoległe odświeżenia tym samym tokenem zakończyłyby się błędem drugiego.
 */
@Singleton
class JarmarkAuthManager @Inject constructor(
    private val authApi: JarmarkAuthApi,
    private val store: JarmarkTokenStore,
) {
    private val refreshMutex = Mutex()

    private val _loginState = MutableStateFlow<JarmarkLoginState>(JarmarkLoginState.Idle)
    val loginState: StateFlow<JarmarkLoginState> = _loginState.asStateFlow()

    val account: Flow<JarmarkAccount?> = store.session.map { it?.let { s -> JarmarkAccount(s.email) } }

    val isConfigured: Boolean get() = JarmarkConfig.isConfigured

    fun acknowledgeLoginState() {
        _loginState.value = JarmarkLoginState.Idle
    }

    /** Zwraca adres strony logowania; parametry PKCE zostają zapisane przed jej otwarciem. */
    suspend fun beginLogin(): Uri {
        check(isConfigured) { "Brak identyfikatora klienta jarmark.pl w konfiguracji kompilacji." }
        val verifier = Pkce.newVerifier()
        val state = Pkce.newState()
        store.savePending(PendingLogin(state, verifier, Instant.now().epochSecond))
        _loginState.value = JarmarkLoginState.InProgress
        return Uri.parse(JarmarkConfig.AUTH_BASE_URL + "oauth/authorize").buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", JarmarkConfig.clientId)
            .appendQueryParameter("redirect_uri", JarmarkConfig.REDIRECT_URI)
            .appendQueryParameter("scope", JarmarkConfig.SCOPE)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", Pkce.challengeOf(verifier))
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
    }

    fun isRedirect(uri: Uri?): Boolean =
        uri != null && uri.scheme == JarmarkConfig.REDIRECT_SCHEME && uri.host == "oauth"

    /** Obsługuje powrót z przeglądarki; wynik jest publikowany w [loginState]. */
    suspend fun completeLogin(uri: Uri) {
        _loginState.value = runCatching { exchange(uri) }.fold(
            onSuccess = { JarmarkLoginState.Success(it) },
            onFailure = { JarmarkLoginState.Failed(it.message ?: "Logowanie do jarmark.pl nie powiodło się.") },
        )
    }

    private suspend fun exchange(uri: Uri): String? {
        val pending = store.takePending()
            ?: error("Logowanie wygasło. Rozpocznij je ponownie.")

        uri.getQueryParameter("error")?.let { code ->
            error(
                if (code == "access_denied") "Nie udzielono aplikacji dostępu do konta."
                else "Serwer logowania zwrócił błąd: $code",
            )
        }
        // Niezgodny `state` oznacza odpowiedź na cudze żądanie (CSRF) — logowanie jest przerywane.
        check(uri.getQueryParameter("state") == pending.state) {
            "Nieprawidłowa odpowiedź serwera logowania (state). Spróbuj ponownie."
        }
        uri.getQueryParameter("iss")?.let { issuer ->
            check(issuer == JarmarkConfig.ISSUER) { "Odpowiedź pochodzi z nieznanego serwera ($issuer)." }
        }
        val code = uri.getQueryParameter("code") ?: error("Brak kodu autoryzacji w odpowiedzi.")

        val tokens = authApi.token(
            TokenRequest(
                grantType = "authorization_code",
                clientId = JarmarkConfig.clientId,
                code = code,
                redirectUri = JarmarkConfig.REDIRECT_URI,
                codeVerifier = pending.verifier,
            ),
        )
        val email = runCatching { authApi.userInfo("Bearer ${tokens.accessToken}").email }.getOrNull()
        store.save(tokens.toSession(previousRefresh = null, email = email))
        return email
    }

    /**
     * Zwraca ważny token dostępu, odświeżając go, gdy wygasa w ciągu minuty.
     *
     * @throws JarmarkAuthRequiredException gdy brak sesji albo token odświeżania wygasł.
     */
    suspend fun accessToken(): String = refreshMutex.withLock {
        val session = store.current() ?: throw JarmarkAuthRequiredException()
        if (session.expiresAt - Instant.now().epochSecond > EXPIRY_MARGIN_SECONDS) {
            session.accessToken
        } else {
            refreshLocked(session).accessToken
        }
    }

    /**
     * Odświeża token po odpowiedzi 401. Jeżeli w międzyczasie inny wątek już go odświeżył,
     * zwracany jest nowszy token bez ponownego wywołania serwera.
     */
    suspend fun refreshAfterUnauthorized(rejectedToken: String): String = refreshMutex.withLock {
        val session = store.current() ?: throw JarmarkAuthRequiredException()
        if (session.accessToken != rejectedToken) session.accessToken else refreshLocked(session).accessToken
    }

    suspend fun logout() {
        store.clear()
        _loginState.value = JarmarkLoginState.Idle
    }

    private suspend fun refreshLocked(session: JarmarkSession): JarmarkSession {
        val refreshToken = session.refreshToken ?: run {
            store.clear()
            throw JarmarkAuthRequiredException("Sesja jarmark.pl wygasła. Zaloguj się ponownie.")
        }
        val tokens = try {
            authApi.token(
                TokenRequest(
                    grantType = "refresh_token",
                    clientId = JarmarkConfig.clientId,
                    refreshToken = refreshToken,
                ),
            )
        } catch (e: HttpException) {
            if (e.code() in 400..403) {
                // Token odświeżania wygasł albo został już zużyty — wymagane ponowne logowanie.
                store.clear()
                throw JarmarkAuthRequiredException("Sesja jarmark.pl wygasła. Zaloguj się ponownie.")
            }
            throw e
        }
        // Nowy token dostępu i nowy token odświeżania są zapisywane jednym wpisem.
        val renewed = tokens.toSession(previousRefresh = refreshToken, email = session.email)
        store.save(renewed)
        return renewed
    }

    private fun TokenResponse.toSession(previousRefresh: String?, email: String?) = JarmarkSession(
        accessToken = accessToken,
        refreshToken = refreshToken ?: previousRefresh,
        expiresAt = Instant.now().epochSecond + expiresIn,
        email = email,
    )

    private companion object {
        const val EXPIRY_MARGIN_SECONDS = 60
    }
}
