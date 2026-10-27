package com.qihe.clipflow.ui.music

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.qihe.clipflow.ui.component.LiquidButton
import com.qihe.clipflow.ui.components.DialogSecondaryButton
import com.qihe.clipflow.ui.components.GlassDialogActions
import com.qihe.clipflow.ui.components.GlassDialogCard
import com.qihe.clipflow.ui.components.GlassIconButton
import com.qihe.clipflow.ui.components.GlassTextField
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.theme.NeteaseAccent

/**
 * 加号弹窗：只用来「收藏一个歌单 / 专辑到首页」。
 *
 * 刻意不提供关键词搜索——搜索是常驻搜索框的职责；
 * 这里输入关键词也没有明确语义（搜索结果是歌曲列表，不是可收藏的歌单）。
 */
@Composable
fun AddPlaylistDialog(viewModel: MusicViewModel) {
    val uiState by viewModel.uiState.collectAsState()

    Dialog(onDismissRequest = { if (!uiState.adding) viewModel.showAddDialog(false) }) {
        GlassDialogCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = ClipFlowIcons.Plus,
                    contentDescription = null,
                    tint = NeteaseAccent,
                )
                Spacer(Modifier.width(10.dp))
                Text("添加歌单", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "粘贴网易云歌单或专辑的分享链接，添加到首页。搜索歌曲请用上方的搜索框。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassTextField(
                    value = uiState.addUrl,
                    onValueChange = viewModel::onAddUrlChange,
                    placeholder = "https://music.163.com/playlist?id=...",
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                GlassIconButton(
                    icon = ClipFlowIcons.Paste,
                    contentDescription = "粘贴",
                    onClick = viewModel::pasteAddUrl,
                    size = 44.dp,
                )
            }

            uiState.addError?.let { message ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Spacer(Modifier.height(20.dp))
            GlassDialogActions {
                DialogSecondaryButton(
                    text = "取消",
                    onClick = { if (!uiState.adding) viewModel.showAddDialog(false) },
                )
                LiquidButton(
                    onClick = viewModel::addPlaylistByUrl,
                    enabled = !uiState.adding,
                    tint = NeteaseAccent,
                    contentPadding = PaddingValues(horizontal = 18.dp),
                ) {
                    if (uiState.adding) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("添加中")
                    } else {
                        Text("添加")
                    }
                }
            }
        }
    }
}

/**
 * 改名弹窗：只改本地备注名。
 *
 * 账号歌单的名字在服务端，改本地备注不会同步回去；
 * 弹窗里明确写清楚，避免用户以为改了账号上的名字。
 */
@Composable
fun RenamePlaylistDialog(
    card: PlaylistCard,
    input: String,
    onInputChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        GlassDialogCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = ClipFlowIcons.FileText,
                    contentDescription = null,
                    tint = NeteaseAccent,
                )
                Spacer(Modifier.width(10.dp))
                Text("备注名", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (card.fromAccount) {
                    "只在本机显示这个备注名，不会修改账号上的歌单名。"
                } else {
                    "给这个歌单起一个更容易认的名字。留空可恢复原名。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "原名：${card.originalName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
            Spacer(Modifier.height(12.dp))
            GlassTextField(
                value = input,
                onValueChange = onInputChange,
                placeholder = card.originalName,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
            GlassDialogActions {
                DialogSecondaryButton(text = "取消", onClick = onDismiss)
                LiquidButton(
                    onClick = onConfirm,
                    tint = NeteaseAccent,
                    contentPadding = PaddingValues(horizontal = 18.dp),
                ) {
                    Text("保存")
                }
            }
        }
    }
}
