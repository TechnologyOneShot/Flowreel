package com.flowreel.core.common.di

import com.flowreel.core.common.dispatcher.DispatcherProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

/**
 * Section 13/17 — for the narrow class of writes that must survive past a
 * ViewModel's own lifetime (e.g. flushing final playback progress when the
 * user navigates away from Watch): `viewModelScope`'s backing Job is already
 * cancelled by the time `onCleared()` runs (AndroidX ViewModel closes its
 * Closeables before invoking `onCleared()`), so it cannot be used there.
 * Everything else in the app keeps using `viewModelScope` and normal
 * structured concurrency — this scope exists for this one well-understood
 * exception, not as a general escape hatch.
 */
@Module
@InstallIn(SingletonComponent::class)
object ApplicationScopeModule {
    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(dispatchers: DispatcherProvider): CoroutineScope =
        CoroutineScope(SupervisorJob() + dispatchers.default)
}
