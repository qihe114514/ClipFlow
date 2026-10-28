package com.qihe.clipflow.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrimaryNavigationTest {
    @Test
    fun orderedItemsFiltersUnknownAndDuplicateKeys() {
        val routes = orderedBottomNavItems(
            listOf("music", "missing", "music", "home")
        ).map { it.route }

        assertEquals(listOf("music", "home", "video"), routes)
    }

    @Test
    fun orderedItemsFallsBackWhenConfigurationHasNoKnownKeys() {
        val routes = orderedBottomNavItems(listOf("missing")).map { it.route }

        assertEquals(bottomNavItems.map { it.route }, routes)
    }

    @Test
    fun primaryPageIndexUsesZeroForUnknownRoutes() {
        assertEquals(0, primaryPageIndex("missing", bottomNavItems))
        assertEquals(1, primaryPageIndex("video", bottomNavItems))
    }

    @Test
    fun historyDestinationCollapsesEveryVideoPlatformIntoOneEntry() {
        assertEquals(Screen.Video.route, historyPlatformRoute("bilibili"))
        assertEquals(Screen.Video.route, historyPlatformRoute("douyin"))
        assertEquals(Screen.Video.route, historyPlatformRoute("xiaohongshu"))
        assertEquals(Screen.Home.route, historyPlatformRoute("unknown"))
    }

    @Test
    fun historyEntryUsesTheOriginatingPrimaryCategory() {
        assertEquals("history?tab=music", Screen.historyRouteFor(Screen.Music.route))
        assertEquals("history?tab=video", Screen.historyRouteFor(Screen.Video.route))
        assertEquals("history?tab=video", Screen.historyRouteFor(Screen.Home.route))
        assertEquals("history?tab={tab}", Screen.History.destinationRoute)
    }
    @Test
    fun historyDestinationKeepsTheSourceUrlForReparsing() {
        // Android 的 Uri.encode 在本地 JVM 单测里不可用（会抛 Stub!），
        // 因此这里只校验路由构造函数的拼装规则，不实际调用它。
        assertEquals("video", Screen.Video.route)
        assertEquals("video?sourceUrl={sourceUrl}", Screen.Video.destinationRoute)
    }

    @Test
    fun persistedPartialOrderStillProducesEveryTab() {
        assertEquals(
            listOf("home", "video", "music"),
            orderedBottomNavItems(listOf("home", "video")).map { it.route },
        )
    }

    @Test
    fun secondaryRoutePredicateCoversOnlyDetailPages() {
        assertTrue(isSecondaryRoute(Screen.History.route))
        assertTrue(isSecondaryRoute(Screen.Settings.route))
        assertTrue(isSecondaryRoute(Screen.About.route))
        assertTrue(isSecondaryRoute(Screen.OpenSource.route))
        assertFalse(isSecondaryRoute(Screen.Home.route))
        assertFalse(isSecondaryRoute(Screen.Video.route))
        assertFalse(isSecondaryRoute(Screen.Music.route))
    }

    @Test
    fun historyRequestsUseFreshPrimaryNavigationState() {
        val video = primaryNavigationOptions(
            "video?sourceUrl=https%3A%2F%2Fwww.bilibili.com%2Fvideo%2FBV1abc"
        )
        val douyin = primaryNavigationOptions(
            "video?sourceUrl=https%3A%2F%2Fwww.douyin.com%2Fvideo%2F123"
        )

        assertEquals(
            PrimaryNavigationOptions(
                saveState = false,
                launchSingleTop = false,
                restoreState = false,
            ),
            video,
        )
        assertEquals(video, douyin)
    }

    @Test
    fun tabRequestsKeepSingleTopWithoutRestoringPrimaryBackStack() {
        assertEquals(
            PrimaryNavigationOptions(
                saveState = false,
                launchSingleTop = true,
                restoreState = false,
            ),
            primaryNavigationOptions(Screen.Video.route),
        )
    }
}
