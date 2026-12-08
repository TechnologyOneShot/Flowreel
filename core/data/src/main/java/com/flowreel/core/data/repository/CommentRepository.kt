package com.flowreel.core.data.repository

import androidx.paging.PagingData
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.model.Comment
import kotlinx.coroutines.flow.Flow

interface CommentRepository {
    /**
     * Section 8 — "comments where the backend supports them". A video whose
     * comments are turned off surfaces as a load error carrying a `403`,
     * which maps to `DomainError.Permission`; the UI shows that as "turned
     * off" rather than as a failure to retry.
     */
    fun commentsPaged(videoId: String): Flow<PagingData<Comment>>

    /** Requires sign-in. The text is validated again here, not just in the composer. */
    suspend fun postComment(videoId: String, text: String): DataResult<Comment>
}
