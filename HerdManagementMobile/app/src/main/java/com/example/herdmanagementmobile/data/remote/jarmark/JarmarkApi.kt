package com.example.herdmanagementmobile.data.remote.jarmark

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Żądanie `POST /oauth/token`. Serwer przyjmuje wyłącznie treść JSON — formularz
 * (`application/x-www-form-urlencoded`) jest odrzucany kodem 403.
 */
@Serializable
data class TokenRequest(
    @SerialName("grant_type") val grantType: String,
    @SerialName("client_id") val clientId: String,
    val code: String? = null,
    @SerialName("redirect_uri") val redirectUri: String? = null,
    @SerialName("code_verifier") val codeVerifier: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
)

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresIn: Long = 3600,
    @SerialName("token_type") val tokenType: String = "Bearer",
)

@Serializable
data class UserInfo(
    val email: String? = null,
    val name: String? = null,
)

/** Serwer autoryzacji my.soft.house. */
interface JarmarkAuthApi {
    @POST("oauth/token")
    suspend fun token(@Body body: TokenRequest): TokenResponse

    @GET("oauth/userinfo")
    suspend fun userInfo(@Header("Authorization") bearer: String): UserInfo
}

/**
 * API ogłoszeń jarmark.pl. Treść ogłoszeń jest przekazywana jako [JsonObject], ponieważ
 * schemat portalu jest ścisły (odrzuca nieznane pola), a odpowiedzi zawierają wiele pól,
 * z których aplikacja wykorzystuje tylko kilka.
 */
interface JarmarkApi {
    @GET("taxonomy/record-types")
    suspend fun recordTypes(@Header("Authorization") bearer: String): JsonObject

    @POST("listings")
    suspend fun createListing(
        @Header("Authorization") bearer: String,
        @Body body: JsonObject,
    ): JsonObject

    @PATCH("listings/{id}")
    suspend fun patchListing(
        @Header("Authorization") bearer: String,
        @Path("id") id: String,
        @Body body: JsonObject,
    ): JsonObject

    @GET("listings/{id}/draft")
    suspend fun draft(
        @Header("Authorization") bearer: String,
        @Path("id") id: String,
    ): JsonObject

    @GET("listings")
    suspend fun ownListings(
        @Header("Authorization") bearer: String,
        @Query("record_type") recordType: String = JarmarkConfig.RECORD_TYPE,
        @Query("limit") limit: Int = 50,
    ): JsonObject

    @POST("listings/{id}/integrity-check")
    suspend fun integrityCheck(
        @Header("Authorization") bearer: String,
        @Path("id") id: String,
        @Body body: JsonObject = JsonObject(emptyMap()),
    ): JsonObject

    @POST("listings/{id}/publish")
    suspend fun publish(
        @Header("Authorization") bearer: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Path("id") id: String,
        @Body body: JsonObject,
    ): JsonObject

    @DELETE("listings/{id}")
    suspend fun delete(
        @Header("Authorization") bearer: String,
        @Path("id") id: String,
        @Query("expected_version") expectedVersion: String,
    ): JsonObject
}
