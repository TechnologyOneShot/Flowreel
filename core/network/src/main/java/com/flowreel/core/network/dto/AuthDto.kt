package com.flowreel.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class TokenPairDto(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
)

@Serializable
data class RefreshTokenRequestDto(val refreshToken: String)

@Serializable
data class UserProfileDto(
    val id: String,
    val displayName: String,
    val avatarUrl: String? = null,
)
