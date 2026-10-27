package com.qihe.clipflow.ui.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import com.qihe.clipflow.ui.component.LiquidButton
import com.qihe.clipflow.ui.components.DialogSecondaryButton
import com.qihe.clipflow.ui.components.GlassDialogActions
import com.qihe.clipflow.ui.components.GlassDialogCard
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.theme.NeteaseAccent
import kotlin.math.roundToInt

/**
 * 长按歌单后弹出的操作菜单。
 *
 * 账号同步来的歌单只能改本地备注名——删除与改名都会与下次同步冲突；
 * 自己添加的歌单还可以多选删除。
 */
@Composable
fun PlaylistActionMenu(
    card: PlaylistCard,
    onRename: () -> Unit,
    onSelect: () -> Unit,
    onSort: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        GlassDialogCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = card.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (card.fromAccount) "账号歌单 · 只能改本地备注名" else "自己添加的歌单",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            MenuRow(ClipFlowIcons.FileText, "备注名", "只在本机生效，不改账号上的名字", onRename)
            Spacer(Modifier.height(8.dp))
            MenuRow(ClipFlowIcons.CheckAll, "多选", "批量删除自己添加的歌单", onSelect)
            Spacer(Modifier.height(8.dp))
            MenuRow(ClipFlowIcons.Sliders, "调整顺序", "长按拖动排序", onSort)

            Spacer(Modifier.height(20.dp))
            GlassDialogActions {
                DialogSecondaryButton(text = "取消", onClick = onDismiss)
            }
        }
    }
}

@Composable
private fun MenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    GlassDialogCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedRectangle(12.dp, RoundedCornerStyle.Continuous))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = NeteaseAccent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // 覆盖一层透明点击区，避免整块玻璃卡片再套一个可点击容器导致手势冲突。
            Box(
                Modifier
                    .matchParentSize()
                    .clip(RoundedRectangle(12.dp, RoundedCornerStyle.Continuous))
                    .then(Modifier.clickable(onClick = onClick)),
            )
        }
    }
}

/**
 * 拖动排序面板。
 *
 * 用固定行高把纵向位移换算成目标索引：拖动过程中一旦跨过一行就立刻换位，
 * 这样不需要额外的落点动画，逻辑也保持纯函数、可测。
 */
@Composable
fun PlaylistSortSheet(
    playlists: List<PlaylistCard>,
    onMove: (from: Int, to: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val rowHeight = 64.dp
    val rowSpacing = 4.dp
    // 索引换算要用「行高 + 行间距」，只算行高会让每一步漂 4dp，多拖几行就错位。
    val rowStepPx = with(density) { (rowHeight + rowSpacing).toPx() }
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }
    val listState = rememberLazyListState()
    // 手势回调里读到的是组合时捕获的旧列表；必须用 rememberUpdatedState 拿最新顺序，
    // 否则连续跨行时算出的源索引是过期的，会把刚做的交换又撤销回去。
    val currentPlaylists by rememberUpdatedState(playlists)
    val moveRef by rememberUpdatedState(onMove)

    Dialog(onDismissRequest = onDismiss) {
        GlassDialogCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(ClipFlowIcons.Sliders, null, tint = NeteaseAccent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("调整顺序", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "长按并上下拖动",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))

            LazyColumn(
                state = listState,
                modifier = Modifier.heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(rowSpacing),
            ) {
                itemsIndexed(playlists, key = { _, card -> card.key }) { _, card ->
                    val isDragging = draggingId == card.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeight)
                            .graphicsLayer {
                                if (isDragging) {
                                    translationY = dragOffset
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                }
                            }
                            .clip(RoundedRectangle(12.dp, RoundedCornerStyle.Continuous))
                            .background(
                                if (isDragging) {
                                    NeteaseAccent.copy(alpha = 0.14f)
                                } else {
                                    Color.Transparent
                                }
                            )
                            .pointerInput(card.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggingId = card.id
                                        dragOffset = 0f
                                    },
                                    onDragEnd = {
                                        draggingId = null
                                        dragOffset = 0f
                                    },
                                    onDragCancel = {
                                        draggingId = null
                                        dragOffset = 0f
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragOffset += amount.y
                                        // 跨过一行就立即换位。
                                        val steps = (dragOffset / rowStepPx).roundToInt()
                                        if (steps != 0) {
                                            val list = currentPlaylists
                                            val currentIndex = list.indexOfFirst { it.id == card.id }
                                            if (currentIndex >= 0) {
                                                val target = (currentIndex + steps).coerceIn(0, list.lastIndex)
                                                if (target != currentIndex) moveRef(currentIndex, target)
                                                // 残余位移按**实际**移动的格数折算。到了列表两端时
                                                // target 会被钳回原位、位移不扣减，越界部分会一直
                                                // 累积，反向拖回时行先「空走」一段才跟手。
                                                dragOffset -= (target - currentIndex) * rowStepPx
                                            }
                                        }
                                        // 位移本身也要夹在当前行可移动的范围内：
                                        // 否则首尾行能被拖出列表、盖住对话框标题。
                                        val index = currentPlaylists.indexOfFirst { it.id == card.id }
                                        if (index >= 0) {
                                            val maxUp = -index * rowStepPx
                                            val maxDown = (currentPlaylists.lastIndex - index) * rowStepPx
                                            dragOffset = dragOffset.coerceIn(maxUp, maxDown)
                                        }
                                    },
                                )
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = card.coverUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedRectangle(8.dp, RoundedCornerStyle.Continuous))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = card.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (card.fromAccount) "账号歌单" else "自己添加",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = ClipFlowIcons.Sliders,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            GlassDialogActions {
                LiquidButton(onClick = onDismiss, tint = NeteaseAccent) { Text("完成") }
            }
        }
    }
}
