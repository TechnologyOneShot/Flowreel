package com.flowreel.core.network.api

import com.flowreel.core.network.dto.RefreshTokenRequestDto
import com.flowreel.core.network.dto.TokenPairDto
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * The token-refresh call, kept off [FlowreelApiService] because it must be
 * served by a different OkHttp client: one with its own dispatcher and with no
 * auth interceptor or authenticator. Three reasons, all of which bit the
 * original single-client design:
 *
 *  1. A 401 *on the refresh call* must not itself trigger a refresh (recursion).
 *  2. OkHttp allows only 5 concurrent requests per host by default. If five
 *     requests are parked in the authenticator waiting for a refresh, a refresh
 *     sharing their dispatcher can never get a slot — a deadlock.
 *  3. It must not carry the (just-rejected) access token.
 */
interface RefreshApiService {
    @POST("auth/refresh")
    suspend fun refreshToken(@Body body: RefreshTokenRequestDto): TokenPairDto
}
