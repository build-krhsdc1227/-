package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.GlassBackdropBottom
import com.example.ui.theme.GlassBackdropMid
import com.example.ui.theme.GlassBackdropTop
import com.example.ui.theme.GlassBarFill
import com.example.ui.theme.GlassHighlightWhite
import com.example.ui.theme.GlassOrbAmber
import com.example.ui.theme.GlassOrbCyan
import com.example.ui.theme.GlassOrbIndigo
import com.example.ui.theme.GlassTintDark
import com.example.ui.theme.GlassTintStrong

/**
 * Full-screen ambient deep obsidian backdrop illuminated by diagonal cyan,
 * indigo, and amber light orbs so frosted Liquid Glass panels catch luminous depth.
 */
@Composable
fun LiquidGlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(GlassBackdropTop, GlassBackdropMid, GlassBackdropBottom)
                )
            )
            .drawBehind {
                // Top-left cyan luminous bloom
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            GlassOrbCyan.copy(alpha = 0.22f),
                            GlassOrbCyan.copy(alpha = 0.06f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.14f, size.height * 0.12f),
                        radius = size.maxDimension * 0.56f
                    ),
                    radius = size.maxDimension * 0.56f,
                    center = Offset(size.width * 0.14f, size.height * 0.12f)
                )
                // Mid-right electric indigo bloom
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            GlassOrbIndigo.copy(alpha = 0.20f),
                            GlassOrbIndigo.copy(alpha = 0.05f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.90f, size.height * 0.36f),
                        radius = size.maxDimension * 0.52f
                    ),
                    radius = size.maxDimension * 0.52f,
                    center = Offset(size.width * 0.90f, size.height * 0.36f)
                )
                // Lower-left subtle amber studio warmth
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            GlassOrbAmber.copy(alpha = 0.12f),
                            GlassOrbAmber.copy(alpha = 0.03f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.22f, size.height * 0.84f),
                        radius = size.maxDimension * 0.48f
                    ),
                    radius = size.maxDimension * 0.48f,
                    center = Offset(size.width * 0.22f, size.height * 0.84f)
                )
                // Bottom-right cyan echo
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            GlassOrbCyan.copy(alpha = 0.12f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.86f, size.height * 0.88f),
                        radius = size.maxDimension * 0.42f
                    ),
                    radius = size.maxDimension * 0.42f,
                    center = Offset(size.width * 0.86f, size.height * 0.88f)
                )
            },
        content = content
    )
}

/**
 * Reusable Liquid Glass surface modifier featuring translucent dark frosting,
 * a diagonal specular highlight rim, and optional accent glow for active/selected cards.
 */
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(22.dp),
    accentColor: Color? = null,
    selected: Boolean = false,
    strong: Boolean = false,
    borderWidth: Dp = if (selected) 1.4.dp else 1.dp
): Modifier {
    val baseFill = if (strong) GlassTintStrong.copy(alpha = 0.72f) else GlassTintDark.copy(alpha = 0.50f)
    val topSheen = when {
        selected && accentColor != null -> accentColor.copy(alpha = 0.22f)
        strong -> GlassHighlightWhite.copy(alpha = 0.11f)
        else -> GlassHighlightWhite.copy(alpha = 0.10f)
    }
    val bottomSheen = when {
        selected && accentColor != null -> accentColor.copy(alpha = 0.06f)
        else -> GlassHighlightWhite.copy(alpha = 0.025f)
    }
    val borderBrush = if (selected && accentColor != null) {
        Brush.linearGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.85f),
                GlassHighlightWhite.copy(alpha = 0.42f),
                accentColor.copy(alpha = 0.35f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                GlassHighlightWhite.copy(alpha = 0.34f),
                GlassHighlightWhite.copy(alpha = 0.09f),
                GlassHighlightWhite.copy(alpha = 0.20f)
            )
        )
    }
    return this
        .clip(shape)
        .background(baseFill, shape)
        .background(
            brush = Brush.verticalGradient(colors = listOf(topSheen, bottomSheen)),
            shape = shape
        )
        .border(width = borderWidth, brush = borderBrush, shape = shape)
}

/**
 * Container card rendered with the Liquid Glass material.
 */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    accentColor: Color? = null,
    selected: Boolean = false,
    strong: Boolean = false,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            enabled = enabled,
            interactionSource = remember { MutableInteractionSource() },
            indication = ripple(color = accentColor ?: GlassHighlightWhite),
            onClick = onClick
        )
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .liquidGlass(
                shape = shape,
                accentColor = accentColor,
                selected = selected,
                strong = strong
            )
            .then(clickModifier),
        content = content
    )
}

/**
 * Compact frosted capsule badge for statuses and engine tags.
 */
@Composable
fun LiquidGlassPill(
    modifier: Modifier = Modifier,
    tint: Color = GlassHighlightWhite,
    containerAlpha: Float = 0.14f,
    borderAlpha: Float = 0.36f,
    content: @Composable BoxScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        color = tint.copy(alpha = containerAlpha),
        shape = CircleShape,
        border = BorderStroke(
            0.8.dp,
            Brush.linearGradient(
                listOf(
                    tint.copy(alpha = borderAlpha + 0.12f),
                    tint.copy(alpha = borderAlpha * 0.45f)
                )
            )
        )
    ) {
        Box(content = content)
    }
}

data class GlassNavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

/**
 * Floating capsule bottom navigation bar styled with translucent Liquid Glass
 * and a luminous active pill indicator.
 */
@Composable
fun LiquidGlassBottomBar(
    items: List<GlassNavItem>,
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .height(66.dp)
                .clip(RoundedCornerShape(33.dp))
                .background(GlassBarFill, RoundedCornerShape(33.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            GlassHighlightWhite.copy(alpha = 0.14f),
                            GlassHighlightWhite.copy(alpha = 0.02f)
                        )
                    ),
                    RoundedCornerShape(33.dp)
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            GlassHighlightWhite.copy(alpha = 0.42f),
                            GlassHighlightWhite.copy(alpha = 0.10f),
                            GlassHighlightWhite.copy(alpha = 0.24f)
                        )
                    ),
                    shape = RoundedCornerShape(33.dp)
                )
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items.forEach { item ->
                val selected = currentRoute == item.route
                val activeColor = MaterialTheme.colorScheme.primary
                val contentColor = if (selected) activeColor else MaterialTheme.colorScheme.onSurfaceVariant
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .then(
                            if (selected) {
                                Modifier
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                activeColor.copy(alpha = 0.24f),
                                                activeColor.copy(alpha = 0.10f)
                                            )
                                        ),
                                        RoundedCornerShape(28.dp)
                                    )
                                    .border(
                                        width = 0.9.dp,
                                        brush = Brush.linearGradient(
                                            listOf(
                                                GlassHighlightWhite.copy(alpha = 0.40f),
                                                activeColor.copy(alpha = 0.45f)
                                            )
                                        ),
                                        shape = RoundedCornerShape(28.dp)
                                    )
                            } else {
                                Modifier
                            }
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = activeColor),
                            onClick = { onNavigate(item.route) }
                        )
                        .testTag(item.testTag),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                            contentDescription = item.label,
                            tint = contentColor,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Matching Liquid Glass vertical navigation rail for tablet / expanded layouts.
 */
@Composable
fun LiquidGlassNavRail(
    items: List<GlassNavItem>,
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)
            .width(82.dp)
            .fillMaxHeight()
            .liquidGlass(shape = RoundedCornerShape(28.dp), strong = true)
            .padding(vertical = 16.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { item ->
            val selected = currentRoute == item.route
            val activeColor = MaterialTheme.colorScheme.primary
            val contentColor = if (selected) activeColor else MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .then(
                        if (selected) {
                            Modifier
                                .background(activeColor.copy(alpha = 0.20f))
                                .border(
                                    0.9.dp,
                                    activeColor.copy(alpha = 0.55f),
                                    RoundedCornerShape(20.dp)
                                )
                        } else Modifier
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = activeColor),
                        onClick = { onNavigate(item.route) }
                    )
                    .padding(vertical = 8.dp, horizontal = 4.dp)
                    .testTag(item.testTag),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                    contentDescription = item.label,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
