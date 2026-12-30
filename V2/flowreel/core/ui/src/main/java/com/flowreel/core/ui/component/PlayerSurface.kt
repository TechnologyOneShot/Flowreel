package com.flowreel.core.ui.component

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView

/**
 * Section 8/12/16 — the ONLY place a `PlayerView` is created. It attaches to
 * whatever [Player] [PlaybackManager][com.flowreel.core.player.PlaybackManager]
 * currently owns rather than creating or owning a player itself (Rule 33/34
 * — this composable never constructs an ExoPlayer). Compose's own `AndroidView`
 * disposal removes the view from the hierarchy when this leaves composition;
 * the underlying [Player]'s lifecycle is entirely
 * [PlaybackManager][com.flowreel.core.player.PlaybackManager]'s
 * responsibility, not this view's — it is never released here.
 *
 * [lockAspectRatio] forces the standard 16:9 box used everywhere in the
 * normal in-app layout. It's turned off for a PiP window (Section 12):
 * Android has already sized that window to the aspect ratio requested via
 * `PictureInPictureParams`, so forcing a second, possibly-different ratio
 * here would just letterbox or crop against the window's own shape. It is
 * also off in fullscreen, where the surface fills the window.
 *
 * **Fullscreen.** When [onToggleFullscreen] is given, a button is drawn over the video's top-right corner
 * (it appears and disappears with the playback controls) that calls it; [isFullscreen] only chooses its icon
 * and label. This composable does not decide what fullscreen means — the Watch screen lays the SAME
 * `PlayerSurface` out over the whole window — so there is still exactly one player and one `PlayerView`, and
 * playback, position and seek state are untouched by entering or leaving it. The button is our own rather
 * than Media3's built-in one so that its icon always matches the real state, even though the view is
 * recreated when the layout changes.
 */
@Composable
fun PlayerSurface(
    player: Player,
    modifier: Modifier = Modifier,
    lockAspectRatio: Boolean = true,
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
) {
    var controllerVisible by remember { mutableStateOf(true) }
    Box(modifier = if (lockAspectRatio) modifier.fillMaxWidth().aspectRatio(16f / 9f) else modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                PlayerView(context).apply {
                    this.player = player
                    useController = true
                    contentDescription = "Video player"
                    setControllerVisibilityListener(
                        PlayerView.ControllerVisibilityListener { visibility -> controllerVisible = visibility == View.VISIBLE },
                    )
                }
            },
            update = { view -> view.player = player },
        )
        if (onToggleFullscreen != null && controllerVisible) {
            IconButton(
                onClick = onToggleFullscreen,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape),
            ) {
                Icon(
                    imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                    contentDescription = if (isFullscreen) "Exit full screen" else "Enter full screen",
                    tint = Color.White,
                )
            }
        }
    }
}
