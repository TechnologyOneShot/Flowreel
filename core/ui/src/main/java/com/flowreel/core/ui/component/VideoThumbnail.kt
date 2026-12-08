package com.flowreel.core.ui.component

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.flowreel.core.designsystem.theme.CornerRadius

/**
 * Section 6/27 — always 16:9, always clipped, always with a neutral
 * placeholder while loading or on failure so a slow network never shows a
 * blank card. Coil decodes at this composable's actual on-screen size
 * (Rule 10 — never at a resolution larger than what's displayed), and
 * cancels the load automatically if the item scrolls off screen before it
 * finishes (Rule 8/64 — Coil ties the request to the composition lifecycle).
 */
@Composable
fun VideoThumbnail(imageUrl: String, contentDescription: String?, modifier: Modifier = Modifier) {
    val placeholderColor = ColorPainter(MaterialTheme.colorScheme.surfaceVariant)
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current)
            .data(imageUrl)
            .crossfade(true)
            .build(),
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        placeholder = placeholderColor,
        error = placeholderColor,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(CornerRadius.corner12)),
    )
}
