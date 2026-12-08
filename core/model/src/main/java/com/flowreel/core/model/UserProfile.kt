package com.flowreel.core.model

/**
 * What the UI is allowed to know about the signed-in user. Tokens and
 * session internals never leave :core:data / :core:network — see
 * Section 39/44.
 */
data class UserProfile(
    val id: String,
    val displayName: String,
    val avatarUrl: String?,
    val isSignedIn: Boolean,
)
