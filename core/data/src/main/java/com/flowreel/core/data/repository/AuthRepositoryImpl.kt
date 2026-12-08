package com.flowreel.core.data.repository

import com.flowreel.core.common.dispatcher.DispatcherProvider
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.data.session.AuthTokenStore
import com.flowreel.core.data.util.toDomainError
import com.flowreel.core.model.UserProfile
import com.flowreel.core.network.api.FlowreelApiService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val api: FlowreelApiService,
    private val tokenStore: AuthTokenStore,
    private val dispatchers: DispatcherProvider,
) : AuthRepository {

    override fun observeCurrentUser(): Flow<UserProfile> = tokenStore.observeSession().map { session ->
        session?.let { UserProfile(it.userId, it.displayName, it.avatarUrl, isSignedIn = true) }
            ?: UserProfile(id = "", displayName = "Guest", avatarUrl = null, isSignedIn = false)
    }

    override suspend fun signInWithTokens(
        accessToken: String,
        refreshToken: String,
        expiresInSeconds: Long,
    ): DataResult<UserProfile> = withContext(dispatchers.io) {
        runCatching {
            tokenStore.saveTokens(accessToken, refreshToken, expiresInSeconds)
            val profile = api.getCurrentUser()
            tokenStore.saveProfile(profile.id, profile.displayName, profile.avatarUrl)
            UserProfile(profile.id, profile.displayName, profile.avatarUrl, isSignedIn = true)
        }.fold(
            onSuccess = { DataResult.Success(it) },
            onFailure = {
                tokenStore.clearSession()
                DataResult.Error(it.toDomainError())
            },
        )
    }

    override suspend fun signOut() = withContext(dispatchers.io) {
        runCatching { api.signOut() }
        tokenStore.clearSession()
    }
}
