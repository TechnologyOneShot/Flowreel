package com.flowreel.core.ui.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Shown while the app has no backend of its own, so it can never be mistaken for one: either the built-in sample catalog, or
 * [openContent] — real videos read live from PeerTube and the Internet Archive, read-only.
 */
@Composable
fun DemoBanner(modifier: Modifier = Modifier, openContent: Boolean = false) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = if (openContent) {
                "Open content \u2014 PeerTube & Internet Archive \u00b7 read-only"
            } else {
                "Demo mode \u2014 sample videos, no backend configured"
            },
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
}
