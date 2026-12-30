package com.flowreel.core.network

import com.flowreel.core.network.demo.HttpDemoProbe
import com.google.common.truth.Truth.assertThat
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * The real probe against a real local HTTP server: what comes back on the wire decides the result. Short timeouts
 * keep the failing cases fast; the production client uses 3 s / 3 s / 5 s.
 */
class HttpDemoProbeTest {

    private val server = MockWebServer()
    private val probe = HttpDemoProbe(
        OkHttpClient.Builder()
            .connectTimeout(500, TimeUnit.MILLISECONDS)
            .readTimeout(300, TimeUnit.MILLISECONDS)
            .callTimeout(1_500, TimeUnit.MILLISECONDS)
            .build(),
    )

    @Before fun setUp() = server.start()
    @After fun tearDown() = server.close()

    private fun url() = server.url("/video.mp4").toString()

    private fun respond(code: Int, vararg headers: Pair<String, String>) {
        val b = MockResponse.Builder().code(code).body("x")
        headers.forEach { (k, v) -> b.addHeader(k, v) }
        server.enqueue(b.build())
    }

    @Test
    fun `HTTP 206 with a valid Content-Range is reachable and supports Range`() {
        respond(206, "Content-Type" to "video/mp4", "Content-Range" to "bytes 0-0/1048576")

        val r = probe.probe(url())

        assertThat(r.reachable).isTrue()
        assertThat(r.rangeSupported).isTrue()
        val sent = server.takeRequest()
        assertThat(sent.headers["Range"]).isEqualTo("bytes=0-0")          // it really asked for one byte
    }

    @Test
    fun `HTTP 200 means the server ignored Range - reachable but not seekable`() {
        respond(200, "Content-Type" to "video/mp4")

        val r = probe.probe(url())

        assertThat(r.reachable).isTrue()
        assertThat(r.rangeSupported).isFalse()
    }

    @Test
    fun `HTTP 206 with no Content-Range is not trusted for Range`() {
        respond(206, "Content-Type" to "video/mp4")

        val r = probe.probe(url())

        assertThat(r.reachable).isTrue()
        assertThat(r.rangeSupported).isFalse()
    }

    @Test
    fun `HTTP 404 and 500 are unreachable`() {
        respond(404)
        assertThat(probe.probe(url()).reachable).isFalse()
        respond(500)
        assertThat(probe.probe(url()).reachable).isFalse()
    }

    @Test
    fun `an HTML error page served with status 200 is not a video`() {
        respond(200, "Content-Type" to "text/html")

        assertThat(probe.probe(url()).reachable).isFalse()
    }

    @Test
    fun `a server that never answers times out as unreachable instead of hanging`() {
        server.enqueue(MockResponse.Builder().code(200).headersDelay(5, TimeUnit.SECONDS).build())

        val started = System.nanoTime()
        val r = probe.probe(url())
        val tookMs = (System.nanoTime() - started) / 1_000_000

        assertThat(r.reachable).isFalse()
        assertThat(r.failure).contains("timed out")
        assertThat(tookMs).isLessThan(2_500)
    }

    @Test
    fun `a DNS failure is unreachable with a DNS reason`() {
        val r = probe.probe("http://no-such-host.invalid/video.mp4")        // .invalid is guaranteed never to resolve

        assertThat(r.reachable).isFalse()
        assertThat(r.failure).contains("DNS")
    }

    @Test
    fun `a closed port is unreachable`() {
        val dead = url()
        server.close()

        assertThat(probe.probe(dead).reachable).isFalse()
    }

    @Test
    fun `a malformed URL is unreachable rather than a crash`() {
        assertThat(probe.probe("not a url").reachable).isFalse()
    }
}
