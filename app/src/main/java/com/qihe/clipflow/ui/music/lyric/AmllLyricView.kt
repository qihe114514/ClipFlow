package com.qihe.clipflow.ui.music.lyric

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import com.qihe.clipflow.data.music.lyric.LyricDocument
import com.qihe.clipflow.data.music.player.PlayerUiState
import org.json.JSONArray
import org.json.JSONObject

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AmllLyricView(
    lyric: LyricDocument,
    positionMs: Long,
    playerState: PlayerUiState? = null,
    modifier: Modifier = Modifier,
    inactiveColor: Color = Color.White.copy(alpha = 0.55f),
    onSeekToLine: ((Long) -> Unit)? = null,
) {
    if (lyric.isEmpty) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无歌词", style = MaterialTheme.typography.bodyMedium, color = inactiveColor)
        }
        return
    }
    val context = LocalContext.current
    val seek = rememberUpdatedState(onSeekToLine)
    val lines = remember(lyric) { lyric.toAmllJson() }
    val latestLines = rememberUpdatedState(lines)
    val latestPosition = rememberUpdatedState(positionMs)
    val latestPlaying = rememberUpdatedState(playerState?.isPlaying ?: true)
    var loaded by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf(false) }
    val webView = remember {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            settings.domStorageEnabled = false
            settings.mediaPlaybackRequiresUserGesture = true
            addJavascriptInterface(object {
                @JavascriptInterface fun onSeek(position: Double) {
                    post { seek.value?.invoke(position.toLong()) }
                }
            }, "ClipFlowLyrics")
        }
    }
    fun pushState() {
        webView.evaluateJavascript(
            "window.clipFlowLyrics?.setLines(${JSONObject.quote(latestLines.value)});" +
                "window.clipFlowLyrics?.setPosition(${latestPosition.value});" +
                "window.clipFlowLyrics?.setPlaying(${latestPlaying.value})",
            null,
        )
    }
    webView.webViewClient = object : WebViewClient() {
        @Deprecated("Required for local asset loading on all supported Android versions")
        override fun shouldOverrideUrlLoading(view: WebView, url: String) = true
        override fun onPageFinished(view: WebView, url: String) {
            view.evaluateJavascript("window.amllReady === true") { result ->
                if (result == "true") {
                    loaded = true
                    pushState()
                } else {
                    loadError = true
                }
            }
        }
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) loadError = true
        }
    }
    LaunchedEffect(webView) { webView.loadUrl("file:///android_asset/amll/index.html") }
    LaunchedEffect(webView, lines, loaded) {
        if (loaded) webView.evaluateJavascript("window.clipFlowLyrics?.setLines(${JSONObject.quote(lines)})", null)
    }
    LaunchedEffect(webView, positionMs, loaded) {
        if (loaded) webView.evaluateJavascript("window.clipFlowLyrics?.setPosition($positionMs)", null)
    }
    LaunchedEffect(webView, playerState?.isPlaying, loaded) {
        if (loaded) webView.evaluateJavascript("window.clipFlowLyrics?.setPlaying(${playerState?.isPlaying ?: true})", null)
    }
    Box(modifier.fillMaxSize()) {
        AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
        if (loadError) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("AMLL 歌词加载失败，请重新打开播放页", color = inactiveColor)
            }
        }
    }
    DisposableEffect(webView) {
        onDispose {
            webView.removeJavascriptInterface("ClipFlowLyrics")
            webView.stopLoading()
            webView.destroy()
        }
    }
}

internal fun LyricDocument.toAmllJson(): String = JSONArray().apply {
    lines.forEach { line ->
        put(JSONObject().apply {
            put("startTime", line.startMs)
            put("endTime", line.endMs)
            put("translatedLyric", line.translated)
            put("romanLyric", line.roman)
            put("isBG", line.isBackground)
            put("isDuet", line.isDuet)
            put("words", JSONArray().apply {
                line.words.forEach { word ->
                    put(JSONObject().apply {
                        put("startTime", word.startMs)
                        put("endTime", word.endMs)
                        put("word", word.text)
                    })
                }
            })
        })
    }
}.toString()
