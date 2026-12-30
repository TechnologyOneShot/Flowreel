package com.flowreel.app.di

import com.flowreel.app.BuildConfig
import com.flowreel.core.common.logging.AppLogger
import com.flowreel.core.common.logging.LogcatAppLogger
import com.flowreel.core.common.logging.NoOpAppLogger
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Section 44 — release builds never log through logcat; debug builds do. */
@Module
@InstallIn(SingletonComponent::class)
object LoggerModule {
    @Provides
    @Singleton
    fun provideAppLogger(): AppLogger =
        if (BuildConfig.DEBUG) LogcatAppLogger() else NoOpAppLogger()
}
