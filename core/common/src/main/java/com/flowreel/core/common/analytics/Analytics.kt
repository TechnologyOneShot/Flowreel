package com.flowreel.core.common.analytics

import com.flowreel.core.common.logging.AppLogger

/**
 * Section 41 — a vendor-neutral seam for product analytics. NO analytics SDK
 * is bundled: the release binding is [NoOpAnalytics], so a release build sends
 * nothing anywhere until you choose a vendor and implement this interface.
 * `PRIVACY.md` must be updated at the same time.
 *
 * Privacy is enforced by the *shape* of [AnalyticsEvent], not by promises: its
 * parameters are a few booleans, counts, and route templates — there is
 * nowhere to put a video id, a user id, a search query, or a comment.
 */
interface Analytics {
    fun log(event: AnalyticsEvent)
}

sealed interface AnalyticsEvent {
    val name: String
    val params: Map<String, String>

    /** [route] is the navigation *template* (`watch/{videoId}`), never a concrete URL, so it carries no ids. */
    data class ScreenView(val route: String?) : AnalyticsEvent {
        override val name = "screen_view"
        override val params = mapOf("route" to (route ?: "unknown"))
    }

    data class SignIn(val success: Boolean) : AnalyticsEvent {
        override val name = "sign_in"
        override val params = mapOf("success" to success.toString())
    }

    data class DownloadFinished(val success: Boolean) : AnalyticsEvent {
        override val name = "download_finished"
        override val params = mapOf("success" to success.toString())
    }
}

class NoOpAnalytics : Analytics {
    override fun log(event: AnalyticsEvent) = Unit
}

/** Debug builds only: shows in logcat what *would* be recorded, so privacy can be reviewed by eye. */
class LoggingAnalytics(private val logger: AppLogger) : Analytics {
    override fun log(event: AnalyticsEvent) = logger.d("Analytics", "${event.name} ${event.params}")
}

/**
 * Section 30 — where a non-fatal error would be reported. As with [Analytics],
 * there is no vendor SDK; release does nothing. A crash reporter must never be
 * handed tokens, URLs with credentials, or user content — pass the throwable
 * and a short static [context] only.
 */
interface CrashReporter {
    fun recordNonFatal(throwable: Throwable, context: String? = null)
}

class NoOpCrashReporter : CrashReporter {
    override fun recordNonFatal(throwable: Throwable, context: String?) = Unit
}

class LoggingCrashReporter(private val logger: AppLogger) : CrashReporter {
    override fun recordNonFatal(throwable: Throwable, context: String?) =
        logger.e("CrashReporter", context ?: "non-fatal", throwable)
}
