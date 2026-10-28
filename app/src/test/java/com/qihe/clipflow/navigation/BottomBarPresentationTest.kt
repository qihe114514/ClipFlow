package com.qihe.clipflow.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 底栏呈现规则的防回归测试。
 *
 * 「预测性返回预览期底栏消失」这个问题在历史上反复回归了多次，
 * 每次都是因为有人给底栏加了「按路由的视觉门控」。这里把约束钉死：
 * 底栏的**组合**必须与路由无关，只有**交互**才按路由关闭。
 *
 * 注意：本文件只覆盖纯函数。调用点的结构约束在
 * [BottomBarSourceGuardTest] 里（那才是历史上真正出问题的位置）。
 */
class BottomBarPresentationTest {

    /** 从唯一来源派生，避免新增主 tab 时这里的断言悄悄失效。 */
    private val primaryRoutes = bottomNavItems.map { it.route }

    @Test
    fun bottomBarComposesOnEveryRoute() {
        // 关键约束：组合与否只看是否全屏播放器，绝不看路由。
        assertTrue(BottomBarPresentation.shouldCompose(showFullPlayer = false))
    }

    @Test
    fun bottomBarHidesOnlyForFullScreenPlayer() {
        assertFalse(BottomBarPresentation.shouldCompose(showFullPlayer = true))
    }

    @Test
    fun interactiveOnlyOnPrimaryRoutes() {
        primaryRoutes.forEach { route ->
            assertTrue("$route 应可交互", BottomBarPresentation.isInteractive(route, primaryRoutes))
        }
    }

    @Test
    fun secondaryRoutesAreNotInteractive() {
        secondaryRoutes.forEach { route ->
            assertFalse("$route 不应可交互", BottomBarPresentation.isInteractive(route, primaryRoutes))
        }
    }

    @Test
    fun personalizationIsTreatedAsSecondary() {
        // 用户在 bug 报告里点名过「个性化」页，这里单独钉一条。
        assertFalse(BottomBarPresentation.isInteractive(Screen.Personalization.route, primaryRoutes))
        assertTrue(isSecondaryRoute(Screen.Personalization.route))
    }

    @Test
    fun nullRouteIsNotInteractive() {
        assertFalse(BottomBarPresentation.isInteractive(null, primaryRoutes))
    }

    @Test
    fun everySecondaryRouteIsExcludedFromPrimary() {
        // 两套路由集合必须互补：二级页绝不能同时出现在 primary 列表里，
        // 否则「底栏可交互」与「页面盖住底栏」会同时成立，点击语义就自相矛盾。
        secondaryRoutes.forEach { route ->
            assertFalse("$route 不应同时属于 primaryRoutes", route in primaryRoutes)
        }
    }
}
