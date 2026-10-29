package com.qihe.clipflow.navigation

/**
 * 底栏的呈现规则。
 *
 * 这些纯函数只是把「底栏为什么这样显示」的判断从 Composable 里提出来，
 * 便于单测钉住——同一个问题（预览期底栏缺失）在历史上反复回归了多次，
 * 每次都是因为有人给底栏加了「按路由的视觉门控」。
 */
object BottomBarPresentation {

    /**
     * 底栏是否参与组合（即是否绘制）。
     *
     * **恒为 true**（除非在全屏播放器上）。这是刻意设计，不是遗漏：
     *
     * 预测性返回手势的预览阶段，NavController 只调用 prepareForTransition，
     * 不会真正出栈，`currentRoute` 仍然是二级页。因此任何按路由做的视觉门控
     * ——`if (route in primaryRoutes)`、`alpha = 0f`、`AnimatedVisibility`——
     * 都会在预览期把底栏一起抹掉，让被手势揭开的主界面缺一块。
     *
     * 正确做法是让底栏始终组合，把「二级页看不见它」交给不透明的二级页去遮挡。
     * 如需修改本函数，请先确认不会破坏这个约束。
     */
    fun shouldCompose(showFullPlayer: Boolean, expansionProgress: Float = if (showFullPlayer) 1f else 0f): Boolean =
        expansionProgress < 0.999f

    /**
     * 底栏是否响应触摸与无障碍。
     *
     * 和 [shouldCompose] 分开：二级页里底栏只应「看得见但点不到」。
     * 视觉遮挡不等于触摸遮挡，空页面底部的点击会穿透到看不见的 tab 上，
     * 把用户从二级页踢回主页。
     */
    fun isInteractive(route: String?, primaryRoutes: List<String>): Boolean =
        route in primaryRoutes
}
