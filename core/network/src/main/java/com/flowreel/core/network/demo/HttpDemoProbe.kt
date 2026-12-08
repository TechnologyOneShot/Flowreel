package com.flowreel.core.network.demo

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The real probe, run on the user's device: a one-byte ranged GET (which also shows whether the host honours
 * Range). Runs on a background thread, never the main thread. Hard timeouts keep a dead host from stalling
 * anything: connect 3 s, read 3 s, whole call 5 s.
 *
 * Every failure becomes an "unreachable" result with the reason, so the feed degrades to the bundled clips
 * instead of crashing or claiming a video is playable.
 */
class HttpDemoProbe(private val client: OkHttpClient = defaultClient()) : DemoProbe {

    override fun probe(url: String): ProbeResult = try {
        val request = Request.Builder().url(url).header("Range", "bytes=0-0").header("Accept-Encoding", "identity").build()
        client.newCall(request).execute().use { response ->
            ProbeEvaluator.evaluate(response.code, response.header("Content-Type"), response.header("Content-Range"))
        }
    } catch (e: IllegalArgumentException) {
        ProbeResult.unreachable("not a valid URL")
    } catch (e: UnknownHostException) {
        ProbeResult.unreachable("DNS lookup failed")
    } catch (e: SocketTimeoutException) {
        ProbeResult.unreachable("timed out")
    } catch (e: InterruptedIOException) {
        ProbeResult.unreachable("timed out")
    } catch (e: ConnectException) {
        ProbeResult.unreachable("connection refused")
    } catch (e: IOException) {
        ProbeResult.unreachable(e.message ?: "network error")
    }

    companion object {
        const val CONNECT_TIMEOUT_SECONDS = 3L
        const val READ_TIMEOUT_SECONDS = 3L
        const val CALL_TIMEOUT_SECONDS = 5L

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }
}
