package com.flowreel.feature.profile.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.flowreel.core.model.error.DomainError
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface OidcResult<out T> {
    data class Success<T>(val value: T) : OidcResult<T>

    /** The user backed out of the browser — not an error, and never shown as one. */
    data object Cancelled : OidcResult<Nothing>

    data class Failure(val error: DomainError) : OidcResult<Nothing>
}

/** `toString()` is redacted on purpose: nothing that logs one of these by accident may leak a token (Section 44). */
data class OidcTokens(val accessToken: String, val refreshToken: String, val expiresInSeconds: Long) {
    override fun toString(): String = "OidcTokens(redacted)"
}

/**
 * Section 32/39 — sign-in is the OAuth2 authorization-code flow with PKCE,
 * in a Custom Tab, via AppAuth: the user types their credentials into their
 * identity provider's own page, never into this app, and the app only ever
 * receives tokens. AppAuth generates the PKCE code verifier itself and keeps
 * it inside the `AuthorizationRequest` that comes back in the result Intent
 * — which is why [completeSignIn] still works if the process was killed
 * while the user was in the browser.
 *
 * The issuer, client id, and redirect URI are *public* identifiers supplied
 * by :app (a public client has no secret to protect). Nothing secret ships
 * in the APK — see SECURITY.md.
 */
@Singleton
class OidcAuthenticator @Inject constructor(
    @ApplicationContext private val context: Context,
    @Named("oidcIssuerUrl") private val issuerUrl: String,
    @Named("oidcClientId") private val clientId: String,
    @Named("oidcRedirectUri") private val redirectUri: String,
) {
    private var authService: AuthorizationService? = null

    /** Step 1: discover the provider's endpoints and build the Intent that opens the login page. */
    suspend fun createAuthorizationIntent(): OidcResult<Intent> = try {
        val configuration = fetchConfiguration()
        val request = AuthorizationRequest.Builder(
            configuration,
            clientId,
            ResponseTypeValues.CODE,
            Uri.parse(redirectUri),
        )
            // offline_access is what asks for a refresh token (Section 28/32).
            .setScope("openid profile offline_access")
            .build()
        OidcResult.Success(service().getAuthorizationRequestIntent(request))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        release()
        e.toFailure()
    }

    /** Step 2: turn the browser's result Intent into tokens. */
    suspend fun completeSignIn(data: Intent?): OidcResult<OidcTokens> {
        if (data == null) {
            release()
            return OidcResult.Cancelled
        }
        val response = AuthorizationResponse.fromIntent(data)
        val exception = AuthorizationException.fromIntent(data)
        if (response == null) {
            release()
            return if (exception == null || exception.isUserCancel()) OidcResult.Cancelled else exception.toFailure()
        }
        return try {
            OidcResult.Success(exchangeCode(response))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.toFailure()
        } finally {
            release()
        }
    }

    /** Frees AppAuth's Custom Tabs binding. Safe to call repeatedly. */
    fun release() {
        authService?.dispose()
        authService = null
    }

    private fun service(): AuthorizationService =
        authService ?: AuthorizationService(context).also { authService = it }

    private suspend fun fetchConfiguration(): AuthorizationServiceConfiguration =
        suspendCancellableCoroutine { continuation ->
            AuthorizationServiceConfiguration.fetchFromIssuer(Uri.parse(issuerUrl)) { configuration, exception ->
                if (configuration != null) {
                    continuation.resume(configuration)
                } else {
                    continuation.resumeWithException(exception ?: IllegalStateException("No provider configuration"))
                }
            }
        }

    private suspend fun exchangeCode(response: AuthorizationResponse): OidcTokens =
        suspendCancellableCoroutine { continuation ->
            service().performTokenRequest(response.createTokenExchangeRequest()) { tokenResponse, exception ->
                // Local copies: these are fields of a third-party Java class.
                val accessToken = tokenResponse?.accessToken
                val refreshToken = tokenResponse?.refreshToken
                val expiresAtMillis: Long? = tokenResponse?.accessTokenExpirationTime
                if (accessToken == null || refreshToken == null) {
                    // A session with no refresh token can't survive the access
                    // token expiring (Section 28), so it's treated as a failed
                    // sign-in rather than a login that silently dies in an hour.
                    continuation.resumeWithException(exception ?: IllegalStateException("Token response was missing tokens"))
                } else {
                    val expiresInSeconds = expiresAtMillis
                        ?.let { ((it - System.currentTimeMillis()) / 1000).coerceAtLeast(MIN_TOKEN_LIFETIME_SECONDS) }
                        ?: DEFAULT_TOKEN_LIFETIME_SECONDS
                    continuation.resume(OidcTokens(accessToken, refreshToken, expiresInSeconds))
                }
            }
        }

    private fun Throwable.toFailure(): OidcResult.Failure = OidcResult.Failure(
        if (isNetworkFailure()) DomainError.Network("No internet connection.") else DomainError.Unknown("Sign-in failed."),
    )

    private fun Throwable.isNetworkFailure(): Boolean =
        this is IOException ||
            (this is AuthorizationException &&
                type == AuthorizationException.TYPE_GENERAL_ERROR &&
                code == AuthorizationException.GeneralErrors.NETWORK_ERROR.code)

    private fun AuthorizationException.isUserCancel(): Boolean =
        type == AuthorizationException.TYPE_GENERAL_ERROR &&
            (code == AuthorizationException.GeneralErrors.USER_CANCELED_AUTH_FLOW.code ||
                code == AuthorizationException.GeneralErrors.PROGRAM_CANCELED_AUTH_FLOW.code)

    private companion object {
        const val DEFAULT_TOKEN_LIFETIME_SECONDS = 3_600L
        const val MIN_TOKEN_LIFETIME_SECONDS = 60L
    }
}
