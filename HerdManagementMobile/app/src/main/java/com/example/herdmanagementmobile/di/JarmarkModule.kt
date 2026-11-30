package com.example.herdmanagementmobile.di

import com.example.herdmanagementmobile.BuildConfig
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkApi
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkAuthApi
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkConfig
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class JarmarkHttp

/**
 * Klienci HTTP integracji z jarmark.pl.
 *
 * Osobny [OkHttpClient] nie loguje treści żądań ani odpowiedzi (poziom BASIC) — zawierają
 * one tokeny, których przewodnik integracji zabrania zapisywać w logach. Klient nie
 * dołącza też nagłówka Origin, którego brak jest wymagany przy wymianie kodu na tokeny.
 */
@Module
@InstallIn(SingletonComponent::class)
object JarmarkModule {

    @Provides
    @Singleton
    @JarmarkHttp
    fun provideJarmarkHttpClient(): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
        }
        return OkHttpClient.Builder()
            .addInterceptor(logging)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideJarmarkAuthApi(@JarmarkHttp client: OkHttpClient, json: Json): JarmarkAuthApi =
        retrofit(JarmarkConfig.AUTH_BASE_URL, client, json).create(JarmarkAuthApi::class.java)

    @Provides
    @Singleton
    fun provideJarmarkApi(@JarmarkHttp client: OkHttpClient, json: Json): JarmarkApi =
        retrofit(JarmarkConfig.API_BASE_URL, client, json).create(JarmarkApi::class.java)

    private fun retrofit(baseUrl: String, client: OkHttpClient, json: Json): Retrofit =
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
}
