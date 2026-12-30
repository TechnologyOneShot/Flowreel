package com.flowreel.core.network.open

import com.flowreel.core.network.dto.CommentDto
import com.flowreel.core.network.dto.CreatorDto
import com.flowreel.core.network.dto.PlaybackCapabilitiesDto
import com.flowreel.core.network.dto.VideoDto
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

// ---- tiny, null-safe readers: an unexpected shape yields null, never an exception ----
internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
internal fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
internal fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
internal fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

/** A string, or the first string of an array (the Internet Archive returns either for title, creator and description). */
internal fun JsonElement?.firstText(): String? {
    if (this is JsonPrimitive) return if (this.isString) this.content else null
    if (this is JsonArray) {
        for (item in this) {
            if (item is JsonPrimitive && item.isString) return item.content
        }
    }
    return null
}

internal fun absoluteUrl(host: String, path: String): String =
    if (path.startsWith("http://") || path.startsWith("https://")) path else "https://$host${if (path.startsWith("/")) "" else "/"}$path"

internal fun hostOfUrl(url: String): String? {
    if (!url.startsWith("http://") && !url.startsWith("https://")) return null
    return url.substringAfter("://").substringBefore('/').substringBefore(':').substringBefore('?').lowercase().takeIf { it.isNotEmpty() }
}

/**
 * Open content is read-only and streamed. Background play and picture-in-picture are allowed (a plain stream, no DRM, no ads);
 * downloads are NOT offered yet, so the app never shows a download button that would fail.
 */
internal fun openCapabilities(): PlaybackCapabilitiesDto = PlaybackCapabilitiesDto(
    streamOnly = true,
    backgroundPlaybackAllowed = true,
    pipAllowed = true,
    offlineAllowed = false,
    downloadToDeviceAllowed = false,
    captionsAvailable = false,
    availableQualities = emptyList(),
    adsEnabled = false,
)

internal object PeerTubeMapper {
    /**
     * [listingHost] is the server a list came from: it can serve every video it lists, so ids use it. Search results have none and
     * use the video's own server.
     */
    fun video(o: JsonObject, listingHost: String?): VideoDto? {
        val uuid = o.str("uuid") ?: return null
        if (o.bool("isLive") == true || o.bool("nsfw") == true) return null
        val channel = o.obj("channel")
        val channelHost = channel?.str("host")
        val host = listingHost ?: o.str("url")?.let { hostOfUrl(it) } ?: channelHost ?: return null
        if (!OpenIds.isSafeHost(host)) return null
        val channelName = channel?.str("name")
        val creatorId = if (channelName != null && channelHost != null && OpenIds.isSafeHost(channelHost)) {
            OpenIds.peerTubeChannel(channelName, channelHost)
        } else {
            OpenIds.peerTubeChannel("unknown", host)
        }
        val thumbnail = o.str("thumbnailUrl") ?: o.str("thumbnailPath")?.let { absoluteUrl(host, it) } ?: o.str("previewPath")?.let { absoluteUrl(host, it) } ?: ""
        return VideoDto(
            id = OpenIds.peerTubeVideo(host, uuid),
            title = o.str("name") ?: "Untitled",
            description = OpenText.plain(o.str("description") ?: o.str("truncatedDescription")),
            thumbnailUrl = thumbnail,
            durationMillis = (o.long("duration") ?: 0L) * 1000L,
            creatorId = creatorId,
            creatorName = channel?.str("displayName") ?: channelName ?: "PeerTube",
            creatorAvatarUrl = avatarUrl(channel, channelHost ?: host),
            viewCount = o.long("views") ?: 0L,
            likeCount = o.long("likes") ?: 0L,
            publishedAt = OpenTime.parseIsoMillis(o.str("publishedAt") ?: o.str("createdAt")),
            category = OpenCategories.fromPeerTube(o.obj("category")?.int("id")),
            providerType = "FIRST_PARTY",
            capabilities = openCapabilities(),
        )
    }

    fun avatarUrl(owner: JsonObject?, host: String): String {
        if (owner == null) return ""
        val widest = owner.arr("avatars")?.mapNotNull { it as? JsonObject }?.maxByOrNull { it.int("width") ?: 0 }
        val chosen = widest?.str("url") ?: widest?.str("path") ?: owner.obj("avatar")?.str("path") ?: return ""
        return absoluteUrl(host, chosen)
    }

    fun comment(o: JsonObject, videoId: String, host: String): CommentDto? {
        if (o.bool("isDeleted") == true) return null
        val id = o.long("id")?.toString() ?: return null
        val account = o.obj("account")
        return CommentDto(
            id = id,
            videoId = videoId,
            authorName = account?.str("displayName") ?: account?.str("name") ?: "Anonymous",
            authorAvatarUrl = avatarUrl(account, account?.str("host") ?: host),
            text = OpenText.plain(o.str("text"), 1000),
            createdAt = OpenTime.parseIsoMillis(o.str("createdAt")),
            likeCount = 0L,
            replyCount = o.int("totalReplies") ?: 0,
        )
    }

    fun channel(o: JsonObject, name: String, host: String): CreatorDto = CreatorDto(
        id = OpenIds.peerTubeChannel(name, host),
        name = o.str("displayName") ?: name,
        avatarUrl = avatarUrl(o, host),
        bannerUrl = o.arr("banners")?.mapNotNull { it as? JsonObject }?.firstOrNull()?.let { b -> (b.str("url") ?: b.str("path"))?.let { absoluteUrl(host, it) } },
        subscriberCount = o.long("followersCount") ?: 0L,
        verified = false,
        description = OpenText.plain(o.str("description")),
        isSubscribed = false,
    )
}

internal object ArchiveMapper {
    /** [doc] is an `advancedsearch` document or the `metadata` object of an item; both carry `identifier`. */
    fun video(doc: JsonObject): VideoDto? {
        val identifier = doc.str("identifier") ?: return null
        val creator = doc["creator"].firstText()?.trim()?.takeIf { it.isNotEmpty() }
        return VideoDto(
            id = OpenIds.archiveItem(identifier),
            title = doc["title"].firstText() ?: identifier,
            description = OpenText.plain(doc["description"].firstText()),
            thumbnailUrl = "https://archive.org/services/img/$identifier",
            durationMillis = OpenTime.parseRuntimeMillis(doc["runtime"].firstText()),
            creatorId = OpenIds.archiveCreator(creator ?: "Internet Archive"),
            creatorName = creator ?: "Internet Archive",
            creatorAvatarUrl = "",
            viewCount = doc.long("downloads") ?: 0L,
            likeCount = 0L,
            publishedAt = OpenTime.parseIsoMillis(doc.str("publicdate") ?: doc.str("addeddate")),
            category = "OTHER",
            providerType = "FIRST_PARTY",
            capabilities = openCapabilities(),
        )
    }

    fun files(root: JsonObject): List<ArchiveFile> = root.arr("files")?.mapNotNull { it as? JsonObject }?.mapNotNull { f ->
        val name = f.str("name") ?: return@mapNotNull null
        ArchiveFile(name = name, format = f.str("format") ?: "", sizeBytes = f.str("size")?.toLongOrNull() ?: f.long("size") ?: 0L)
    } ?: emptyList()
}
