package com.qihe.clipflow.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qihe.clipflow.data.preferences.AppPreferences
import com.qihe.clipflow.data.preferences.LyricSettings
import com.qihe.clipflow.data.preferences.PlayerBackgroundMode
import com.qihe.clipflow.ui.component.clipFlowOverscroll
import com.qihe.clipflow.ui.component.LiquidToggle
import com.qihe.clipflow.ui.component.liquid.PROGRESSIVE_TOPBAR_CONTENT_START_DP
import com.qihe.clipflow.ui.components.GlassCard
import com.qihe.clipflow.ui.components.DialogSecondaryButton
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LyricSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = AppPreferences(application)
    val settings = preferences.lyricSettings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        LyricSettings.DEFAULT,
    )

    val background = preferences.playerBackground.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        PlayerBackgroundMode.COVER_BLUR,
    )

    fun updateBackground(mode: PlayerBackgroundMode) {
        viewModelScope.launch { preferences.setPlayerBackground(mode) }
    }

    fun update(settings: LyricSettings) {
        viewModelScope.launch { preferences.setLyricSettings(settings) }
    }

    fun reset() = update(LyricSettings.DEFAULT)
}

@Composable
fun LyricSettingsScreen(viewModel: LyricSettingsViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsState()
    val background by viewModel.background.collectAsState()
    val pageScrollState = rememberScrollState()
    Column(
        Modifier
            .fillMaxSize()
            .clipFlowOverscroll(pageScrollState)
            .verticalScroll(pageScrollState)
            .padding(horizontal = 20.dp)
            .padding(top = PROGRESSIVE_TOPBAR_CONTENT_START_DP.dp, bottom = 100.dp),
    ) {
        SectionHeader("播放器背景")
        GlassCard(Modifier.fillMaxWidth()) {
            LyricToggle(
                "AMLL 流体动画",
                if (background == PlayerBackgroundMode.FLUID) "使用官方 AMLL 动态背景" else "当前使用封面模糊背景",
                background == PlayerBackgroundMode.FLUID,
            ) {
                viewModel.updateBackground(if (it) PlayerBackgroundMode.FLUID else PlayerBackgroundMode.COVER_BLUR)
            }
        }
        Spacer(Modifier.height(16.dp))
        SectionHeader("歌词外观")
        GlassCard(Modifier.fillMaxWidth()) {
            Text("AMLL 逐字歌词", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "设置会自动保存，并立即应用到正在播放的歌词。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LyricSlider("字号", "${settings.fontSizeSp} sp", settings.fontSizeSp.toFloat(), 20f..48f) {
                viewModel.update(settings.copy(fontSizeSp = it.toInt()))
            }
            LyricSlider("字重", settings.fontWeight.toString(), settings.fontWeight.toFloat(), 400f..900f) {
                viewModel.update(settings.copy(fontWeight = (it / 100).toInt() * 100))
            }
            LyricToggle("歌词模糊", "为非当前歌词行保留 AMLL 的景深模糊", settings.blur) {
                viewModel.update(settings.copy(blur = it))
            }
            LyricToggle("歌词行缩放", "轻微缩小非当前歌词行", settings.scale) {
                viewModel.update(settings.copy(scale = it))
            }
        }
        Spacer(Modifier.height(16.dp))
        SectionHeader("歌词动效")
        GlassCard(Modifier.fillMaxWidth()) {
            LyricToggle("弹簧动画", "使用 AMLL 的物理弹簧跟随播放行", settings.spring) {
                viewModel.update(settings.copy(spring = it))
            }
            LyricSlider(
                "逐字渐变宽度",
                "%.1f × 字号".format(settings.wordFadeWidth),
                settings.wordFadeWidth,
                0.1f..1f,
            ) {
                viewModel.update(settings.copy(wordFadeWidth = it))
            }
        }
        Spacer(Modifier.height(16.dp))
        DialogSecondaryButton("恢复默认播放器设置", {
            viewModel.reset()
            viewModel.updateBackground(PlayerBackgroundMode.COVER_BLUR)
        }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun LyricToggle(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LiquidToggle(checked, onChange)
    }
}

@Composable
private fun LyricSlider(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value, onChange, valueRange = range)
    }
}
