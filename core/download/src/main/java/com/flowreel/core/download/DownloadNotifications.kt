package com.flowreel.core.download

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.ForegroundInfo
import com.flowreel.core.common.notification.NotificationChannels

/**
 * Section 38 — notifications for downloads: an ongoing progress notification
 * (which doubles as the foreground-service notification, so Android keeps a
 * long download alive) and a one-off completed/failed one.
 *
 * Notification text carries only the video's title — never a URL, token, or
 * file path (Section 11/39).
 */
internal object DownloadNotifications {

    // Stable per download, so progress and result replace themselves instead
    // of piling up; the result gets its own id so finishing doesn't vanish
    // along with the foreground notification.
    private fun progressId(downloadId: String) = downloadId.hashCode()
    private fun resultId(downloadId: String) = downloadId.hashCode() + 1

    fun foregroundInfo(context: Context, downloadId: String, title: String, bytes: Long, total: Long): ForegroundInfo {
        val notification = progress(context, title, bytes, total)
        val id = progressId(downloadId)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, notification)
        }
    }

    private fun progress(context: Context, title: String, bytes: Long, total: Long): Notification {
        val known = total > 0
        val percent = if (known) ((bytes * 100) / total).toInt().coerceIn(0, 100) else 0
        return NotificationCompat.Builder(context, NotificationChannels.DOWNLOAD_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(title)
            .setContentText(if (known) "Downloading\u2026 $percent%" else "Downloading\u2026")
            .setProgress(100, percent, !known)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openApp(context))
            .build()
    }

    /** Tapping it opens the video — which, being downloaded, plays offline (Section 67). */
    @SuppressLint("MissingPermission") // guarded by areNotificationsEnabled() below
    fun notifyCompleted(context: Context, downloadId: String, title: String) {
        post(
            context,
            resultId(downloadId),
            NotificationCompat.Builder(context, NotificationChannels.DOWNLOAD_RESULTS)
                .setSmallIcon(R.drawable.ic_stat_download)
                .setContentTitle(title)
                .setContentText("Download complete")
                .setAutoCancel(true)
                .setContentIntent(openVideo(context, downloadId))
                .build(),
        )
    }

    @SuppressLint("MissingPermission")
    fun notifyFailed(context: Context, downloadId: String, title: String, reason: String) {
        post(
            context,
            resultId(downloadId),
            NotificationCompat.Builder(context, NotificationChannels.DOWNLOAD_RESULTS)
                .setSmallIcon(R.drawable.ic_stat_download)
                .setContentTitle(title)
                .setContentText("Download failed \u2014 $reason")
                .setAutoCancel(true)
                .setContentIntent(openApp(context))
                .build(),
        )
    }

    @SuppressLint("MissingPermission")
    private fun post(context: Context, id: Int, notification: Notification) {
        val manager = NotificationManagerCompat.from(context)
        // POST_NOTIFICATIONS is a runtime permission on Android 13+; if the
        // user said no (or turned notifications off), quietly don't post.
        if (!manager.areNotificationsEnabled()) return
        manager.notify(id, notification)
    }

    private fun openApp(context: Context): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
            PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

    private fun openVideo(context: Context, videoId: String): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("flowreel://video/$videoId")).setPackage(context.packageName)
        return PendingIntent.getActivity(context, videoId.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
