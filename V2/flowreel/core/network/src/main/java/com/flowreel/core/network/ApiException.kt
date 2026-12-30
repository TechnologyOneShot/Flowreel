package com.flowreel.core.network

import java.io.IOException

/**
 * Thrown by [com.flowreel.core.network.interceptor.ResponseValidationInterceptor].
 * :core:data maps this to a typed DomainError — nothing upstream ever sees a
 * raw HTTP status code or a bare [retrofit2.HttpException].
 *
 * **It extends [IOException] on purpose, and must keep doing so.** OkHttp only
 * tolerates IOExceptions escaping an interceptor. Retrofit's `suspend`
 * functions run through `Call.enqueue`, and for anything else thrown from an
 * interceptor OkHttp delivers a failure to the callback *and then re-throws on
 * its dispatcher thread* — an uncaught exception that kills the process. With
 * this a plain `Exception` (as it was through Phase 6), every 403, 404, 429
 * and 5xx would have crashed the app instead of showing an error.
 * `ApiErrorHandlingTest` fails if that regresses.
 */
class ApiException(
    val httpCode: Int,
    val errorCode: String?,
    override val message: String,
    val retryAfterSeconds: Long? = null,
) : IOException(message)
