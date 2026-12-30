package com.flowreel.core.data.util

import com.flowreel.core.model.error.DomainError
import com.flowreel.core.network.ApiException
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * Section 29 — the single place a raw exception becomes a typed [DomainError].
 * Nothing above this layer (ViewModels, UI) ever inspects an HTTP status code
 * or catches [IOException] directly.
 */
fun Throwable.toDomainError(): DomainError = when (this) {
    is ApiException -> when (httpCode) {
        401 -> DomainError.Auth(message ?: "Your session expired. Please sign in again.", requiresSignIn = true)
        403 -> DomainError.Permission(message ?: "You don't have access to this content.")
        404 -> DomainError.NotFound(message ?: "This content is unavailable.")
        409 -> DomainError.Unknown(message ?: "That change conflicts with a more recent update.")
        429 -> DomainError.Quota(message ?: "Too many requests — please slow down.", retryAfterSeconds)
        in 500..599 -> DomainError.Network(message ?: "The server had a problem. Please try again.")
        else -> DomainError.Unknown(message ?: "Something went wrong.")
    }
    is SocketTimeoutException -> DomainError.Network("The request timed out.", isTimeout = true)
    is IOException -> DomainError.Network("No internet connection.")
    else -> DomainError.Unknown(message ?: "Something went wrong.")
}
