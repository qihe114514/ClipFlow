package com.qihe.clipflow.ui.music.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import com.qihe.clipflow.data.music.player.PlayerUiState
import com.qihe.clipflow.ui.component.LocalGlassStyle
import com.qihe.clipflow.ui.component.LocalLiquidBackdrop
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.theme.NeteaseAccent

/**
 * 底部迷你播放条。
 *
 * 与其它卡片共用同一个场景 backdrop，所以背景是真·液态玻璃（模糊 + 折射），
 * 不是半透明色块。展开时封面会从这条卡片的缩略图位置放大到全屏播放器的位置。
 */
@Composable
fun MiniPlayerBar(
    state: PlayerUiState,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
    coverScale: Float = 1f,
    coverAlpha: Float = 1f,
) {
    val track = state.current ?: return
    val backdrop = LocalLiquidBackdrop.current ?: rememberLayerBackdrop()
    val glassStyle = LocalGlassStyle.current
    val glass = glassStyle.card
    val shape = RoundedRectangle(20.dp, RoundedCornerStyle.Continuous)
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val readabilityScrim = if (isDarkSurface) {
        Color.Black.copy(alpha = 0.20f)
    } else {
        Color.White.copy(alpha = 0.28f)
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (glass.isOff) {
                        Modifier.background(
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            shape,
                        )
                    } else {
                        Modifier.drawBackdrop(
                            backdrop = backdrop,
                            shape = { RoundedRectangle(20.dp, RoundedCornerStyle.Continuous) },
                            effects = {
                                colorControls(contrast = glassStyle.contrast, saturation = 1.45f)
                                if (glass.extraBlur > 0f) blur(glass.extraBlur.dp.toPx())
                                lens(glass.lensBlur.dp.toPx(), glass.refraction.dp.toPx())
                            },
                        )
                    }
                )
                .background(readabilityScrim, shape)
                .clip(shape)
                .clickable(onClick = onExpand)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 封面：展开时从这里放大到全屏（coverScale 由外层动画驱动）。
                AsyncImage(
                    model = track.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp)
                        .graphicsLayer {
                            scaleX = coverScale
                            scaleY = coverScale
                            alpha = coverAlpha
                        }
                        .clip(RoundedRectangle(10.dp, RoundedCornerStyle.Continuous)),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = track.name,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.artists,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onTogglePlay),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) ClipFlowIcons.Pause else ClipFlowIcons.Play,
                        contentDescription = if (state.isPlaying) "暂停" else "播放",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        // 底部进度细线，覆在玻璃卡片下沿。
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 14.dp)
                .fillMaxWidth(state.progress.coerceIn(0f, 1f))
                .height(2.dp)
                .background(NeteaseAccent),
        )
    }
}
