package com.flowreel.core.network.di

import com.flowreel.core.network.api.FlowreelApiService
import com.flowreel.core.network.api.RefreshApiService
import com.flowreel.core.network.demo.DemoBackendInterceptor
import com.flowreel.core.network.open.OpenContentInterceptor
import com.flowreel.core.network.interceptor.AuthInterceptor
import com.flowreel.core.network.interceptor.ResponseValidationInterceptor
import com.flowreel.core.network.interceptor.TokenAuthenticator
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import javax.inject.Named
import javax.inject.Singleton

/**
 * Deliberately takes the base URL and debug flag as injected, named
 * dependencies (bound in :app/di/NetworkConfigModule) rather than reading a
 * BuildConfig of its own — a library module shouldn't need its own build
 * variants just to know which environment it's pointed at.
 *
 * The configuration itself lives in [NetworkFactory] so tests can build the
 * identical stack.
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideJson(): Json = NetworkFactory.json()

    @Provides
    @Singleton
    fun provideOkHttpClient(
        authInterceptor: AuthInterceptor,
        tokenAuthenticator: TokenAuthenticator,
        responseValidationInterceptor: ResponseValidationInterceptor,
        json: Json,
        @Named("apiBaseUrl") baseUrl: String,
        @Named("demoMode") demoMode: Boolean,
        @Named("openContent") openContent: Boolean,
        @Named("openContentLanguage") openContentLanguage: String,
        @Named("isDebugBuild") isDebugBuild: Boolean,
    ): OkHttpClient = NetworkFactory.client(
        authInterceptor = authInterceptor,
        responseValidationInterceptor = responseValidationInterceptor,
        authenticator = tokenAuthenticator,
        loggingLevel = if (isDebugBuild) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE,
        // Demo mode (no real backend configured): sample content answered in-process. See DEMO.md.
        demoInterceptor = if (demoMode) {
            val demo = DemoBackendInterceptor(json, baseUrl.toHttpUrl().encodedPath)
            if (openContent) OpenContentInterceptor(json, baseUrl.toHttpUrl().encodedPath, demo, language = openContentLanguage) else demo
        } else null,
    )

    /** Used only for token refresh. Separate on purpose: see [RefreshApiService]. */
    @Provides
    @Singleton
    @Named("refresh")
    fun provideRefreshOkHttpClient(
        responseValidationInterceptor: ResponseValidationInterceptor,
    ): OkHttpClient = NetworkFactory.refreshClient(responseValidationInterceptor)

    @Provides
    @Singleton
    fun provideApiService(
        okHttpClient: OkHttpClient,
        json: Json,
        @Named("apiBaseUrl") baseUrl: String,
    ): FlowreelApiService = NetworkFactory.retrofit(okHttpClient, json, baseUrl).create(FlowreelApiService::class.java)

    @Provides
    @Singleton
    fun provideRefreshApiService(
        @Named("refresh") refreshClient: OkHttpClient,
        json: Json,
        @Named("apiBaseUrl") baseUrl: String,
    ): RefreshApiService = NetworkFactory.retrofit(refreshClient, json, baseUrl).create(RefreshApiService::class.java)
}
