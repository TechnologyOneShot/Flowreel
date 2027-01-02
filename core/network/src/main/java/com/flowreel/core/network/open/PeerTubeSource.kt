package com.flowreel.core.network.open

import com.flowreel.core.network.dto.CommentDto
import com.flowreel.core.network.dto.CreatorDto
import com.flowreel.core.network.dto.PlaybackSourceDto
import com.flowreel.core.network.dto.VideoDto
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.math.abs

/** A page of videos and how many the source really returned (before our own filtering): that count, not the filtered one, tells whether the list has ended. */
internal class SourcePage(val items: List<VideoDto>, val raw: Int)

/**
 * PeerTube: free, open, federated video servers with a public REST API that needs no key for reading. Lists come from a few large
 * servers (the first that answers is used); search goes through Sepia Search, the project's own search index across servers.
 */
internal class PeerTubeSource(private val http: OpenHttp) {

    private fun api(host: String, path: String): HttpUrl.Builder = "https://$host/api/v1/$path".toHttpUrl().newBuilder()

    private fun page(builder: HttpUrl.Builder, start: Int, count: Int): HttpUrl.Builder =
        builder.addQueryParameter("start", start.toString()).addQueryParameter("count", count.toString()).addQueryParameter("nsfw", "false")

    private fun videosOf(json: JsonElement, listingHost: String?): List<VideoDto> =
        (json as? JsonObject)?.arr("data")?.mapNotNull { (it as? JsonObject)?.let { o -> PeerTubeMapper.video(o, listingHost) } } ?: emptyList()

    private fun feedUrl(base: HttpUrl.Builder, start: Int, count: Int, sort: String, categoryIds: List<Int>, languages: List<String>): HttpUrl {
        val builder = page(base, start, count).addQueryParameter("sort", sort)
        categoryIds.forEach { builder.addQueryParameter("categoryOneOf", it.toString()) }
        languages.forEach { builder.addQueryParameter("languageOneOf", it) }
        return builder.build()
    }

    /**
     * A page of the feed from one server's own list (it supports the language filter and needs no search word; Sepia Search needs one).
     * Clips shorter than [MIN_FEED_SECONDS] are dropped HERE because the list endpoint has no duration filter. Which server comes first
     * depends on [variant], so that visits do not all read the same list; if it fails or has nothing at the very start, the next is asked.
     */
    fun trending(categoryIds: List<Int>, start: Int, count: Int, variant: Int = 0, languages: List<String> = emptyList()): SourcePage {
        var failure: Exception? = null
        for (i in LISTING_HOSTS.indices) {
            val host = LISTING_HOSTS[Math.floorMod(variant + i, LISTING_HOSTS.size)]
            try {
                val raw = videosOf(http.getJson(feedUrl(api(host, "videos"), start, count, OpenSorts.peerTube(variant), categoryIds, languages)), host)
                if (raw.isNotEmpty() || start > 0) return SourcePage(raw.filter { it.durationMillis >= MIN_FEED_SECONDS * 1000L }, raw.size)
            } catch (e: Exception) {
                failure = e
            }
        }
        if (failure != null) throw failure
        return SourcePage(emptyList(), 0)
    }

    /** Results in the wanted [languages] come first; if there are too few, the rest of the matches follow (a search should find what was asked for). */
    fun search(query: String, categoryIds: List<Int>, start: Int, count: Int, languages: List<String> = emptyList()): List<VideoDto> {
        val primary = searchOnce(query, categoryIds, start, count, languages)
        if (languages.isEmpty() || primary.size >= count) return primary
        val seen = primary.map { it.id }.toSet()
        return (primary + searchOnce(query, categoryIds, start, count, emptyList()).filter { it.id !in seen }).take(count)
    }

    private fun searchOnce(query: String, categoryIds: List<Int>, start: Int, count: Int, languages: List<String>): List<VideoDto> {
        try {
            val builder = page("https://sepiasearch.org/api/v1/search/videos".toHttpUrl().newBuilder(), start, count)
                .addQueryParameter("search", query)   // no sort: the server default is relevance, which is what a search wants
            categoryIds.forEach { builder.addQueryParameter("categoryOneOf", it.toString()) }
            languages.forEach { builder.addQueryParameter("languageOneOf", it) }
            return videosOf(http.getJson(builder.build()), null)
        } catch (e: Exception) {
            // Sepia Search is a volunteer service too: fall back to asking a big server directly.
            var failure: Exception = e
            for (host in LISTING_HOSTS) {
                try {
                    val builder = page(api(host, "search/videos"), start, count).addQueryParameter("search", query)   // no sort: the server default is relevance, which is what a search wants
                    categoryIds.forEach { builder.addQueryParameter("categoryOneOf", it.toString()) }
                    languages.forEach { builder.addQueryParameter("languageOneOf", it) }
                    return videosOf(http.getJson(builder.build()), host)
                } catch (inner: Exception) {
                    failure = inner
                }
            }
            throw failure
        }
    }

    private fun detail(host: String, uuid: String): JsonObject =
        (http.getJson(api(host, "videos/$uuid").build()) as? JsonObject) ?: throw OpenContentException(502, "Unexpected answer from $host.")

    fun video(host: String, uuid: String): VideoDto =
        PeerTubeMapper.video(detail(host, uuid), host) ?: throw OpenContentException(404, "This video is not available (it may be a live stream or age-restricted).")

    /**
     * The HLS playlist when the server has one (adaptive: the player can switch between its qualities, which is what the quality menu
     * does), otherwise a plain mp4 near 720p (one quality, but it can seek and be cached).
     */
    fun playback(host: String, uuid: String): PlaybackSourceDto {
        val d = detail(host, uuid)
        val hls = d.arr("streamingPlaylists")?.mapNotNull { it as? JsonObject }?.firstOrNull { it.str("playlistUrl") != null }
        if (hls != null) return PlaybackSourceDto(streamUrl = hls.str("playlistUrl").orEmpty(), mimeType = "application/x-mpegURL", availableQualities = emptyList())
        val files = d.arr("files")?.mapNotNull { it as? JsonObject }.orEmpty().filter { it.str("fileUrl") != null }
        val best = files.minByOrNull { abs((it.obj("resolution")?.int("id") ?: 0) - 720) }
        if (best != null) return PlaybackSourceDto(streamUrl = best.str("fileUrl").orEmpty(), mimeType = "video/mp4", availableQualities = emptyList())
        throw OpenContentException(404, "This video has no stream the app can play.")
    }

    fun related(host: String, uuid: String, count: Int): List<VideoDto> {
        val d = detail(host, uuid)
        val tag = d.arr("tags")?.firstOrNull()?.let { (it as? JsonPrimitive)?.content }
        val query = OpenQueries.related(tag, d.str("name").orEmpty())
        if (query.isEmpty()) return emptyList()
        return search(query, emptyList(), 0, count + 1)
    }

    fun comments(host: String, uuid: String, start: Int, count: Int): List<CommentDto> {
        val url = api(host, "videos/$uuid/comment-threads").addQueryParameter("start", start.toString()).addQueryParameter("count", count.toString()).addQueryParameter("sort", "-createdAt").build()
        val id = OpenIds.peerTubeVideo(host, uuid)
        return (http.getJson(url) as? JsonObject)?.arr("data")?.mapNotNull { (it as? JsonObject)?.let { o -> PeerTubeMapper.comment(o, id, host) } } ?: emptyList()
    }

    fun channel(name: String, host: String): CreatorDto {
        val o = http.getJson(api(host, "video-channels/$name").build()) as? JsonObject ?: throw OpenContentException(502, "Unexpected answer from $host.")
        return PeerTubeMapper.channel(o, name, host)
    }

    fun channelVideos(name: String, host: String, start: Int, count: Int): List<VideoDto> =
        videosOf(http.getJson(page(api(host, "video-channels/$name/videos"), start, count).addQueryParameter("sort", "-publishedAt").build()), host)

    companion object {
        /** The feed leaves out clips shorter than this; a search does not (you may be looking for one). The list endpoint cannot filter it, so we do. */
        const val MIN_FEED_SECONDS = 60

        /** Large, long-running servers; the first that answers is used. Each must look like a public host (checked by OpenIds). */
        val LISTING_HOSTS = listOf("peertube.tv", "video.blender.org", "framatube.org", "tilvids.com", "diode.zone")
    }
}
