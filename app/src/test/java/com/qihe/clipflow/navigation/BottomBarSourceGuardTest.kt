package com.qihe.clipflow.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 结构性回归测试：底栏的**调用点**不许出现任何按路由的视觉门控。
 *
 * 「预测性返回预览期底栏消失」这个问题在历史上回归过 5 次，每次都是有人在
 * Composable 调用点加了一个「按路由隐藏/淡出」的包装，例如：
 * ```
 * if (currentRoute in primaryRoutes) { FloatingBottomBar(...) }
 * if (showBottomBar) { FloatingBottomBar(...) }            // 复用同名布尔变量
 * Box(Modifier.graphicsLayer { alpha = ... }) { FloatingBottomBar(...) }
 * FloatingBottomBar(modifier = Modifier.alpha(0f))         // 写在参数里
 * AnimatedVisibility(visible = ...) { FloatingBottomBar(...) }
 * ```
 * 纯函数测试拦不住这些写法，所以这里直接扫源码做结构断言。
 *
 * 检查范围覆盖**整个调用表达式**（从 `FloatingBottomBar(` 到配对括号），
 * 这样写在 `modifier = ...` 参数里的门控也会被抓住。
 */
class BottomBarSourceGuardTest {

    private val hostSource: String by lazy {
        val file = sequenceOf(
            File("src/main/java/com/qihe/clipflow/navigation/ClipFlowNavHost.kt"),
            File("app/src/main/java/com/qihe/clipflow/navigation/ClipFlowNavHost.kt"),
        ).firstOrNull { it.exists() }
        requireNotNull(file) { "找不到 ClipFlowNavHost.kt，测试无法定位源码" }
        file.readText()
    }

    /** 取出 `FloatingBottomBar(...)` 完整调用表达式（按括号配对）。 */
    private fun callExpression(): String {
        val start = hostSource.indexOf("FloatingBottomBar(")
        assertTrue("源码里找不到 FloatingBottomBar( 调用", start >= 0)
        var depth = 0
        var index = start + "FloatingBottomBar".length
        while (index < hostSource.length) {
            when (hostSource[index]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return hostSource.substring(start, index + 1)
                }
            }
            index++
        }
        error("FloatingBottomBar( 的括号不配对")
    }

    /** 调用点之前的一段（用于检查包裹它的 if / Box / AnimatedVisibility）。 */
    private fun beforeCall(lines: Int = 14): String {
        val start = hostSource.indexOf("FloatingBottomBar(")
        assertTrue("源码里找不到 FloatingBottomBar( 调用", start >= 0)
        val allLines = hostSource.lines()
        val callLine = hostSource.substring(0, start).count { it == '\n' }
        val from = (callLine - lines).coerceAtLeast(0)
        return allLines.subList(from, callLine + 1).joinToString("\n")
    }

    @Test
    fun bottomBarIsNotWrappedInRouteConditional() {
        val before = beforeCall()
        assertFalse(
            "底栏调用点出现了按路由的条件（currentRoute in primaryRoutes），" +
                "这会让预测性返回预览期的主界面缺底栏。",
            before.contains("currentRoute in primaryRoutes"),
        )
        // 历史上最容易踩的坑：复用现成的布尔变量。现在该变量已改名为
        // miniBarNeedsBottomBarSpace（只用于间距），这里顺带钉住旧名字不许回来。
        assertFalse(
            "底栏调用点出现了 showBottomBar 这类按路由的布尔变量包裹。",
            before.contains("if (showBottomBar"),
        )
    }

    @Test
    fun bottomBarCallHasNoAlphaGate() {
        val expression = callExpression()
        assertFalse(
            "底栏调用（含 modifier 参数）里出现了 alpha 门控：它在预览期会把底栏抹掉。",
            expression.contains("graphicsLayer") ||
                expression.contains(".alpha(") ||
                expression.contains("alpha ="),
        )
    }

    @Test
    fun bottomBarIsNotWrappedInAnimatedVisibility() {
        val before = beforeCall()
        assertFalse(
            "底栏外层出现了 AnimatedVisibility：它在预览期会把底栏淡出。",
            before.contains("AnimatedVisibility"),
        )
    }

    @Test
    fun bottomBarCompositionIsGuardedOnlyByFullPlayerFlag() {
        // 取「包裹底栏的那个 if」的条件表达式，要求它只由 shouldCompose 构成。
        val condition = wrappingCondition()
        assertTrue(
            "底栏的组合条件必须只由 BottomBarPresentation.shouldCompose 决定，" +
                "实际是：$condition。任何额外的路由条件都会让预览期缺底栏。",
            condition.contains("BottomBarPresentation.shouldCompose"),
        )
        assertFalse(
            "底栏的组合条件里混进了路由判断：$condition",
            condition.contains("primaryRoutes") ||
                condition.contains("miniBarNeedsBottomBarSpace") ||
                condition.contains("currentRoute") ||
                condition.contains("showBottomBar"),
        )
    }

    /** 找到紧邻底栏的那层 `if (...)` 的条件文本。 */
    private fun wrappingCondition(): String {
        val before = beforeCall()
        val marker = "if ("
        val start = before.lastIndexOf(marker)
        assertTrue("底栏外没有 if 包裹，请确认结构未变", start >= 0)
        val end = before.indexOf(") {", start)
        assertTrue("无法解析 if 条件", end > start)
        return before.substring(start + marker.length, end)
    }

    @Test
    fun miniBarSpacingFlagIsNotNamedLikeVisibility() {
        // 只用于间距的变量不能叫 showBottomBar：那个名字会诱导下一个人
        // 直接拿它去控制底栏显隐，正是历史上反复回归的原因。
        assertFalse(
            "源码里出现了 showBottomBar 变量，容易被误用于控制底栏显示。",
            hostSource.contains("val showBottomBar"),
        )
    }
}
