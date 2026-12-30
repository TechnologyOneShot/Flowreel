package com.flowreel.core.network.open

import com.flowreel.core.network.dto.ApiErrorBody
import com.flowreel.core.network.dto.CommentDto
import com.flowreel.core.network.dto.CreatorDto
import com.flowreel.core.network.dto.PageDto
import com.flowreel.core.network.dto.PlaybackSourceDto
import com.flowreel.core.network.dto.SearchResultsDto
import com.flowreel.core.network.dto.SearchSuggestionsDto
import com.flowreel.core.network.dto.VideoDto
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * Answers the app's CONTENT routes (home feed, search, video, related, playback, comments, creators) with real videos from PeerTube
 * and the Internet Archive, translated into the app's own DTOs. Everything else goes to [fallback] (the demo backend): sign-in,
 * subscriptions, playlists and so on stay simulated on the device.
 *
 * It is READ-ONLY. Liking, following or commenting on an open-content video would need an account on that video's own server, so
 * those requests are refused with a clear message instead of pretending to succeed.
 */
class OpenContentInterceptor(
    private val json: Json,
    basePath: String,
    private val fallback: Interceptor,
    client: OkHttpClient = OpenHttp.defaultClient(),
) : Interceptor {

    private val prefixSegments = basePath.trim('/').split('/').filter { it.isNotEmpty() }
    private val http = OpenHttp(client, json)
    private val peerTube = PeerTubeSource(http)
    private val archive = ArchiveSource(http)
    private val pool: ExecutorService = Executors.newFixedThreadPool(4) { r -> Thread(r, "flowreel-open-content").apply { isDaemon = true } }
    private val seen = HashMap<String, VideoDto>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val segments = contentSegments(request) ?: return fallback.intercept(chain)
        val handled: Response? = try {
            route(request, segments)
        } catch (e: OpenContentException) {
            fail(request, e.status, "open_content_error", e.message ?: "The open-content source could not answer.")
        } catch (e: IOException) {
            fail(request, 503, "open_content_unreachable", "Couldn't reach PeerTube or the Internet Archive. Check your internet connection and try again.")
        } catch (e: RuntimeException) {
            fail(request, 502, "open_content_unexpected", "An open-content source sent an answer the app could not read.")
        }
        return handled ?: fallback.intercept(chain)
    }

    // ------------------------------------------------------------------ routing

    /** The request's path below the API prefix, or null if it is not an API call of ours. */
    private fun contentSegments(request: Request): List<String>? {
        val all = request.url.pathSegments.filter { it.isNotEmpty() }
        if (all.size < prefixSegments.size || all.subList(0, prefixSegments.size) != prefixSegments) return null
        return all.drop(prefixSegments.size)
    }

    private fun match(template: String, segments: List<String>): List<String>? {
        val t = template.split('/')
        if (t.size != segments.size) return null
        val captured = ArrayList<String>()
        for (i in t.indices) {
            if (t[i].startsWith("{")) captured.add(segments[i]) else if (t[i] != segments[i]) return null
        }
        return captured
    }

    private fun route(request: Request, segments: List<String>): Response? {
        if (request.method != "GET") return writeGuard(request, segments)
        val url = request.url
        if (match(OpenRoutes.HOME, segments) != null) return home(request, url)
        if (match(OpenRoutes.SEARCH, segments) != null) return search(request, url)
        if (match(OpenRoutes.SUGGEST, segments) != null) return ok(request, SearchSuggestionsDto.serializer(), SearchSuggestionsDto(suggestions = emptyList()))
        match(OpenRoutes.VIDEO, segments)?.let { return video(request, it[0]) }
        match(OpenRoutes.RELATED, segments)?.let { return related(request, it[0]) }
        match(OpenRoutes.PLAYBACK, segments)?.let { return playback(request, it[0]) }
        match(OpenRoutes.COMMENTS, segments)?.let { return comments(request, it[0], url) }
        match(OpenRoutes.CREATOR_VIDEOS, segments)?.let { return creatorVideos(request, it[0], url) }
        match(OpenRoutes.CREATOR, segments)?.let { return creator(request, it[0]) }
        return null
    }

    /** Liking, following, commenting... on open content is not possible: say so, instead of a fake success. */
    private fun writeGuard(request: Request, segments: List<String>): Response? {
        if (segments.none { OpenIds.isOpen(it) }) return null
        return fail(
            request, 403, "not_available",
            "This video comes from PeerTube or the Internet Archive. Liking, following and commenting would need an account on that server, so they are not available here.",
        )
    }

    // ------------------------------------------------------------------ feed and search

    private class Fetched(val items: List<VideoDto>, val failure: Exception?)

    private class Composed(val items: List<VideoDto>, val next: String?)

    private fun attempt(block: () -> List<VideoDto>): Fetched = try {
        Fetched(block(), null)
    } catch (e: Exception) {
        Fetched(emptyList(), e)
    }

    private fun await(job: Future<Fetched>): Fetched = try {
        job.get(25, TimeUnit.SECONDS)
    } catch (e: Exception) {
        job.cancel(true)
        Fetched(emptyList(), e)
    }

    /** A mixed list: about two thirds PeerTube, one third Internet Archive, fetched in parallel; one source failing does not fail the page. */
    private fun compose(query: String?, category: String?, token: OpenToken, size: Int): Composed {
        val ptCount = (size * 2 + 2) / 3
        val iaCount = (size - ptCount).coerceAtLeast(2)
        val ids = OpenCategories.peerTubeIds(category)
        val ptJob: Future<Fetched>? = if (token.ptDone) null else pool.submit(Callable {
            attempt { if (query.isNullOrBlank()) peerTube.trending(ids, token.ptStart, ptCount) else peerTube.search(query, ids, token.ptStart, ptCount) }
        })
        val iaJob: Future<Fetched>? = if (token.iaDone) null else pool.submit(Callable {
            attempt { archive.search(query, category, token.iaPage, iaCount) }
        })
        val pt = ptJob?.let { await(it) }
        val ia = iaJob?.let { await(it) }
        val tried = listOfNotNull(pt, ia)
        if (tried.isNotEmpty() && tried.all { it.failure != null }) {
            throw OpenContentException(503, "Couldn't reach PeerTube or the Internet Archive. Check your internet connection and try again.")
        }
        val items = OpenMerge.interleave(pt?.items.orEmpty(), ia?.items.orEmpty()) { it.id }
        remember(items)
        val ptOk = pt != null && pt.failure == null
        val iaOk = ia != null && ia.failure == null
        val ptDone = token.ptDone || (ptOk && pt!!.items.size < ptCount)
        val iaDone = token.iaDone || (iaOk && ia!!.items.size < iaCount)
        val next = OpenToken(
            ptStart = if (ptOk) token.ptStart + ptCount else token.ptStart,
            iaPage = if (iaOk) token.iaPage + 1 else token.iaPage,
            ptDone = ptDone,
            iaDone = iaDone,
        )
        return Composed(items, if (ptDone && iaDone) null else next.encode())
    }

    private fun home(request: Request, url: HttpUrl): Response {
        val composed = compose(null, url.role("categor"), OpenToken.parse(url.role("token", "cursor")), pageSize(url))
        return ok(request, PageDto.serializer(VideoDto.serializer()), PageDto(items = composed.items, nextPageToken = composed.next))
    }

    private fun search(request: Request, url: HttpUrl): Response {
        val text = url.queryParameterNames.firstOrNull { it == "q" || it == "search" || it.contains("query", ignoreCase = true) }?.let { url.queryParameter(it) }
        val composed = compose(text, url.role("categor"), OpenToken.parse(url.role("token", "cursor")), pageSize(url))
        return ok(request, SearchResultsDto.serializer(), SearchResultsDto(videos = composed.items, nextPageToken = composed.next))
    }

    private fun pageSize(url: HttpUrl): Int = (url.role("size", "limit")?.toIntOrNull() ?: 20).coerceIn(4, 40)

    // ------------------------------------------------------------------ one video, and what hangs off it

    private fun video(request: Request, id: String): Response? {
        val parsed = OpenIds.parse(id) ?: return null
        val dto = try {
            when (parsed) {
                is OpenId.PeerTubeVideo -> peerTube.video(parsed.host, parsed.uuid)
                is OpenId.ArchiveItem -> archive.video(parsed.identifier)
                else -> return null
            }
        } catch (e: Exception) {
            synchronized(seen) { seen[id] } ?: throw e   // the details failed: the list that showed it still has what it needs
        }
        remember(listOf(dto))
        return ok(request, VideoDto.serializer(), dto)
    }

    private fun related(request: Request, id: String): Response? {
        val parsed = OpenIds.parse(id) ?: return null
        val items = when (parsed) {
            is OpenId.PeerTubeVideo -> peerTube.related(parsed.host, parsed.uuid, 12)
            is OpenId.ArchiveItem -> archive.related(parsed.identifier, 12)
            else -> return null
        }.filter { it.id != id }
        remember(items)
        return ok(request, ListSerializer(VideoDto.serializer()), items)
    }

    private fun playback(request: Request, id: String): Response? {
        val source: PlaybackSourceDto = when (val parsed = OpenIds.parse(id) ?: return null) {
            is OpenId.PeerTubeVideo -> peerTube.playback(parsed.host, parsed.uuid)
            is OpenId.ArchiveItem -> archive.playback(parsed.identifier)
            else -> return null
        }
        return ok(request, PlaybackSourceDto.serializer(), source)
    }

    private fun comments(request: Request, id: String, url: HttpUrl): Response? {
        val parsed = OpenIds.parse(id) ?: return null
        val start = url.role("token", "cursor")?.toIntOrNull() ?: 0
        val count = pageSize(url)
        val items: List<CommentDto> = when (parsed) {
            is OpenId.PeerTubeVideo -> peerTube.comments(parsed.host, parsed.uuid, start, count)
            is OpenId.ArchiveItem -> emptyList()      // the Internet Archive has no comments API
            else -> return null
        }
        val next = if (items.size >= count && parsed is OpenId.PeerTubeVideo) (start + count).toString() else null
        return ok(request, PageDto.serializer(CommentDto.serializer()), PageDto(items = items, nextPageToken = next))
    }

    // ------------------------------------------------------------------ creators

    private fun creator(request: Request, id: String): Response? {
        val dto: CreatorDto = when (val parsed = OpenIds.parse(id) ?: return null) {
            is OpenId.PeerTubeChannel -> peerTube.channel(parsed.name, parsed.host)
            is OpenId.ArchiveCreator -> CreatorDto(
                id = id, name = parsed.name, avatarUrl = "", bannerUrl = null, subscriberCount = 0L, verified = false,
                description = "Videos on the Internet Archive uploaded by ${parsed.name}.", isSubscribed = false,
            )
            else -> return null
        }
        return ok(request, CreatorDto.serializer(), dto)
    }

    private fun creatorVideos(request: Request, id: String, url: HttpUrl): Response? {
        val parsed = OpenIds.parse(id) ?: return null
        val count = pageSize(url)
        val position = url.role("token", "cursor")?.toIntOrNull()
        val items: List<VideoDto>
        val next: String?
        when (parsed) {
            is OpenId.PeerTubeChannel -> {
                val start = position ?: 0
                items = peerTube.channelVideos(parsed.name, parsed.host, start, count)
                next = if (items.size >= count) (start + count).toString() else null
            }
            is OpenId.ArchiveCreator -> {
                val pageNumber = position ?: 1
                items = archive.search(null, null, pageNumber, count, creator = parsed.name)
                next = if (items.size >= count) (pageNumber + 1).toString() else null
            }
            else -> return null
        }
        remember(items)
        return ok(request, PageDto.serializer(VideoDto.serializer()), PageDto(items = items, nextPageToken = next))
    }

    // ------------------------------------------------------------------ plumbing

    private fun remember(items: List<VideoDto>) {
        synchronized(seen) {
            if (seen.size > 400) seen.clear()
            items.forEach { seen[it.id] = it }
        }
    }

    /** The value of the first query parameter whose name contains one of [keywords] (the app's parameter names are not repeated here). */
    private fun HttpUrl.role(vararg keywords: String): String? {
        val name = queryParameterNames.firstOrNull { n -> keywords.any { k -> n.contains(k, ignoreCase = true) } } ?: return null
        return queryParameter(name)?.takeIf { it.isNotBlank() }
    }

    private fun <T> ok(request: Request, serializer: KSerializer<T>, value: T): Response = respond(request, 200, json.encodeToString(serializer, value))

    private fun fail(request: Request, status: Int, code: String, message: String): Response =
        respond(request, status, json.encodeToString(ApiErrorBody.serializer(), ApiErrorBody(code = code, message = message)))

    private fun respond(request: Request, status: Int, body: String): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(status)
        .message(reason(status))
        .header("Content-Type", "application/json")
        .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
        .build()

    private fun reason(status: Int): String = when (status) {
        200 -> "OK"
        403 -> "Forbidden"
        404 -> "Not Found"
        502 -> "Bad Gateway"
        503 -> "Service Unavailable"
        else -> "Error"
    }
}
