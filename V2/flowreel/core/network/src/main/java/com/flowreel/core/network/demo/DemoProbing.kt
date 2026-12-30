package com.flowreel.core.network.demo

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Future
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * What a probe of one media URL learned. **Reachable and seekable are two different facts**, and are kept apart:
 * a host that answers but ignores `Range` can still be PLAYED (from the start) but cannot be resumed by the download
 * worker, and a seek would not be served cheaply — so downloads need [rangeSupported], playback only [reachable].
 */
data class ProbeResult(val reachable: Boolean, val rangeSupported: Boolean, val failure: String?) {
    companion object {
        fun unreachable(reason: String) = ProbeResult(reachable = false, rangeSupported = false, failure = reason)
    }
}

/** Answers "is this media URL usable, and does its host honour Range?" — injectable so tests never touch the network. */
fun interface DemoProbe {
    fun probe(url: String): ProbeResult
}

/**
 * Turns the HTTP answer to a `Range: bytes=0-0` request into a [ProbeResult]. Pure, so every status code and header
 * shape can be tested without a server.
 *
 *  - 206 with a valid `Content-Range` (`bytes 0-0/<total or *>`) -> reachable AND range-capable;
 *  - 206 without a valid `Content-Range` -> reachable, but NOT trusted for Range (a broken server);
 *  - 200 -> reachable, the server ignored Range;
 *  - anything outside 2xx, 204 (no content), or a text/JSON/XML body (an error page served with 200) -> unreachable.
 */
object ProbeEvaluator {
    private val contentRange = Regex("""^bytes (\d+)-(\d+)/(\d+|\*)$""")

    fun evaluate(status: Int, contentType: String?, contentRange: String?): ProbeResult {
        if (status !in 200..299 || status == 204) return ProbeResult.unreachable("HTTP $status")
        val type = contentType?.substringBefore(';')?.trim()?.lowercase()
        if (type != null && (type.startsWith("text/") || type == "application/json" || type == "application/xml")) {
            return ProbeResult.unreachable("answered with $type, not media")
        }
        return when (status) {
            206 -> if (hasValidContentRange(contentRange)) {
                ProbeResult(reachable = true, rangeSupported = true, failure = null)
            } else {
                ProbeResult(reachable = true, rangeSupported = false, failure = "HTTP 206 without a valid Content-Range")
            }
            200 -> ProbeResult(reachable = true, rangeSupported = false, failure = "the server ignored the Range request")
            else -> ProbeResult(reachable = true, rangeSupported = false, failure = "unexpected HTTP $status")
        }
    }

    /** We ask for `bytes=0-0`, so the only valid answer is `bytes 0-0/<total>` with a total of at least 1 (or `*`). */
    private fun hasValidContentRange(header: String?): Boolean {
        val m = header?.trim()?.let { contentRange.matchEntire(it) } ?: return false
        val start = m.groupValues[1].toLongOrNull() ?: return false
        val end = m.groupValues[2].toLongOrNull() ?: return false
        val total = m.groupValues[3]
        return start == 0L && end == 0L && (total == "*" || (total.toLongOrNull() ?: 0L) >= 1L)
    }
}

/** Probe results with an expiry: a success is trusted for a while, a failure only briefly (so a recovered host returns soon, but is not hammered). */
class ProbeCache(
    private val clock: () -> Long,
    private val positiveTtlMs: Long = 10 * 60_000L,
    private val negativeTtlMs: Long = 45_000L,
) {
    private class Entry(val result: ProbeResult, val at: Long)

    private val entries = ConcurrentHashMap<String, Entry>()

    /** A still-fresh result, or `null` if there is none or it has expired (expired entries are dropped). */
    fun get(url: String): ProbeResult? {
        val e = entries[url] ?: return null
        val ttl = if (e.result.reachable) positiveTtlMs else negativeTtlMs
        if (clock() - e.at < ttl) return e.result
        entries.remove(url, e)
        return null
    }

    fun put(url: String, result: ProbeResult) {
        entries[url] = Entry(result, clock())
    }

    fun invalidate(url: String) {
        entries.remove(url)
    }
}

data class ResolvedStream(val url: String, val rangeSupported: Boolean)

/**
 * Decides which URL a remote demo video plays from, without ever blocking the caller for long.
 *
 *  - [requestProbes] schedules probes in the background and returns at once; a video already being probed is not
 *    probed again, and a URL with a fresh cached answer (good OR bad) is not probed at all;
 *  - [awaitProbes] waits for in-flight probes, but only up to a budget, so the first feed never waits on a slow host;
 *  - [cachedStream] answers from the cache only — a video that has not been probed yet is NOT playable;
 *  - [revalidate] re-checks a video's candidates NOW, in order, and is what playback and downloads use, so a file
 *    that was removed after a successful probe is noticed instead of being handed to the player.
 *
 * A probe that throws is recorded as a failure; it never propagates.
 */
internal class StreamResolver(
    private val probe: DemoProbe,
    private val cache: ProbeCache,
    private val executor: Executor,
) {
    private val inFlight = ConcurrentHashMap<String, Future<*>>()

    fun cachedStream(video: DemoVideo): ResolvedStream? {
        for (url in video.streamCandidates) {
            val r = cache.get(url) ?: continue
            if (r.reachable) return ResolvedStream(url, r.rangeSupported)
        }
        return null
    }

    fun requestProbes(videos: List<DemoVideo>) {
        for (v in videos) {
            if (v.isLocal || cachedStream(v) != null) continue
            if (v.streamCandidates.all { cache.get(it)?.reachable == false }) continue   // failed everywhere, recently
            val task = FutureTask<Unit> {
                try {
                    probeVideo(v)
                } finally {
                    inFlight.remove(v.id)
                }
            }
            if (inFlight.putIfAbsent(v.id, task) == null) executor.execute(task)
        }
    }

    fun awaitProbes(videos: List<DemoVideo>, maxWaitMs: Long) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(maxWaitMs)
        for (v in videos) {
            val running = inFlight[v.id] ?: continue
            val remaining = deadline - System.nanoTime()
            if (remaining <= 0) return
            try {
                running.get(remaining, TimeUnit.NANOSECONDS)
            } catch (e: TimeoutException) {
                return
            } catch (e: Exception) {
                // a failed probe is already recorded in the cache; nothing to propagate
            }
        }
    }

    fun revalidate(video: DemoVideo): ResolvedStream? {
        for (url in video.streamCandidates) {
            val r = probeAndCache(url)
            if (r.reachable) return ResolvedStream(url, r.rangeSupported)
        }
        return null
    }

    private fun probeVideo(video: DemoVideo) {
        for (url in video.streamCandidates) {
            val r = cache.get(url) ?: probeAndCache(url)
            if (r.reachable) return
        }
    }

    private fun probeAndCache(url: String): ProbeResult {
        val result = try {
            probe.probe(url)
        } catch (e: Exception) {
            ProbeResult.unreachable(e.message ?: e.javaClass.simpleName)
        }
        cache.put(url, result)
        return result
    }
}
