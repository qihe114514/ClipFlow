package com.qihe.clipflow.ui.music.lyric

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebViewClient
import android.webkit.WebView
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.ConsoleMessage
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.qihe.clipflow.data.preferences.AppPreferences
import com.qihe.clipflow.data.preferences.LyricSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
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
    val preferences = remember { AppPreferences(context) }
    val lyricSettings by preferences.lyricSettings.collectAsState(initial = LyricSettings.DEFAULT)
    val latestSettings = remember { mutableStateOf(lyricSettings) }
    SideEffect { latestSettings.value = lyricSettings }
    var loaded by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var loadGeneration by remember { mutableIntStateOf(0) }
    val webView = remember {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            settings.domStorageEnabled = false
            settings.mediaPlaybackRequiresUserGesture = true
        }
    }
    fun pushState() {
        webView.evaluateJavascript(
            "window.clipFlowLyrics?.setLines(${JSONObject.quote(latestLines.value)});" +
                "window.clipFlowLyrics?.setPosition(${latestPosition.value});" +
                "window.clipFlowLyrics?.setPlaying(${latestPlaying.value});" +
                "window.clipFlowLyrics?.setSettings(${latestSettings.value.toAmllJson()})",
            null,
        )
    }
    DisposableEffect(webView) {
        webView.addJavascriptInterface(object {
            @JavascriptInterface fun onSeek(position: Double) {
                webView.post { seek.value?.invoke(position.toLong()) }
            }
            @JavascriptInterface fun onReady() {
                webView.post {
                    loaded = true
                    loadError = null
                    pushState()
                }
            }
            @JavascriptInterface fun onError(message: String) {
                webView.post {
                    loaded = false
                    loadError = message.take(160)
                }
            }
        }, "ClipFlowLyrics")
        onDispose { webView.removeJavascriptInterface("ClipFlowLyrics") }
    }
    webView.webChromeClient = object : WebChromeClient() {
        override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
            android.util.Log.w("ClipFlowAMLL", consoleMessage.message())
            return true
        }
    }
    webView.webViewClient = object : WebViewClient() {
        @Deprecated("Required for local asset loading on all supported Android versions")
        override fun shouldOverrideUrlLoading(view: WebView, url: String) = true
        override fun onPageFinished(view: WebView, url: String) {
            view.evaluateJavascript("window.amllReady === true") { result ->
                if (result == "true") {
                    loaded = true
                    loadError = null
                    pushState()
                } else if (loadError == null) {
                    view.evaluateJavascript(
                        "(window.clipFlowInitError || 'AMLL 脚本未初始化').replace(/</g, '')",
                    ) { message -> loadError = message?.trim('"').orEmpty().take(160) }
                }
            }
        }
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) loadError = error.description.toString()
        }
    }
        LaunchedEffect(webView, loadGeneration) {
        loaded = false
        loadError = null
        val settings = withTimeoutOrNull(3_000) { preferences.lyricSettings.first() } ?: LyricSettings.DEFAULT
        latestSettings.value = settings
        withTimeoutOrNull(3_000) {
            while (webView.width <= 0 || webView.height <= 0) {
                kotlinx.coroutines.delay(32)
            }
        }
        if (webView.width > 0 && webView.height > 0) {
            val density = context.resources.displayMetrics.density
            webView.loadUrl("file:///android_asset/amll/index.html?viewportHeight=${webView.height / density}")
        } else {
            loadError = "歌词容器尚未完成布局"
        }
    }
    LaunchedEffect(webView, lines, loaded) {
        if (loaded) webView.evaluateJavascript("window.clipFlowLyrics?.setLines(${JSONObject.quote(lines)})", null)
    }
    LaunchedEffect(webView, positionMs, loaded) {
        if (loaded) webView.evaluateJavascript("window.clipFlowLyrics?.setPosition($positionMs)", null)
    }
    LaunchedEffect(webView, lyricSettings, loaded) {
        if (loaded) webView.evaluateJavascript("window.clipFlowLyrics?.setSettings(${lyricSettings.toAmllJson()})", null)
    }
    LaunchedEffect(webView, playerState?.isPlaying, loaded) {
        if (loaded) webView.evaluateJavascript("window.clipFlowLyrics?.setPlaying(${playerState?.isPlaying ?: true})", null)
    }
    Box(modifier) {
        AndroidView(
            factory = { webView },
            modifier = Modifier.matchParentSize(),
        )
        loadError?.let { error ->
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.weight(1f))
                Text("AMLL 歌词加载失败", color = inactiveColor)
                if (error.isNotBlank()) Text(error, color = inactiveColor, textAlign = TextAlign.Center)
                TextButton(onClick = { loadGeneration++ }) { Text("重试", color = inactiveColor) }
                Spacer(Modifier.weight(1f))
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

internal fun LyricSettings.toAmllJson(): String = JSONObject()
    .put("blur", blur)
    .put("fontSize", fontSizeSp)
    .put("fontWeight", fontWeight)
    .put("spring", spring)
    .put("scale", scale)
    .put("wordFadeWidth", wordFadeWidth.toDouble())
    .toString()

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
