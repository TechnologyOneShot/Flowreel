package com.flowreel.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class CommentDto(
    val id: String,
    val videoId: String,
    val authorName: String,
    val authorAvatarUrl: String = "",
    val text: String,
    val createdAt: Long,
    val likeCount: Long = 0,
    val replyCount: Int = 0,
)

@Serializable
data class CreateCommentRequestDto(val text: String)
