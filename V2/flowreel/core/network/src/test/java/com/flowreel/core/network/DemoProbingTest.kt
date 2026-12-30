package com.flowreel.core.network

import com.flowreel.core.network.demo.DemoCatalog
import com.flowreel.core.network.demo.DemoProbe
import com.flowreel.core.network.demo.ProbeCache
import com.flowreel.core.network.demo.ProbeEvaluator
import com.flowreel.core.network.demo.ProbeResult
import com.flowreel.core.network.demo.StreamResolver
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class DemoProbingTest {

    // -------------------------------------------------------------- ProbeEvaluator: status / header shapes

    @Test
    fun `206 with a valid Content-Range is reachable and range-capable`() {
        val r = ProbeEvaluator.evaluate(206, "video/mp4", "bytes 0-0/1048576")

        assertThat(r.reachable).isTrue()
        assertThat(r.rangeSupported).isTrue()
    }

    @Test
    fun `206 with an unknown total length is accepted`() {
        assertThat(ProbeEvaluator.evaluate(206, "video/mp4", "bytes 0-0/*").rangeSupported).isTrue()
    }

    @Test
    fun `206 without a valid Content-Range is reachable but NOT trusted for Range`() {
        for (bad in listOf(null, "", "bytes 0-0", "bytes 5-9/100", "bytes 0-0/0", "bytes 0-0/abc", "items 0-0/9", "bytes 0-99999999999999999999/5")) {
            val r = ProbeEvaluator.evaluate(206, "video/mp4", bad)
            assertThat(r.reachable).isTrue()
            assertThat(r.rangeSupported).isFalse()
        }
    }

    @Test
    fun `200 means the server ignored Range - playable, not seekable or resumable`() {
        val r = ProbeEvaluator.evaluate(200, "video/mp4", null)

        assertThat(r.reachable).isTrue()
        assertThat(r.rangeSupported).isFalse()
    }

    @Test
    fun `404, other client and server errors, redirects that reach us, and 204 are unreachable`() {
        for (code in listOf(204, 301, 302, 400, 401, 403, 404, 410, 416, 429, 500, 502, 503, 504)) {
            val r = ProbeEvaluator.evaluate(code, "video/mp4", null)
            assertThat(r.reachable).isFalse()
            assertThat(r.failure).contains("$code")
        }
    }

    @Test
    fun `an error page served with 200 or 206 is not a video`() {
        for (type in listOf("text/html; charset=utf-8", "text/plain", "application/json", "application/xml")) {
            assertThat(ProbeEvaluator.evaluate(200, type, null).reachable).isFalse()
            assertThat(ProbeEvaluator.evaluate(206, type, "bytes 0-0/10").reachable).isFalse()
        }
        assertThat(ProbeEvaluator.evaluate(200, "application/octet-stream", null).reachable).isTrue()
        assertThat(ProbeEvaluator.evaluate(200, null, null).reachable).isTrue()
    }

    // -------------------------------------------------------------- ProbeCache: expiry

    @Test
    fun `a successful result is trusted for a long time, then expires`() {
        var now = 0L
        val cache = ProbeCache({ now }, positiveTtlMs = 600_000, negativeTtlMs = 45_000)
        cache.put("u", ProbeResult(true, true, null))

        now = 599_999
        assertThat(cache.get("u")).isNotNull()
        now = 600_000
        assertThat(cache.get("u")).isNull()
    }

    @Test
    fun `a failure is remembered only briefly, so a recovered host comes back soon but is not hammered`() {
        var now = 0L
        val cache = ProbeCache({ now }, positiveTtlMs = 600_000, negativeTtlMs = 45_000)
        cache.put("u", ProbeResult.unreachable("HTTP 404"))

        now = 44_999
        assertThat(cache.get("u")).isNotNull()
        now = 45_000
        assertThat(cache.get("u")).isNull()
    }

    // -------------------------------------------------------------- StreamResolver

    private val direct = Executor { it.run() }
    private val remote = DemoCatalog.videos.first { !it.isLocal && it.streamCandidates.size > 1 }   // Big Buck Bunny: 3 mirrors
    private val single = DemoCatalog.videos.first { !it.isLocal && it.streamCandidates.size == 1 }

    private class CountingProbe(val answer: (String) -> ProbeResult) : DemoProbe {
        val urls = CopyOnWriteArrayList<String>()
        override fun probe(url: String): ProbeResult { urls += url; return answer(url) }
    }

    private fun ok(range: Boolean = true) = ProbeResult(true, range, null)

    @Test
    fun `the same URL is not probed twice while its answer is fresh`() {
        val probe = CountingProbe { ok() }
        val resolver = StreamResolver(probe, ProbeCache({ 0L }), direct)

        resolver.requestProbes(listOf(single))
        resolver.requestProbes(listOf(single))
        resolver.requestProbes(listOf(single))

        assertThat(probe.urls).hasSize(1)
        assertThat(resolver.cachedStream(single)).isNotNull()
    }

    @Test
    fun `a URL that just failed is not probed again until the failure expires`() {
        var now = 0L
        val probe = CountingProbe { ProbeResult.unreachable("HTTP 404") }
        val resolver = StreamResolver(probe, ProbeCache({ now }, negativeTtlMs = 45_000), direct)

        resolver.requestProbes(listOf(single))
        resolver.requestProbes(listOf(single))
        assertThat(probe.urls).hasSize(1)

        now = 46_000
        resolver.requestProbes(listOf(single))
        assertThat(probe.urls).hasSize(2)
    }

    @Test
    fun `a video that is not probed yet is not playable`() {
        val resolver = StreamResolver(CountingProbe { ok() }, ProbeCache({ 0L }), direct)

        assertThat(resolver.cachedStream(remote)).isNull()
    }

    @Test
    fun `an unreachable video is never reported as playable`() {
        val resolver = StreamResolver(CountingProbe { ProbeResult.unreachable("DNS lookup failed") }, ProbeCache({ 0L }), direct)

        resolver.requestProbes(listOf(remote))

        assertThat(resolver.cachedStream(remote)).isNull()
    }

    @Test
    fun `mirrors are tried in order and the first that answers wins`() {
        val probe = CountingProbe { url -> if (url == remote.streamCandidates[1]) ok(range = false) else ProbeResult.unreachable("HTTP 404") }
        val resolver = StreamResolver(probe, ProbeCache({ 0L }), direct)

        resolver.requestProbes(listOf(remote))

        val stream = resolver.cachedStream(remote)
        assertThat(stream?.url).isEqualTo(remote.streamCandidates[1])
        assertThat(stream?.rangeSupported).isFalse()                 // playable, but not seekable/resumable
        assertThat(probe.urls).containsExactly(remote.streamCandidates[0], remote.streamCandidates[1]).inOrder()   // stopped at the first success
    }

    @Test
    fun `reachability and Range support are independent facts`() {
        val resolver = StreamResolver(CountingProbe { ok(range = false) }, ProbeCache({ 0L }), direct)

        resolver.requestProbes(listOf(single))

        val stream = resolver.cachedStream(single)
        assertThat(stream).isNotNull()                               // reachable
        assertThat(stream?.rangeSupported).isFalse()                 // yet no Range
    }

    @Test
    fun `a probe that throws is recorded as a failure and never escapes`() {
        val resolver = StreamResolver(CountingProbe { throw IllegalStateException("boom") }, ProbeCache({ 0L }), direct)

        resolver.requestProbes(listOf(remote, single))               // must not throw
        resolver.awaitProbes(listOf(remote, single), 100)

        assertThat(resolver.cachedStream(remote)).isNull()
        assertThat(resolver.cachedStream(single)).isNull()
    }

    @Test
    fun `bundled videos are never probed`() {
        val probe = CountingProbe { ok() }
        val resolver = StreamResolver(probe, ProbeCache({ 0L }), direct)

        resolver.requestProbes(DemoCatalog.videos.filter { it.isLocal })

        assertThat(probe.urls).isEmpty()
    }

    @Test
    fun `a file removed after a successful probe is noticed when playback revalidates`() {
        var removed = false
        val resolver = StreamResolver(CountingProbe { if (removed) ProbeResult.unreachable("HTTP 404") else ok() }, ProbeCache({ 0L }), direct)
        resolver.requestProbes(listOf(single))
        assertThat(resolver.cachedStream(single)).isNotNull()        // looked fine in the feed

        removed = true

        assertThat(resolver.revalidate(single)).isNull()             // playback must not be handed a dead URL
    }

    @Test
    fun `revalidation falls through to the next mirror when the first is gone`() {
        val probe = CountingProbe { url -> if (url == remote.streamCandidates[0]) ProbeResult.unreachable("HTTP 404") else ok() }
        val resolver = StreamResolver(probe, ProbeCache({ 0L }), direct)

        assertThat(resolver.revalidate(remote)?.url).isEqualTo(remote.streamCandidates[1])
    }

    @Test
    fun `waiting for probes is bounded, so a slow host cannot stall the first feed`() {
        val release = CountDownLatch(1)
        val pool = Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }
        val resolver = StreamResolver(CountingProbe { release.await(); ok() }, ProbeCache({ 0L }), pool)
        resolver.requestProbes(listOf(single))

        val started = System.nanoTime()
        resolver.awaitProbes(listOf(single), maxWaitMs = 150)
        val waitedMs = (System.nanoTime() - started) / 1_000_000

        val listedWhileSlow = resolver.cachedStream(single)           // read BEFORE the probe is allowed to finish
        release.countDown()
        pool.shutdown()
        assertThat(waitedMs).isAtLeast(100)
        assertThat(waitedMs).isLessThan(1_500)                       // returned after ~150 ms, not when the probe finished
        assertThat(listedWhileSlow).isNull()                         // and the slow video is simply not listed (yet)
    }

    @Test
    fun `a video already being probed is not probed again`() {
        val release = CountDownLatch(1)
        val count = AtomicInteger()
        val pool = Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }
        val resolver = StreamResolver(CountingProbe { count.incrementAndGet(); release.await(); ok() }, ProbeCache({ 0L }), pool)

        repeat(5) { resolver.requestProbes(listOf(single)) }
        Thread.sleep(100)
        release.countDown()
        resolver.awaitProbes(listOf(single), 2_000)
        pool.shutdown()

        assertThat(count.get()).isEqualTo(1)
    }
}
