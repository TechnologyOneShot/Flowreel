package com.flowreel.core.network

import com.flowreel.core.network.api.FlowreelApiService
import com.flowreel.core.network.auth.AuthTokenProvider
import com.flowreel.core.network.auth.RefreshResult
import com.flowreel.core.network.di.NetworkFactory
import com.flowreel.core.network.interceptor.AuthInterceptor
import com.flowreel.core.network.interceptor.ResponseValidationInterceptor
import com.flowreel.core.network.interceptor.TokenAuthenticator
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.atomic.AtomicInteger

internal fun jsonResponse(code: Int, body: String): MockResponse =
    MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

internal fun emptyResponse(code: Int): MockResponse = MockResponse.Builder().code(code).build()

/** The REAL production client stack ([NetworkFactory]) pointed at a MockWebServer — not a hand-copied imitation. */
internal fun apiFor(server: MockWebServer, provider: AuthTokenProvider): FlowreelApiService {
    val json = NetworkFactory.json()
    val client = NetworkFactory.client(
        authInterceptor = AuthInterceptor(provider),
        responseValidationInterceptor = ResponseValidationInterceptor(json),
        authenticator = TokenAuthenticator(provider),
        loggingLevel = HttpLoggingInterceptor.Level.NONE,
    )
    return NetworkFactory.retrofit(client, json, server.url("/v1/").toString()).create(FlowreelApiService::class.java)
}

/** A session whose refresh outcome the test controls, and which counts how often it was asked. */
internal class FakeTokenProvider(
    @Volatile var token: String?,
    private val onRefresh: () -> RefreshResult = { RefreshResult.Unavailable },
) : AuthTokenProvider {
    val refreshCalls = AtomicInteger()
    val clearCalls = AtomicInteger()

    override suspend fun getAccessToken(): String? = token

    override suspend fun refreshAccessToken(): RefreshResult {
        refreshCalls.incrementAndGet()
        val result = onRefresh()
        if (result is RefreshResult.Refreshed) token = result.accessToken
        return result
    }

    override suspend fun clearSession() {
        clearCalls.incrementAndGet()
        token = null
    }
}

internal const val ALL_CAPABILITIES =
    """{"streamOnly":false,"backgroundPlaybackAllowed":true,"pipAllowed":true,"offlineAllowed":true,""" +
        """"downloadToDeviceAllowed":true,"captionsAvailable":true,"availableQualities":["Q720P"],"adsEnabled":false}"""

/** A valid video payload; pass `capabilities = null` to omit the block entirely. */
internal fun videoJson(id: String = "v1", capabilities: String? = ALL_CAPABILITIES, extra: String = ""): String =
    """{"id":"$id","title":"t","description":"d","thumbnailUrl":"u","durationMillis":1000,"creatorId":"c1",""" +
        """"creatorName":"n","creatorAvatarUrl":"a","viewCount":1,"likeCount":1,"publishedAt":1,""" +
        """"category":"MUSIC","providerType":"FIRST_PARTY"${if (capabilities != null) ""","capabilities":$capabilities""" else ""}$extra}"""
