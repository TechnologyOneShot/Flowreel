package com.flowreel.core.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.flowreel.core.designsystem.theme.Spacing

/**
 * Section 46 — one generic component covers Like/Save/Share/Download instead
 * of four near-identical bespoke ones ("generic enough to reuse"). [enabled]
 * = false is how a capability the backend hasn't granted (Section 4/23,
 * e.g. `downloadToDeviceAllowed = false`) is shown: dimmed and inert, never
 * hidden without explanation and never clickable-but-silently-broken.
 *
 * Accessibility (Section 26): the visible [label] is the one thing TalkBack
 * reads — the icon is decorative. (It used to carry the same label as its own
 * contentDescription, so every button was announced twice.) The control is a
 * Button, and a toggled-on state is announced as "selected" rather than being
 * shown only as a color change, which would fail WCAG 1.4.1.
 */
@Composable
fun ActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
) {
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }

    Column(
        modifier = modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            // Only announced when on: a plain "Share" button shouldn't say "not selected".
            .semantics { if (selected) this.selected = true }
            .padding(Spacing.spacing8),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = contentColor)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = contentColor)
    }
}
