package com.flowreel.core.data.repository

import com.flowreel.core.common.result.DataResult
import com.flowreel.core.model.Playlist
import com.flowreel.core.model.PlaylistItem
import kotlinx.coroutines.flow.Flow

/** Contract only for now — implemented in Phase 3 alongside :feature:library. */
interface PlaylistRepository {
    fun observePlaylists(ownerId: String): Flow<List<Playlist>>
    fun observePlaylist(playlistId: String): Flow<Playlist?>
    fun observePlaylistItems(playlistId: String): Flow<List<PlaylistItem>>
    suspend fun createPlaylist(title: String, description: String): DataResult<Playlist>
    suspend fun addItem(playlistId: String, videoId: String): DataResult<Unit>
    suspend fun deletePlaylist(playlistId: String): DataResult<Unit>
}
