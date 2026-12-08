package com.flowreel.core.network.interceptor

import com.flowreel.core.network.ApiException
import com.flowreel.core.network.dto.ApiErrorBody
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/**
 * Section 26/29 — turns a non-2xx HTTP response into a typed [ApiException]
 * carrying the server's own error code and retry guidance, instead of
 * letting a bare [retrofit2.HttpException] leak into the domain layer.
 */
class ResponseValidationInterceptor @Inject constructor(
    private val json: Json,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        if (response.isSuccessful) return response

        val bodyString = response.peekBody(Long.MAX_VALUE).string()
        val parsed = runCatching { json.decodeFromString(ApiErrorBody.serializer(), bodyString) }.getOrNull()

        throw ApiException(
            httpCode = response.code,
            errorCode = parsed?.code,
            message = parsed?.message ?: "Request failed with HTTP ${response.code}",
            retryAfterSeconds = parsed?.retryAfterSeconds,
        )
    }
}
