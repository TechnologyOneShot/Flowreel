package com.flowreel.core.model.error

/**
 * Typed errors (Section 29). Repositories translate every network/DB/player
 * exception into one of these before it crosses into the domain/UI layer —
 * UI code never pattern-matches on a raw Throwable or HTTP status code.
 */
sealed class DomainError(open val message: String) {
    data class Network(override val message: String, val isTimeout: Boolean = false) : DomainError(message)
    data class Auth(override val message: String, val requiresSignIn: Boolean) : DomainError(message)
    data class Playback(override val message: String, val isRecoverable: Boolean) : DomainError(message)
    data class Download(override val message: String) : DomainError(message)
    data class Permission(override val message: String) : DomainError(message)
    data class Quota(override val message: String, val retryAfterSeconds: Long? = null) : DomainError(message)
    data class NotFound(override val message: String) : DomainError(message)
    data class ProviderRestriction(override val message: String) : DomainError(message)
    data class Storage(override val message: String) : DomainError(message)
    data class Unknown(override val message: String) : DomainError(message)
}
