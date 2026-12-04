package com.qihe.clipflow.ui.personalization

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qihe.clipflow.data.preferences.AppPreferences
import com.qihe.clipflow.ui.components.AppSwitch
import com.qihe.clipflow.ui.components.ClipFlowSectionHeader
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import com.qihe.clipflow.ui.component.clipFlowOverscroll
import com.qihe.clipflow.navigation.TOP_BAR_CONTENT_START_DP
import com.qihe.clipflow.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class PersonalizationUiState(
    val themeMode: String = ThemeMode.SYSTEM.key,
    val dynamicColor: Boolean = true,
)

class PersonalizationViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = AppPreferences(application)
    private val _uiState = MutableStateFlow(PersonalizationUiState())
    val uiState: StateFlow<PersonalizationUiState> = _uiState

    init {
        viewModelScope.launch {
            launch {
                preferences.themeMode.collect {
                    _uiState.value = _uiState.value.copy(themeMode = it)
                }
            }
            launch {
                preferences.dynamicColor.collect {
                    _uiState.value = _uiState.value.copy(dynamicColor = it)
                }
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        _uiState.value = _uiState.value.copy(themeMode = mode.key)
        viewModelScope.launch { preferences.setThemeMode(mode.key) }
    }

    fun setDynamicColor(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(dynamicColor = enabled)
        viewModelScope.launch { preferences.setDynamicColor(enabled) }
    }

    fun reset() {
        _uiState.value = PersonalizationUiState()
        viewModelScope.launch {
            preferences.setThemeMode(ThemeMode.SYSTEM.key)
            preferences.setDynamicColor(true)
        }
    }
}

@Composable
fun PersonalizationScreen(viewModel: PersonalizationViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsState()
    var showResetConfirmation by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clipFlowOverscroll(scrollState)
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp)
            .padding(
                top = TOP_BAR_CONTENT_START_DP.dp,
                bottom = 32.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "外观",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "调整 ClipFlow 的明暗模式和系统配色。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ClipFlowSectionHeader("外观模式")
            GlasmioGroupedList {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    GlasmioListRow(
                        title = mode.label,
                        onClick = { viewModel.setThemeMode(mode) },
                        trailing = {
                            RadioButton(
                                selected = uiState.themeMode == mode.key,
                                onClick = { viewModel.setThemeMode(mode) },
                            )
                        },
                        showTopSeparator = index > 0,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ClipFlowSectionHeader("颜色")
            GlasmioGroupedList {
                GlasmioListRow(
                    title = "动态配色",
                    subtitle = "使用系统主题色显示按钮和强调内容",
                    leading = null,
                    onClick = { viewModel.setDynamicColor(!uiState.dynamicColor) },
                    trailing = {
                        AppSwitch(
                            checked = uiState.dynamicColor,
                            onCheckedChange = viewModel::setDynamicColor,
                        )
                    },
                    showTopSeparator = false,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "更改会立即应用",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { showResetConfirmation = true }) {
                Text("恢复默认")
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showResetConfirmation) {
        AlertDialog(
            onDismissRequest = { showResetConfirmation = false },
            title = { Text("恢复默认外观？") },
            text = { Text("将改为跟随系统，并开启动态配色。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.reset()
                        showResetConfirmation = false
                    },
                ) {
                    Text("恢复默认")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmation = false }) {
                    Text("取消")
                }
            },
        )
    }
}
