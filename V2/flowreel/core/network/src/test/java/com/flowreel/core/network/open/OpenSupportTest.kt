package com.flowreel.core.network.open

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class OpenSupportTest {

    @Test
    fun `a PeerTube video id round-trips`() {
        val id = OpenIds.peerTubeVideo("tilvids.com", "a1B2c3D4e5")
        assertThat(OpenIds.parse(id)).isEqualTo(OpenId.PeerTubeVideo("tilvids.com", "a1B2c3D4e5"))
    }

    @Test
    fun `a PeerTube channel, an archive item and an archive creator round-trip`() {
        assertThat(OpenIds.parse(OpenIds.peerTubeChannel("blender", "video.blender.org"))).isEqualTo(OpenId.PeerTubeChannel("blender", "video.blender.org"))
        assertThat(OpenIds.parse(OpenIds.archiveItem("Sintel_2010"))).isEqualTo(OpenId.ArchiveItem("Sintel_2010"))
        assertThat(OpenIds.parse(OpenIds.archiveCreator("Blender Foundation"))).isEqualTo(OpenId.ArchiveCreator("Blender Foundation"))
    }

    @Test
    fun `hosts are lower-cased`() {
        assertThat(OpenIds.parse("pt:TilVids.COM:abcdef123")).isEqualTo(OpenId.PeerTubeVideo("tilvids.com", "abcdef123"))
    }

    @Test
    fun `a deep link cannot point the app at a private or non-public host`() {
        for (host in listOf("localhost", "127.0.0.1", "192.168.1.5", "10.0.0.1", "router", "printer.local", "nas.internal", "evil.test", "a..b.com", "-bad.com", "bad-.com", "host with space.com", "")) {
            assertThat(OpenIds.parse("pt:$host:abcdef123")).isNull()
            assertThat(OpenIds.parse("ptc:chan@$host")).isNull()
        }
    }

    @Test
    fun `a malformed id is rejected rather than guessed at`() {
        for (id in listOf("", "pt:", "pt:tilvids.com", "pt:tilvids.com:", "pt::abcdef", "pt:tilvids.com:short", "pt:tilvids.com:has space abc", "ptc:@tilvids.com", "ptc:name@", "ptc:nameonly",
                          "ia:", "ia:.hidden", "ia:has/slash", "iac:", "iac:   ", "demo-1", "local-2", "https://evil.example/x")) {
            assertThat(OpenIds.parse(id)).isNull()
        }
    }

    @Test
    fun `isOpen separates our ids from the demo ones`() {
        assertThat(OpenIds.isOpen("pt:x.y:abcdef")).isTrue()
        assertThat(OpenIds.isOpen("ia:Sintel")).isTrue()
        assertThat(OpenIds.isOpen("local-1")).isFalse()
        assertThat(OpenIds.isOpen("bbb")).isFalse()
    }

    @Test
    fun `an ISO timestamp becomes epoch milliseconds in UTC`() {
        assertThat(OpenTime.parseIsoMillis("2024-01-02T03:04:05.123Z")).isEqualTo(1_704_164_645_000L)
        assertThat(OpenTime.parseIsoMillis("2024-01-02T03:04:05Z")).isEqualTo(1_704_164_645_000L)
    }

    @Test
    fun `a missing or malformed timestamp is zero, not a crash`() {
        for (t in listOf(null, "", "yesterday", "2024-13-45T99:99:99Z", "2024-01-02")) assertThat(OpenTime.parseIsoMillis(t)).isEqualTo(0L)
    }

    @Test
    fun `runtimes parse in every shape the Internet Archive uses`() {
        assertThat(OpenTime.parseRuntimeMillis("1:02:03")).isEqualTo(3_723_000L)
        assertThat(OpenTime.parseRuntimeMillis("02:30")).isEqualTo(150_000L)
        assertThat(OpenTime.parseRuntimeMillis("90.5")).isEqualTo(90_500L)
        assertThat(OpenTime.parseRuntimeMillis(" 45 ")).isEqualTo(45_000L)
    }

    @Test
    fun `an unknown runtime is zero`() {
        for (t in listOf(null, "", "   ", "abc", "1:xx:03")) assertThat(OpenTime.parseRuntimeMillis(t)).isEqualTo(0L)
    }

    @Test
    fun `html becomes plain text`() {
        assertThat(OpenText.plain("<p>Hello <b>world</b></p><p>Second &amp; last</p>")).isEqualTo("Hello world\nSecond & last")
    }

    @Test
    fun `entities are decoded once and not twice`() {
        assertThat(OpenText.plain("5 &lt; 6 &amp;lt; 7")).isEqualTo("5 < 6 &lt; 7")
    }

    @Test
    fun `line breaks and runs of blank lines are tidied`() {
        assertThat(OpenText.plain("a<br/>b<br>\n\n\n\nc")).isEqualTo("a\nb\n\nc")
    }

    @Test
    fun `long text is cut with an ellipsis and null or blank is empty`() {
        assertThat(OpenText.plain("x".repeat(50), maxLength = 10)).isEqualTo("xxxxxxxxxx\u2026")
        assertThat(OpenText.plain(null)).isEmpty()
        assertThat(OpenText.plain("   ")).isEmpty()
    }

    @Test
    fun `the app's categories map to PeerTube categories and back`() {
        assertThat(OpenCategories.peerTubeIds("MUSIC")).containsExactly(1)
        assertThat(OpenCategories.peerTubeIds("learning")).containsExactly(12, 13, 15)
        assertThat(OpenCategories.peerTubeIds("TRENDING")).isEmpty()
        assertThat(OpenCategories.peerTubeIds(null)).isEmpty()
        assertThat(OpenCategories.fromPeerTube(7)).isEqualTo("GAMING")
        assertThat(OpenCategories.fromPeerTube(13)).isEqualTo("LEARNING")
        assertThat(OpenCategories.fromPeerTube(99)).isEqualTo("OTHER")
        assertThat(OpenCategories.fromPeerTube(null)).isEqualTo("OTHER")
    }

    @Test
    fun `archive subjects exist for the named categories only`() {
        assertThat(OpenCategories.archiveSubjects("MUSIC")).contains("music")
        assertThat(OpenCategories.archiveSubjects("TRENDING")).isNull()
        assertThat(OpenCategories.archiveSubjects(null)).isNull()
    }

    private fun f(name: String, format: String, size: Long) = ArchiveFile(name, format, size)

    @Test
    fun `the h264 derivative is preferred, then the small one, then the original`() {
        val files = listOf(f("a.mp4", "MPEG4", 900), f("a_512kb.mp4", "512Kb MPEG4", 100), f("a_h264.mp4", "h.264", 500), f("a.ogv", "Ogg Video", 50))
        assertThat(ArchiveFiles.pickPlayable(files)?.name).isEqualTo("a_h264.mp4")
        assertThat(ArchiveFiles.pickPlayable(files.filter { it.format != "h.264" })?.name).isEqualTo("a_512kb.mp4")
        assertThat(ArchiveFiles.pickPlayable(files.filter { it.format == "MPEG4" })?.name).isEqualTo("a.mp4")
    }

    @Test
    fun `among equals the smaller file wins and an unknown format still plays if it is an mp4`() {
        assertThat(ArchiveFiles.pickPlayable(listOf(f("big.mp4", "h.264", 900), f("small.mp4", "h.264", 100)))?.name).isEqualTo("small.mp4")
        assertThat(ArchiveFiles.pickPlayable(listOf(f("x.mp4", "Something Else", 10), f("y.mp4", "Other", 5)))?.name).isEqualTo("y.mp4")
    }

    @Test
    fun `empty files, non-mp4 files and an empty list give nothing`() {
        assertThat(ArchiveFiles.pickPlayable(emptyList())).isNull()
        assertThat(ArchiveFiles.pickPlayable(listOf(f("a.mp4", "h.264", 0), f("b.ogv", "Ogg Video", 10), f("c.mkv", "Matroska", 10)))).isNull()
    }

    @Test
    fun `the extension match ignores case`() {
        assertThat(ArchiveFiles.pickPlayable(listOf(f("MOVIE.MP4", "h.264", 10)))?.name).isEqualTo("MOVIE.MP4")
    }

    @Test
    fun `download urls encode spaces and keep folders`() {
        assertThat(ArchiveFiles.downloadUrl("Item_1", "My Movie (1950).mp4")).isEqualTo("https://archive.org/download/Item_1/My%20Movie%20%281950%29.mp4")
        assertThat(ArchiveFiles.downloadUrl("Item_1", "sub dir/clip.mp4")).isEqualTo("https://archive.org/download/Item_1/sub%20dir/clip.mp4")
    }

    @Test
    fun `the page token round-trips`() {
        val t = OpenToken(ptStart = 40, iaPage = 3, ptDone = true, iaDone = false)
        assertThat(OpenToken.parse(t.encode())).isEqualTo(t)
    }

    @Test
    fun `a missing or damaged token means the first page`() {
        for (t in listOf(null, "", "garbage", "1,2,3", "a,b,c,d", "1,2,3,4,x", "1,2,3,4,5,6")) assertThat(OpenToken.parse(t)).isEqualTo(OpenToken.FIRST)
    }

    @Test
    fun `a token with silly numbers is clamped`() {
        assertThat(OpenToken.parse("-5,0,0,0")).isEqualTo(OpenToken(0, 1, false, false))
    }

    @Test
    fun `the page token carries its variant, and an old four-part token still reads as variant zero`() {
        assertThat(OpenToken.parse(OpenToken(12, 3, false, false, variant = 4).encode()).variant).isEqualTo(4)
        assertThat(OpenToken.parse("12,3,0,0")).isEqualTo(OpenToken(12, 3, false, false, 0))
        assertThat(OpenToken.parse("0,1,0,0,7").variant).isEqualTo(2)     // wrapped into range
        assertThat(OpenToken.fresh(variant = -1, ptStart = -5, iaPage = 0)).isEqualTo(OpenToken(0, 1, false, false, 4))
    }

    @Test
    fun `no creator may fill more than the allowed share of a page`() {
        val items = listOf("a1", "a2", "b1", "a3", "b2", "a4")
        assertThat(OpenMerge.limitPerKey(items, 2) { it.take(1) }).containsExactly("a1", "a2", "b1", "b2").inOrder()
        assertThat(OpenMerge.limitPerKey(emptyList<String>(), 2) { it }).isEmpty()
    }

    @Test
    fun `the language setting becomes PeerTube codes and an archive clause`() {
        assertThat(OpenLanguage.normalize("Hindi")).isEqualTo("hi")
        assertThat(OpenLanguage.normalize(" EN ")).isEqualTo("en")
        assertThat(OpenLanguage.normalize("klingon")).isEqualTo("any")
        assertThat(OpenLanguage.normalize(null)).isEqualTo("any")
        assertThat(OpenLanguage.peerTubeCodes("hi")).containsExactly("hi")
        assertThat(OpenLanguage.peerTubeCodes("any")).isEmpty()
        assertThat(OpenLanguage.archiveClause("hi")).contains("Hindi")
        assertThat(OpenLanguage.archiveClause("en")).contains("English")
        assertThat(OpenLanguage.archiveClause("any")).isNull()
    }

    @Test
    fun `every feed variant has its own sort`() {
        val all = (0 until OpenToken.VARIANTS).map { OpenSorts.peerTube(it) }
        assertThat(all.toSet().size).isEqualTo(OpenToken.VARIANTS)          // five different lists, not one
        assertThat(OpenSorts.peerTube(-1)).isEqualTo(OpenSorts.peerTube(4))
    }

    @Test
    fun `two lists are interleaved and the longer one finishes the list`() {
        assertThat(OpenMerge.interleave(listOf("a1", "a2", "a3", "a4"), listOf("b1", "b2")) { it }).containsExactly("a1", "b1", "a2", "b2", "a3", "a4").inOrder()
        assertThat(OpenMerge.interleave(emptyList(), listOf("b1")) { it }).containsExactly("b1")
        assertThat(OpenMerge.interleave(emptyList<String>(), emptyList()) { it }).isEmpty()
    }

    @Test
    fun `a duplicate keeps its first place`() {
        assertThat(OpenMerge.interleave(listOf("x", "y"), listOf("x", "z")) { it }).containsExactly("x", "y", "z").inOrder()
    }
}
