package com.flowreel.core.data.repository

import com.flowreel.core.common.result.DataResult
import com.flowreel.core.model.UserProfile
import kotlinx.coroutines.flow.Flow

/**
 * Section 32 — anonymous mode is the default; [observeCurrentUser] emits a
 * signed-out [UserProfile] until [signInWithTokens] succeeds. The OAuth/login
 * UI itself is Phase 6 (:feature:profile); this repository already exposes
 * everything that screen needs.
 */
interface AuthRepository {
    fun observeCurrentUser(): Flow<UserProfile>
    suspend fun signInWithTokens(accessToken: String, refreshToken: String, expiresInSeconds: Long): DataResult<UserProfile>
    suspend fun signOut()
}
