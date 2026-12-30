package com.flowreel.core.ui.util

import com.flowreel.core.model.error.DomainError

/**
 * Section 29 — every [DomainError] becomes plain language exactly once,
 * here. No screen shows a raw exception message, an HTTP status code, or a
 * stack trace.
 */
fun DomainError.toUserMessage(): String = when (this) {
    is DomainError.Network -> if (isTimeout) "The request timed out. Please try again." else "Couldn't connect. Check your internet connection and try again."
    is DomainError.Auth -> "Your session expired. Please sign in again."
    is DomainError.Playback -> "This video can't be played right now."
    is DomainError.Download -> "Download is not allowed for this video."
    is DomainError.Permission -> "You don't have access to this content."
    is DomainError.Quota -> "Too many requests — please slow down and try again shortly."
    is DomainError.NotFound -> "This content is unavailable."
    is DomainError.ProviderRestriction -> "This content can't play the way you requested."
    is DomainError.Storage -> "Storage is full."
    is DomainError.Unknown -> "Something went wrong. Please try again."
}
