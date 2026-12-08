package com.flowreel.core.model

data class Comment(
    val id: String,
    val videoId: String,
    val authorName: String,
    val authorAvatarUrl: String,
    val text: String,
    val createdAt: Long,
    val likeCount: Long,
    val replyCount: Int,
)
