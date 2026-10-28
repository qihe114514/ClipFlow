package com.qihe.clipflow.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 结构性回归测试：底栏的**调用点**不许出现任何按路由的视觉门控。
 *
 * 「预测性返回预览期底栏消失」在历史上回归过多次，每次都是有人在 Composable
 * 调用点加了一个「按路由隐藏/淡出」的包装。只测纯函数拦不住这些写法，
 * 所以这里直接扫源码做结构断言。
 *
 * 检查范围覆盖**完整调用表达式**（含 modifier 参数）和包裹它的所有视觉节点，
 * 不只检查固定名字的变量，避免换个名字就绕过。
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
    private fun beforeCall(lines: Int = 30): String {
        val start = hostSource.indexOf("FloatingBottomBar(")
        assertTrue("源码里找不到 FloatingBottomBar( 调用", start >= 0)
        val allLines = hostSource.lines()
        val callLine = hostSource.substring(0, start).count { it == '\n' }
        val from = (callLine - lines).coerceAtLeast(0)
        return allLines.subList(from, callLine + 1).joinToString("\n")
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
    fun wrappingBoxHasNoAlphaGate() {
        val before = beforeCall()
        assertFalse(
            "包裹底栏的 Box/Modifier 上出现了 alpha/graphicsLayer 门控。",
            before.contains("graphicsLayer") ||
                before.contains(".alpha(") ||
                before.contains("alpha ="),
        )
    }

    @Test
    fun compositionConditionIsExactlyTheFullPlayerFlag() {
        val condition = wrappingCondition()
        assertEquals(
            "底栏的组合条件必须严格只由 shouldCompose 构成，" +
                "不允许再拼接任何路由派生变量或布尔条件。",
            "BottomBarPresentation.shouldCompose(showFullPlayer)",
            condition.trim(),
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
        assertFalse(
            "源码里出现了 showBottomBar 变量，容易被误用于控制底栏显示。",
            hostSource.contains("val showBottomBar"),
        )
    }
}
