package com.flowreel.core.data.repository

import androidx.paging.PagingData
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.model.Video
import kotlinx.coroutines.flow.Flow

/**
 * Phase 1 declared a non-paged `search(query, pageToken): DataResult<SearchPage>`
 * here as a placeholder. Building the real Search screen in Phase 2 replaced
 * it with [searchPaged] — a proper Paging 3 source (see
 * PageTokenPagingSource) — since a search results list is exactly the
 * kind of endless, network-driven list Paging 3 exists for (Section 7).
 */
interface SearchRepository {
    fun searchPaged(query: String): Flow<PagingData<Video>>
    suspend fun getSuggestions(query: String): DataResult<List<String>>
    fun observeRecentSearches(): Flow<List<String>>
    suspend fun recordSearch(query: String)
    suspend fun deleteRecentSearch(query: String)
    suspend fun clearRecentSearches()
}
