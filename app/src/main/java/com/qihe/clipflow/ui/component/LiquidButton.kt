package com.qihe.clipflow.ui.component

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule
import kotlin.math.tanh

val LocalLiquidBackdrop = staticCompositionLocalOf<Backdrop?> { null }

val LiquidButtonTint = Color(0xFF0088FF)
val LiquidButtonSurface = Color.White.copy(alpha = 0.3f)

@Composable
fun LiquidButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isInteractive: Boolean = true,
    tint: Color = Color.Unspecified,
    surfaceColor: Color = Color.Unspecified,
    shape: () -> Shape = { Capsule() },
    height: Dp = 48.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val backdrop = LocalLiquidBackdrop.current ?: rememberLayerBackdrop()
    val buttonGlass = LocalGlassStyle.current.button
    val effectiveSurfaceColor = when {
        surfaceColor.isSpecified -> surfaceColor
        !tint.isSpecified -> LiquidButtonSurface
        else -> Color.Unspecified
    }
    val animationScope = rememberCoroutineScope()
    val interactiveHighlight = remember(animationScope) {
        InteractiveHighlight(animationScope = animationScope)
    }
    val interactive = enabled && isInteractive

    Row(
        modifier
            .then(if (interactive) interactiveHighlight.gestureModifier else Modifier)
            .drawBackdrop(
                backdrop = backdrop,
                shape = shape,
                effects = {
                    if (!buttonGlass.isOff) {
                        vibrancy()
                        blur(2f.dp.toPx())
                        if (buttonGlass.extraBlur > 0f) {
                            blur(buttonGlass.extraBlur.dp.toPx())
                        }
                        lens(buttonGlass.lensBlur.dp.toPx(), buttonGlass.refraction.dp.toPx())
                    }
                },
                layerBlock = if (interactive) {
                    {
                        val width = size.width
                        val height = size.height
                        val progress = interactiveHighlight.pressProgress
                        val maxOffset = size.minDimension
                        val offset = interactiveHighlight.offset
                        translationX = maxOffset * tanh(0.05f * offset.x / maxOffset)
                        translationY = maxOffset * tanh(0.05f * offset.y / maxOffset)
                        val deformation = liquidButtonDeformation(
                            offset = offset,
                            width = width,
                            height = height,
                            pressProgress = progress,
                            maxStretchPx = 4f.dp.toPx(),
                        )
                        scaleX = deformation.scaleX
                        scaleY = deformation.scaleY
                    }
                } else null,
                onDrawSurface = {
                    if (tint.isSpecified) {
                        drawRect(tint, blendMode = BlendMode.Hue)
                        drawRect(tint.copy(alpha = 0.75f))
                    }
                    if (effectiveSurfaceColor.isSpecified) drawRect(effectiveSurfaceColor)
                }
            )
            .then(if (interactive) interactiveHighlight.modifier else Modifier)
            .clickable(
                enabled = enabled,
                interactionSource = null,
                indication = if (interactive) null else LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .height(height)
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
