package com.flowreel.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class PageDto<T>(
    val items: List<T>,
    val nextPageToken: String? = null,
)

@Serializable
data class ApiErrorBody(
    val code: String,
    val message: String,
    val retryAfterSeconds: Long? = null,
)
