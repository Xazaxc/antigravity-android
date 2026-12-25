package com.agy.compose.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.agy.R
import com.agy.compose.theme.LocalGlassPalette

@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    elevated: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val glass = LocalGlassPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val baseFill = if (elevated) glass.glassSurfaceElevated else glass.glassSurface
    val sheen = Brush.verticalGradient(
        colors = listOf(
            glass.glassHighlightTop.copy(alpha = if (glass.isDark) 0.10f else 0.55f),
            Color.Transparent
        )
    )
    Column(
        modifier = modifier
            .clip(shape)
            .background(baseFill)
            .background(sheen)
            .border(0.75.dp, glass.glassBorder, shape)
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun LiquidGlassSectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassPalette.current
    Column(modifier = modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = glass.secondaryText
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = glass.secondaryText
            )
        }
    }
}

enum class GlassButtonStyle { Primary, Tonal, Destructive }

@Composable
fun LiquidGlassPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    style: GlassButtonStyle = GlassButtonStyle.Tonal,
    enabled: Boolean = true
) {
    val glass = LocalGlassPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "glassBtnScale"
    )
    val bgColor = when (style) {
        GlassButtonStyle.Primary -> glass.accent
        GlassButtonStyle.Destructive -> glass.danger.copy(alpha = 0.16f)
        GlassButtonStyle.Tonal -> if (glass.isDark) Color(0x26FFFFFF) else Color(0x14000000)
    }
    val fgColor = when (style) {
        GlassButtonStyle.Primary -> Color.White
        GlassButtonStyle.Destructive -> glass.danger
        GlassButtonStyle.Tonal -> glass.primaryText
    }
    val shape = RoundedCornerShape(999.dp)

    Row(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .background(if (enabled) bgColor else bgColor.copy(alpha = 0.45f))
            .border(0.75.dp, glass.glassBorder, shape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun LiquidGlassSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassPalette.current
    val outerShape = RoundedCornerShape(999.dp)
    val trackBg = if (glass.isDark) Color(0xFF1C1C22) else Color(0x1A000000)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(outerShape)
            .background(trackBg)
            .border(0.75.dp, glass.glassBorder, outerShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val pillBg by animateColorAsState(
                targetValue = when {
                    selected && glass.isDark -> Color(0xFF2C2C34)
                    selected -> Color.White
                    else -> Color.Transparent
                },
                label = "segBg"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(pillBg)
                    .clickable { onSelect(index) }
                    .padding(vertical = 8.dp, horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) glass.primaryText else glass.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun LiquidGlassToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassPalette.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = glass.primaryText
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = glass.secondaryText
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = glass.success,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = if (glass.isDark) Color(0xFF39393D) else Color(0xFFD1D1D6)
            )
        )
    }
}

@Composable
fun LiquidGlassStatusDot(
    color: Color,
    pulsing: Boolean = false,
    size: Dp = 10.dp
) {
    val scale = if (pulsing) {
        val infinite = rememberInfiniteTransition(label = "pulse")
        infinite.animateFloat(
            initialValue = 0.8f,
            targetValue = 1.25f,
            animationSpec = infiniteRepeatable(
                animation = tween(900),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dotScale"
        ).value
    } else 1f

    Box(
        modifier = Modifier
            .size(size)
            .scale(scale)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
fun LiquidGlassBrandIcon(
    modifier: Modifier = Modifier,
    size: Dp = 42.dp
) {
    val glass = LocalGlassPalette.current
    val ctx = LocalContext.current
    val iconRes = if (glass.isDark) R.mipmap.ic_launcher_dark else R.mipmap.ic_launcher_light
    AsyncImage(
        model = ImageRequest.Builder(ctx)
            .data(iconRes)
            .crossfade(true)
            .build(),
        contentDescription = "Antigravity",
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .border(0.75.dp, glass.glassBorder, RoundedCornerShape(12.dp))
    )
}
