package com.flowreel.core.data.session

import com.flowreel.core.network.ApiException
import com.flowreel.core.network.auth.RefreshResult
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.SerializationException
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

/** Which failed refreshes end a session and which leave it alone: the difference between "signed out" and "walked into a lift". */
class RefreshFailureTest {

    private fun api(code: Int) = ApiException(httpCode = code, errorCode = null, message = "x")

    @Test
    fun `a refused refresh token ends the session`() {
        for (code in listOf(400, 401, 403)) {
            assertThat(api(code).toRefreshFailure()).isEqualTo(RefreshResult.Rejected)
        }
    }

    @Test
    fun `rate limits and server trouble do not`() {
        for (code in listOf(429, 500, 502, 503)) {
            assertThat(api(code).toRefreshFailure()).isEqualTo(RefreshResult.Unavailable)
        }
    }

    @Test
    fun `no connection or a timeout does not`() {
        assertThat(IOException("no route").toRefreshFailure()).isEqualTo(RefreshResult.Unavailable)
        assertThat(SocketTimeoutException().toRefreshFailure()).isEqualTo(RefreshResult.Unavailable)
    }

    @Test
    fun `an unparsable success response does not`() {
        assertThat(SerializationException("bad json").toRefreshFailure()).isEqualTo(RefreshResult.Unavailable)
    }
}
