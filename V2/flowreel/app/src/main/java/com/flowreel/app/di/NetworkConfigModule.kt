package com.flowreel.app.di

import com.flowreel.app.BuildConfig
import com.flowreel.core.common.config.BackendConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Named

/**
 * :core:network deliberately has no BuildConfig of its own — a library
 * module shouldn't need build-variant machinery just to know which
 * environment it's pointed at. The app module, which does own build types
 * and flavors, supplies these as named values instead.
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkConfigModule {

    @Provides
    @Named("apiBaseUrl")
    fun provideApiBaseUrl(): String {
        // The build already validated this; checking again means a build that somehow got past that fails here with
        // the reason, instead of inside Retrofit with "baseUrl must end in /".
        val url = BuildConfig.API_BASE_URL
        val problems = BackendConfig.problemsWith("API_BASE_URL", url, requireTrailingSlash = true, allowCleartextLocal = BuildConfig.DEBUG)
        check(problems.isEmpty()) { "Invalid backend configuration: ${problems.joinToString("; ")}" }
        return url
    }

    @Provides
    @Named("isDebugBuild")
    fun provideIsDebugBuild(): Boolean = BuildConfig.DEBUG

    /** True while no real backend is configured: the app then serves built-in sample content (DEMO.md). */
    @Provides
    @Named("demoMode")
    fun provideDemoMode(): Boolean = BuildConfig.DEMO_MODE

    @Provides
    @Named("openContent")
    fun provideOpenContent(): Boolean = BuildConfig.OPEN_CONTENT

    @Provides
    @Named("openContentLanguage")
    fun provideOpenContentLanguage(): String = BuildConfig.OPEN_CONTENT_LANGUAGE
}
