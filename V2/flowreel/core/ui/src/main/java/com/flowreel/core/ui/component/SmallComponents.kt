package com.flowreel.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlin.math.abs

@Composable
fun CreatorAvatar(
    imageUrl: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    name: String = "",
) {
    // No avatar (a brand-new creator, or demo data): a neutral person-in-a-circle rather than an
    // empty gap — and rather than asking Coil to load "" and logging an error for every row.
    if (imageUrl.isBlank()) {
        val initial = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString()
        // With a name: its first letter on a colour that depends on the name (so a feed is not a column of identical circles).
        val palette = MaterialTheme.colorScheme
        val container = when (abs(name.hashCode()) % 3) {
            0 -> palette.primaryContainer
            1 -> palette.secondaryContainer
            else -> palette.tertiaryContainer
        }
        val onContainer = when (abs(name.hashCode()) % 3) {
            0 -> palette.onPrimaryContainer
            1 -> palette.onSecondaryContainer
            else -> palette.onTertiaryContainer
        }
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(if (initial != null) container else MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (initial != null) {
                Text(text = initial, style = MaterialTheme.typography.titleMedium, color = onContainer)
            } else Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(size / 2),
            )
        }
        return
    }
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(imageUrl).crossfade(true).build(),
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier.size(size).clip(CircleShape),
    )
}

/** Section 6 — the horizontally scrollable topic/category row above the feed. */
@Composable
fun TopicChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = modifier,
    )
}
