package com.qihe.clipflow.ui.music.lyric

import android.annotation.SuppressLint
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import com.qihe.clipflow.data.music.lyric.LyricDocument
import com.qihe.clipflow.data.music.player.PlayerUiState
import com.qihe.clipflow.data.preferences.AppPreferences
import com.qihe.clipflow.data.preferences.LyricSettings
import com.qihe.clipflow.data.preferences.PlayerBackgroundMode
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
    isPlaying: Boolean = playerState?.isPlaying ?: true,
    lyricsVisible: Boolean = true,
    coverUrl: String? = null,
    backgroundMode: PlayerBackgroundMode = PlayerBackgroundMode.COVER_BLUR,
    modifier: Modifier = Modifier,
    inactiveColor: Color = Color.White.copy(alpha = 0.55f),
    onSeekToLine: ((Long) -> Unit)? = null,
    onBackgroundError: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val seek = rememberUpdatedState(onSeekToLine)
    val backgroundFailure = rememberUpdatedState(onBackgroundError)
    val lines = remember(lyric) { lyric.toAmllJson() }
    val latestLines = rememberUpdatedState(lines)
    val latestPosition = rememberUpdatedState(positionMs)
    val latestPlaying = rememberUpdatedState(isPlaying)
    val latestVisible = rememberUpdatedState(lyricsVisible)
    var backgroundAlbum by remember { mutableStateOf("") }
    val latestBackground = rememberUpdatedState(backgroundMode)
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
    fun evaluate(script: String) {
        if (loaded) webView.evaluateJavascript(script, null)
    }
    fun pushBackground() {
        evaluate("window.clipFlowLyrics?.setBackground(${backgroundJson(latestBackground.value, backgroundAlbum)})")
    }
    fun pushState() {
        if (!loaded) return
        webView.evaluateJavascript(
            "window.clipFlowLyrics?.setLines(${JSONObject.quote(latestLines.value)});" +
                "window.clipFlowLyrics?.setPosition(${latestPosition.value});" +
                "window.clipFlowLyrics?.setPlaying(${latestPlaying.value});" +
                "window.clipFlowLyrics?.setSettings(${latestSettings.value.toAmllJson()});" +
                "window.clipFlowLyrics?.setBackground(${backgroundJson(latestBackground.value, backgroundAlbum)});" +
                "window.clipFlowLyrics?.setLyricsVisible(${latestVisible.value})",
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
            @JavascriptInterface fun onBackgroundError(message: String) {
                android.util.Log.w("ClipFlowAMLL", "Background: $message")
                webView.post { backgroundFailure.value?.invoke() }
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
            while (webView.width <= 0 || webView.height <= 0) kotlinx.coroutines.delay(32)
        }
        if (webView.width > 0 && webView.height > 0) {
            val density = context.resources.displayMetrics.density
            webView.loadUrl("file:///android_asset/amll/index.html?viewportHeight=${webView.height / density}")
        } else {
            loadError = "歌词容器尚未完成布局"
        }
    }
    LaunchedEffect(webView, lines, loaded) {
        evaluate("window.clipFlowLyrics?.setLines(${JSONObject.quote(lines)})")
    }
    LaunchedEffect(webView, loaded, isPlaying, lyric, playerState?.current?.stableKey) {
        if (!loaded) return@LaunchedEffect
        var anchorPosition = latestPosition.value
        var anchorTime = android.os.SystemClock.elapsedRealtime()
        while (true) {
            val now = android.os.SystemClock.elapsedRealtime()
            val actual = latestPosition.value
            val estimated = if (latestPlaying.value) anchorPosition + now - anchorTime else actual
            if (!latestPlaying.value || kotlin.math.abs(actual - estimated) > 500L) {
                anchorPosition = actual
                anchorTime = now
            }
            val position = if (latestPlaying.value) anchorPosition + now - anchorTime else actual
            evaluate("window.clipFlowLyrics?.setPosition($position, true)")
            kotlinx.coroutines.delay(500)
        }
    }
    LaunchedEffect(webView, lyricSettings, loaded) {
        evaluate("window.clipFlowLyrics?.setSettings(${lyricSettings.toAmllJson()})")
    }
    LaunchedEffect(webView, isPlaying, loaded) {
        evaluate("window.clipFlowLyrics?.setPlaying($isPlaying)")
    }
    LaunchedEffect(webView, lyricsVisible, loaded) {
        evaluate("window.clipFlowLyrics?.setLyricsVisible($lyricsVisible)")
    }
    LaunchedEffect(webView, backgroundMode, coverUrl) {
        backgroundAlbum = ""
        if (backgroundMode == PlayerBackgroundMode.FLUID && !coverUrl.isNullOrBlank()) {
            backgroundAlbum = loadPublicCoverDataUrl(coverUrl).orEmpty()
            if (backgroundAlbum.isEmpty()) backgroundFailure.value?.invoke()
        }
        pushBackground()
    }
    LaunchedEffect(webView, backgroundAlbum, loaded) { pushBackground() }
    Box(modifier) {
        AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize().then(
                if (lyricsVisible) Modifier else Modifier.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        }
                    }
                },
            ),
        )
        if (lyricsVisible && lyric.isEmpty) {
            Text("暂无歌词", Modifier.align(Alignment.Center), style = MaterialTheme.typography.bodyMedium, color = inactiveColor)
        }
        if (lyricsVisible) {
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
    }
    DisposableEffect(webView) {
        onDispose {
            webView.evaluateJavascript("window.clipFlowLyrics?.dispose()", null)
            webView.removeJavascriptInterface("ClipFlowLyrics")
            webView.stopLoading()
            webView.destroy()
        }
    }
}

internal fun backgroundJson(mode: PlayerBackgroundMode, coverUrl: String): String = JSONObject()
    .put("mode", if (mode == PlayerBackgroundMode.FLUID) "fluid" else "cover_blur")
    .put("album", coverUrl)
    .toString()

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
