package com.flowreel.app

import android.app.Application
import android.os.StrictMode
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.flowreel.core.common.notification.NotificationChannels
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * Section 6/18/27 — one global Coil [ImageLoader] for every `AsyncImage` in
 * the app, with crossfade on by default (Section 6's "progressively load
 * images"). Coil handles decode-at-display-size and request cancellation on
 * scroll-away itself (Rule 8/10/64) — nothing here needs to configure that
 * manually.
 *
 * Section 14 (Phase 5) — [Configuration.Provider] replaces WorkManager's
 * default, automatic initialization (disabled in the manifest — see its doc
 * comment) with one that uses Hilt's [HiltWorkerFactory], which is what lets
 * `DownloadWorker` (a `@HiltWorker` in :core:download) receive its injected
 * `DownloadDao`/`OkHttpClient` instead of needing a no-arg constructor.
 */
@HiltAndroidApp
class FlowreelApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        if (BuildConfig.DEBUG) enableStrictMode()
        super.onCreate() // Hilt's injection happens here
        // Channels must exist before the first notification is posted; creating
        // them is idempotent, so doing it on every start is the normal pattern.
        NotificationChannels.register(this)
    }

    /**
     * Rule 4 (no blocking work on the main thread) is easy to state and easy to
     * break by accident; in debug builds the platform reports every disk or
     * network access on the main thread, and every leaked closable, to logcat.
     * Log-only on purpose — a violation should be visible, not fatal. Never on in release.
     */
    private fun enableStrictMode() {
        StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectLeakedSqlLiteObjects()
                .detectActivityLeaks()
                .penaltyLog()
                .build(),
        )
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory()) }
            .crossfade(true)
            .build()
}
