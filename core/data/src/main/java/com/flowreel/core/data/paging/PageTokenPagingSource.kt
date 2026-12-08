package com.flowreel.core.data.paging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.flowreel.core.network.dto.PageDto
import kotlinx.coroutines.CancellationException

/**
 * One network-only, forward-only, token-paged source for every endpoint that
 * returns a `{ items, nextPageToken }` page: search results, a creator's
 * videos, the subscriptions feed, and comments. (Phase 2 had a search-only
 * copy of this; four near-identical copies would have been the alternative.)
 *
 * Deliberately not a RemoteMediator: these lists are only meaningful live —
 * a creator's latest videos or someone's comments are stale the moment they
 * leave the screen — so caching whole lists relationally would grow storage
 * for little benefit. (The *videos* inside them are still cached individually;
 * see VideoCaching.)
 */
class PageTokenPagingSource<T : Any>(
    private val loadPage: suspend (pageToken: String?, pageSize: Int) -> PageDto<T>,
) : PagingSource<String, T>() {

    override suspend fun load(params: LoadParams<String>): LoadResult<String, T> = try {
        val page = loadPage(params.key, params.loadSize)
        LoadResult.Page(
            data = page.items,
            prevKey = null, // forward-only: the backend has no "previous page".
            nextKey = page.nextPageToken,
        )
    } catch (e: CancellationException) {
        throw e // Rule 14 — never swallow cancellation.
    } catch (e: Exception) {
        LoadResult.Error(e)
    }

    override fun getRefreshKey(state: PagingState<String, T>): String? = null
}
