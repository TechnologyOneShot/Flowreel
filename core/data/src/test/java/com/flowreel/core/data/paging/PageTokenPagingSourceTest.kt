package com.flowreel.core.data.paging

import androidx.paging.PagingSource
import com.flowreel.core.network.dto.PageDto
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PageTokenPagingSourceTest {

    private fun refresh(key: String? = null, size: Int = 20) =
        PagingSource.LoadParams.Refresh(key = key, loadSize = size, placeholdersEnabled = false)

    @Test
    fun `a page carries its items and the next token, and never a previous key`() = runTest {
        val source = PageTokenPagingSource<String> { _, _ -> PageDto(items = listOf("a", "b"), nextPageToken = "t2") }

        val page = source.load(refresh()) as PagingSource.LoadResult.Page

        assertThat(page.data).containsExactly("a", "b").inOrder()
        assertThat(page.nextKey).isEqualTo("t2")
        assertThat(page.prevKey).isNull()
    }

    @Test
    fun `the last page has no next key`() = runTest {
        val source = PageTokenPagingSource<String> { _, _ -> PageDto(items = listOf("z"), nextPageToken = null) }

        val page = source.load(refresh()) as PagingSource.LoadResult.Page

        assertThat(page.nextKey).isNull()
    }

    @Test
    fun `the requested key and size are passed through to the loader`() = runTest {
        var seenToken: String? = "unset"
        var seenSize = -1
        val source = PageTokenPagingSource<String> { token, size ->
            seenToken = token
            seenSize = size
            PageDto(items = emptyList(), nextPageToken = null)
        }

        source.load(refresh(key = "page-3", size = 7))

        assertThat(seenToken).isEqualTo("page-3")
        assertThat(seenSize).isEqualTo(7)
    }

    @Test
    fun `a loader failure becomes a LoadResult Error instead of crashing the list`() = runTest {
        val boom = IllegalStateException("network down")
        val source = PageTokenPagingSource<String> { _, _ -> throw boom }

        val result = source.load(refresh())

        assertThat(result).isInstanceOf(PagingSource.LoadResult.Error::class.java)
        assertThat((result as PagingSource.LoadResult.Error).throwable).isSameInstanceAs(boom)
    }
}
