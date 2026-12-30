package com.flowreel.core.network.interceptor

import com.flowreel.core.network.auth.AuthTokenProvider
import com.flowreel.core.network.auth.RefreshResult
import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.io.IOException
import javax.inject.Inject

/**
 * Section 28/32 — on a 401, refresh the session once and retry.
 *
 * Several requests usually fail together (a screen fires a feed, a creator and
 * a comments request at the same moment). Four things make that safe:
 *
 *  - **One refresh at a time** ([lock]). Refresh tokens are typically
 *    single-use: if every failing request refreshed independently, the first
 *    would win and the rest would present an already-used token, be refused,
 *    and sign the user out of a perfectly good session.
 *  - **Reuse a refresh that already happened.** A request that waited for the
 *    lock compares the token it failed with against the stored one; if they
 *    differ, someone refreshed meanwhile and it simply retries with that.
 *  - **Rejected vs unavailable.** Only a refresh the server *rejected* clears
 *    the session. If it merely couldn't be attempted, this throws an
 *    [IOException] (a network failure for the caller) and keeps the session.
 *  - **At most one retry per request** ([responseCount]) — no loops.
 *
 * The refresh itself is made on a separate client (see [com.flowreel.core.network.api.RefreshApiService]),
 * so it neither re-enters this class nor queues behind the requests waiting for it.
 */
class TokenAuthenticator @Inject constructor(
    private val tokenProvider: AuthTokenProvider,
) : Authenticator {

    private val lock = Any()

    override fun authenticate(route: Route?, response: Response): Request? {
        if (responseCount(response) >= 2) return null

        val failedToken = response.request.header("Authorization")?.removePrefix("Bearer ")?.trim()

        val token: String = synchronized(lock) {
            val current = runBlocking { tokenProvider.getAccessToken() }
            if (current != null && current != failedToken) {
                current // another request refreshed while this one waited for the lock
            } else {
                when (val result = runBlocking { tokenProvider.refreshAccessToken() }) {
                    is RefreshResult.Refreshed -> result.accessToken
                    RefreshResult.Rejected -> {
                        runBlocking { tokenProvider.clearSession() }
                        return null
                    }
                    RefreshResult.Unavailable -> throw IOException("Couldn't refresh the session right now")
                }
            }
        }

        return response.request.newBuilder()
            .header("Authorization", "Bearer $token")
            .build()
    }

    private fun responseCount(response: Response): Int {
        var result = 1
        var prior = response.priorResponse
        while (prior != null) {
            result++
            prior = prior.priorResponse
        }
        return result
    }
}
