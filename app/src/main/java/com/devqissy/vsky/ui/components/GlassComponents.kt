package com.devqissy.vsky.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.devqissy.vsky.ui.theme.GlassFill
import com.devqissy.vsky.ui.theme.GlassRimDim
import com.devqissy.vsky.ui.theme.GlassRimLight
import com.devqissy.vsky.ui.theme.GlassRimMid

/**
 * Material 3 Glass Mode container: frosted dark-translucent backdrop,
 * soft top-left specular sheen, and luminous gradient rim border.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    tint: Color? = null,
    borderTint: Color? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val bgBrush = if (tint != null) {
        Brush.linearGradient(
            colors = listOf(
                tint.copy(alpha = 0.22f),
                GlassFill.copy(alpha = 0.56f),
                tint.copy(alpha = 0.10f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFFFFFFFF).copy(alpha = 0.11f),
                GlassFill.copy(alpha = 0.54f),
                Color(0xFF0A0E22).copy(alpha = 0.52f)
            )
        )
    }

    val borderBrush = if (borderTint != null) {
        Brush.linearGradient(
            colors = listOf(
                borderTint.copy(alpha = 0.65f),
                borderTint.copy(alpha = 0.22f),
                GlassRimDim
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                GlassRimLight,
                GlassRimMid,
                GlassRimDim
            )
        )
    }

    val baseModifier = modifier
        .clip(shape)
        .background(bgBrush)
        .border(width = 1.dp, brush = borderBrush, shape = shape)
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }

    Box(modifier = baseModifier) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    tint: Color? = null,
    borderWidth: Dp = 1.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val fill = tint?.copy(alpha = 0.20f) ?: Color(0xFF131635).copy(alpha = 0.46f)
    val rim = tint?.copy(alpha = 0.52f) ?: GlassRimLight
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = fill,
            border = BorderStroke(borderWidth, rim),
            content = content
        )
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = fill,
            border = BorderStroke(borderWidth, rim),
            content = content
        )
    }
}
