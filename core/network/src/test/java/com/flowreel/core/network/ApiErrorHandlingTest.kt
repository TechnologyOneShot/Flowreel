package com.flowreel.core.network

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

class ApiErrorHandlingTest {

    private val server = MockWebServer()
    private val uncaught = CopyOnWriteArrayList<Throwable>()
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    @Before
    fun setUp() {
        // OkHttp re-throws what it can't deliver on its own dispatcher thread; a
        // default handler is the only way a test can see that happen.
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> uncaught += error }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
    }

    private val api by lazy { apiFor(server, FakeTokenProvider(token = null)) }

    @Test
    fun `a 404 reaches the caller as an ApiException and does not crash the process`() = runBlocking {
        server.enqueue(jsonResponse(404, """{"code":"not_found","message":"No such video"}"""))

        val failure = runCatching { api.getVideo("v1") }.exceptionOrNull()

        assertThat(failure).isInstanceOf(ApiException::class.java)
        failure as ApiException
        assertThat(failure.httpCode).isEqualTo(404)
        assertThat(failure.errorCode).isEqualTo("not_found")
        assertThat(failure.message).isEqualTo("No such video")
        // This is the regression the whole test exists for: with ApiException a plain
        // Exception, the line above still passed, but an uncaught exception was thrown
        // on OkHttp's dispatcher thread a moment later — a process crash on Android.
        delay(300)
        assertThat(uncaught).isEmpty()
    }

    @Test
    fun `ApiException is an IOException, the only exception OkHttp allows out of an interceptor`() {
        assertThat(IOException::class.java.isAssignableFrom(ApiException::class.java)).isTrue()
    }

    @Test
    fun `a 429 carries the server's retry guidance`() = runBlocking {
        server.enqueue(jsonResponse(429, """{"code":"quota","message":"Slow down","retryAfterSeconds":30}"""))

        val failure = runCatching { api.getVideo("v1") }.exceptionOrNull() as ApiException

        assertThat(failure.httpCode).isEqualTo(429)
        assertThat(failure.retryAfterSeconds).isEqualTo(30L)
    }

    @Test
    fun `an error with a non-JSON body still becomes an ApiException with a generic message`() = runBlocking {
        server.enqueue(MockResponseHtml.badGateway())

        val failure = runCatching { api.getVideo("v1") }.exceptionOrNull() as ApiException

        assertThat(failure.httpCode).isEqualTo(502)
        assertThat(failure.errorCode).isNull()
        assertThat(failure.message).isEqualTo("Request failed with HTTP 502")
    }

    @Test
    fun `a 5xx does not crash either`() = runBlocking {
        server.enqueue(jsonResponse(503, """{"code":"down","message":"Maintenance"}"""))

        runCatching { api.getVideo("v1") }
        delay(300)

        assertThat(uncaught).isEmpty()
    }

    @Test
    fun `a successful response is decoded and passes through`() = runBlocking {
        server.enqueue(jsonResponse(200, videoJson(id = "abc")))

        assertThat(api.getVideo("abc").id).isEqualTo("abc")
    }
}

private object MockResponseHtml {
    fun badGateway() = mockwebserver3.MockResponse.Builder()
        .code(502)
        .addHeader("Content-Type", "text/html")
        .body("<html>Bad gateway</html>")
        .build()
}
