package com.flowreel.core.common.notification

import android.content.Context
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat

/**
 * Section 38 — notification categories the user can control individually in
 * system Settings → Apps → Flowreel → Notifications (Settings has a row that
 * opens exactly that page). Lives in :core:common so :app can register them
 * at startup and :core:download can post to them without either depending on
 * the other.
 *
 * Only channels something actually posts to are registered: a channel with no
 * sender is just a dead switch in system settings. "New uploads" is absent on
 * purpose — it needs a push service (see ARCHITECTURE.md, Phase 6b).
 *
 * Playback has its own channel too, but Media3's `MediaSessionService`
 * creates and owns that one.
 */
object NotificationChannels {
    const val DOWNLOAD_PROGRESS = "download_progress"
    const val DOWNLOAD_RESULTS = "download_results"

    fun register(context: Context) {
        NotificationManagerCompat.from(context).createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(DOWNLOAD_PROGRESS, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName("Download progress")
                    .setDescription("Shown while a video is downloading.")
                    .setShowBadge(false)
                    .build(),
                NotificationChannelCompat.Builder(DOWNLOAD_RESULTS, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName("Download results")
                    .setDescription("Tells you when a download finishes or fails.")
                    .build(),
            ),
        )
    }
}
