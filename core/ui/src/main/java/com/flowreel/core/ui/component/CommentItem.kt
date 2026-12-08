package com.flowreel.core.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.flowreel.core.designsystem.theme.Spacing
import com.flowreel.core.model.Comment
import com.flowreel.core.ui.util.formatCompactCount
import com.flowreel.core.ui.util.formatRelativeTime

/**
 * Section 46. Reply and like counts are shown but not interactive: the
 * backend contract has no "like a comment" or "list replies" endpoint, and a
 * button that does nothing is exactly what this project refuses to ship.
 */
@Composable
fun CommentItem(comment: Comment, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.spacing8),
        verticalAlignment = Alignment.Top,
    ) {
        CreatorAvatar(imageUrl = comment.authorAvatarUrl, contentDescription = comment.authorName, size = 32.dp)
        Column(modifier = Modifier.weight(1f).padding(start = Spacing.spacing12)) {
            Text(
                text = "${comment.authorName} \u00b7 ${formatRelativeTime(comment.createdAt)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(text = comment.text, style = MaterialTheme.typography.bodyMedium)
            val meta = listOfNotNull(
                comment.likeCount.takeIf { it > 0 }?.let { "${formatCompactCount(it)} likes" },
                comment.replyCount.takeIf { it > 0 }?.let { if (it == 1) "1 reply" else "$it replies" },
            )
            if (meta.isNotEmpty()) {
                Text(
                    text = meta.joinToString(" \u00b7 "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
