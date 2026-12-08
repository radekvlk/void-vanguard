package cz.radekvlk.voidvanguard.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.radekvlk.voidvanguard.model.ShipChassis
import cz.radekvlk.voidvanguard.model.VisualTheme
import cz.radekvlk.voidvanguard.render.VectorSprites

@Immutable
data class VoidColors(
    val background: Color,
    val panel: Color,
    val primary: Color,
    val secondary: Color,
    val danger: Color,
    val shield: Color,
    val boss: Color,
    val textPrimary: Color = Color(0xFFF2F7FF),
    val textMuted: Color = Color(0xFF8AA0B8)
)

fun VisualTheme.toVoidColors(): VoidColors = VoidColors(
    background = Color(backgroundArgb),
    panel = Color(panelArgb),
    primary = Color(primaryNeonArgb),
    secondary = Color(secondaryNeonArgb),
    danger = Color(dangerNeonArgb),
    shield = Color(shieldNeonArgb),
    boss = Color(bossNeonArgb)
)

@Composable
fun VoidVanguardTheme(
    theme: VisualTheme,
    content: @Composable () -> Unit
) {
    val c = theme.toVoidColors()
    val scheme = darkColorScheme(
        primary = c.primary,
        secondary = c.secondary,
        background = c.background,
        surface = c.panel,
        error = c.danger,
        onBackground = c.textPrimary,
        onSurface = c.textPrimary
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun NeonPanel(
    borderColor: Color,
    panelColor: Color,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    borderAlpha: Float = 0.45f,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(panelColor.copy(alpha = 0.88f), shape)
            .border(BorderStroke(1.2.dp, borderColor.copy(alpha = borderAlpha)), shape),
        content = content
    )
}

@Composable
fun NeonActionButton(
    label: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fontSize: TextUnit = 14.sp,
    verticalPadding: Dp = 12.dp
) {
    val shape = RoundedCornerShape(10.dp)
    val effectiveColor = if (enabled) accentColor else Color(0xFF455464)
    Box(
        modifier = modifier
            .clip(shape)
            .background(effectiveColor.copy(alpha = if (enabled) 0.16f else 0.06f), shape)
            .border(BorderStroke(1.5.dp, effectiveColor.copy(alpha = if (enabled) 0.85f else 0.3f)), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = verticalPadding),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (enabled) Color.White else Color(0xFF6B7D90),
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.sp
        )
    }
}

@Composable
fun ShipPreviewCanvas(
    chassis: ShipChassis,
    theme: VisualTheme,
    modifier: Modifier = Modifier,
    scale: Float = 1.55f
) {
    val sprites = androidx.compose.runtime.remember { VectorSprites() }
    Canvas(modifier = modifier) {
        sprites.drawPlayerShip(
            canvas = drawContext.canvas.nativeCanvas,
            cx = size.width * 0.5f,
            cy = size.height * 0.52f,
            scale = scale * (minOf(size.width, size.height) / 96f).coerceIn(0.8f, 2.2f),
            chassis = chassis,
            primaryColor = theme.primaryNeonArgb.toInt(),
            secondaryColor = theme.secondaryNeonArgb.toInt(),
            alpha = 255,
            thrusterPulse = 0.85f
        )
    }
}
