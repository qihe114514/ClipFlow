package com.qihe.clipflow.ui.music

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.qihe.clipflow.data.music.NeteaseQrCode
import com.qihe.clipflow.data.music.NeteaseQrStatus
import com.qihe.clipflow.ui.component.LiquidButton
import com.qihe.clipflow.ui.components.DialogSecondaryButton
import com.qihe.clipflow.ui.components.GlassDialogActions
import com.qihe.clipflow.ui.components.GlassDialogCard
import com.qihe.clipflow.ui.components.GlassIconButton
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.theme.NeteaseAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 网易云扫码登录。
 *
 * 只做二维码一种方式：手机号/密码登录在网页端都要求风控验证，
 * 扫码是唯一稳定且不需要用户把密码交给第三方的方式。
 */
@Composable
fun NeteaseLoginDialog(
    viewModel: MusicViewModel,
    onDismiss: () -> Unit,
    onLoggedIn: () -> Unit,
) {
    var qrCode by remember { mutableStateOf<NeteaseQrCode?>(null) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var status by remember { mutableStateOf("正在获取二维码...") }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var remaining by remember { mutableIntStateOf(QR_VALIDITY_SECONDS) }

    LaunchedEffect(refreshKey) {
        qrCode = null
        bitmap = null
        error = null
        remaining = QR_VALIDITY_SECONDS
        status = "正在获取二维码..."
        viewModel.createQrCode().fold(
            onSuccess = { code ->
                qrCode = code
                status = "请用网易云音乐 App 扫码"
                viewModel.startQrPolling(
                    key = code.key,
                    onStatus = { _, text -> status = text },
                    onSuccess = { account ->
                        status = "已登录：${account.nickname}"
                        onLoggedIn()
                    },
                    onFailure = { message ->
                        error = message
                        status = "登录失败"
                    },
                )
            },
            onFailure = { throwable ->
                error = throwable.message ?: "二维码获取失败"
                status = "二维码获取失败"
            },
        )
    }

    // 二维码有效期约 5 分钟，这里只做倒计时展示；过期由服务端 800 状态驱动。
    LaunchedEffect(qrCode?.key) {
        if (qrCode == null) return@LaunchedEffect
        remaining = QR_VALIDITY_SECONDS
        while (remaining > 0) {
            kotlinx.coroutines.delay(1_000)
            remaining -= 1
        }
    }

    LaunchedEffect(qrCode?.url) {
        val url = qrCode?.url
        bitmap = if (url == null) {
            null
        } else {
            withContext(Dispatchers.Default) { runCatching { renderQr(url, 560) }.getOrNull() }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        GlassDialogCard(
            modifier = Modifier.fillMaxWidth(0.92f),
            contentPadding = PaddingValues(22.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = ClipFlowIcons.QrCode,
                    contentDescription = null,
                    tint = NeteaseAccent,
                )
                Spacer(Modifier.width(10.dp))
                Text("登录网易云音乐", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.weight(1f))
                GlassIconButton(
                    icon = ClipFlowIcons.Refresh,
                    contentDescription = "刷新二维码",
                    onClick = { refreshKey += 1 },
                    size = 36.dp,
                )
            }
            Spacer(Modifier.height(16.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val current = bitmap
                if (current != null) {
                    Image(
                        bitmap = current.asImageBitmap(),
                        contentDescription = "网易云登录二维码",
                        modifier = Modifier.size(220.dp),
                    )
                } else {
                    Box(modifier = Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 2.5.dp,
                            color = NeteaseAccent,
                        )
                    }
                }
                Text(
                    text = if (remaining > 0) "$status · ${remaining}s" else status,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                error?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                }
                if (error != null) {
                    LiquidButton(onClick = { refreshKey += 1 }) { Text("重新获取") }
                }
            }

            Spacer(Modifier.height(18.dp))
            GlassDialogActions {
                DialogSecondaryButton(text = "取消", onClick = onDismiss)
            }
        }
    }
}

/** 二维码有效期（秒），与网易云 Web 端保持一致。 */
private const val QR_VALIDITY_SECONDS = 300

/** 把登录链接渲染成二维码位图。 */
internal fun renderQr(content: String, size: Int): Bitmap {
    require(content.isNotBlank() && size > 0)
    val matrix = MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val offset = y * size
        for (x in 0 until size) {
            pixels[offset + x] = if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
    }
    return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, size, 0, 0, size, size)
    }
}
