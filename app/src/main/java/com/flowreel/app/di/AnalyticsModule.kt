package com.flowreel.app.di

import com.flowreel.app.BuildConfig
import com.flowreel.core.common.analytics.Analytics
import com.flowreel.core.common.analytics.CrashReporter
import com.flowreel.core.common.analytics.LoggingAnalytics
import com.flowreel.core.common.analytics.LoggingCrashReporter
import com.flowreel.core.common.analytics.NoOpAnalytics
import com.flowreel.core.common.analytics.NoOpCrashReporter
import com.flowreel.core.common.logging.AppLogger
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Debug builds log what would be recorded; release builds record nothing.
 * To adopt a vendor, replace the `else` branches here and update PRIVACY.md —
 * that is the only place a real SDK would ever be wired in.
 */
@Module
@InstallIn(SingletonComponent::class)
object AnalyticsModule {

    @Provides
    @Singleton
    fun provideAnalytics(logger: AppLogger): Analytics =
        if (BuildConfig.DEBUG) LoggingAnalytics(logger) else NoOpAnalytics()

    @Provides
    @Singleton
    fun provideCrashReporter(logger: AppLogger): CrashReporter =
        if (BuildConfig.DEBUG) LoggingCrashReporter(logger) else NoOpCrashReporter()
}
