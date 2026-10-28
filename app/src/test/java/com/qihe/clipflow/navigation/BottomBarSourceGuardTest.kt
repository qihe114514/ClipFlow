package com.qihe.clipflow.navigation

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 结构性回归测试：底栏的**调用点**不许加视觉门控。
 *
 * 「预测性返回预览期底栏消失」这个问题在历史上回归过 5 次，每次都是有人
 * 在 Composable 调用点加了一个「按路由隐藏/淡出」的包装：
 * ```
 * if (currentRoute in primaryRoutes) { FloatingBottomBar(...) }
 * Box(Modifier.graphicsLayer { alpha = ... }) { FloatingBottomBar(...) }
 * AnimatedVisibility(visible = ...) { FloatingBottomBar(...) }
 * ```
 * 只测纯函数拦不住这些写法——它们都能让纯函数测试全绿。所以这里直接扫源码，
 * 对调用点做结构断言。
 *
 * 这类测试的代价是绑定了源码形状，但换来的是一道真正的防线：
 * 谁想再给底栏加按路由的视觉门控，会先在这里失败。
 */
class BottomBarSourceGuardTest {

    private val hostSource: String by lazy {
        // 单测的工作目录是模块根（app/），源码在 src/main/java 下。
        val file = sequenceOf(
            File("src/main/java/com/qihe/clipflow/navigation/ClipFlowNavHost.kt"),
            File("app/src/main/java/com/qihe/clipflow/navigation/ClipFlowNavHost.kt"),
        ).firstOrNull { it.exists() }
        requireNotNull(file) { "找不到 ClipFlowNavHost.kt，测试无法定位源码" }
        file.readText()
    }

    /** 取底栏调用点前后的一段窗口，用于检查包裹它的修饰符/条件。 */
    private fun surroundWindow(lines: Int = 14): String {
        val index = hostSource.indexOf("FloatingBottomBar(")
        assertTrue("源码里找不到 FloatingBottomBar( 调用", index >= 0)
        val allLines = hostSource.lines()
        val callLine = hostSource.substring(0, index).count { it == '\n' }
        val from = (callLine - lines).coerceAtLeast(0)
        val to = (callLine + lines).coerceAtMost(allLines.lastIndex)
        return allLines.subList(from, to + 1).joinToString("\n")
    }

    @Test
    fun bottomBarIsNotWrappedInRouteConditional() {
        val window = surroundWindow()
        assertTrue(
            "底栏调用点出现了按路由的条件包裹（currentRoute in primaryRoutes），" +
                "这会让预测性返回预览期的主界面缺底栏。见 ClipFlowNavHost.kt 的底栏段落。",
            !window.contains("currentRoute in primaryRoutes") ||
                // interactive 参数本身允许按路由取值，这不影响视觉。
                window.substringBefore("FloatingBottomBar(").contains("currentRoute in primaryRoutes").not(),
        )
    }

    @Test
    fun bottomBarIsNotWrappedInAnimatedVisibility() {
        val before = surroundWindow().substringBefore("FloatingBottomBar(")
        assertTrue(
            "底栏外层出现了 AnimatedVisibility：它在预览期会把底栏淡出。",
            !before.contains("AnimatedVisibility"),
        )
    }

    @Test
    fun bottomBarHasNoAlphaGate() {
        // 只检查底栏自身的包裹层，不误伤页面里其它合理的 alpha 动画。
        val before = surroundWindow().substringBefore("FloatingBottomBar(")
        assertTrue(
            "底栏外层出现了 alpha 门控（graphicsLayer/alpha）：它在预览期会把底栏抹掉。",
            !before.contains("graphicsLayer") && !before.contains(".alpha("),
        )
    }

    @Test
    fun bottomBarCompositionIsGuardedOnlyByFullPlayerFlag() {
        val before = surroundWindow().substringBefore("FloatingBottomBar(")
        assertTrue(
            "底栏的组合条件应只由全屏播放器控制（shouldCompose）；" +
                "若改成别的条件，请先确认预测性返回预览期仍然显示底栏。",
            before.contains("BottomBarPresentation.shouldCompose"),
        )
    }
}
