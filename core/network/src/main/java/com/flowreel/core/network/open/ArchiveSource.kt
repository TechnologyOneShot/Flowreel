package com.flowreel.core.network.open

import com.flowreel.core.network.dto.PlaybackSourceDto
import com.flowreel.core.network.dto.VideoDto
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * The Internet Archive: a public library of videos, many of them public domain or Creative Commons, with search and metadata
 * APIs that need no key. Only items under a Creative Commons licence or in the public-domain collections are listed
 * (see [OpenQueries.archive]).
 */
internal class ArchiveSource(private val http: OpenHttp) {

    fun search(text: String?, category: String?, page: Int, rows: Int, creator: String? = null, languageClause: String? = null, popularOnly: Boolean = false): List<VideoDto> {
        val builder = "https://archive.org/advancedsearch.php".toHttpUrl().newBuilder().addQueryParameter("q", OpenQueries.archive(text, category, creator, languageClause, popularOnly))
        for (field in FIELDS) builder.addQueryParameter("fl[]", field)
        builder.addQueryParameter("sort[]", "downloads desc").addQueryParameter("rows", rows.toString()).addQueryParameter("page", page.toString()).addQueryParameter("output", "json")
        val docs = (http.getJson(builder.build()) as? JsonObject)?.obj("response")?.arr("docs") ?: return emptyList()
        return docs.mapNotNull { (it as? JsonObject)?.let { d -> ArchiveMapper.video(d) } }
    }

    private fun metadata(identifier: String): JsonObject =
        (http.getJson("https://archive.org/metadata/$identifier".toHttpUrl()) as? JsonObject) ?: throw OpenContentException(502, "Unexpected answer from the Internet Archive.")

    fun video(identifier: String): VideoDto {
        val root = metadata(identifier)
        val meta = root.obj("metadata") ?: throw OpenContentException(404, "This item does not exist on the Internet Archive.")
        return ArchiveMapper.video(meta) ?: throw OpenContentException(404, "This item does not exist on the Internet Archive.")
    }

    fun playback(identifier: String): PlaybackSourceDto {
        val file = ArchiveFiles.pickPlayable(ArchiveMapper.files(metadata(identifier)))
            ?: throw OpenContentException(404, "This item has no mp4 video the app can play.")
        return PlaybackSourceDto(streamUrl = ArchiveFiles.downloadUrl(identifier, file.name), mimeType = "video/mp4", availableQualities = emptyList())
    }

    fun related(identifier: String, count: Int): List<VideoDto> {
        val query = OpenQueries.related(null, video(identifier).title)
        if (query.isEmpty()) return emptyList()
        return search(query, null, 1, count + 1)
    }

    companion object {
        private val FIELDS = listOf("identifier", "title", "creator", "description", "downloads", "publicdate", "runtime", "licenseurl")
    }
}
