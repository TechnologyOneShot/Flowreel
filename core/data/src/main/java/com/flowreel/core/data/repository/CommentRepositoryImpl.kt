package com.flowreel.core.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.flowreel.core.common.dispatcher.DispatcherProvider
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.data.mapper.toDomain
import com.flowreel.core.data.paging.PageTokenPagingSource
import com.flowreel.core.data.util.MAX_COMMENT_LENGTH
import com.flowreel.core.data.util.normalizeComment
import com.flowreel.core.data.util.toDomainError
import com.flowreel.core.model.Comment
import com.flowreel.core.model.error.DomainError
import com.flowreel.core.network.api.FlowreelApiService
import com.flowreel.core.network.dto.CreateCommentRequestDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CommentRepositoryImpl @Inject constructor(
    private val api: FlowreelApiService,
    private val dispatchers: DispatcherProvider,
) : CommentRepository {

    override fun commentsPaged(videoId: String): Flow<PagingData<Comment>> =
        Pager(PagingConfig(pageSize = 20, enablePlaceholders = false)) {
            PageTokenPagingSource { token, size -> api.getComments(videoId, token, size) }
        }.flow.map { pagingData -> pagingData.map { it.toDomain() } }

    override suspend fun postComment(videoId: String, text: String): DataResult<Comment> =
        withContext(dispatchers.io) {
            val clean = normalizeComment(text)
                ?: return@withContext DataResult.Error(
                    DomainError.Unknown("A comment can't be empty or longer than $MAX_COMMENT_LENGTH characters."),
                )
            runCatching { api.postComment(videoId, CreateCommentRequestDto(clean)).toDomain() }.fold(
                onSuccess = { DataResult.Success(it) },
                onFailure = { DataResult.Error(it.toDomainError()) },
            )
        }
}
