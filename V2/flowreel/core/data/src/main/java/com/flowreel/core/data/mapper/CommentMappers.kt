package com.flowreel.core.data.mapper

import com.flowreel.core.model.Comment
import com.flowreel.core.network.dto.CommentDto

fun CommentDto.toDomain(): Comment = Comment(
    id = id,
    videoId = videoId,
    authorName = authorName,
    authorAvatarUrl = authorAvatarUrl,
    text = text,
    createdAt = createdAt,
    likeCount = likeCount,
    replyCount = replyCount,
)
