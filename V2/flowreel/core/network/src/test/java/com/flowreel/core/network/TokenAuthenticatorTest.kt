package com.flowreel.core.network

import com.flowreel.core.network.api.RefreshApiService
import com.flowreel.core.network.auth.AuthTokenProvider
import com.flowreel.core.network.auth.RefreshResult
import com.flowreel.core.network.di.NetworkFactory
import com.flowreel.core.network.dto.RefreshTokenRequestDto
import com.flowreel.core.network.interceptor.ResponseValidationInterceptor
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class TokenAuthenticatorTest {

    private val server = MockWebServer()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.shutdown()

    // A getter, not a val: a MockResponse body is stream-backed, so one instance
    // handed out by a dispatcher on every call could arrive empty the second time.
    private val expired: MockResponse
        get() = jsonResponse(401, """{"code":"token_expired","message":"Token expired"}""")

    /** 200 only for the fresh token; anything else is "expired". */
    private fun acceptOnlyFreshToken() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.headers["Authorization"] == "Bearer fresh") jsonResponse(200, videoJson()) else expired
        }
    }

    @Test
    fun `a 401 refreshes once and retries with the new token`() = runBlocking {
        val provider = FakeTokenProvider("stale") { RefreshResult.Refreshed("fresh") }
        acceptOnlyFreshToken()

        val video = apiFor(server, provider).getVideo("v1")

        assertThat(video.id).isEqualTo("v1")
        assertThat(provider.refreshCalls.get()).isEqualTo(1)
        assertThat(server.requestCount).isEqualTo(2) // the stale attempt, then the retry
    }

    @Test
    fun `a refresh the server rejected ends the session and surfaces the 401`() = runBlocking {
        val provider = FakeTokenProvider("stale") { RefreshResult.Rejected }
        acceptOnlyFreshToken()

        val failure = runCatching { apiFor(server, provider).getVideo("v1") }.exceptionOrNull()

        assertThat(failure).isInstanceOf(ApiException::class.java)
        assertThat((failure as ApiException).httpCode).isEqualTo(401)
        assertThat(provider.clearCalls.get()).isEqualTo(1)
        assertThat(server.requestCount).isEqualTo(1) // no retry without a token
    }

    @Test
    fun `a refresh that could not be attempted keeps the session`() = runBlocking {
        // Being offline (or the server being down) while refreshing says nothing about
        // whether the session is good; it used to sign the user out.
        val provider = FakeTokenProvider("stale") { RefreshResult.Unavailable }
        acceptOnlyFreshToken()

        val failure = runCatching { apiFor(server, provider).getVideo("v1") }.exceptionOrNull()

        assertThat(failure).isInstanceOf(IOException::class.java)
        assertThat(failure).isNotInstanceOf(ApiException::class.java) // a network failure, not "your token is bad"
        assertThat(provider.clearCalls.get()).isEqualTo(0)
        assertThat(provider.token).isEqualTo("stale")
    }

    @Test
    fun `it retries at most once if the new token is refused too`() = runBlocking {
        val provider = FakeTokenProvider("stale") { RefreshResult.Refreshed("also-bad") }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = expired
        }

        val failure = runCatching { apiFor(server, provider).getVideo("v1") }.exceptionOrNull()

        assertThat((failure as ApiException).httpCode).isEqualTo(401)
        assertThat(server.requestCount).isEqualTo(2) // not an endless loop
        assertThat(provider.refreshCalls.get()).isEqualTo(1)
    }

    @Test(timeout = 30_000)
    fun `many requests failing together trigger exactly one refresh`() = runBlocking {
        // Refresh tokens are usually single-use: if each of these refreshed on its own,
        // the first would win and the rest would be refused and sign the user out.
        val provider = FakeTokenProvider("stale") {
            Thread.sleep(150) // widen the race window so unlocked code reliably overlaps
            RefreshResult.Refreshed("fresh")
        }
        acceptOnlyFreshToken()
        val api = apiFor(server, provider)

        val videos = coroutineScope { (1..8).map { async(Dispatchers.IO) { api.getVideo("v$it") } }.awaitAll() }

        assertThat(videos).hasSize(8)
        assertThat(provider.refreshCalls.get()).isEqualTo(1)
        assertThat(provider.clearCalls.get()).isEqualTo(0)
    }

    /** A provider that refreshes over real HTTP through the production refresh client — the shape AuthTokenStore has. */
    private class HttpRefreshProvider(private val refreshApi: RefreshApiService) : AuthTokenProvider {
        @Volatile var token: String? = "stale"
        val refreshCalls = AtomicInteger()

        override suspend fun getAccessToken(): String? = token

        override suspend fun refreshAccessToken(): RefreshResult = try {
            refreshCalls.incrementAndGet()
            val tokens = refreshApi.refreshToken(RefreshTokenRequestDto("refresh-token"))
            token = tokens.accessToken
            RefreshResult.Refreshed(tokens.accessToken)
        } catch (e: ApiException) {
            RefreshResult.Rejected
        } catch (e: IOException) {
            RefreshResult.Unavailable
        }

        override suspend fun clearSession() {
            token = null
        }
    }

    @Test(timeout = 30_000)
    fun `refreshing over its own client cannot deadlock behind the requests waiting for it`() = runBlocking {
        // OkHttp allows 5 concurrent requests per host. With more than 5 parked in the
        // authenticator, a refresh sharing their dispatcher could never get a slot: a
        // permanent hang. 12 > 5 here, so this test would time out under that design.
        val json = NetworkFactory.json()
        val refreshApi = NetworkFactory.retrofit(
            NetworkFactory.refreshClient(ResponseValidationInterceptor(json)),
            json,
            server.url("/v1/").toString(),
        ).create(RefreshApiService::class.java)
        val provider = HttpRefreshProvider(refreshApi)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/v1/auth/refresh" ->
                    jsonResponse(200, """{"accessToken":"fresh","refreshToken":"r2","expiresInSeconds":3600}""")
                request.headers["Authorization"] == "Bearer fresh" -> jsonResponse(200, videoJson())
                else -> expired
            }
        }
        val api = apiFor(server, provider)

        val videos = coroutineScope { (1..12).map { async(Dispatchers.IO) { api.getVideo("v$it") } }.awaitAll() }

        assertThat(videos).hasSize(12)
        assertThat(provider.refreshCalls.get()).isEqualTo(1)
    }

    @Test
    fun `the refresh call never carries the access token it is replacing`() = runBlocking {
        val json = NetworkFactory.json()
        val refreshApi = NetworkFactory.retrofit(
            NetworkFactory.refreshClient(ResponseValidationInterceptor(json)),
            json,
            server.url("/v1/").toString(),
        ).create(RefreshApiService::class.java)
        server.enqueue(jsonResponse(200, """{"accessToken":"a","refreshToken":"b","expiresInSeconds":60}"""))

        refreshApi.refreshToken(RefreshTokenRequestDto("r"))

        val request = server.takeRequest()
        assertThat(request.path).isEqualTo("/v1/auth/refresh")
        assertThat(request.headers["Authorization"]).isNull()
    }
}
