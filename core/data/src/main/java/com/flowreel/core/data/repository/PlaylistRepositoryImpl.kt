package com.flowreel.core.data.repository

import com.flowreel.core.common.dispatcher.DispatcherProvider
import com.flowreel.core.common.result.DataResult
import com.flowreel.core.data.mapper.toDomain
import com.flowreel.core.data.mapper.toEntity
import com.flowreel.core.data.util.toDomainError
import com.flowreel.core.database.dao.PlaylistDao
import com.flowreel.core.database.dao.VideoDao
import com.flowreel.core.database.entity.PlaylistItemEntity
import com.flowreel.core.model.Playlist
import com.flowreel.core.model.PlaylistItem
import com.flowreel.core.network.api.FlowreelApiService
import com.flowreel.core.network.dto.AddPlaylistItemRequestDto
import com.flowreel.core.network.dto.CreatePlaylistRequestDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaylistRepositoryImpl @Inject constructor(
    private val api: FlowreelApiService,
    private val playlistDao: PlaylistDao,
    private val videoDao: VideoDao,
    private val dispatchers: DispatcherProvider,
) : PlaylistRepository {

    /**
     * Refreshes from the network once per new collector, then hands off to
     * Room's own reactive query — the same "fetch once, then stream the
     * cache" shape as [VideoRepositoryImpl.getVideo]'s fallback, just
     * expressed as a `Flow` since callers here want a live list, not a
     * one-shot result.
     */
    override fun observePlaylists(ownerId: String): Flow<List<Playlist>> = flow {
        runCatching {
            val remote = api.getPlaylists()
            val now = System.currentTimeMillis()
            remote.forEach { playlistDao.upsertPlaylist(it.toEntity(now)) }
        }
        emitAll(playlistDao.observeByOwner(ownerId).map { list -> list.map { it.toDomain() } })
    }

    override fun observePlaylist(playlistId: String): Flow<Playlist?> =
        playlistDao.observe(playlistId).map { it?.toDomain() }

    override fun observePlaylistItems(playlistId: String): Flow<List<PlaylistItem>> =        playlistDao.observeItems(playlistId).flatMapLatest { itemEntities ->
            val ids = itemEntities.map { it.videoId }
            if (ids.isEmpty()) {
                flowOf(emptyList())
            } else {
                videoDao.observeByIds(ids).map { videoEntities ->
                    val videoById = videoEntities.associateBy { it.id }
                    itemEntities.mapNotNull { item ->
                        videoById[item.videoId]?.let { videoEntity ->
                            PlaylistItem(
                                playlistId = item.playlistId,
                                video = videoEntity.toDomain(),
                                position = item.position,
                                addedAt = item.addedAt,
                            )
                        }
                    }
                }
            }
        }

    override suspend fun createPlaylist(title: String, description: String): DataResult<Playlist> =
        withContext(dispatchers.io) {
            runCatching {
                val dto = api.createPlaylist(CreatePlaylistRequestDto(title, description))
                val entity = dto.toEntity(updatedAt = System.currentTimeMillis())
                playlistDao.upsertPlaylist(entity)
                entity.toDomain()
            }.fold(
                onSuccess = { DataResult.Success(it) },
                onFailure = { DataResult.Error(it.toDomainError()) },
            )
        }

    override suspend fun addItem(playlistId: String, videoId: String): DataResult<Unit> =
        withContext(dispatchers.io) {
            runCatching {
                api.addPlaylistItem(playlistId, AddPlaylistItemRequestDto(videoId))
                val nextPosition = playlistDao.getMaxPosition(playlistId) + 1
                playlistDao.upsertItem(
                    PlaylistItemEntity(
                        playlistId = playlistId,
                        videoId = videoId,
                        position = nextPosition,
                        addedAt = System.currentTimeMillis(),
                    ),
                )
            }.fold(
                onSuccess = { DataResult.Success(Unit) },
                onFailure = { DataResult.Error(it.toDomainError()) },
            )
        }

    override suspend fun deletePlaylist(playlistId: String): DataResult<Unit> = withContext(dispatchers.io) {
        runCatching {
            api.deletePlaylist(playlistId)
            playlistDao.deleteItems(playlistId)
            playlistDao.deletePlaylist(playlistId)
        }.fold(
            onSuccess = { DataResult.Success(Unit) },
            onFailure = { DataResult.Error(it.toDomainError()) },
        )
    }
}
