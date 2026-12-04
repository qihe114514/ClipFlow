package com.qihe.clipflow.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.qihe.clipflow.data.preferences.AppPreferences
import com.qihe.clipflow.ui.bilibili.BilibiliAccountAction
import com.qihe.clipflow.ui.components.IconActionButton
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.music.NeteaseAccountAction

private fun titleFor(route: String?): String = when (route) {
    Screen.Home.route -> "ClipFlow"
    Screen.Video.route -> "视频解析"
    Screen.Music.route -> "音乐解析"
    Screen.History.route -> "解析历史"
    Screen.Settings.route -> "设置"
    Screen.LyricSettings.route -> "播放器设置"
    Screen.Personalization.route -> "外观"
    Screen.About.route -> "关于"
    Screen.OpenSource.route -> "开源与须知"
    else -> "ClipFlow"
}

const val TOP_BAR_CONTENT_START_DP = 96

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClipFlowTopBar(
    currentRoute: String?,
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    val isDetailPage = isSecondaryRoute(currentRoute)
    CenterAlignedTopAppBar(
        navigationIcon = {
            if (isDetailPage) {
                IconActionButton(
                    icon = ClipFlowIcons.Back,
                    contentDescription = "返回",
                    onClick = navController::popBackStack,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        },
        title = { Text(titleFor(currentRoute), style = MaterialTheme.typography.titleLarge) },
        actions = {
            if (currentRoute == Screen.Video.route || currentRoute == Screen.Music.route) {
                if (currentRoute == Screen.Music.route) NeteaseAccountAction() else BilibiliAccountAction()
                Box(Modifier.width(8.dp))
            }
            if (!isDetailPage) {
                IconActionButton(
                    icon = ClipFlowIcons.History,
                    contentDescription = if (currentRoute == Screen.Music.route) "音乐历史" else "视频历史",
                    onClick = { navController.navigate(Screen.historyRouteFor(currentRoute)) },
                )
                IconActionButton(
                    icon = ClipFlowIcons.Settings,
                    contentDescription = "设置",
                    onClick = { navController.navigate(Screen.Settings.route) },
                )
                Box(Modifier.width(8.dp))
            }
        },
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.background,
        ),
        modifier = modifier.statusBarsPadding(),
    )
}

const val BOTTOM_BAR_CONTENT_HEIGHT_DP = 80

@Composable
fun bottomBarOccupiedHeight(): Dp =
    BOTTOM_BAR_CONTENT_HEIGHT_DP.dp +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

@Composable
fun BottomNavigationBar(
    prefs: AppPreferences,
    primaryPagerState: PrimaryPagerState,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
) {
    val bottomBarOrder by produceState(initialValue = bottomNavItems.map { it.route }) {
        prefs.bottomBarOrder.collect { value = it }
    }
    val items = orderedBottomNavItems(bottomBarOrder)
    if (items.isEmpty()) return

    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        NavigationBar(
            modifier = Modifier.fillMaxWidth(),
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            windowInsets = NavigationBarDefaults.windowInsets,
        ) {
            items.forEachIndexed { index, item ->
                val icon = when (item.route) {
                    Screen.Video.route -> ClipFlowIcons.Video
                    Screen.Music.route -> ClipFlowIcons.Playlist
                    else -> ClipFlowIcons.Home
                }
                NavigationBarItem(
                    selected = primaryPagerState.selectedPage == index,
                    onClick = { if (interactive) onTabSelected(index) },
                    enabled = interactive,
                    icon = { Icon(icon, contentDescription = null) },
                    label = { Text(item.label) },
                    alwaysShowLabel = true,
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                    ),
                )
            }
        }
    }
}
