package com.flowreel.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object CornerRadius {
    val corner8 = 8.dp
    val corner12 = 12.dp
    val corner16 = 16.dp
    val corner20 = 20.dp
}

val FlowreelShapes = Shapes(
    extraSmall = RoundedCornerShape(CornerRadius.corner8),
    small = RoundedCornerShape(CornerRadius.corner8),
    medium = RoundedCornerShape(CornerRadius.corner12),
    large = RoundedCornerShape(CornerRadius.corner16),
    extraLarge = RoundedCornerShape(CornerRadius.corner20),
)
