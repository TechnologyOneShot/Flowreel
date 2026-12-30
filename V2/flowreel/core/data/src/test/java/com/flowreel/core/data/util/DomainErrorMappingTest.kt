package com.flowreel.core.data.util

import com.flowreel.core.model.error.DomainError
import com.flowreel.core.network.ApiException
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.IOException

class DomainErrorMappingTest {

    @Test
    fun `401 maps to Auth error requiring sign-in`() {
        val error = ApiException(httpCode = 401, errorCode = "unauthorized", message = "Session expired.")
            .toDomainError()
        assertThat(error).isInstanceOf(DomainError.Auth::class.java)
        assertThat((error as DomainError.Auth).requiresSignIn).isTrue()
    }

    @Test
    fun `429 maps to Quota error carrying retry-after`() {
        val error = ApiException(httpCode = 429, errorCode = "rate_limited", message = "Slow down.", retryAfterSeconds = 30)
            .toDomainError()
        assertThat(error).isInstanceOf(DomainError.Quota::class.java)
        assertThat((error as DomainError.Quota).retryAfterSeconds).isEqualTo(30)
    }

    @Test
    fun `plain IOException maps to Network error`() {
        val error = IOException("connection reset").toDomainError()
        assertThat(error).isInstanceOf(DomainError.Network::class.java)
    }

    @Test
    fun `503 maps to Network error`() {
        val error = ApiException(httpCode = 503, errorCode = null, message = "down for maintenance")
            .toDomainError()
        assertThat(error).isInstanceOf(DomainError.Network::class.java)
    }

    @Test
    fun `404 maps to NotFound error`() {
        val error = ApiException(httpCode = 404, errorCode = "not_found", message = "Video is unavailable.")
            .toDomainError()
        assertThat(error).isInstanceOf(DomainError.NotFound::class.java)
    }

    @Test
    fun `an ApiException is an IOException but is still classified by its status, not as a network failure`() {
        // ApiException extends IOException so OkHttp will let it out of an interceptor. The
        // mapping must therefore test for it BEFORE the generic IOException branch, or every
        // 404 and 403 would be reported to the user as "No internet connection."
        val error = ApiException(httpCode = 404, errorCode = null, message = "gone")

        assertThat(error is java.io.IOException).isTrue()
        assertThat(error.toDomainError()).isInstanceOf(DomainError.NotFound::class.java)
    }
}
