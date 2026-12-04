package com.qihe.clipflow.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.qihe.clipflow.navigation.Screen
import com.qihe.clipflow.ui.component.clipFlowOverscroll
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.theme.NeteaseAccent
import com.qihe.clipflow.ui.theme.DouyinAccent
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import com.qihe.clipflow.navigation.TOP_BAR_CONTENT_START_DP

@Composable
fun HomeScreen(navController: NavHostController) {
    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clipFlowOverscroll(scrollState)
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp)
            .padding(top = TOP_BAR_CONTENT_START_DP.dp + 20.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Text(
            text = "ClipFlow",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "解析并保存视频与音乐",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(32.dp))

        Text(
            text = "开始",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
        )
        GlasmioGroupedList(modifier = Modifier.fillMaxWidth()) {
            GlasmioListRow(
                title = "视频解析",
                subtitle = "抖音、小红书和哔哩哔哩",
                leading = {
                    Icon(
                        imageVector = ClipFlowIcons.DouyinBrand,
                        contentDescription = null,
                        tint = DouyinAccent,
                    )
                },
                onClick = { navController.navigate(Screen.Video.route) },
                showTopSeparator = false,
            )
            GlasmioListRow(
                title = "音乐解析",
                subtitle = "搜索、歌单下载和逐字歌词",
                leading = {
                    Icon(
                        imageVector = ClipFlowIcons.Music,
                        contentDescription = null,
                        tint = NeteaseAccent,
                    )
                },
                onClick = { navController.navigate(Screen.Music.route) },
            )
        }
    }
}
