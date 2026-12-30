package com.flowreel.core.ui.component

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Section 46. The two states differ by label and icon as well as by color
 * (Section 26: never color alone). What "tap" does when signed out — send the
 * user to sign in rather than do nothing — is the caller's decision.
 */
@Composable
fun SubscribeButton(
    isSubscribed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (isSubscribed) {
        FilledTonalButton(onClick = onClick, modifier = modifier, enabled = enabled) {
            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
            Text("Subscribed")
        }
    } else {
        Button(onClick = onClick, modifier = modifier, enabled = enabled) { Text("Subscribe") }
    }
}
