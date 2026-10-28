package com.qihe.clipflow.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.pager.rememberPagerState
import android.widget.Toast
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kyant.backdrop.backdrops.layerBackdrop as contentLayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop as rememberContentLayerBackdrop
import com.qihe.clipflow.data.preferences.AppPreferences
import com.qihe.clipflow.ui.components.PrivacyConsentDialog
import com.qihe.clipflow.util.IncomingShare
import com.qihe.clipflow.ui.components.DownloadPill
import com.qihe.clipflow.ClipFlowApp
import com.qihe.clipflow.ui.components.DownloadPillState
import com.qihe.clipflow.ui.component.LocalLiquidBackdrop
import com.qihe.clipflow.ui.component.liquid.ProgressiveTopBarBlur
import com.qihe.clipflow.ui.component.liquid.TOP_BAR_BLUR_HEIGHT_DP
import com.qihe.clipflow.ui.component.liquid.PROGRESSIVE_TOPBAR_CONTENT_START_DP
import com.qihe.clipflow.ui.history.HistoryScreen
import com.qihe.clipflow.ui.settings.SettingsScreen
import com.qihe.clipflow.ui.personalization.PersonalizationScreen
import com.qihe.clipflow.ui.about.AboutScreen
import com.qihe.clipflow.ui.about.OpenSourceScreen
import com.qihe.clipflow.ui.component.ContrastPreset
import com.qihe.clipflow.ui.component.GlassStyle
import com.qihe.clipflow.ui.component.GlassTarget
import com.qihe.clipflow.ui.component.IntensityPreset
import com.qihe.clipflow.ui.component.LocalGlassStyle
import com.qihe.clipflow.ui.component.blurExtraFor
import com.qihe.clipflow.ui.component.glassEffectsFor
import com.qihe.clipflow.ui.component.wallpaperContrastScale
import com.qihe.clipflow.ui.component.SecondaryPageEasing
import com.qihe.clipflow.data.music.player.MusicPlayerHolder
import com.qihe.clipflow.ui.music.lyric.DevicePerformanceDetector
import com.qihe.clipflow.ui.music.lyric.LyricRenderMode
import com.qihe.clipflow.ui.music.lyric.resolveLyricRenderMode
import com.qihe.clipflow.ui.music.player.MiniPlayerBar
import com.qihe.clipflow.ui.music.player.MusicPlayerScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** 迷你播放条与底栏之间的间隙：贴在一起会被读成同一条控件。 */
private const val MINI_PLAYER_GAP_DP = 10

/** 播放器展开/收起动画时长；迷你条的淡出必须与之一致。 */
private const val PLAYER_EXPAND_MILLIS = 360


@Composable
fun ClipFlowNavHost() {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val navController = rememberNavController()

    // 系统分享进来的链接：直接跳到对应平台并自动解析。
    val sharedText by IncomingShare.sharedText.collectAsState()
    LaunchedEffect(sharedText) {
        val text = sharedText ?: return@LaunchedEffect
        val target = sharedTextDestination(text)
        if (target != null) {
            navController.navigateToPrimary(target)
        } else {
            Toast.makeText(context, "未识别到支持的抖音 / 小红书 / B 站 / 网易云链接", Toast.LENGTH_SHORT).show()
        }
        IncomingShare.consume()
    }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val currentRoute = currentDestination?.route?.substringBefore("?")
    val currentRouteState = rememberUpdatedState(currentRoute)
    // ========== 隐私政策同意检查 ==========
    // null = still reading DataStore. Do not show the consent sheet until the
    // stored value is known, otherwise agreed users see it flash on cold start.
    val privacyAgreedState by produceState<Boolean?>(initialValue = null) {
        prefs.privacyAgreed.collect { value = it }
    }
    val privacyAgreed = privacyAgreedState == true

    LaunchedEffect(privacyAgreedState) {
        if (privacyAgreedState == true) {
            (context.applicationContext as ClipFlowApp).initUmengIfNeeded()
        }
    }

    if (privacyAgreedState == false) {
        val scope = rememberCoroutineScope()
        PrivacyConsentDialog(
            onAgree = {
                scope.launch {
                    prefs.setPrivacyAgreed(true)
                }
            },
            onDisagree = {
                (context as? android.app.Activity)?.finishAffinity()
            }
        )
    }


    val defaultPage by produceState(initialValue = "home") {
        value = prefs.defaultPage.first()
    }

    val bottomBarOrder by produceState(initialValue = bottomNavItems.map { it.route }) {
        prefs.bottomBarOrder.collect { value = it }
    }

    val wallpaperUri by produceState(initialValue = "") {
        prefs.wallpaperUri.collect { value = it }
    }
    val wallpaperOpacityKey by produceState(initialValue = "medium") {
        prefs.wallpaperOpacityPreset.collect { value = it }
    }

    val primaryItems = remember(bottomBarOrder) {
        orderedBottomNavItems(bottomBarOrder)
    }
    val primaryRoutes = remember(primaryItems) { primaryItems.map { it.route } }

    // ========== 底栏显隐 ==========
    // 底栏只在主页面显示，二级页不显示（产品设计）。
    //
    // 这里的 showBottomBar 只用于「迷你播放条要不要给底栏让位」。
    // 底栏本身被放进了 MainPager 所在的内容层（见下方），
    // 这样预测性返回手势揭开主页面时会连底栏一起被揭开，不需要任何手势检测：
    // NavController 在预览期只 prepareForTransition、不真正出栈，
    // 按路由判断或监听 visibleEntries 都拿不到预览信号
    // （AOSP 的 NavHost 源码里明确注释了 previous entry 不会出现在 visibleEntries）。
    val showBottomBar = currentRoute in primaryRoutes
    val showTopBar = currentRoute != null
    val showTopBarBlur = showTopBar && currentRoute != Screen.History.route
    val pagerState = rememberPagerState(
        initialPage = primaryPageIndex(currentRoute ?: defaultPage, primaryItems),
        pageCount = { primaryItems.size },
    )
    val primaryPagerState = rememberPrimaryPagerState(pagerState)
    val pagerStateHolder = rememberSaveableStateHolder()
    val currentSourceUrl = when (currentRoute) {
        Screen.Video.route -> navBackStackEntry?.arguments?.getString(Screen.Video.sourceUrlArgument)
        else -> null
    }
    val currentMusicSource = when (currentRoute) {
        Screen.Music.route -> navBackStackEntry?.arguments?.getString(Screen.Music.sourceUrlArgument)
        else -> null
    }
    // 同一链接从历史页再点一次时，路由字符串与参数都没变，
    // LaunchedEffect(sourceUrl) 不会重新触发。带上导航条目 id 作为附加 key，
    // 每次带参数的导航都会产生新条目，从而真正重新解析。
    val currentSourceToken = navBackStackEntry?.id ?: ""

    // ========== 全屏播放器（覆盖在导航之上，底栏与顶栏随之隐藏） ==========
    val musicPlayer = remember { MusicPlayerHolder.get(context) }
    val playerState by musicPlayer.state.collectAsState()
    var showFullPlayer by rememberSaveable { mutableStateOf(false) }

    // 歌词渲染档位：设置里可选 auto/amll/plain，auto 时按 CPU 档位决定。
    val lyricRenderModeKey by produceState(initialValue = "auto") {
        prefs.lyricRenderMode.collect { value = it }
    }
    val resolvedLyricMode = remember(lyricRenderModeKey) {
        resolveLyricRenderMode(
            LyricRenderMode.fromKey(lyricRenderModeKey),
            DevicePerformanceDetector.detect(),
        )
    }

    // 迷你条 → 全屏播放器的共享元素过渡。
    //
    // 两端各自插值，避免出现「放大后消失」或「先出现再放大」的跳变：
    // 迷你条一侧的封面边放大边淡出，全屏一侧的封面从小尺寸淡入并放大到位。
    val expandProgress by animateFloatAsState(
        targetValue = if (showFullPlayer) 1f else 0f,
        animationSpec = tween(PLAYER_EXPAND_MILLIS, easing = SecondaryPageEasing),
        label = "playerExpand",
    )
    val miniCoverScale = 1f + expandProgress * 1.8f
    val miniCoverAlpha = (1f - expandProgress).coerceIn(0f, 1f)


    LaunchedEffect(currentRoute, primaryRoutes) {
        val targetPage = primaryRoutes.indexOf(currentRoute)
        if (targetPage >= 0 && pagerState.settledPage != targetPage) {
            primaryPagerState.animateToPage(targetPage)
        }
    }

    LaunchedEffect(primaryPagerState, pagerState.currentPage) {
        primaryPagerState.syncPage()
    }

    LaunchedEffect(pagerState, primaryRoutes) {
        snapshotFlow { pagerState.settledPage }
            .drop(1)
            .distinctUntilChanged()
            .collectLatest { page ->
                val route = primaryRoutes.getOrNull(page)
                val routeNow = currentRouteState.value
                if (route != null && routeNow != null && routeNow in primaryRoutes && routeNow != route) {
                    navController.navigateToPrimary(route)
                }
            }
    }

    val sceneBackdrop = rememberContentLayerBackdrop { drawContent() }

    // ========== 玻璃效果档位（个性化设置 → 全局 CompositionLocal） ==========
    val glassCardPresetKey by produceState(initialValue = IntensityPreset.MEDIUM.key) {
        prefs.glassCardPreset.collect { value = it }
    }
    val glassCardBlurPresetKey by produceState(initialValue = IntensityPreset.MEDIUM.key) {
        prefs.glassCardBlurPreset.collect { value = it }
    }
    val glassButtonPresetKey by produceState(initialValue = IntensityPreset.MEDIUM.key) {
        prefs.glassButtonPreset.collect { value = it }
    }
    val glassButtonBlurPresetKey by produceState(initialValue = IntensityPreset.LOW.key) {
        prefs.glassButtonBlurPreset.collect { value = it }
    }
    val wallpaperContrastPresetKey by produceState(initialValue = ContrastPreset.DEFAULT.key) {
        prefs.wallpaperContrastPreset.collect { value = it }
    }
    val glassStyle = GlassStyle(
        card = glassEffectsFor(IntensityPreset.fromKey(glassCardPresetKey), GlassTarget.CARD)
            .copy(extraBlur = blurExtraFor(IntensityPreset.fromKey(glassCardBlurPresetKey))),
        button = glassEffectsFor(IntensityPreset.fromKey(glassButtonPresetKey), GlassTarget.BUTTON)
            .copy(extraBlur = blurExtraFor(IntensityPreset.fromKey(glassButtonBlurPresetKey))),
        contrast = wallpaperContrastScale(ContrastPreset.fromKey(wallpaperContrastPresetKey)),
    )

    CompositionLocalProvider(LocalGlassStyle provides glassStyle) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .contentLayerBackdrop(sceneBackdrop)
            ) {
                BackgroundWallpaperLayer {
                    Box(modifier = Modifier.fillMaxSize()) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {}
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    MainPager(
                        navController = navController,
                        pages = primaryItems,
                        pagerState = pagerState,
                        stateHolder = pagerStateHolder,
                        currentRoute = currentRoute,
                        sourceUrl = currentSourceUrl,
                        musicSource = currentMusicSource,
                        sourceToken = currentSourceToken,
                        interactive = currentRoute in primaryRoutes,
                    )

                    // ========== 悬浮底栏 ==========
                    // 必须放在 NavHost **之前**（即 z 序更低）：
                    //  1. 主页面在 NavHost 里是透明占位，底栏照样可见；
                    //  2. 二级页是基本不透明的整页内容，静止态能完全盖住底栏；
                    //  3. 预测性返回手势揭开主页面时，底栏跟着内容一起被揭开。
                    //
                    // 所以这里**不按路由隐藏**，也不加 alpha/动画门控：
                    // 预览期 NavController 只 prepareForTransition、不真正出栈，
                    // currentRoute 仍是二级页（AOSP 源码里明确注释了 previous entry
                    // 不会出现在 visibleEntries）。任何按路由做的视觉门控——隐藏、
                    // 淡出、透明度——都会在预览期把底栏一起抹掉，让被揭开的主界面
                    // 缺一块。只有「始终组合、交给页面遮挡」这个结构解在预览期才成立。
                    //
                    // 已知取舍：二级页进场动画（300ms 淡入 + 右移 1/3）期间，页面
                    // 尚未完全覆盖屏幕，底栏会随主页面一起透出，直到动画结束。这与
                    // iOS 的 push 过渡一致——下层界面在推入过程中本来就可见，底栏
                    // 又属于主页面；相比之下「预览期缺底栏」才是真正的缺陷。
                    if (BottomBarPresentation.shouldCompose(showFullPlayer)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                        ) {
                            FloatingBottomBar(
                                prefs = prefs,
                                backdrop = sceneBackdrop,
                                primaryPagerState = primaryPagerState,
                                onTabSelected = { index ->
                                    val route = primaryItems.getOrNull(index)?.route
                                    if (route != null) {
                                        if (currentRoute == route) {
                                            primaryPagerState.animateToPage(index)
                                        } else {
                                            // Route is the single source of truth; the pager
                                            // follows it through the currentRoute effect.
                                            navController.navigateToPrimary(route)
                                        }
                                    }
                                },
                                modifier = Modifier.align(Alignment.BottomCenter),
                                // 二级页里底栏只是被盖住，触摸与无障碍语义必须显式关掉，
                                // 否则页面空白处的点击会穿透到看不见的 tab 上。
                                interactive = BottomBarPresentation.isInteractive(
                                    currentRoute,
                                    primaryRoutes,
                                ),
                            )
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = primaryRoutes.firstOrNull { it == defaultPage }
                            ?: primaryRoutes.first(),
                        modifier = Modifier.fillMaxSize(),
                    enterTransition = {
                            val to = targetState.destination.route?.substringBefore("?")
                            if (to in primaryRoutes) {
                                EnterTransition.None
                            } else {
                                // 必须从屏幕外整幅滑入：若只滑 1/3 或配合淡入，
                                // 起点时页面尚未覆盖左侧区域，底下的主页面连同底栏
                                // 会一起露出来，看起来像「底栏闪一下」。
                                slideInHorizontally(tween(300, easing = SecondaryPageEasing)) { it } +
                                    fadeIn(tween(160, easing = SecondaryPageEasing))
                        }
                    },
                    exitTransition = {
                        val from = initialState.destination.route?.substringBefore("?")
                        if (from in primaryRoutes) {
                            ExitTransition.None
                        } else {
                            fadeOut(tween(220, easing = SecondaryPageEasing)) +
                                slideOutHorizontally(tween(220, easing = SecondaryPageEasing)) { -it / 6 } +
                                scaleOut(tween(220, easing = SecondaryPageEasing), targetScale = 0.985f)
                        }
                    },
                    popEnterTransition = {
                        val to = targetState.destination.route?.substringBefore("?")
                        if (to in primaryRoutes) {
                            EnterTransition.None
                        } else {
                            fadeIn(tween(300, easing = SecondaryPageEasing)) +
                                slideInHorizontally(tween(300, easing = SecondaryPageEasing)) { -it / 6 } +
                                scaleIn(tween(300, easing = SecondaryPageEasing), initialScale = 0.98f)
                        }
                    },
                    popExitTransition = {
                        val from = initialState.destination.route?.substringBefore("?")
                        if (from in primaryRoutes) {
                            ExitTransition.None
                        } else {
                            // 返回时**不淡出**、只整幅右移：二级页要一路遮住下面，
                            // 直到完全移出屏幕为止。否则中途变半透明，被揭开的
                            // 主界面会隔着它显得脏，预览手势的观感也会打折。
                            slideOutHorizontally(tween(300, easing = SecondaryPageEasing)) { it } +
                                scaleOut(tween(300, easing = SecondaryPageEasing), targetScale = 0.985f)
                        }
                    }
                    ) {
                        composable(Screen.Home.route) {
                            Spacer(Modifier.fillMaxSize())
                        }
                        composable(
                            route = Screen.Video.destinationRoute,
                            arguments = listOf(
                                navArgument(Screen.Video.sourceUrlArgument) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                }
                            )
                        ) { Spacer(Modifier.fillMaxSize()) }
                        composable(
                            route = Screen.Music.destinationRoute,
                            arguments = listOf(
                                navArgument(Screen.Music.sourceUrlArgument) {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                }
                            )
                        ) { Spacer(Modifier.fillMaxSize()) }
                        composable(Screen.History.route) {
                            SecondaryPageBackground(wallpaperUri, wallpaperOpacityKey) { HistoryScreen(navController) }
                        }
                        composable(Screen.Settings.route) {
                            SecondaryPageBackground(wallpaperUri, wallpaperOpacityKey) { SettingsScreen(navController) }
                        }
                        composable(Screen.Personalization.route) {
                            SecondaryPageBackground(wallpaperUri, wallpaperOpacityKey) { PersonalizationScreen(navController) }
                        }
                        composable(Screen.About.route) {
                            SecondaryPageBackground(wallpaperUri, wallpaperOpacityKey) { AboutScreen(navController) }
                        }
                        composable(Screen.OpenSource.route) {
                            SecondaryPageBackground(wallpaperUri, wallpaperOpacityKey) { OpenSourceScreen() }
                        }
                    }
                }
            }

            // 全局下载药丸（跨页面持久）
            val pillVisible by DownloadPillState.visible.collectAsState()
            val pillProgress by DownloadPillState.progress.collectAsState()
            val pillSpeed by DownloadPillState.speedText.collectAsState()
            CompositionLocalProvider(LocalLiquidBackdrop provides sceneBackdrop) {
                DownloadPill(
                    progress = pillProgress,
                    speedText = pillSpeed,
                    visible = pillVisible,
                    onClick = {
                        // 合并入口后所有视频下载都归到视频解析页。
                        navController.navigateToPrimary(Screen.Video.route)
                        DownloadPillState.performClick()
                    },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(top = 8.dp)
                )
            }
        }
            }
        }

        if (showTopBarBlur && !showFullPlayer) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TOP_BAR_BLUR_HEIGHT_DP.dp)
                    .align(Alignment.TopCenter)
            ) {
                ProgressiveTopBarBlur(
                    backdrop = sceneBackdrop,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }

        if (showTopBar && !showFullPlayer) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PROGRESSIVE_TOPBAR_CONTENT_START_DP.dp)
                    .align(Alignment.TopCenter)
            ) {
                CompositionLocalProvider(LocalLiquidBackdrop provides sceneBackdrop) {
                    ClipFlowTopBar(
                        currentRoute = currentRoute,
                        navController = navController,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
            }
        }

        // ========== 全局迷你播放条 ==========
        // 放在导航层而不是音乐页里：切到视频/历史页时播放器仍在放，
        // 用户需要随时能暂停或回到播放器。
        //
        // 抬高量必须用底栏的真实占用高度（含系统导航栏 inset）再加间隙，
        // 否则手势导航与三键导航会有一边把卡片压在底栏上。
        val bottomBarHeight = bottomBarOccupiedHeight()
        AnimatedVisibility(
            visible = playerState.hasTrack && !showFullPlayer,
            enter = fadeIn(tween(220)),
            // 退出时长要和展开动画（360ms）一致：否则封面放大到一半，
            // 整条迷你卡就被移除了，看起来像闪一下。
            exit = fadeOut(tween(PLAYER_EXPAND_MILLIS)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(
                    bottom = if (showBottomBar) {
                        bottomBarHeight + MINI_PLAYER_GAP_DP.dp
                    } else {
                        20.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    }
                ),
        ) {
            // 迷你条在 BackgroundWallpaperLayer 之外，必须显式提供场景 backdrop，
            // 否则 LocalLiquidBackdrop 为空，drawBackdrop 采样不到任何内容，
            // 卡片就只剩一层半透明色、没有模糊与折射。
            CompositionLocalProvider(LocalLiquidBackdrop provides sceneBackdrop) {
                MiniPlayerBar(
                    state = playerState,
                    onExpand = { showFullPlayer = true },
                    onTogglePlay = musicPlayer::togglePlayPause,
                    coverScale = miniCoverScale,
                    coverAlpha = miniCoverAlpha,
                )
            }
        }

        // ========== 全屏播放器（Apple Music 风格） ==========
        // 系统返回键先收起播放器，而不是退出应用。
        BackHandler(enabled = showFullPlayer) { showFullPlayer = false }
        // 不再用整屏上滑：展开动画本身已经是「卡片铺满屏幕」，
        // 再叠一个位移会让模糊背景和目标位置错位。
        AnimatedVisibility(
            visible = showFullPlayer && playerState.hasTrack,
            enter = fadeIn(tween(180, easing = SecondaryPageEasing)),
            exit = fadeOut(tween(200, easing = SecondaryPageEasing)),
        ) {
            MusicPlayerScreen(
                player = musicPlayer,
                state = playerState,
                lyricMode = resolvedLyricMode,
                onBack = { showFullPlayer = false },
                revealProgress = expandProgress,
            )
        }
        }
    }
}

@Composable
private fun SecondaryPageBackground(
    wallpaperUri: String,
    opacityPresetKey: String,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        WallpaperArtwork(
            wallpaperUri = wallpaperUri,
            opacityPreset = IntensityPreset.fromKey(opacityPresetKey),
            modifier = Modifier.fillMaxSize(),
        )
        content()
    }
}
