package com.flowreel.core.network.auth

/**
 * What the network layer needs from session state, and nothing more — it can
 * read the current access token and ask for a refresh, but it never sees a
 * refresh token or writes session state directly. That discipline lives in
 * :core:data's AuthTokenStore, the only real implementation of this
 * interface (Section 39/44).
 */
interface AuthTokenProvider {
    suspend fun getAccessToken(): String?

    /** See [RefreshResult] — "no" and "couldn't ask" are different answers. */
    suspend fun refreshAccessToken(): RefreshResult

    suspend fun clearSession()
}

/**
 * The outcome of a refresh attempt. It is three-valued because the two kinds
 * of failure demand opposite reactions: a rejected refresh token means the
 * session is over and the user must sign in again, while a refresh that merely
 * couldn't be attempted (offline, timeout, server error) must leave the session
 * alone. Collapsing them into `null`, as before, signed people out for walking
 * into a lift.
 */
sealed interface RefreshResult {
    class Refreshed(val accessToken: String) : RefreshResult {
        // Redacted: nothing that logs a result by accident may leak a token (Section 44).
        override fun toString(): String = "Refreshed(redacted)"
    }

    /** The server refused the refresh token (revoked, expired, unknown). The session is over. */
    data object Rejected : RefreshResult

    /** Couldn't find out (no network, timeout, 5xx, 429). The session may be perfectly good. */
    data object Unavailable : RefreshResult
}
