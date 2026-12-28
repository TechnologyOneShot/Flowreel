package com.flowreel.core.network.open

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Test

/** The shapes below are what PeerTube and the Internet Archive return, cut down to the fields the mappers read. */
class OpenMappersTest {

    private fun obj(text: String): JsonObject = Json.parseToJsonElement(text) as JsonObject

    private val peerTubeItem = """
        {"id":1,"uuid":"abc12345-uuid","name":"My Film","truncatedDescription":"Hello <b>world</b>","duration":125,"views":1500,"likes":42,
         "publishedAt":"2024-01-02T03:04:05.123Z","thumbnailPath":"/lazy-static/thumbnails/abc.jpg","isLive":false,"nsfw":false,
         "category":{"id":7,"label":"Gaming"},"licence":{"id":1,"label":"CC-BY"},
         "channel":{"name":"mychan","displayName":"My Channel","host":"tilvids.com","avatars":[{"width":48,"path":"/a48.png"},{"width":120,"path":"/a120.png"}]}}
    """.trimIndent()

    @Test
    fun `a PeerTube list item becomes a video of ours`() {
        val v = PeerTubeMapper.video(obj(peerTubeItem), "tilvids.com")!!
        assertThat(v.id).isEqualTo("pt:tilvids.com:abc12345-uuid")
        assertThat(v.title).isEqualTo("My Film")
        assertThat(v.description).isEqualTo("Hello world")
        assertThat(v.thumbnailUrl).isEqualTo("https://tilvids.com/lazy-static/thumbnails/abc.jpg")
        assertThat(v.durationMillis).isEqualTo(125_000L)
        assertThat(v.creatorId).isEqualTo("ptc:mychan@tilvids.com")
        assertThat(v.creatorName).isEqualTo("My Channel")
        assertThat(v.creatorAvatarUrl).isEqualTo("https://tilvids.com/a120.png")   // the widest avatar
        assertThat(v.viewCount).isEqualTo(1500L)
        assertThat(v.likeCount).isEqualTo(42L)
        assertThat(v.publishedAt).isEqualTo(1_704_164_645_000L)
        assertThat(v.category).isEqualTo("GAMING")
    }

    @Test
    fun `open content may be played in the background but is not offered for download yet`() {
        val c = PeerTubeMapper.video(obj(peerTubeItem), "tilvids.com")!!.capabilities
        assertThat(c.backgroundPlaybackAllowed).isTrue()
        assertThat(c.pipAllowed).isTrue()
        assertThat(c.downloadToDeviceAllowed).isFalse()
        assertThat(c.offlineAllowed).isFalse()
        assertThat(c.adsEnabled).isFalse()
    }

    @Test
    fun `live streams, adult videos and entries without an id are skipped`() {
        assertThat(PeerTubeMapper.video(obj(peerTubeItem.replace("\"isLive\":false", "\"isLive\":true")), "tilvids.com")).isNull()
        assertThat(PeerTubeMapper.video(obj(peerTubeItem.replace("\"nsfw\":false", "\"nsfw\":true")), "tilvids.com")).isNull()
        assertThat(PeerTubeMapper.video(obj(peerTubeItem.replace("\"uuid\":\"abc12345-uuid\",", "")), "tilvids.com")).isNull()
    }

    @Test
    fun `a host that is not a public name is refused`() {
        assertThat(PeerTubeMapper.video(obj(peerTubeItem), "localhost")).isNull()
        assertThat(PeerTubeMapper.video(obj(peerTubeItem), "192.168.0.7")).isNull()
    }

    @Test
    fun `a search result without a listing server uses the video's own server`() {
        val item = peerTubeItem.replace("\"id\":1,", "\"id\":1,\"url\":\"https://video.example.org/w/xyz\",\"thumbnailUrl\":\"https://video.example.org/t.jpg\",")
        val v = PeerTubeMapper.video(obj(item), null)!!
        assertThat(v.id).isEqualTo("pt:video.example.org:abc12345-uuid")
        assertThat(v.thumbnailUrl).isEqualTo("https://video.example.org/t.jpg")
    }

    @Test
    fun `missing numbers and fields give zero and blanks, not a crash`() {
        val v = PeerTubeMapper.video(obj("""{"uuid":"abcdef123"}"""), "tilvids.com")!!
        assertThat(v.title).isEqualTo("Untitled")
        assertThat(v.durationMillis).isEqualTo(0L)
        assertThat(v.viewCount).isEqualTo(0L)
        assertThat(v.thumbnailUrl).isEmpty()
        assertThat(v.category).isEqualTo("OTHER")
    }

    @Test
    fun `a comment keeps its text, author and reply count and a deleted one is dropped`() {
        val c = PeerTubeMapper.comment(obj("""{"id":9,"text":"Nice <i>one</i>","createdAt":"2024-01-02T03:04:05Z","totalReplies":3,"account":{"displayName":"Ann","name":"ann","host":"x.example.org"}}"""), "pt:tilvids.com:abc", "tilvids.com")!!
        assertThat(c.id).isEqualTo("9")
        assertThat(c.videoId).isEqualTo("pt:tilvids.com:abc")
        assertThat(c.authorName).isEqualTo("Ann")
        assertThat(c.text).isEqualTo("Nice one")
        assertThat(c.replyCount).isEqualTo(3)
        assertThat(PeerTubeMapper.comment(obj("""{"id":10,"text":"gone","isDeleted":true}"""), "v", "tilvids.com")).isNull()
    }

    @Test
    fun `a channel becomes a creator`() {
        val c = PeerTubeMapper.channel(obj("""{"displayName":"My Channel","description":"About <b>us</b>","followersCount":12,"avatars":[{"width":48,"path":"/a.png"}]}"""), "mychan", "tilvids.com")
        assertThat(c.id).isEqualTo("ptc:mychan@tilvids.com")
        assertThat(c.name).isEqualTo("My Channel")
        assertThat(c.subscriberCount).isEqualTo(12L)
        assertThat(c.description).isEqualTo("About us")
        assertThat(c.isSubscribed).isFalse()
    }

    @Test
    fun `an archive document becomes a video of ours, with array fields flattened`() {
        val v = ArchiveMapper.video(obj("""{"identifier":"night_of_the_living_dead","title":["Night of the Living Dead"],"creator":["George A. Romero","Other"],
            "description":["<p>A classic &amp; more</p>"],"downloads":123456,"publicdate":"2012-03-27T18:10:02Z","runtime":"1:36:00","licenseurl":"https://creativecommons.org/publicdomain/mark/1.0/"}"""))!!
        assertThat(v.id).isEqualTo("ia:night_of_the_living_dead")
        assertThat(v.title).isEqualTo("Night of the Living Dead")
        assertThat(v.creatorName).isEqualTo("George A. Romero")
        assertThat(v.creatorId).isEqualTo("iac:George A. Romero")
        assertThat(v.description).isEqualTo("A classic & more")
        assertThat(v.thumbnailUrl).isEqualTo("https://archive.org/services/img/night_of_the_living_dead")
        assertThat(v.durationMillis).isEqualTo(5_760_000L)
        assertThat(v.viewCount).isEqualTo(123_456L)
    }

    @Test
    fun `an archive document without a creator is credited to the archive and one without an identifier is skipped`() {
        assertThat(ArchiveMapper.video(obj("""{"identifier":"x1","title":"T"}"""))!!.creatorName).isEqualTo("Internet Archive")
        assertThat(ArchiveMapper.video(obj("""{"title":"T"}"""))).isNull()
    }

    @Test
    fun `archive files are read with sizes given as text or numbers`() {
        val files = ArchiveMapper.files(obj("""{"files":[{"name":"a.mp4","format":"h.264","size":"1000"},{"name":"b.mp4","format":"MPEG4","size":2000},{"format":"x"}]}"""))
        assertThat(files).containsExactly(ArchiveFile("a.mp4", "h.264", 1000L), ArchiveFile("b.mp4", "MPEG4", 2000L)).inOrder()
    }

    @Test
    fun `urls and hosts are built safely`() {
        assertThat(absoluteUrl("tilvids.com", "/p.png")).isEqualTo("https://tilvids.com/p.png")
        assertThat(absoluteUrl("tilvids.com", "https://other.example.org/p.png")).isEqualTo("https://other.example.org/p.png")
        assertThat(hostOfUrl("https://Video.Example.org:8443/w/x?y=1")).isEqualTo("video.example.org")
        assertThat(hostOfUrl("not a url")).isNull()
    }
}
