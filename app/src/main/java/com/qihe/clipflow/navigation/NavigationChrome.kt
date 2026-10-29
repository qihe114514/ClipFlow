package com.qihe.clipflow.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.kyant.backdrop.Backdrop
import com.qihe.clipflow.data.preferences.AppPreferences
import com.qihe.clipflow.ui.bilibili.BilibiliAccountAction
import com.qihe.clipflow.ui.music.NeteaseAccountAction
import com.qihe.clipflow.ui.component.LiquidBottomTab
import com.qihe.clipflow.ui.component.LiquidBottomTabs
import com.qihe.clipflow.ui.components.GlassIconButton
import com.qihe.clipflow.ui.components.withAdaptiveTitleShadow
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.theme.ClipFlowMotion

private fun titleFor(route: String?): String = when (route) {
    Screen.Home.route -> "首页"
    Screen.Video.route -> "视频解析"
    Screen.Music.route -> "音乐解析"
    Screen.History.route -> "解析历史"
    Screen.Settings.route -> "设置"
    Screen.LyricSettings.route -> "播放器设置"
    Screen.Personalization.route -> "个性化"
    Screen.About.route -> "关于"
    Screen.OpenSource.route -> "开源与须知"
    else -> "ClipFlow"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClipFlowTopBar(
    currentRoute: String?,
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    // 用 Screen.kt 里的唯一来源，避免两处集合不同步导致「设置页又出现 B 站按钮」。
    val isDetailPage = isSecondaryRoute(currentRoute)
    CenterAlignedTopAppBar(
        navigationIcon = {
            if (isDetailPage) {
                GlassIconButton(
                    icon = ClipFlowIcons.Back,
                    contentDescription = "返回",
                    onClick = navController::popBackStack,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        },
        title = {
            AnimatedContent(
                targetState = currentRoute,
                transitionSpec = {
                    (
                        fadeIn(tween(200, delayMillis = 40)) +
                            slideInVertically(
                                animationSpec = tween(
                                    durationMillis = ClipFlowMotion.StandardMillis,
                                    easing = ClipFlowMotion.EmphasizedEasing,
                                )
                            ) { height -> height / 5 }
                        ).togetherWith(fadeOut(tween(120)))
                },
                label = "topBarTitle",
            ) { route ->
                Text(
                    text = titleFor(route),
                    style = MaterialTheme.typography.titleLarge.withAdaptiveTitleShadow(),
                )
            }
        },
        actions = {
            // 账号入口按页面切换：音乐解析页要的是网易云账号，其余主页面保留
            // 常驻的 B 站登录入口（用户要求它「一直保留」）。
            // 二级页面（设置 / 历史 / 关于等）不显示账号入口：那里没有解析场景，
            // 多一个登录按钮只会干扰「当前在什么页面」的判断。
            if (currentRoute == Screen.Video.route || currentRoute == Screen.Music.route) {
                if (currentRoute == Screen.Music.route) {
                    NeteaseAccountAction()
                } else {
                    BilibiliAccountAction()
                }
                Spacer(Modifier.width(8.dp))
            }
            if (!isDetailPage) {
                GlassIconButton(
                    icon = ClipFlowIcons.History,
                    contentDescription = if (currentRoute == Screen.Music.route) "音乐历史" else "视频历史",
                    onClick = { navController.navigate(Screen.historyRouteFor(currentRoute)) },
                )
                Spacer(Modifier.width(8.dp))
                GlassIconButton(
                    icon = ClipFlowIcons.Settings,
                    contentDescription = "设置",
                    onClick = { navController.navigate(Screen.Settings.route) },
                )
            }
            Spacer(Modifier.width(12.dp))
        },
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
        ),
        modifier = modifier
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets(0, 0, 0, 0))
    )
}

/** 底栏胶囊本身的高度（LiquidBottomTabs 内部固定 64dp）。 */
const val BOTTOM_BAR_CONTENT_HEIGHT_DP = 64

/** 底栏下边距。 */
const val BOTTOM_BAR_BOTTOM_MARGIN_DP = 12

/**
 * 底栏从屏幕底部算起的总占用高度（含系统导航栏）。
 *
 * 迷你播放条、页面底部内边距都要用这个值，而不是自己写死一个数字——
 * 手势导航与三键导航的 inset 差 24dp 以上，写死必然有一边贴住底栏。
 */
@Composable
fun bottomBarOccupiedHeight(): Dp =
    (BOTTOM_BAR_CONTENT_HEIGHT_DP + BOTTOM_BAR_BOTTOM_MARGIN_DP).dp +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

@Composable
fun FloatingBottomBar(
    prefs: AppPreferences,
    backdrop: Backdrop,
    primaryPagerState: PrimaryPagerState,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 是否允许交互。
     *
     * 底栏在所有页面都参与组合（这样预测性返回手势揭开主页面时它跟着一起露出），
     * 二级页只是被不透明的页面盖住。但「视觉被遮挡」不等于「触摸被遮挡」：
     * 二级页底部若是空白区域（如空历史页），点击会穿透到看不见的底栏上，
     * 把用户从二级页踢回主页。所以二级页必须显式关掉交互与无障碍语义。
     */
    interactive: Boolean = true,
) {
    val bottomBarOrder by produceState(initialValue = bottomNavItems.map { it.route }) {
        prefs.bottomBarOrder.collect { value = it }
    }
    val items = orderedBottomNavItems(bottomBarOrder)
    if (items.isEmpty()) return

    LiquidBottomTabs(
        modifier = modifier
            .fillMaxWidth(0.8f)
            .padding(
                bottom = BOTTOM_BAR_BOTTOM_MARGIN_DP.dp +
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            )
            // 二级页里底栏只是被盖住，触摸仍需显式拦掉，
            // 否则页面空白处的点击会穿透到看不见的 tab 上。
            //
            // 必须用 PointerEventPass.Initial：Main pass 是自叶向根派发，
            // 子 tab 的 clickable 会先消费并回调，父节点再 consume 已经晚了。
            .then(
                if (interactive) {
                    Modifier
                } else {
                    Modifier
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial)
                                        .changes
                                        .forEach { it.consume() }
                                }
                            }
                        }
                        .clearAndSetSemantics { }
                }
            ),
        selectedTabIndex = primaryPagerState.selectedPage,
        onTabSelected = { if (interactive) onTabSelected(it) },
        backdrop = backdrop,
        tabsCount = items.size,
    ) {
        items.forEachIndexed { index, item ->
            LiquidBottomTab(
                selected = index == primaryPagerState.selectedPage,
                onClick = { if (interactive) onTabSelected(index) },
            ) {
                com.qihe.clipflow.ui.icons.AnimatedIcon(
                    active = index == primaryPagerState.selectedPage,
                    imageVector = item.selectedIcon,
                    contentDescription = item.label,
                    modifier = Modifier
                        .padding(bottom = 1.dp)
                        .animateTabIcon(index == primaryPagerState.selectedPage),
                )
                Text(
                    text = item.label,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun Modifier.animateTabIcon(selected: Boolean): Modifier {
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (selected) 1.08f else 1f,
        animationSpec = ClipFlowMotion.settleSpring(),
        label = "tabIconScale",
    )
    val alpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (selected) 1f else 0.82f,
        animationSpec = tween(ClipFlowMotion.FastMillis),
        label = "tabIconAlpha",
    )
    return this
        .alpha(alpha)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
}
