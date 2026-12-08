package com.flowreel.app.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.flowreel.core.designsystem.theme.Spacing

/**
 * Temporary seed content for a route whose real screen ships in a later
 * phase. Deliberately not wired to any repository, ViewModel, or button
 * action — this is the "clearly marked temporary seed data" the spec allows,
 * not a fake working feature.
 */
@Composable
internal fun PlaceholderScreen(title: String, phase: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(Spacing.spacing24),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = title, style = MaterialTheme.typography.headlineSmall)
        Text(text = "Implemented in $phase", style = MaterialTheme.typography.bodyMedium)
    }
}
