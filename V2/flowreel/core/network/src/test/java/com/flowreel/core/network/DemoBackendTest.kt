package com.flowreel.core.network

import com.flowreel.core.network.api.FlowreelApiService
import com.flowreel.core.network.demo.DemoBackendInterceptor
import com.flowreel.core.network.demo.DemoProbe
import com.flowreel.core.network.demo.ProbeResult
import com.flowreel.core.network.di.NetworkFactory
import com.flowreel.core.network.dto.AddPlaylistItemRequestDto
import com.flowreel.core.network.dto.CreateCommentRequestDto
import com.flowreel.core.network.dto.CreatePlaylistRequestDto
import com.flowreel.core.network.interceptor.AuthInterceptor
import com.flowreel.core.network.interceptor.ResponseValidationInterceptor
import com.flowreel.core.network.interceptor.TokenAuthenticator
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CountDownLatch
import okhttp3.logging.HttpLoggingInterceptor
import org.junit.Test

/**
 * Demo mode answers every endpoint with the same DTOs the real client parses, so these tests run the
 * REAL client stack (interceptors, Retrofit, JSON) against it. No network is touched: the interceptor
 * stands in for it, and the reachability probe is a fake.
 */
class DemoBackendTest {

    private val json = NetworkFactory.json()
    private val now = 1_700_000_000_000L

    /** A probe that answers "reachable" for the URLs [reachable] accepts; [rangeSupported] is the separate Range fact. */
    private fun reachableWhen(rangeSupported: Boolean = true, reachable: (String) -> Boolean) = DemoProbe { url ->
        if (reachable(url)) ProbeResult(reachable = true, rangeSupported = rangeSupported, failure = null) else ProbeResult.unreachable("test: down")
    }

    private fun api(token: String? = null, probe: DemoProbe = reachableWhen { true }, probeWaitMs: Long = 1_500L): FlowreelApiService {
        val provider = FakeTokenProvider(token)
        val client = NetworkFactory.client(
            authInterceptor = AuthInterceptor(provider),
            responseValidationInterceptor = ResponseValidationInterceptor(json),
            authenticator = TokenAuthenticator(provider),
            loggingLevel = HttpLoggingInterceptor.Level.NONE,
            demoInterceptor = DemoBackendInterceptor(json, "/v1/", probe, probeWaitMs) { now },
        )
        return NetworkFactory.retrofit(client, json, "https://api.demo.test/v1/").create(FlowreelApiService::class.java)
    }

    private fun ApiException?.code() = this?.httpCode

    // ------------------------------------------------------------------ the feed

    @Test
    fun `the home feed lists videos and every one parses with its capabilities`() = runBlocking {
        val feed = api().getHomeFeed(pageSize = 50)

        assertThat(feed.items.map { it.id }).containsAtLeast("local-1", "local-2", "local-3", "bbb", "sintel")
        assertThat(feed.items.all { it.capabilities.availableQualities.isNotEmpty() }).isTrue()
        assertThat(feed.nextPageToken).isNull()
    }

    @Test
    fun `paging walks the whole catalogue exactly once`() = runBlocking {
        val api = api()
        val everything = api.getHomeFeed(pageSize = 50).items.map { it.id }

        val walked = mutableListOf<String>()
        var token: String? = null
        do {
            val page = api.getHomeFeed(pageToken = token, pageSize = 5)
            walked += page.items.map { it.id }
            token = page.nextPageToken
        } while (token != null)

        assertThat(walked).containsExactlyElementsIn(everything).inOrder()
        assertThat(walked).containsNoDuplicates()
    }

    @Test
    fun `a category filters the feed`() = runBlocking {
        val sports = api().getHomeFeed(category = "SPORTS").items

        assertThat(sports).isNotEmpty()
        assertThat(sports.map { it.category }.toSet()).containsExactly("SPORTS")
    }

    // ------------------------------------------------------------------ reachability, decided on the device

    @Test
    fun `a remote sample that cannot be reached is hidden, but bundled clips never are`() = runBlocking {
        // Every mirror of Big Buck Bunny is "down".
        val api = api(probe = reachableWhen { url -> !url.contains("BigBuckBunny", ignoreCase = true) })

        val ids = api.getHomeFeed(pageSize = 50).items.map { it.id }

        assertThat(ids).doesNotContain("bbb")
        assertThat(ids).containsAtLeast("sintel", "local-1", "local-2", "local-3")
    }

    @Test
    fun `with nothing reachable the feed shows exactly the bundled clips and no remote sample`() = runBlocking {
        // Phase 7D.5 changed this on purpose: the feed used to "fail open" and list unreachable remote samples as if
        // they were playable. Now the device is offline => only what is really on the device is offered.
        val ids = api(probe = reachableWhen { false }).getHomeFeed(pageSize = 50).items.map { it.id }

        assertThat(ids).containsExactly("local-1", "local-2", "local-3")
    }

    @Test
    fun `a probe that throws leaves that sample out but the feed still loads`() = runBlocking {
        val probe = DemoProbe { url ->
            if (url.contains("Sintel", ignoreCase = true)) throw IllegalStateException("boom") else ProbeResult(true, true, null)
        }

        val ids = api(probe = probe).getHomeFeed(pageSize = 50).items.map { it.id }

        assertThat(ids).doesNotContain("sintel")
        assertThat(ids).containsAtLeast("local-1", "bbb")
    }

    @Test
    fun `the first feed answers within its probe budget even when a host never answers`() = runBlocking {
        val hang = CountDownLatch(1)
        val probe = DemoProbe { hang.await(); ProbeResult(true, true, null) }   // every remote probe hangs
        val api = api(probe = probe, probeWaitMs = 100)

        val started = System.nanoTime()
        val ids = api.getHomeFeed(pageSize = 50).items.map { it.id }
        val tookMs = (System.nanoTime() - started) / 1_000_000
        hang.countDown()

        assertThat(ids).containsExactly("local-1", "local-2", "local-3")   // the bundled clips, not a spinner
        assertThat(tookMs).isLessThan(3_000)
    }

    @Test
    fun `a host that is reachable but ignores Range is playable and not downloadable, and says why`() = runBlocking {
        val api = api(token = "t", probe = reachableWhen(rangeSupported = false) { true })

        val listed = api.getHomeFeed(pageSize = 50).items.first { it.id == "bbb" }
        assertThat(listed.capabilities.downloadToDeviceAllowed).isFalse()                    // reachable != seekable
        assertThat(api.getPlaybackSource("bbb").streamUrl).startsWith("https://")           // yet it plays
        val auth = api.getDownloadAuthorization("bbb")
        assertThat(auth.downloadAllowed).isFalse()
        assertThat(auth.denialReason).contains("resuming")
    }

    @Test
    fun `a host that honours Range is downloadable`() = runBlocking {
        val api = api(token = "t", probe = reachableWhen(rangeSupported = true) { true })

        assertThat(api.getHomeFeed(pageSize = 50).items.first { it.id == "bbb" }.capabilities.downloadToDeviceAllowed).isTrue()
        assertThat(api.getDownloadAuthorization("bbb").downloadAllowed).isTrue()
    }

    @Test
    fun `a video removed after a successful probe is reported unavailable, not handed to the player`() = runBlocking {
        var removed = false
        val api = api(probe = DemoProbe { if (removed) ProbeResult.unreachable("HTTP 404") else ProbeResult(true, true, null) })
        assertThat(api.getHomeFeed(pageSize = 50).items.map { it.id }).contains("bbb")      // it was listed

        removed = true
        val error = runCatching { api.getPlaybackSource("bbb") }.exceptionOrNull() as? ApiException

        assertThat(error.code()).isEqualTo(503)
        assertThat(error?.errorCode).isEqualTo("media_unavailable")
    }

    @Test
    fun `a bundled clip is played straight from the APK assets`() = runBlocking {
        val source = api().getPlaybackSource("local-1")

        assertThat(source.streamUrl).isEqualTo("asset:///demo/clip_1.mp4")
        assertThat(source.mimeType).isEqualTo("video/mp4")
    }

    @Test
    fun `a remote sample is played from the first mirror that actually answered`() = runBlocking {
        val exoMirror = "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4"
        val api = api(probe = reachableWhen { url -> url == exoMirror || !url.contains("BigBuckBunny", ignoreCase = true) })

        assertThat(api.getPlaybackSource("bbb").streamUrl).isEqualTo(exoMirror)
    }

    // ------------------------------------------------------------------ search, related, creators

    @Test
    fun `search matches titles and creators ignoring case`() = runBlocking {
        val api = api()

        assertThat(api.search("SINTEL").videos.map { it.id }).contains("sintel")
        assertThat(api.search("blender").videos.map { it.creatorId }.toSet()).containsExactly("blender")
        assertThat(api.getSearchSuggestions("bunny").suggestions).contains("Big Buck Bunny")
    }

    @Test
    fun `related videos exclude the current one`() = runBlocking {
        val related = api().getRelatedVideos("bbb")

        assertThat(related).isNotEmpty()
        assertThat(related.map { it.id }).doesNotContain("bbb")
    }

    @Test
    fun `an unknown video is a 404 ApiException`() = runBlocking {
        val failure = runCatching { api().getVideo("no-such-video") }.exceptionOrNull() as? ApiException

        assertThat(failure.code()).isEqualTo(404)
    }

    // ------------------------------------------------------------------ the fake account

    @Test
    fun `account features need a token and are reflected afterwards`() = runBlocking {
        val anonymous = runCatching { api().likeVideo("bbb") }.exceptionOrNull() as? ApiException
        assertThat(anonymous.code()).isEqualTo(401)

        val signedIn = api(token = "demo-access-token")
        signedIn.likeVideo("bbb")
        assertThat(signedIn.getVideo("bbb").isLiked).isTrue()
        signedIn.unlikeVideo("bbb")
        assertThat(signedIn.getVideo("bbb").isLiked).isFalse()
        assertThat(signedIn.getCurrentUser().displayName).isEqualTo("Demo User")
    }

    @Test
    fun `following a creator shows up in subscriptions and the subscription feed`() = runBlocking {
        val api = api(token = "demo-access-token")

        api.subscribe("blender")

        assertThat(api.getSubscriptions().map { it.id }).containsExactly("blender")
        assertThat(api.getCreator("blender").isSubscribed).isTrue()
        val feed = api.getSubscriptionFeed().items
        assertThat(feed).isNotEmpty()
        assertThat(feed.map { it.creatorId }.toSet()).containsExactly("blender")

        api.unsubscribe("blender")
        assertThat(api.getSubscriptions()).isEmpty()
    }

    @Test
    fun `a posted comment comes first, and an empty one is refused`() = runBlocking {
        val api = api(token = "demo-access-token")

        val created = api.postComment("bbb", CreateCommentRequestDto("  hello there  "))

        assertThat(created.text).isEqualTo("hello there")
        assertThat(api.getComments("bbb").items.first().text).isEqualTo("hello there")
        val refused = runCatching { api.postComment("bbb", CreateCommentRequestDto("   ")) }.exceptionOrNull() as? ApiException
        assertThat(refused.code()).isEqualTo(400)
    }

    @Test
    fun `playlists can be created, filled and deleted`() = runBlocking {
        val api = api(token = "demo-access-token")

        val playlist = api.createPlaylist(CreatePlaylistRequestDto("Favourites"))
        assertThat(playlist.itemCount).isEqualTo(0)
        api.addPlaylistItem(playlist.id, AddPlaylistItemRequestDto("bbb"))

        val listed = api.getPlaylists().single()
        assertThat(listed.itemCount).isEqualTo(1)
        assertThat(listed.thumbnailUrl).isNotEmpty()

        api.deletePlaylist(playlist.id)
        assertThat(api.getPlaylists()).isEmpty()
    }

    @Test
    fun `a bundled clip refuses download with a reason, a reachable sample is authorized`() = runBlocking {
        val api = api(token = "demo-access-token")

        val bundled = api.getDownloadAuthorization("local-1")
        assertThat(bundled.downloadAllowed).isFalse()
        assertThat(bundled.denialReason).isNotEmpty()

        val remote = api.getDownloadAuthorization("sintel")
        assertThat(remote.downloadAllowed).isTrue()
        assertThat(remote.signedDownloadUrl).startsWith("https://")
        assertThat(remote.checksum).isNull() // none published, so the worker must skip verification
    }
}
