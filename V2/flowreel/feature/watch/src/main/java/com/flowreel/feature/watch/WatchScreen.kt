package com.flowreel.feature.watch

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Button
import android.widget.Toast
import androidx.activity.compose.BackHandler
import com.flowreel.core.player.QualityMenu
import com.flowreel.core.ui.component.FullscreenSystemBarsEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.Player
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.flowreel.core.data.util.MAX_COMMENT_LENGTH
import com.flowreel.core.data.util.normalizeComment
import com.flowreel.core.data.util.toDomainError
import com.flowreel.core.designsystem.theme.Spacing
import com.flowreel.core.model.Comment
import com.flowreel.core.model.Creator
import com.flowreel.core.model.error.DomainError
import com.flowreel.core.model.DownloadItem
import com.flowreel.core.model.DownloadState
import com.flowreel.core.player.PlaybackState
import com.flowreel.core.player.PlayerState
import com.flowreel.core.ui.component.ActionButton
import com.flowreel.core.ui.component.CommentItem
import com.flowreel.core.ui.component.CreatorAvatar
import com.flowreel.core.ui.component.ErrorState
import com.flowreel.core.ui.component.PlayerSurface
import com.flowreel.core.ui.component.QualityChoice
import com.flowreel.core.ui.component.SubscribeButton
import com.flowreel.core.ui.component.VideoCard
import com.flowreel.core.ui.util.formatMetadata
import com.flowreel.core.ui.util.shareVideo
import com.flowreel.core.ui.util.toUserMessage

@Composable
fun WatchScreen(
    onVideoClick: (String) -> Unit,
    onBackClick: () -> Unit,
    onCreatorClick: (String) -> Unit,
    onSignInClick: () -> Unit,
    viewModel: WatchViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val playbackState by viewModel.playbackState.collectAsState()
    val player by viewModel.player.collectAsState()
    val isInPipMode by viewModel.isInPipMode.collectAsState()
    val isFullscreen by viewModel.isFullscreen.collectAsState()

    // The quality menu offers what the stream really has (a single-quality file gets no menu).
    val qualityOptions = remember(playbackState.availableVideoHeights) { QualityMenu.options(playbackState.availableVideoHeights) }
    val selectedHeight = QualityMenu.selectedHeight(qualityOptions, playbackState.maxVideoHeight)
    val qualityChoices = qualityOptions.map { QualityChoice(it.label, it.maxHeight, it.maxHeight == selectedHeight) }

    // Section 12 — in fullscreen, Back leaves fullscreen first; it only navigates once fullscreen is off.
    BackHandler(enabled = isFullscreen) { viewModel.exitFullscreen() }
    // The system bars are hidden while fullscreen (but not while this window is a PiP window) and always restored.
    FullscreenSystemBarsEffect(active = isFullscreen && !isInPipMode)
    val downloadItem by viewModel.downloadItem.collectAsState()
    val downloadError by viewModel.downloadError.collectAsState()
    val creator by viewModel.creator.collectAsState()
    val isSignedIn by viewModel.isSignedIn.collectAsState()
    val isPostingComment by viewModel.isPostingComment.collectAsState()
    val actionError by viewModel.actionError.collectAsState()
    val comments = viewModel.comments.collectAsLazyPagingItems()
    // Survives rotation and process death; cleared only once a post succeeds,
    // so a failed post never costs someone the comment they just wrote.
    var commentDraft by rememberSaveable { mutableStateOf("") }
    var showPlaylistPicker by remember { mutableStateOf(false) }

    // Section 12 — PiP eligibility belongs to the screen that is resumed (on top), and only that one may change
    // it; see WatchViewModel.onScreenActive. Leaving (pause) or being removed from composition gives it up.
    LifecycleResumeEffect(viewModel) {
        viewModel.onScreenActive()
        onPauseOrDispose { viewModel.onScreenInactive() }
    }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        viewModel.addedToPlaylist.collect { title ->
            Toast.makeText(context, "Added to $title", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.autoplayNext.collect { nextVideoId -> onVideoClick(nextVideoId) }
    }

    LaunchedEffect(Unit) {
        viewModel.commentPosted.collect {
            commentDraft = ""
            comments.refresh()
        }
    }

    when (val state = uiState) {
        is WatchUiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is WatchUiState.Error -> {
            // Retry re-fetches THIS video in this same screen (WatchViewModel.retryLoad -> VideoLoadController).
            // It used to be wired to onBackClick, so pressing Retry navigated away and nothing was retried.
            ErrorState(error = state.error, onRetry = viewModel::retryLoad)
        }
        is WatchUiState.Success -> {
            if (isInPipMode) {
                // Section 12 — while in PiP, the window IS the player: no
                // back button, no metadata, no actions. Android's own PiP
                // chrome (the system-drawn expand/close controls) supplies
                // everything else.
                Box(modifier = Modifier.fillMaxSize()) {
                    player?.let { PlayerSurface(player = it, modifier = Modifier.fillMaxSize(), lockAspectRatio = false) }
                }
            } else if (isFullscreen) {
                // Section 12 — fullscreen is the SAME PlayerSurface laid out over the whole window and nothing
                // else: one player, one PlayerView, so position, play/pause and seek state are untouched. If the
                // video fails while fullscreen, the message and Retry are still reachable.
                Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                    player?.let {
                        PlayerSurface(
                            player = it,
                            modifier = Modifier.fillMaxSize(),
                            lockAspectRatio = false,
                            isFullscreen = true,
                            onToggleFullscreen = viewModel::exitFullscreen,
                            qualityChoices = qualityChoices,
                            onQualitySelected = viewModel::setMaxVideoHeight,
                        )
                    }
                    if (playbackState.playerState == PlayerState.ERROR) {
                        PlayerErrorPanel(error = playbackState.error, onRetry = viewModel::retryPlayback, modifier = Modifier.fillMaxSize())
                    }
                }
            } else {
                WatchContent(
                    state = state,
                    playbackState = playbackState,
                    player = player,
                    onBackClick = onBackClick,
                    onRetryPlayback = viewModel::retryPlayback,
                    onEnterFullscreen = viewModel::enterFullscreen,
                    qualityChoices = qualityChoices,
                    onQualitySelected = viewModel::setMaxVideoHeight,
                    // Section 32 — signed out, a tap on Like goes to sign-in rather than doing nothing.
                    onToggleLike = { if (isSignedIn) viewModel.toggleLike() else onSignInClick() },
                    onToggleWatchLater = viewModel::toggleWatchLater,
                    onSaveRelatedToWatchLater = viewModel::saveToWatchLater,
                    downloadItem = downloadItem,
                    onDownloadClick = viewModel::onDownloadClick,
                    creator = creator,
                    isSignedIn = isSignedIn,
                    comments = comments,
                    commentDraft = commentDraft,
                    onCommentDraftChange = { commentDraft = it },
                    isPostingComment = isPostingComment,
                    onPostComment = { viewModel.postComment(commentDraft) },
                    onSubscribeClick = { if (isSignedIn) viewModel.toggleSubscribe() else onSignInClick() },
                    onPlaylistClick = { if (isSignedIn) showPlaylistPicker = true else onSignInClick() },
                    onCreatorClick = onCreatorClick,
                    onSignInClick = onSignInClick,
                    onVideoClick = onVideoClick,
                )
            }
        }
    }

    downloadError?.let { error ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDownloadError,
            title = { Text("Can't download") },
            text = { Text(error.toUserMessage()) },
            confirmButton = { TextButton(onClick = viewModel::dismissDownloadError) { Text("OK") } },
        )
    }

    actionError?.let { error ->
        AlertDialog(
            onDismissRequest = viewModel::dismissActionError,
            title = { Text("Couldn't do that") },
            text = { Text(error.toUserMessage()) },
            confirmButton = { TextButton(onClick = viewModel::dismissActionError) { Text("OK") } },
        )
    }

    if (showPlaylistPicker) {
        val playlists by viewModel.playlists.collectAsState()
        AlertDialog(
            onDismissRequest = { showPlaylistPicker = false },
            title = { Text("Add to playlist") },
            text = {
                if (playlists.isEmpty()) {
                    Text("You don't have any playlists yet. Create one from Library \u2192 Playlists.")
                } else {
                    LazyColumn {
                        items(playlists, key = { it.id }) { playlist ->
                            ListItem(
                                headlineContent = { Text(playlist.title) },
                                supportingContent = { Text("${playlist.itemCount} videos") },
                                modifier = Modifier.clickable {
                                    viewModel.addToPlaylist(playlist)
                                    showPlaylistPicker = false
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPlaylistPicker = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun WatchContent(
    state: WatchUiState.Success,
    playbackState: PlaybackState,
    player: Player?,
    onBackClick: () -> Unit,
    onRetryPlayback: () -> Unit,
    onEnterFullscreen: () -> Unit,
    qualityChoices: List<QualityChoice>,
    onQualitySelected: (Int?) -> Unit,
    onToggleLike: () -> Unit,
    onToggleWatchLater: () -> Unit,
    onSaveRelatedToWatchLater: (String) -> Unit,
    downloadItem: DownloadItem?,
    onDownloadClick: () -> Unit,
    creator: Creator?,
    isSignedIn: Boolean,
    comments: LazyPagingItems<Comment>,
    commentDraft: String,
    onCommentDraftChange: (String) -> Unit,
    isPostingComment: Boolean,
    onPostComment: () -> Unit,
    onSubscribeClick: () -> Unit,
    onPlaylistClick: () -> Unit,
    onCreatorClick: (String) -> Unit,
    onSignInClick: () -> Unit,
    onVideoClick: (String) -> Unit,
) {
    val context = LocalContext.current
    var isDescriptionExpanded by remember { mutableStateOf(false) }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item(key = "player") {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (state.playbackSourceError != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f),
                        contentAlignment = Alignment.Center,
                    ) {
                        ErrorState(error = state.playbackSourceError, onRetry = onRetryPlayback)
                    }
                } else if (player == null) {
                    // The MediaController is still connecting to the
                    // playback service (Phase 4) — see PlaybackManager's
                    // doc comment. In practice this resolves within a
                    // frame or two; BUFFERING below covers the same visual
                    // once it does.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f),
                        contentAlignment = Alignment.Center,
                    ) {
                        // If the service could not be reached at all, say so instead of spinning for ever.
                        if (playbackState.playerState == PlayerState.ERROR) {
                            PlayerErrorPanel(error = playbackState.error, onRetry = onRetryPlayback, modifier = Modifier.fillMaxSize())
                        } else {
                            CircularProgressIndicator()
                        }
                    }
                } else {
                    PlayerSurface(player = player, onToggleFullscreen = onEnterFullscreen, qualityChoices = qualityChoices, onQualitySelected = onQualitySelected)
                    // Media3's PlayerView controller already supplies
                    // play/pause, seek, and a progress bar (Section 8) — see
                    // PlayerSurface's doc comment. Buffering isn't part of
                    // that default controller, so it's layered on here from
                    // PlaybackState directly.
                    if (playbackState.playerState == PlayerState.BUFFERING) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                    // Media3's PlayerView shows NOTHING for a failed video unless given an error-message
                    // provider, so a video that failed to play was a black rectangle with no explanation
                    // and no way to try again (Section 29).
                    if (playbackState.playerState == PlayerState.ERROR) {
                        PlayerErrorPanel(error = playbackState.error, onRetry = onRetryPlayback, modifier = Modifier.matchParentSize())
                    }
                }

                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(Spacing.spacing8)
                        .background(Color.Black.copy(alpha = 0.4f), CircleShape),
                ) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
            }
        }

        item(key = "metadata") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing.spacing16),
            ) {
                Text(text = state.video.title, style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(Spacing.spacing8))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClickLabel = "Open channel") { onCreatorClick(state.video.creatorId) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CreatorAvatar(imageUrl = state.video.creatorAvatarUrl, contentDescription = state.video.creatorName)
                        Column(modifier = Modifier.padding(start = Spacing.spacing12)) {
                            Text(text = state.video.creatorName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = formatMetadata(state.video.viewCount, state.video.publishedAt),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    // Section 8 — the subscribe control omitted in Phase 2 ("no
                    // buttons that do nothing") because there was no state to
                    // read or act on. There is now: the Room-backed creator.
                    SubscribeButton(isSubscribed = creator?.isSubscribed == true, onClick = onSubscribeClick)
                }
            }
        }

        item(key = "actions") {
            // Five actions no longer fit evenly on a narrow phone (and "Downloading"
            // is a long label), so the row scrolls instead of wrapping or clipping.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.spacing16),
                horizontalArrangement = Arrangement.spacedBy(Spacing.spacing8),
            ) {
                ActionButton(
                    icon = Icons.Filled.ThumbUp,
                    label = "Like",
                    selected = state.video.isLiked,
                    onClick = onToggleLike,
                )
                ActionButton(
                    icon = if (state.isInWatchLater) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    label = "Save",
                    selected = state.isInWatchLater,
                    onClick = onToggleWatchLater,
                )
                // Section 53 — Phase 3 let you create playlists but nothing could
                // put a video in one. Signed out, this goes to sign-in.
                ActionButton(
                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                    label = "Playlist",
                    onClick = onPlaylistClick,
                )
                ActionButton(
                    icon = Icons.Filled.Share,
                    label = "Share",
                    onClick = { shareVideo(context, state.video) },
                )
                // Section 4/23/54 — the button is only *enabled* when the backend
                // said `downloadToDeviceAllowed`; and even then clicking it only
                // ever asks the backend for authorization (see
                // WatchViewModel.onDownloadClick) — it never assumes it.
                val downloadState = downloadItem?.state
                val isInFlightOrDone = downloadState == DownloadState.QUEUED ||
                    downloadState == DownloadState.DOWNLOADING ||
                    downloadState == DownloadState.PAUSED ||
                    downloadState == DownloadState.COMPLETED
                ActionButton(
                    icon = if (downloadState == DownloadState.COMPLETED) Icons.Filled.DownloadDone else Icons.Filled.Download,
                    label = when (downloadState) {
                        DownloadState.COMPLETED -> "Downloaded"
                        DownloadState.QUEUED, DownloadState.DOWNLOADING -> "Downloading"
                        DownloadState.PAUSED -> "Paused"
                        else -> "Download"
                    },
                    selected = downloadState == DownloadState.COMPLETED,
                    enabled = state.video.capabilities.downloadToDeviceAllowed && !isInFlightOrDone,
                    onClick = onDownloadClick,
                )
            }
        }

        item(key = "divider_1") { HorizontalDivider(modifier = Modifier.padding(vertical = Spacing.spacing8)) }

        item(key = "description") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.spacing16)
                    .clickable(onClickLabel = if (isDescriptionExpanded) "Show less" else "Show more") {
                        isDescriptionExpanded = !isDescriptionExpanded
                    }
                    .semantics { stateDescription = if (isDescriptionExpanded) "Expanded" else "Collapsed" },
            ) {
                Text(
                    text = state.video.description,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (isDescriptionExpanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        item(key = "divider_2") { HorizontalDivider(modifier = Modifier.padding(vertical = Spacing.spacing8)) }

        item(key = "comments_header") {
            Text(
                text = "Comments",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }.padding(horizontal = Spacing.spacing16, vertical = Spacing.spacing8),
            )
        }
        item(key = "comment_composer") {
            CommentComposer(
                isSignedIn = isSignedIn,
                draft = commentDraft,
                onDraftChange = onCommentDraftChange,
                isPosting = isPostingComment,
                onPost = onPostComment,
                onSignInClick = onSignInClick,
            )
        }
        when (val refresh = comments.loadState.refresh) {
            is LoadState.Loading -> item(key = "comments_loading") {
                Box(Modifier.fillMaxWidth().padding(Spacing.spacing16), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is LoadState.Error -> item(key = "comments_error") {
                // A 403 maps to Permission: the backend said comments are off for
                // this video, which is a state to show, not a failure to retry.
                if (refresh.error.toDomainError() is DomainError.Permission) {
                    CommentsMessage("Comments are turned off for this video.")
                } else {
                    CommentsMessage("Comments couldn't be loaded.", onRetry = { comments.retry() })
                }
            }
            is LoadState.NotLoading -> if (comments.itemCount == 0) {
                item(key = "comments_empty") { CommentsMessage("No comments yet.") }
            }
        }
        // Prefixed so a comment id can never collide with a related video's id in one LazyColumn.
        items(count = comments.itemCount, key = comments.itemKey { "comment_${it.id}" }) { index ->
            comments[index]?.let { CommentItem(comment = it, modifier = Modifier.padding(horizontal = Spacing.spacing16)) }
        }
        if (comments.loadState.append is LoadState.Loading) {
            item(key = "comments_append") {
                Box(Modifier.fillMaxWidth().padding(Spacing.spacing16), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
        item(key = "divider_3") { HorizontalDivider(modifier = Modifier.padding(vertical = Spacing.spacing8)) }

        if (state.relatedVideos.isNotEmpty()) {
            item(key = "related_header") {
                Text(
                    text = "Related videos",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() }.padding(horizontal = Spacing.spacing16, vertical = Spacing.spacing8),
                )
            }
            items(state.relatedVideos, key = { it.id }) { related ->
                VideoCard(
                    video = related,
                    onClick = { onVideoClick(related.id) },
                    onSaveToWatchLater = { onSaveRelatedToWatchLater(related.id) },
                    modifier = Modifier.padding(horizontal = Spacing.spacing16, vertical = Spacing.spacing8),
                )
            }
        }
    }
}

/**
 * Section 8/32/39 — signed out, the composer is a sign-in prompt (a text box
 * you can't use would be a button that does nothing). The 500-character cap
 * and the blank check are input validation only; the server enforces both again.
 */
@Composable
private fun CommentComposer(
    isSignedIn: Boolean,
    draft: String,
    onDraftChange: (String) -> Unit,
    isPosting: Boolean,
    onPost: () -> Unit,
    onSignInClick: () -> Unit,
) {
    if (!isSignedIn) {
        TextButton(onClick = onSignInClick, modifier = Modifier.padding(horizontal = Spacing.spacing8)) {
            Text("Sign in to comment")
        }
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.spacing16),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = draft,
            onValueChange = { if (it.length <= MAX_COMMENT_LENGTH) onDraftChange(it) },
            modifier = Modifier.weight(1f),
            placeholder = { Text("Add a comment\u2026") },
            enabled = !isPosting,
            maxLines = 4,
        )
        IconButton(onClick = onPost, enabled = !isPosting && normalizeComment(draft) != null) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Post comment")
        }
    }
}

@Composable
private fun CommentsMessage(text: String, onRetry: (() -> Unit)? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(Spacing.spacing16),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onRetry != null) TextButton(onClick = onRetry) { Text("Retry") }
    }
}

/** Section 29 — says what happened, and offers Retry unless retrying cannot help. */
@Composable
private fun PlayerErrorPanel(error: DomainError?, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val recoverable = (error as? DomainError.Playback)?.isRecoverable != false
    Column(
        modifier = modifier
            .background(Color.Black)
            .padding(Spacing.spacing16),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = error?.message ?: "This video can't be played right now.",
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        if (recoverable) {
            Spacer(Modifier.height(Spacing.spacing12))
            Button(onClick = onRetry) { Text("Retry") }
        }
    }
}
