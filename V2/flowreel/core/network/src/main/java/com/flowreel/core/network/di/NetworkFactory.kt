package com.flowreel.core.network.di

import kotlinx.serialization.json.Json
import okhttp3.Authenticator
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/**
 * The single place the HTTP stack is configured. [NetworkModule] delegates to
 * it for production, and the MockWebServer tests build their clients from the
 * same functions — so what the tests exercise is the real interceptor order,
 * the real timeouts and the real JSON settings, not a hand-copied imitation
 * that can quietly drift.
 */
internal object NetworkFactory {

    fun json(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    fun client(
        authInterceptor: Interceptor,
        responseValidationInterceptor: Interceptor,
        authenticator: Authenticator,
        loggingLevel: HttpLoggingInterceptor.Level,
        demoInterceptor: Interceptor? = null,
    ): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .addInterceptor(authInterceptor)
        .addInterceptor(responseValidationInterceptor)
        // Section 28/44 — BASIC logs method, URL and status only: never headers or bodies.
        .addInterceptor(HttpLoggingInterceptor().apply { level = loggingLevel })
        // Demo mode: added last, so it plays the part of "the network" — the auth header is
        // attached above it and a 404 from it still becomes an ApiException above it.
        .apply { if (demoInterceptor != null) addInterceptor(demoInterceptor) }
        .authenticator(authenticator)
        .build()

    /** No auth interceptor, no authenticator, and a dispatcher of its own — see RefreshApiService. */
    fun refreshClient(responseValidationInterceptor: Interceptor): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .dispatcher(Dispatcher())
        .addInterceptor(responseValidationInterceptor)
        .build()

    fun retrofit(client: OkHttpClient, json: Json, baseUrl: String): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
}
