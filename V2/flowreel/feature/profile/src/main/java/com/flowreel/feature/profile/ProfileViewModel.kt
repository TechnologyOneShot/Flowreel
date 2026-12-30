package com.flowreel.feature.profile

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowreel.core.common.analytics.Analytics
import com.flowreel.core.common.analytics.AnalyticsEvent
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.data.repository.AuthRepository
import com.flowreel.core.model.error.DomainError
import com.flowreel.feature.profile.auth.OidcAuthenticator
import com.flowreel.feature.profile.auth.OidcResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Named

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val authenticator: OidcAuthenticator,
    private val analytics: Analytics,
    /** True while no real backend is configured (DEMO.md): there is no identity provider to sign in to. */
    @Named("demoMode") val isDemoMode: Boolean,
) : ViewModel() {

    private data class SignInStatus(val isSigningIn: Boolean = false, val error: DomainError? = null)

    private val signInStatus = MutableStateFlow(SignInStatus())

    /**
     * Who is signed in comes straight from the encrypted session store (via
     * AuthRepository) — so if a token refresh fails somewhere else in the
     * app and the session is cleared, this screen flips to signed-out on its
     * own (Flow G in the brief) without anything telling it to.
     */
    val uiState: StateFlow<ProfileUiState> = combine(authRepository.observeCurrentUser(), signInStatus) { user, status ->
        ProfileUiState(user = user, isSigningIn = status.isSigningIn, signInError = status.error)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    private val authIntents = Channel<Intent>(Channel.BUFFERED)

    /** One-shot: the screen launches each Intent exactly once with the Activity Result API. */
    val authorizationIntents: Flow<Intent> = authIntents.receiveAsFlow()

    fun onSignInClick() {
        if (signInStatus.value.isSigningIn) return
        if (isDemoMode) {
            signInAsDemoUser()
            return
        }
        signInStatus.value = SignInStatus(isSigningIn = true)
        viewModelScope.launch {
            when (val result = authenticator.createAuthorizationIntent()) {
                is OidcResult.Success -> authIntents.send(result.value)
                OidcResult.Cancelled -> signInStatus.value = SignInStatus()
                is OidcResult.Failure -> signInStatus.value = SignInStatus(error = result.error)
            }
        }
    }

    /**
     * Demo mode has no identity provider, so signing in just stores a fake session; the demo
     * backend accepts any bearer token and answers /auth/me with "Demo User". Nothing about
     * this is a real credential.
     */
    private fun signInAsDemoUser() {
        signInStatus.value = SignInStatus(isSigningIn = true)
        viewModelScope.launch {
            signInStatus.value = when (
                val signIn = authRepository.signInWithTokens(
                    accessToken = "demo-access-token",
                    refreshToken = "demo-refresh-token",
                    expiresInSeconds = DEMO_TOKEN_LIFETIME_SECONDS,
                )
            ) {
                is DataResult.Success -> SignInStatus()
                is DataResult.Error -> SignInStatus(error = signIn.error)
            }
        }
    }

    fun onAuthorizationResult(data: Intent?) {
        viewModelScope.launch {
            when (val result = authenticator.completeSignIn(data)) {
                is OidcResult.Success -> {
                    val tokens = result.value
                    signInStatus.value = when (
                        val signIn = authRepository.signInWithTokens(
                            accessToken = tokens.accessToken,
                            refreshToken = tokens.refreshToken,
                            expiresInSeconds = tokens.expiresInSeconds,
                        )
                    ) {
                        is DataResult.Success -> SignInStatus().also { analytics.log(AnalyticsEvent.SignIn(success = true)) }
                        is DataResult.Error -> SignInStatus(error = signIn.error).also { analytics.log(AnalyticsEvent.SignIn(success = false)) }
                    }
                }
                OidcResult.Cancelled -> signInStatus.value = SignInStatus()
                is OidcResult.Failure -> signInStatus.value = SignInStatus(error = result.error)
            }
        }
    }

    fun dismissSignInError() {
        signInStatus.value = SignInStatus()
    }

    fun signOut() {
        viewModelScope.launch { authRepository.signOut() }
    }

    override fun onCleared() {
        authenticator.release()
    }
}

private const val DEMO_TOKEN_LIFETIME_SECONDS = 365L * 24 * 60 * 60
