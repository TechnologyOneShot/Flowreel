package com.flowreel.core.network.demo

import com.flowreel.core.network.dto.AddPlaylistItemRequestDto
import com.flowreel.core.network.dto.ApiErrorBody
import com.flowreel.core.network.dto.CommentDto
import com.flowreel.core.network.dto.CreateCommentRequestDto
import com.flowreel.core.network.dto.CreatePlaylistRequestDto
import com.flowreel.core.network.dto.CreatorDto
import com.flowreel.core.network.dto.DownloadAuthorizationDto
import com.flowreel.core.network.dto.PageDto
import com.flowreel.core.network.dto.PlaybackCapabilitiesDto
import com.flowreel.core.network.dto.PlaybackSourceDto
import com.flowreel.core.network.dto.PlaylistDto
import com.flowreel.core.network.dto.SearchResultsDto
import com.flowreel.core.network.dto.SearchSuggestionsDto
import com.flowreel.core.network.dto.UserProfileDto
import com.flowreel.core.network.dto.VideoDto
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * **Demo mode**: plays the part of the Flowreel backend, so the app is usable before any
 * backend exists. It answers every endpoint in [com.flowreel.core.network.api.FlowreelApiService]
 * with the SAME DTO classes the real client parses, which means demo mode also exercises the
 * real parsing, mapping, caching and paging code — it is not a separate UI mock.
 *
 * It is installed as the LAST application interceptor (see [com.flowreel.core.network.di.NetworkFactory]),
 * so it stands in for "the network": the auth header is still attached above it, and the
 * response-validation interceptor above it still turns a 404 into an `ApiException`.
 *
 * State (likes, follows, comments, playlists) is in memory and resets when the process dies.
 *
 * Honest limits: it is a demo. The "signed-in" user is fake, and **any** bearer token counts as
 * signed in. Nothing here is, or should ever be mistaken for, a security boundary.
 */
class DemoBackendInterceptor(
    private val json: Json,
    basePath: String,
    private val probe: DemoProbe = HttpDemoProbe(),
    /** How long the FIRST feed may wait for background reachability probes before it answers with what it has. */
    private val initialProbeWaitMs: Long = INITIAL_PROBE_WAIT_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) : Interceptor {

    private val prefix = basePath.trimEnd('/') + "/"
    private val lock = Any()

    // ---- in-memory "server" state, guarded by [lock] ----
    private val likedVideos = mutableSetOf<String>()
    private val followedCreators = mutableSetOf<String>()
    private val postedComments = mutableMapOf<String, MutableList<CommentDto>>()
    private val playlists = mutableListOf<DemoPlaylist>()
    private var nextId = 1

    private class DemoPlaylist(val id: String, val title: String, val description: String) {
        val videoIds = linkedSetOf<String>()
    }

    // ---- which remote samples are really usable: probed in the background, cached with an expiry ----
    private val probeExecutor: ExecutorService =
        Executors.newFixedThreadPool(PROBE_THREADS) { r -> Thread(r, "flowreel-demo-probe").apply { isDaemon = true } }
    private val resolver = StreamResolver(probe, ProbeCache(clock), probeExecutor)

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val rel = request.url.encodedPath.removePrefix(prefix).trim('/')
        return try {
            route(request, rel)
        } catch (e: Exception) {
            request.error(500, "demo_error", "Demo backend failed: ${e.message}")
        }
    }

    // =====================================================================================
    // Routing
    // =====================================================================================

    private fun route(request: Request, rel: String): Response {
        val s = rel.split("/")
        val method = request.method
        val signedIn = request.header("Authorization")?.startsWith("Bearer ") == true
        fun needsUser(block: () -> Response): Response =
            if (signedIn) block() else request.error(401, "unauthorized", "Sign in to use this feature.")

        return when {
            method == "GET" && rel == "home/feed" -> homeFeed(request)
            method == "GET" && s.size == 2 && s[0] == "videos" -> video(request, s[1])
            method == "GET" && s.size == 3 && s[0] == "videos" && s[2] == "related" -> related(request, s[1])
            method == "GET" && s.size == 3 && s[0] == "videos" && s[2] == "comments" -> comments(request, s[1])
            method == "POST" && s.size == 3 && s[0] == "videos" && s[2] == "comments" -> needsUser { postComment(request, s[1]) }
            (method == "PUT" || method == "DELETE") && s.size == 3 && s[0] == "videos" && s[2] == "like" ->
                needsUser { like(request, s[1], liked = method == "PUT") }
            method == "GET" && s.size == 2 && s[0] == "playback" -> playback(request, s[1])
            method == "GET" && rel == "search" -> search(request)
            method == "GET" && rel == "search/suggestions" -> suggestions(request)
            method == "GET" && s.size == 2 && s[0] == "creators" -> creator(request, s[1])
            method == "GET" && s.size == 3 && s[0] == "creators" && s[2] == "videos" -> creatorVideos(request, s[1])
            (method == "POST" || method == "DELETE") && s.size == 3 && s[0] == "creators" && s[2] == "subscription" ->
                needsUser { follow(request, s[1], follow = method == "POST") }
            method == "GET" && rel == "subscriptions" -> needsUser { subscriptions(request) }
            method == "GET" && rel == "subscriptions/feed" -> needsUser { subscriptionFeed(request) }
            method == "GET" && rel == "playlists" -> needsUser { listPlaylists(request) }
            method == "POST" && rel == "playlists" -> needsUser { createPlaylist(request) }
            method == "POST" && s.size == 3 && s[0] == "playlists" && s[2] == "items" -> needsUser { addToPlaylist(request, s[1]) }
            method == "DELETE" && s.size == 2 && s[0] == "playlists" -> needsUser { deletePlaylist(request, s[1]) }
            method == "GET" && s.size == 3 && s[0] == "downloads" && s[2] == "authorization" -> needsUser { downloadAuthorization(request, s[1]) }
            method == "GET" && rel == "auth/me" -> needsUser { request.ok(UserProfileDto(id = "demo-user", displayName = "Demo User")) }
            method == "DELETE" && rel == "auth/session" -> request.noContent()
            else -> request.error(404, "not_found", "The demo backend has no route for $method /$rel")
        }
    }

    // =====================================================================================
    // Videos
    // =====================================================================================

    private fun homeFeed(request: Request): Response {
        val category = request.url.queryParameter("category")?.uppercase()
        val videos = availableVideos().let { all ->
            if (category == null || category == "TRENDING") all.sortedByDescending { it.viewCount } else all.filter { it.category == category }
        }
        val (items, next) = pageOf(request, videos)
        return request.ok(PageDto(items.map { it.toDto() }, next))
    }

    private fun video(request: Request, id: String): Response {
        val video = DemoCatalog.video(id) ?: return request.notFound("video")
        return request.ok(video.toDto())
    }

    private fun related(request: Request, id: String): Response {
        val current = DemoCatalog.video(id) ?: return request.notFound("video")
        val others = availableVideos().filter { it.id != id }
        val ordered = others.filter { it.category == current.category } + others.filter { it.category != current.category }
        return request.ok(ordered.take(10).map { it.toDto() })
    }

    private fun playback(request: Request, id: String): Response {
        val video = DemoCatalog.video(id) ?: return request.notFound("video")
        // A bundled clip needs no network. A remote one is re-checked NOW: if its file was removed after the feed
        // listed it, say so honestly (a 503 the app shows as an error with Retry) instead of handing the player
        // a dead URL and pretending it will play.
        val streamUrl = if (video.isLocal) {
            video.streamCandidates.first()
        } else {
            resolver.revalidate(video)?.url
                ?: return request.error(503, "media_unavailable", "This sample video can't be reached right now.")
        }
        return request.ok(PlaybackSourceDto(streamUrl = streamUrl, mimeType = "video/mp4", availableQualities = QUALITIES))
    }

    private fun search(request: Request): Response {
        val query = (request.url.queryParameter("q") ?: request.url.queryParameter("query")).orEmpty().trim()
        val matches = availableVideos().filter {
            query.isEmpty() || it.title.contains(query, ignoreCase = true) || DemoCatalog.creator(it.creatorId).name.contains(query, ignoreCase = true)
        }
        val (items, next) = pageOf(request, matches)
        return request.ok(SearchResultsDto(videos = items.map { it.toDto() }, nextPageToken = next))
    }

    private fun suggestions(request: Request): Response {
        val query = (request.url.queryParameter("q") ?: request.url.queryParameter("query")).orEmpty().trim()
        val titles = availableVideos().map { it.title }
        val matching = if (query.isEmpty()) titles else titles.filter { it.contains(query, ignoreCase = true) }
        return request.ok(SearchSuggestionsDto(matching.take(6)))
    }

    // =====================================================================================
    // Creators and following
    // =====================================================================================

    private fun creator(request: Request, id: String): Response {
        val creator = DemoCatalog.creators.firstOrNull { it.id == id } ?: return request.notFound("creator")
        return request.ok(creator.toDto())
    }

    private fun creatorVideos(request: Request, id: String): Response {
        if (DemoCatalog.creators.none { it.id == id }) return request.notFound("creator")
        val videos = availableVideos().filter { it.creatorId == id }.sortedBy { it.daysAgo }
        val (items, next) = pageOf(request, videos)
        return request.ok(PageDto(items.map { it.toDto() }, next))
    }

    private fun follow(request: Request, id: String, follow: Boolean): Response {
        if (DemoCatalog.creators.none { it.id == id }) return request.notFound("creator")
        synchronized(lock) { if (follow) followedCreators.add(id) else followedCreators.remove(id) }
        return request.noContent()
    }

    private fun subscriptions(request: Request): Response {
        val followed = synchronized(lock) { followedCreators.toSet() }
        return request.ok(DemoCatalog.creators.filter { it.id in followed }.map { it.toDto() })
    }

    private fun subscriptionFeed(request: Request): Response {
        val followed = synchronized(lock) { followedCreators.toSet() }
        val videos = availableVideos().filter { it.creatorId in followed }.sortedBy { it.daysAgo }
        val (items, next) = pageOf(request, videos)
        return request.ok(PageDto(items.map { it.toDto() }, next))
    }

    // =====================================================================================
    // Likes and comments
    // =====================================================================================

    private fun like(request: Request, id: String, liked: Boolean): Response {
        if (DemoCatalog.video(id) == null) return request.notFound("video")
        synchronized(lock) { if (liked) likedVideos.add(id) else likedVideos.remove(id) }
        return request.noContent()
    }

    private fun comments(request: Request, id: String): Response {
        if (DemoCatalog.video(id) == null) return request.notFound("video")
        val now = clock()
        val seeded = SEEDED_COMMENTS.mapIndexed { index, (author, text) ->
            CommentDto(
                id = "seed-$id-$index",
                videoId = id,
                authorName = author,
                text = text,
                createdAt = now - (index + 1) * HOUR_MS * 5,
                likeCount = (3 - index).coerceAtLeast(0).toLong() * 4,
                replyCount = if (index == 0) 2 else 0,
            )
        }
        val posted = synchronized(lock) { postedComments[id].orEmpty().reversed() }
        val (items, next) = pageOf(request, posted + seeded)
        return request.ok(PageDto(items, next))
    }

    private fun postComment(request: Request, id: String): Response {
        if (DemoCatalog.video(id) == null) return request.notFound("video")
        val text = json.decodeFromString<CreateCommentRequestDto>(request.bodyText()).text.trim()
        if (text.isEmpty() || text.length > 500) return request.error(400, "invalid_comment", "A comment must be 1–500 characters.")
        val comment = synchronized(lock) {
            CommentDto(id = "demo-comment-${nextId++}", videoId = id, authorName = "You (demo)", text = text, createdAt = clock())
                .also { postedComments.getOrPut(id) { mutableListOf() }.add(it) }
        }
        return request.ok(comment)
    }

    // =====================================================================================
    // Playlists
    // =====================================================================================

    private fun listPlaylists(request: Request): Response =
        request.ok(synchronized(lock) { playlists.map { it.toDto() } })

    private fun createPlaylist(request: Request): Response {
        val body = json.decodeFromString<CreatePlaylistRequestDto>(request.bodyText())
        if (body.title.isBlank()) return request.error(400, "invalid_title", "A playlist needs a title.")
        val playlist = synchronized(lock) {
            DemoPlaylist(id = "demo-playlist-${nextId++}", title = body.title.trim(), description = body.description).also { playlists.add(it) }
        }
        return request.ok(synchronized(lock) { playlist.toDto() })
    }

    private fun addToPlaylist(request: Request, playlistId: String): Response {
        val videoId = json.decodeFromString<AddPlaylistItemRequestDto>(request.bodyText()).videoId
        if (DemoCatalog.video(videoId) == null) return request.notFound("video")
        val found = synchronized(lock) { playlists.firstOrNull { it.id == playlistId }?.videoIds?.add(videoId) != null }
        return if (found) request.noContent() else request.notFound("playlist")
    }

    private fun deletePlaylist(request: Request, playlistId: String): Response {
        val removed = synchronized(lock) { playlists.removeAll { it.id == playlistId } }
        return if (removed) request.noContent() else request.notFound("playlist")
    }

    // =====================================================================================
    // Downloads
    // =====================================================================================

    private fun downloadAuthorization(request: Request, id: String): Response {
        val video = DemoCatalog.video(id) ?: return request.notFound("video")
        if (video.isLocal) {
            return request.ok(DownloadAuthorizationDto(downloadAllowed = false, denialReason = "This sample is bundled inside the app, so it is already on your device."))
        }
        val stream = resolver.revalidate(video)
            ?: return request.ok(DownloadAuthorizationDto(downloadAllowed = false, denialReason = "This sample isn't reachable right now."))
        // Downloads resume with Range requests; a host that answers but ignores Range is refused, and says why.
        if (!stream.rangeSupported) {
            return request.ok(
                DownloadAuthorizationDto(
                    downloadAllowed = false,
                    denialReason = "This sample's host doesn't support resuming downloads, so it can't be downloaded.",
                ),
            )
        }
        return request.ok(
            DownloadAuthorizationDto(
                downloadAllowed = true,
                maxQuality = "Q720P",
                expiresAt = clock() + 30 * DAY_MS,
                mimeType = "video/mp4",
                checksum = null, // none published for public samples; the worker skips verification when absent
                signedDownloadUrl = stream.url,
            ),
        )
    }

    // =====================================================================================
    // Which remote samples are usable? Asked of the device, never assumed.
    // =====================================================================================

    /**
     * Bundled clips are ALWAYS listed. A remote sample is listed only if one of its URLs answered a probe, so an
     * unreachable one is never shown as playable, and offline you get exactly the bundled clips (the feed no
     * longer "fails open" to the full catalog). Probing runs in the background; the first feed waits for it only
     * up to [initialProbeWaitMs], so a slow or dead host cannot stall it — a sample that answers later appears on
     * the next refresh. A probe that fails or throws just leaves that sample out.
     */
    private fun availableVideos(): List<DemoVideo> {
        val remote = DemoCatalog.videos.filterNot { it.isLocal }
        resolver.requestProbes(remote)
        if (remote.any { resolver.cachedStream(it) == null }) resolver.awaitProbes(remote, initialProbeWaitMs)
        return DemoCatalog.videos.filter { it.isLocal || resolver.cachedStream(it) != null }
    }

    // =====================================================================================
    // Mapping and plumbing
    // =====================================================================================

    private fun DemoVideo.toDto(): VideoDto {
        val liked = synchronized(lock) { id in likedVideos }
        return VideoDto(
            id = id,
            title = title,
            description = description,
            thumbnailUrl = thumbnailUrl,
            durationMillis = durationMillis,
            creatorId = creatorId,
            creatorName = DemoCatalog.creator(creatorId).name,
            creatorAvatarUrl = "", // the UI draws a neutral placeholder for a blank avatar
            viewCount = viewCount,
            likeCount = likeCount + if (liked) 1 else 0,
            publishedAt = clock() - daysAgo * DAY_MS,
            category = category,
            providerType = "FIRST_PARTY",
            isLiked = liked,
            capabilities = PlaybackCapabilitiesDto(
                streamOnly = false,
                backgroundPlaybackAllowed = true,
                pipAllowed = true,
                // A bundled clip is already on the device: there's nothing to download.
                // Needs Range (resume) support — a separate fact from "reachable"; a bundled clip is already on the device.
                offlineAllowed = !isLocal && resolver.cachedStream(this)?.rangeSupported == true,
                downloadToDeviceAllowed = !isLocal && resolver.cachedStream(this)?.rangeSupported == true,
                captionsAvailable = false,
                availableQualities = QUALITIES,
                adsEnabled = false,
            ),
        )
    }

    private fun DemoCreator.toDto(): CreatorDto {
        val followed = synchronized(lock) { id in followedCreators }
        return CreatorDto(
            id = id,
            name = name,
            avatarUrl = "",
            subscriberCount = subscriberCount + if (followed) 1 else 0,
            verified = verified,
            description = description,
            isSubscribed = followed,
        )
    }

    private fun DemoPlaylist.toDto(): PlaylistDto = PlaylistDto(
        id = id,
        title = title,
        description = description,
        thumbnailUrl = videoIds.firstOrNull()?.let { DemoCatalog.video(it)?.thumbnailUrl }.orEmpty(),
        itemCount = videoIds.size,
        ownerId = "demo-user",
    )

    /** Forward-only paging with an opaque offset token, exactly the contract API.md describes. */
    private fun <T> pageOf(request: Request, all: List<T>): Pair<List<T>, String?> {
        val size = (request.url.queryParameter("pageSize")?.toIntOrNull() ?: 20).coerceIn(1, 50)
        val offset = (request.url.queryParameter("pageToken")?.toIntOrNull() ?: 0).coerceIn(0, all.size)
        val next = if (offset + size < all.size) (offset + size).toString() else null
        return all.drop(offset).take(size) to next
    }

    private fun Request.bodyText(): String {
        val buffer = Buffer()
        body?.writeTo(buffer)
        return buffer.readUtf8()
    }

    private inline fun <reified T> Request.ok(value: T): Response = respond(200, json.encodeToString(value))

    private fun Request.noContent(): Response = respond(204, "")

    private fun Request.notFound(what: String): Response = error(404, "not_found", "No such $what in the demo data.")

    private fun Request.error(code: Int, errorCode: String, message: String): Response =
        respond(code, json.encodeToString(ApiErrorBody(code = errorCode, message = message)))

    private fun Request.respond(code: Int, body: String): Response = Response.Builder()
        .request(this)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(reason(code))
        .header("X-Flowreel-Demo", "true")
        .body(body.toResponseBody(if (body.isEmpty()) null else JSON_MEDIA_TYPE))
        .build()

    private fun reason(code: Int) = when (code) {
        200 -> "OK"
        204 -> "No Content"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        404 -> "Not Found"
        else -> "Demo"
    }

    private companion object {
        const val INITIAL_PROBE_WAIT_MS = 1_500L
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
        val QUALITIES = listOf("Q360P", "Q720P")
        const val HOUR_MS = 3_600_000L
        const val DAY_MS = 24 * HOUR_MS
        const val PROBE_THREADS = 8

        val SEEDED_COMMENTS = listOf(
            "Asha K." to "Playback is smooth, and seeking works too.",
            "Ravi" to "Nice to see open content in a demo like this.",
            "Maria" to "The audio and picture are in sync. Good test clip!",
            "Chen" to "Watching this in picture-in-picture while I work.",
        )
    }
}
