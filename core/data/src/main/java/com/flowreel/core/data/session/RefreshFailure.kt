package com.flowreel.core.data.session

import com.flowreel.core.network.ApiException
import com.flowreel.core.network.auth.RefreshResult

/**
 * Decides whether a failed refresh means "the session is over" or merely
 * "couldn't find out". Only the server explicitly refusing the refresh token
 * (400 `invalid_grant`, 401, 403) ends a session; everything else — offline,
 * timeout, 429, 5xx, an unparsable body — leaves it alone.
 */
internal fun Throwable.toRefreshFailure(): RefreshResult =
    if (this is ApiException && httpCode in REJECTION_CODES) RefreshResult.Rejected else RefreshResult.Unavailable

private val REJECTION_CODES = setOf(400, 401, 403)
