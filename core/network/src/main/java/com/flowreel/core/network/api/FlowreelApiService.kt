package com.flowreel.core.network.api

import com.flowreel.core.network.dto.AddPlaylistItemRequestDto
import com.flowreel.core.network.dto.CommentDto
import com.flowreel.core.network.dto.CreateCommentRequestDto
import com.flowreel.core.network.dto.CreatePlaylistRequestDto
import com.flowreel.core.network.dto.CreatorDto
import com.flowreel.core.network.dto.DownloadAuthorizationDto
import com.flowreel.core.network.dto.PageDto
import com.flowreel.core.network.dto.PlaybackSourceDto
import com.flowreel.core.network.dto.PlaylistDto
import com.flowreel.core.network.dto.SearchResultsDto
import com.flowreel.core.network.dto.SearchSuggestionsDto
import com.flowreel.core.network.dto.UserProfileDto
import com.flowreel.core.network.dto.VideoDto
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Section 21 — the full backend contract. Every method here is a thin HTTP
 * call; no business logic, no caching decisions, no retry policy live in
 * this interface — that is :core:data's job. This interface is pure
 * transport, which is what makes it trivial to fake in repository tests.
 */
interface FlowreelApiService {

    @GET("home/feed")
    suspend fun getHomeFeed(
        @Query("category") category: String? = null,
        @Query("pageToken") pageToken: String? = null,
        @Query("pageSize") pageSize: Int = 20,
    ): PageDto<VideoDto>

    @GET("videos/{id}")
    suspend fun getVideo(@Path("id") videoId: String): VideoDto

    @GET("videos/{id}/related")
    suspend fun getRelatedVideos(@Path("id") videoId: String): List<VideoDto>

    @GET("playback/{id}")
    suspend fun getPlaybackSource(@Path("id") videoId: String): PlaybackSourceDto

    @GET("search")
    suspend fun search(
        @Query("q") query: String,
        @Query("pageToken") pageToken: String? = null,
        @Query("pageSize") pageSize: Int = 20,
    ): SearchResultsDto

    @GET("search/suggestions")
    suspend fun getSearchSuggestions(@Query("q") query: String): SearchSuggestionsDto

    @GET("creators/{id}")
    suspend fun getCreator(@Path("id") creatorId: String): CreatorDto

    @GET("creators/{id}/videos")
    suspend fun getCreatorVideos(
        @Path("id") creatorId: String,
        @Query("pageToken") pageToken: String? = null,
        @Query("pageSize") pageSize: Int = 20,
    ): PageDto<VideoDto>

    @GET("subscriptions")
    suspend fun getSubscriptions(): List<CreatorDto>

    // ---- Phase 6b additions to Section 21's suggested list (see API.md) ----

    @POST("creators/{id}/subscription")
    suspend fun subscribe(@Path("id") creatorId: String)

    @DELETE("creators/{id}/subscription")
    suspend fun unsubscribe(@Path("id") creatorId: String)

    @GET("subscriptions/feed")
    suspend fun getSubscriptionFeed(
        @Query("pageToken") pageToken: String? = null,
        @Query("pageSize") pageSize: Int = 20,
    ): PageDto<VideoDto>

    @GET("videos/{id}/comments")
    suspend fun getComments(
        @Path("id") videoId: String,
        @Query("pageToken") pageToken: String? = null,
        @Query("pageSize") pageSize: Int = 20,
    ): PageDto<CommentDto>

    @POST("videos/{id}/comments")
    suspend fun postComment(@Path("id") videoId: String, @Body body: CreateCommentRequestDto): CommentDto

    @PUT("videos/{id}/like")
    suspend fun likeVideo(@Path("id") videoId: String)

    @DELETE("videos/{id}/like")
    suspend fun unlikeVideo(@Path("id") videoId: String)

    @GET("playlists")
    suspend fun getPlaylists(): List<PlaylistDto>

    @POST("playlists")
    suspend fun createPlaylist(@Body body: CreatePlaylistRequestDto): PlaylistDto

    @POST("playlists/{id}/items")
    suspend fun addPlaylistItem(@Path("id") playlistId: String, @Body body: AddPlaylistItemRequestDto)

    @DELETE("playlists/{id}")
    suspend fun deletePlaylist(@Path("id") playlistId: String)

    @GET("downloads/{id}/authorization")
    suspend fun getDownloadAuthorization(@Path("id") videoId: String): DownloadAuthorizationDto

    @GET("auth/me")
    suspend fun getCurrentUser(): UserProfileDto

    @DELETE("auth/session")
    suspend fun signOut()
}
