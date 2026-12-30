package com.flowreel.core.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.flowreel.core.common.dispatcher.DispatcherProvider
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.data.mapper.toDomain
import com.flowreel.core.data.mapper.toEntity
import com.flowreel.core.data.paging.PageTokenPagingSource
import com.flowreel.core.data.util.cacheVideos
import com.flowreel.core.data.util.toDomainError
import com.flowreel.core.database.dao.VideoDao
import com.flowreel.core.database.dao.SearchHistoryDao
import com.flowreel.core.database.entity.SearchHistoryEntity
import com.flowreel.core.model.Video
import com.flowreel.core.network.api.FlowreelApiService
import com.flowreel.core.network.dto.PageDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debouncing keystrokes (Section 7) is a presentation-layer concern — the
 * SearchViewModel decides *when* to call [searchPaged]/[getSuggestions];
 * this repository just executes the call correctly once asked.
 */
@Singleton
class SearchRepositoryImpl @Inject constructor(
    private val api: FlowreelApiService,
    private val searchHistoryDao: SearchHistoryDao,
    private val videoDao: VideoDao,
    private val dispatchers: DispatcherProvider,
) : SearchRepository {

    override fun searchPaged(query: String): Flow<PagingData<Video>> =
        Pager(PagingConfig(pageSize = 20, enablePlaceholders = false)) {
            PageTokenPagingSource { token, size ->
                val response = api.search(query = query, pageToken = token, pageSize = size)
                // Cached so "Save to Watch Later" / downloads work on a result
                // without having to open it first (their joins read `videos`).
                videoDao.cacheVideos(response.videos)
                PageDto(items = response.videos, nextPageToken = response.nextPageToken)
            }
        }.flow.map { pagingData ->
            pagingData.map { dto -> dto.toEntity(fetchedAt = System.currentTimeMillis()).toDomain() }
        }

    override suspend fun getSuggestions(query: String): DataResult<List<String>> =
        withContext(dispatchers.io) {
            if (query.isBlank()) return@withContext DataResult.Success(emptyList())
            runCatching { api.getSearchSuggestions(query).suggestions }.fold(
                onSuccess = { DataResult.Success(it) },
                onFailure = { DataResult.Error(it.toDomainError()) },
            )
        }

    override fun observeRecentSearches(): Flow<List<String>> =
        searchHistoryDao.observeRecent().map { list -> list.map { it.query } }

    override suspend fun recordSearch(query: String) = withContext(dispatchers.io) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext
        searchHistoryDao.deleteByQuery(trimmed)
        searchHistoryDao.insert(SearchHistoryEntity(query = trimmed, searchedAt = System.currentTimeMillis()))
    }

    override suspend fun deleteRecentSearch(query: String) = withContext(dispatchers.io) {
        searchHistoryDao.deleteByQuery(query)
    }

    override suspend fun clearRecentSearches() = withContext(dispatchers.io) {
        searchHistoryDao.clearAll()
    }
}
