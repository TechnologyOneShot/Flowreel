package com.flowreel.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class CreatorDto(
    val id: String,
    val name: String,
    val avatarUrl: String,
    val bannerUrl: String? = null,
    val subscriberCount: Long,
    val verified: Boolean = false,
    val description: String = "",
    val isSubscribed: Boolean = false,
)
