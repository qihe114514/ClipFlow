package com.qihe.clipflow.ui.music

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.rememberAsyncImagePainter
import com.qihe.clipflow.data.music.NeteaseSessionStore
import com.qihe.clipflow.ui.component.LiquidButton
import com.qihe.clipflow.ui.components.DialogDangerButton
import com.qihe.clipflow.ui.components.DialogSecondaryButton
import com.qihe.clipflow.ui.components.GlassDialogActions
import com.qihe.clipflow.ui.components.GlassDialogCard
import com.qihe.clipflow.ui.components.GlassIconButton
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.theme.NeteaseAccent

/**
 * 音乐解析页右上角的网易云账号入口。
 *
 * 与音乐页共用同一个 [MusicViewModel]（同一个 Activity 作用域），
 * 所以顶栏登录/退出后，页面里的账号卡片和歌单列表会同步刷新——
 * 之前两处各自 remember 会话，导致顶栏登录了页面仍显示未登录。
 */
@Composable
fun NeteaseAccountAction() {
    val context = LocalContext.current
    val viewModel: MusicViewModel = viewModel(
        viewModelStoreOwner = context as androidx.activity.ComponentActivity
    )
    val uiState by viewModel.uiState.collectAsState()
    var showLogin by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    val account = uiState.account

    if (account?.avatarUrl.isNullOrBlank()) {
        GlassIconButton(
            icon = ClipFlowIcons.Account,
            contentDescription = "网易云账号",
            onClick = { if (account == null) showLogin = true else showAccount = true },
        )
    } else {
        LiquidButton(
            onClick = { showAccount = true },
            modifier = Modifier.size(40.dp),
            surfaceColor = Color.Black.copy(alpha = 0.30f),
            contentPadding = PaddingValues(0.dp),
        ) {
            Image(
                painter = rememberAsyncImagePainter(account.avatarUrl),
                contentDescription = "网易云头像",
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
    }

    if (showLogin) {
        NeteaseLoginDialog(
            viewModel = viewModel,
            onDismiss = {
                showLogin = false
                // 关闭弹窗要停掉扫码轮询，否则会在后台每 2 秒请求一次直到过期。
                viewModel.cancelQrPolling()
            },
            onLoggedIn = { showLogin = false },
        )
    }

    if (showAccount && account != null) {
        Dialog(onDismissRequest = { showAccount = false }) {
            GlassDialogCard(modifier = Modifier.fillMaxWidth()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painter = rememberAsyncImagePainter(account.avatarUrl),
                        contentDescription = null,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(account.nickname, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (account.isVip) "黑胶会员" else "网易云音乐",
                        style = MaterialTheme.typography.bodySmall,
                        color = NeteaseAccent,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(20.dp))
                GlassDialogActions {
                    DialogSecondaryButton(text = "关闭", onClick = { showAccount = false })
                    DialogDangerButton(
                        text = "退出登录",
                        onClick = {
                            viewModel.logout()
                            showAccount = false
                        },
                    )
                }
            }
        }
    }
}
