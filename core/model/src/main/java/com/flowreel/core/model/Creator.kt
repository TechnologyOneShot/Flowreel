package com.flowreel.core.model

data class Creator(
    val id: String,
    val name: String,
    val avatarUrl: String,
    val bannerUrl: String?,
    val subscriberCount: Long,
    val verified: Boolean,
    val description: String,
    val isSubscribed: Boolean,
)
