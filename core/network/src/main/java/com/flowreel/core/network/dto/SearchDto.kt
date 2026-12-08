package com.flowreel.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class SearchSuggestionsDto(val suggestions: List<String>)

@Serializable
data class SearchResultsDto(
    val videos: List<VideoDto>,
    val nextPageToken: String? = null,
)
