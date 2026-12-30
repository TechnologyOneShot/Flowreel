package com.flowreel.core.data.session

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.flowreel.core.common.dispatcher.DispatcherProvider
import com.flowreel.core.network.api.RefreshApiService
import com.flowreel.core.network.auth.AuthTokenProvider
import com.flowreel.core.network.auth.RefreshResult
import com.flowreel.core.network.dto.RefreshTokenRequestDto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class Session(
    val userId: String,
    val displayName: String,
    val avatarUrl: String?,
    val accessToken: String,
    val expiresAt: Long,
)

/**
 * The one place raw tokens are read and written (Section 39/44). Backed by
 * [EncryptedSharedPreferences] — a plain DataStore/SharedPreferences file is
 * not acceptable for a refresh token. Implements [AuthTokenProvider] for
 * :core:network's interceptors, and additionally exposes the richer
 * [observeSession] the rest of :core:data needs, without ever leaking a
 * refresh token past this class.
 *
 * NOTE: androidx.security:security-crypto has been in alpha for a long time
 * upstream. Pin the exact version your team has vetted and re-check
 * https://developer.android.com/jetpack/androidx/releases/security for a
 * stable replacement before shipping — see ARCHITECTURE.md.
 *
 * Refreshing goes through [RefreshApiService], which is built on its OWN
 * OkHttp client (separate dispatcher, no AuthInterceptor, no Authenticator —
 * see NetworkModule). That removes the old dependency cycle (the main
 * client's authenticator needs this class; this class needed the main
 * client), so the `Provider` workaround is gone, and it means a refresh can
 * never queue behind the very requests that are waiting for it.
 */
@Singleton
class AuthTokenStore @Inject constructor(
    @ApplicationContext context: Context,
    private val refreshApi: RefreshApiService,
    private val dispatchers: DispatcherProvider,
) : AuthTokenProvider {

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "flowreel_auth_secure",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    private object Keys {
        const val USER_ID = "user_id"
        const val DISPLAY_NAME = "display_name"
        const val AVATAR_URL = "avatar_url"
        const val ACCESS_TOKEN = "access_token"
        const val REFRESH_TOKEN = "refresh_token"
        const val EXPIRES_AT = "expires_at"
    }

    fun observeSession(): Flow<Session?> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(readSession()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(readSession())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    override suspend fun getAccessToken(): String? = withContext(dispatchers.io) {
        prefs.getString(Keys.ACCESS_TOKEN, null)
    }

    override suspend fun refreshAccessToken(): RefreshResult = withContext(dispatchers.io) {
        // Nothing stored means there is nothing to refresh: that session is over.
        val refreshToken = prefs.getString(Keys.REFRESH_TOKEN, null) ?: return@withContext RefreshResult.Rejected
        try {
            val tokens = refreshApi.refreshToken(RefreshTokenRequestDto(refreshToken))
            saveTokens(tokens.accessToken, tokens.refreshToken, tokens.expiresInSeconds)
            RefreshResult.Refreshed(tokens.accessToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Only an explicit "no" from the server ends the session. Being
            // offline, a timeout, or a 5xx says nothing about the token, and
            // signing someone out for it would punish a flaky connection.
            e.toRefreshFailure()
        }
    }

    override suspend fun clearSession() = withContext(dispatchers.io) {
        prefs.edit().clear().apply()
    }

    suspend fun saveTokens(accessToken: String, refreshToken: String, expiresInSeconds: Long) =
        withContext(dispatchers.io) {
            prefs.edit()
                .putString(Keys.ACCESS_TOKEN, accessToken)
                .putString(Keys.REFRESH_TOKEN, refreshToken)
                .putLong(Keys.EXPIRES_AT, System.currentTimeMillis() + expiresInSeconds * 1000)
                .apply()
        }

    suspend fun saveProfile(userId: String, displayName: String, avatarUrl: String?) =
        withContext(dispatchers.io) {
            val editor = prefs.edit()
                .putString(Keys.USER_ID, userId)
                .putString(Keys.DISPLAY_NAME, displayName)
            if (avatarUrl != null) editor.putString(Keys.AVATAR_URL, avatarUrl)
            editor.apply()
        }

    private fun readSession(): Session? {
        val userId = prefs.getString(Keys.USER_ID, null) ?: return null
        val accessToken = prefs.getString(Keys.ACCESS_TOKEN, null) ?: return null
        return Session(
            userId = userId,
            displayName = prefs.getString(Keys.DISPLAY_NAME, null) ?: "",
            avatarUrl = prefs.getString(Keys.AVATAR_URL, null),
            accessToken = accessToken,
            expiresAt = prefs.getLong(Keys.EXPIRES_AT, 0L),
        )
    }
}
