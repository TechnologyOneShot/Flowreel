package com.flowreel.core.network

import com.flowreel.core.network.api.FlowreelApiService
import com.flowreel.core.network.dto.CreateCommentRequestDto
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Pins what API.md promises: the HTTP method, path, query and body of each
 * endpoint, and that capabilities are required. If the client and the
 * document ever disagree, one of these fails.
 */
class ApiContractTest {

    private val server = MockWebServer()
    private lateinit var api: FlowreelApiService

    @Before
    fun setUp() {
        server.start()
        api = apiFor(server, FakeTokenProvider(token = "t"))
    }

    @After
    fun tearDown() = server.shutdown()

    private fun RecordedRequest.line() = "$method $path"

    @Test
    fun `subscribe and unsubscribe`() = runBlocking {
        server.enqueue(emptyResponse(204))
        server.enqueue(emptyResponse(204))

        api.subscribe("c1") // a 204 with no body must be accepted for a Unit result
        api.unsubscribe("c1")

        assertThat(server.takeRequest().line()).isEqualTo("POST /v1/creators/c1/subscription")
        assertThat(server.takeRequest().line()).isEqualTo("DELETE /v1/creators/c1/subscription")
    }

    @Test
    fun `like and unlike`() = runBlocking {
        server.enqueue(emptyResponse(204))
        server.enqueue(emptyResponse(204))

        api.likeVideo("v1")
        api.unlikeVideo("v1")

        assertThat(server.takeRequest().line()).isEqualTo("PUT /v1/videos/v1/like")
        assertThat(server.takeRequest().line()).isEqualTo("DELETE /v1/videos/v1/like")
    }

    @Test
    fun `the access token is sent as a bearer credential`() = runBlocking {
        server.enqueue(emptyResponse(204))

        api.likeVideo("v1")

        assertThat(server.takeRequest().headers["Authorization"]).isEqualTo("Bearer t")
    }

    @Test
    fun `comments are paged with a token and a size`() = runBlocking {
        server.enqueue(jsonResponse(200, """{"items":[{"id":"c1","videoId":"v1","authorName":"Ana","text":"hi","createdAt":1}],"nextPageToken":"n2"}"""))

        val page = api.getComments("v1", pageToken = "abc", pageSize = 20)

        assertThat(server.takeRequest().line()).isEqualTo("GET /v1/videos/v1/comments?pageToken=abc&pageSize=20")
        assertThat(page.items.single().text).isEqualTo("hi")
        assertThat(page.nextPageToken).isEqualTo("n2")
    }

    @Test
    fun `the first page omits the page token`() = runBlocking {
        server.enqueue(jsonResponse(200, """{"items":[]}"""))

        api.getComments("v1")

        assertThat(server.takeRequest().line()).isEqualTo("GET /v1/videos/v1/comments?pageSize=20")
    }

    @Test
    fun `posting a comment sends the text as JSON and returns the created comment`() = runBlocking {
        server.enqueue(jsonResponse(200, """{"id":"c9","videoId":"v1","authorName":"Me","text":"hello","createdAt":5}"""))

        val created = api.postComment("v1", CreateCommentRequestDto("hello"))

        val request = server.takeRequest()
        assertThat(request.line()).isEqualTo("POST /v1/videos/v1/comments")
        assertThat(request.body.readUtf8()).isEqualTo("""{"text":"hello"}""")
        assertThat(created.id).isEqualTo("c9")
    }

    @Test
    fun `creator videos and the subscription feed are paged`() = runBlocking {
        server.enqueue(jsonResponse(200, """{"items":[]}"""))
        server.enqueue(jsonResponse(200, """{"items":[]}"""))

        api.getCreatorVideos("c1", pageToken = "p", pageSize = 10)
        api.getSubscriptionFeed(pageToken = "q", pageSize = 5)

        assertThat(server.takeRequest().line()).isEqualTo("GET /v1/creators/c1/videos?pageToken=p&pageSize=10")
        assertThat(server.takeRequest().line()).isEqualTo("GET /v1/subscriptions/feed?pageToken=q&pageSize=5")
    }

    @Test
    fun `an unknown field in a response is ignored`() = runBlocking {
        server.enqueue(jsonResponse(200, videoJson(extra = ""","someFieldAddedLater":{"x":1}""")))

        assertThat(api.getVideo("v1").id).isEqualTo("v1")
    }

    @Test
    fun `a video without capabilities fails to parse instead of defaulting to allowed`() = runBlocking {
        // API.md and SECURITY.md both promise this. If DTOs ever gained defaults here, a
        // backend that forgot the block would silently enable downloads/PiP for everyone.
        server.enqueue(jsonResponse(200, videoJson(capabilities = null)))

        val failure = runCatching { api.getVideo("v1") }.exceptionOrNull()

        assertThat(failure).isInstanceOf(SerializationException::class.java)
    }

    @Test
    fun `a capabilities block missing a single flag fails to parse too`() = runBlocking {
        val withoutPip = ALL_CAPABILITIES.replace(""""pipAllowed":true,""", "")
        server.enqueue(jsonResponse(200, videoJson(capabilities = withoutPip)))

        val failure = runCatching { api.getVideo("v1") }.exceptionOrNull()

        assertThat(failure).isInstanceOf(SerializationException::class.java)
    }
}
