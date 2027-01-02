package com.flowreel.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.flowreel.core.designsystem.theme.Spacing
import com.flowreel.core.model.Video
import com.flowreel.core.ui.util.formatDuration
import com.flowreel.core.ui.util.formatMetadata
import com.flowreel.core.ui.util.formatSpokenDuration
import com.flowreel.core.ui.util.shareVideo
import kotlin.time.Duration

/**
 * Section 6 — the primary feed card. [onSaveToWatchLater] is a one-way "add"
 * action rather than a live-toggling one: showing an accurate saved/unsaved
 * state on every card in a fast-scrolling feed would mean joining the
 * watch-later table into the Home/Search Paging 3 queries, which is real
 * added complexity for a menu item whose main job is "save this for later" —
 * see ARCHITECTURE.md. The Watch screen's own Save button (a single video,
 * not a scrolling list) *does* show live state, via WatchLaterRepository.
 */
@Composable
fun VideoCard(
    video: Video,
    onClick: () -> Unit,
    onSaveToWatchLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            // Everything inside is merged into one TalkBack stop; the thumbnail and avatar are
            // decorative because the title and creator are right beside them as text.
            .clickable(onClickLabel = "Watch", onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            VideoThumbnail(imageUrl = video.thumbnailUrl, contentDescription = null)

            DurationBadge(
                duration = video.duration,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(Spacing.spacing8),
            )

            val progress = video.progress
            if (progress != null && !progress.isCompleted && progress.fractionWatched > 0f) {
                LinearProgressIndicator(
                    progress = { progress.fractionWatched },
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomStart)
                        .height(3.dp)
                        .semantics { contentDescription = "Watched" },
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.spacing8),
            verticalAlignment = Alignment.Top,
        ) {
            CreatorAvatar(imageUrl = video.creatorAvatarUrl, contentDescription = null, name = video.creatorName)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = Spacing.spacing12),
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = video.creatorName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = formatMetadata(video.viewCount, video.publishedAt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Save to Watch Later") },
                        leadingIcon = { Icon(Icons.Filled.Schedule, contentDescription = null) },
                        onClick = {
                            onSaveToWatchLater()
                            menuExpanded = false
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Share") },
                        leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                        onClick = {
                            shareVideo(context, video)
                            menuExpanded = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DurationBadge(duration: Duration, modifier: Modifier = Modifier) {
    Text(
        text = formatDuration(duration),
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        modifier = modifier
            // "12:03" would be read as a bare number.
            .semantics { contentDescription = formatSpokenDuration(duration) }
            .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
