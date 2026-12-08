package com.flowreel.core.data.mapper

import com.flowreel.core.database.entity.CreatorEntity
import com.flowreel.core.model.Creator
import com.flowreel.core.network.dto.CreatorDto

fun CreatorDto.toEntity(fetchedAt: Long): CreatorEntity = CreatorEntity(
    id = id,
    name = name,
    avatarUrl = avatarUrl,
    bannerUrl = bannerUrl,
    subscriberCount = subscriberCount,
    verified = verified,
    description = description,
    isSubscribed = isSubscribed,
    fetchedAt = fetchedAt,
)

fun CreatorEntity.toDomain(): Creator = Creator(
    id = id,
    name = name,
    avatarUrl = avatarUrl,
    bannerUrl = bannerUrl,
    subscriberCount = subscriberCount,
    verified = verified,
    description = description,
    isSubscribed = isSubscribed,
)
