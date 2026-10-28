package com.qihe.clipflow.navigation

import androidx.compose.ui.graphics.vector.ImageVector
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import android.net.Uri
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController

sealed class Screen(val route: String) {
    data object Home : Screen("home")

    /**
     * 抖音 / 小红书 / B 站合并后的唯一视频解析入口。
     * 粘贴任意平台的链接后由 [com.qihe.clipflow.data.repository.PlatformRegistry]
     * 自动识别平台，因此这里不再按平台分路由。
     */
    data object Video : Screen("video") {
        const val sourceUrlArgument = "sourceUrl"
        val destinationRoute = "$route?$sourceUrlArgument={$sourceUrlArgument}"

        fun withSourceUrl(sourceUrl: String): String {
            return "$route?$sourceUrlArgument=${Uri.encode(sourceUrl)}"
        }
    }

    data object Music : Screen("music") {
        const val sourceUrlArgument = "sourceUrl"
        val destinationRoute = "$route?$sourceUrlArgument={$sourceUrlArgument}"

        fun withSourceUrl(sourceUrl: String): String {
            return "$route?$sourceUrlArgument=${Uri.encode(sourceUrl)}"
        }
    }
    data object History : Screen("history") {
        const val tabArgument = "tab"
        val destinationRoute = "$route?$tabArgument={$tabArgument}"
        fun withTab(tab: String) = "$route?$tabArgument=$tab"
    }

    companion object {
        fun historyRouteFor(sourceRoute: String?): String = History.withTab(
            if (sourceRoute == Music.route) Music.route else Video.route,
        )
    }
    data object Settings : Screen("settings")
    data object LyricSettings : Screen("lyric-settings")
    data object Personalization : Screen("personalization")
    data object About : Screen("about")
    data object OpenSource : Screen("open-source")
}

data class BottomNavItem(
    val label: String,
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

val bottomNavItems = listOf(
    BottomNavItem(
        label = "主页",
        route = Screen.Home.route,
        selectedIcon = ClipFlowIcons.Home,
        unselectedIcon = ClipFlowIcons.Home
    ),
    BottomNavItem(
        label = "视频解析",
        route = Screen.Video.route,
        selectedIcon = ClipFlowIcons.DouyinLine,
        unselectedIcon = ClipFlowIcons.DouyinLine
    ),
    BottomNavItem(
        label = "音乐解析",
        route = Screen.Music.route,
        selectedIcon = ClipFlowIcons.Playlist,
        unselectedIcon = ClipFlowIcons.Playlist
    )
)

val secondaryRoutes = setOf(
    Screen.History.route,
    Screen.Settings.route,
    Screen.LyricSettings.route,
    Screen.Personalization.route,
    Screen.About.route,
    Screen.OpenSource.route,
)

fun isSecondaryRoute(route: String?): Boolean = route in secondaryRoutes

/**
 * 历史记录里保存的平台键（douyin / xiaohongshu / bilibili）在合并入口后
 * 统一落到视频解析页；平台字段本身仍用于展示图标与筛选。
 */
fun historyPlatformRoute(platform: String): String {
    return when (platform) {
        "douyin", "xiaohongshu", "bilibili" -> Screen.Video.route
        "music", "netease" -> Screen.Music.route
        else -> Screen.Home.route
    }
}

fun historyDestinationRoute(platform: String, sourceUrl: String): String {
    return when (historyPlatformRoute(platform)) {
        Screen.Video.route -> Screen.Video.withSourceUrl(sourceUrl)
        Screen.Music.route -> Screen.Music.withSourceUrl(sourceUrl)
        else -> Screen.Home.route
    }
}

fun orderedBottomNavItems(
    order: List<String>,
    registeredItems: List<BottomNavItem> = bottomNavItems,
): List<BottomNavItem> {
    val distinctRegistered = registeredItems.distinctBy { it.route }
    val configured = order.mapNotNull { key ->
        distinctRegistered.find { it.route == key }
    }.distinctBy { it.route }
    val configuredRoutes = configured.map { it.route }.toSet()
    val missing = distinctRegistered.filterNot { it.route in configuredRoutes }
    return (configured + missing).ifEmpty { distinctRegistered }
}

fun primaryPageIndex(route: String?, items: List<BottomNavItem>): Int {
    return items.indexOfFirst { it.route == route }.coerceAtLeast(0)
}

data class PrimaryNavigationOptions(
    val saveState: Boolean,
    val launchSingleTop: Boolean,
    val restoreState: Boolean,
)

fun primaryNavigationOptions(route: String): PrimaryNavigationOptions {
    val hasExplicitSource = route.substringAfter("?", missingDelimiterValue = "").isNotBlank()
    return if (hasExplicitSource) {
        PrimaryNavigationOptions(
            saveState = false,
            launchSingleTop = false,
            restoreState = false,
        )
    } else {
        PrimaryNavigationOptions(
            // Primary page state is held by the pager's SaveableStateHolder.
            // Restoring a saved primary back stack here can resurrect the
            // previous platform destination and leave the top bar stale.
            saveState = false,
            launchSingleTop = true,
            restoreState = false,
        )
    }
}

fun NavHostController.navigateToPrimary(route: String) {
    navigate(route) {
        val options = primaryNavigationOptions(route)
        popUpTo(graph.findStartDestination().id) { saveState = options.saveState }
        launchSingleTop = options.launchSingleTop
        restoreState = options.restoreState
    }
}


/** 系统分享文本可识别的平台。 */
enum class SharedLinkPlatform {
    DOUYIN,
    XIAOHONGSHU,
    BILIBILI,
    NETEASE_MUSIC,
}

/** 纯函数：根据分享文本判断目标平台，便于单测。 */
fun classifySharedLink(text: String?): SharedLinkPlatform? {
    val value = text?.trim().orEmpty()
    if (value.isEmpty()) return null
    return when {
        value.contains("douyin.com") || value.contains("iesdouyin.com") -> SharedLinkPlatform.DOUYIN
        value.contains("xhslink.com") || value.contains("xiaohongshu.com") -> SharedLinkPlatform.XIAOHONGSHU
        value.contains("bilibili.com") || value.contains("b23.tv") -> SharedLinkPlatform.BILIBILI
        value.contains("music.163.com") || value.contains("163cn.tv") -> SharedLinkPlatform.NETEASE_MUSIC
        else -> null
    }
}

/**
 * 把系统分享的文本映射到对应解析页的一次性解析路由；无法识别时返回 null。
 * 音乐链接会连同分享文案一起带过去，由音乐页自己解析出真实 id。
 */
fun sharedTextDestination(text: String?): String? {
    val value = text?.trim().orEmpty()
    return when (classifySharedLink(value)) {
        SharedLinkPlatform.DOUYIN,
        SharedLinkPlatform.XIAOHONGSHU,
        SharedLinkPlatform.BILIBILI -> Screen.Video.withSourceUrl(value)
        SharedLinkPlatform.NETEASE_MUSIC -> Screen.Music.withSourceUrl(value)
        null -> null
    }
}
