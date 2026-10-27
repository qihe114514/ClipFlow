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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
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
 * 未登录显示账号图标并拉起扫码登录；已登录显示头像，点击可查看账号信息或退出。
 * 这里直接读写 [NeteaseSessionStore]，不经过 ViewModel——顶栏和音乐页是两个
 * 不同的 Compose 作用域，共用一份存储比传状态更可靠。
 */
@Composable
fun NeteaseAccountAction() {
    var showLogin by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    // 登录/登出后需要重组：用一个递增 key 强制重读会话。
    var sessionKey by remember { mutableStateOf(0) }
    val session = remember(sessionKey) { NeteaseSessionStore.session() }
    val account = session?.account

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
            viewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                viewModelStoreOwner = androidx.compose.ui.platform.LocalContext.current
                    as androidx.activity.ComponentActivity
            ),
            onDismiss = { showLogin = false },
            onLoggedIn = {
                showLogin = false
                sessionKey += 1
            },
        )
    }

    if (showAccount && account != null) {
        Dialog(onDismissRequest = { showAccount = false }) {
            GlassDialogCard(modifier = Modifier.fillMaxWidth()) {
                Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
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
                            NeteaseSessionStore.clear()
                            sessionKey += 1
                            showAccount = false
                        },
                    )
                }
            }
        }
    }
}
