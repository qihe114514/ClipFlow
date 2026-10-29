package com.qihe.clipflow.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.CubicBezierEasing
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
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop as contentLayerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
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
import com.qihe.clipflow.ui.settings.LyricSettingsScreen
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
import com.qihe.clipflow.data.music.player.MusicPlayerHolder
import com.qihe.clipflow.ui.music.player.MiniPlayerBar
import com.qihe.clipflow.ui.music.player.PlayerExpansionGlass
import com.qihe.clipflow.ui.music.player.playerContainerBounds
import com.qihe.clipflow.ui.music.player.playerArtworkBounds
import com.qihe.clipflow.ui.music.player.SharedPlayerCover
import com.qihe.clipflow.ui.music.player.playerCornerRadius
import com.qihe.clipflow.ui.music.player.MusicPlayerScreen
import com.qihe.clipflow.ui.music.player.PlayerRevealShape
import com.qihe.clipflow.ui.music.player.PlayerGestureTarget
import com.qihe.clipflow.ui.music.player.playerArtworkBounds
import com.qihe.clipflow.ui.music.player.shouldExpandPlayer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.overscroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil.compose.AsyncImage
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import kotlin.math.roundToInt

/** 迷你播放条与底栏之间的间隙：贴在一起会被读成同一条控件。 */
private const val MINI_PLAYER_GAP_DP = 10

/** 播放器展开/收起动画时长；同一进度驱动共享几何。 */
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
    // 底栏本身被放进了 MainPager 所在的内容层（见下方），靠二级页遮挡来"隐藏"，
    // 这样预测性返回手势揭开主页面时会连底栏一起被揭开，不需要任何手势检测：
    // NavController 在预览期只 prepareForTransition、不真正出栈，
    // 按路由判断或监听 visibleEntries 都拿不到预览信号
    // （AOSP 的 NavHost 源码里明确注释了 previous entry 不会出现在 visibleEntries）。
    //
    // 下面这个值**只用于迷你播放条的让位间距**，不能拿去控制底栏显示。
    // 取名刻意避开 showBottomBar 这种容易被误用的形式。
    val miniBarNeedsBottomBarSpace = currentRoute in primaryRoutes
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
    val hasTrack by remember(musicPlayer) {
        musicPlayer.state.map { it.hasTrack }.distinctUntilChanged()
    }.collectAsState(initial = false)
    var showFullPlayer by rememberSaveable { mutableStateOf(false) }
    var playerTransitionActive by rememberSaveable { mutableStateOf(false) }
    var playerGestureDirection by remember { mutableIntStateOf(0) }
    var lyricsVisible by rememberSaveable { mutableStateOf(false) }
    val currentCoverUrl by remember(musicPlayer) {
        musicPlayer.state.map { it.current?.coverUrl }.distinctUntilChanged()
    }.collectAsState(initial = null)
    val expansion = rememberSaveable(
        saver = androidx.compose.runtime.saveable.Saver(
            save = { it.value },
            restore = { androidx.compose.animation.core.Animatable(it) },
        ),
    ) { androidx.compose.animation.core.Animatable(if (showFullPlayer) 1f else 0f) }
    val expandProgress = expansion.value
    val chromeAlpha = (1f - (expandProgress / 0.82f)).coerceIn(0f, 1f)
    LaunchedEffect(expansion.isRunning, expandProgress) {
        if (expansion.isRunning) {
            playerTransitionActive = expandProgress > 0f
        }
    }
    val playerScope = rememberCoroutineScope()
    var miniPlayerBounds by remember { mutableStateOf<Rect?>(null) }
    var miniCoverBounds by remember { mutableStateOf<Rect?>(null) }
    var miniPlayButtonBounds by remember { mutableStateOf<Rect?>(null) }
    var fullCoverBounds by remember { mutableStateOf<Rect?>(null) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val sharedCoverVisible = (showFullPlayer || playerTransitionActive) &&
        !lyricsVisible && expandProgress < 0.999f &&
        miniCoverBounds?.let { it.width > 0f && it.height > 0f } == true &&
        fullCoverBounds?.let { it.width > 0f && it.height > 0f } == true

    fun settlePlayer(expanded: Boolean, velocityY: Float = 0f) {
        if (expanded) playerTransitionActive = true
        else lyricsVisible = false
        playerGestureDirection = 0
        playerScope.launch {
            if (expanded) showFullPlayer = true
            expansion.animateTo(
                targetValue = if (expanded) 1f else 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = 300f,
                ),
                initialVelocity = if (viewportSize.height > 0) -velocityY / viewportSize.height else 0f,
            )
            if (!expanded) {
                showFullPlayer = false
                playerTransitionActive = false
            }
        }
    }

    fun movePlayer(deltaY: Float) {
        if (playerGestureDirection == 0 && deltaY != 0f) {
            playerGestureDirection = if (deltaY < 0f) 1 else -1
        }
        if (deltaY < 0f) playerTransitionActive = true
        val height = viewportSize.height.toFloat()
        if (height > 0f) {
            playerScope.launch { expansion.snapTo((expansion.value - deltaY / height).coerceIn(0f, 1f)) }
        }
    }

    // ExpansionLayer interpolates actual measured bounds for both cover and backdrop.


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

    val sceneBackdrop = rememberLayerBackdrop { drawContent() }

    // 悬浮控件（底栏、下载药丸）必须采样一个**不包含自己**的图层。
    //
    // `layerBackdrop` 在绘制子树时把内容录进 GraphicsLayer；若正在录制的子树里
    // 有节点又绘制同一个图层去取「背后」，就构成 RenderNode 自引用，hwui 的
    // prepareTreeImpl 会无限自我递归，把 RenderThread 的 8MB 栈打穿
    // （首帧 SIGSEGV/SEGV_ACCERR，栈里是数百层重复的 prepareTreeImpl）。
    // v4.5.3 把悬浮底栏移进 sceneBackdrop 的子树后正是踩了这个坑。
    //
    // 所以把「主页面内容」单独录一层 pageBackdrop（只含 MainPager，不含任何
    // 悬浮控件）。底栏与药丸采样 combined(壁纸层, pageBackdrop)，那恰好就是
    // 它们在视觉上覆盖的东西，且永远画不到自己。
    val pageBackdrop = rememberLayerBackdrop { drawContent() }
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
        Box(modifier = Modifier.fillMaxSize().onGloballyPositioned { viewportSize = it.size }) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .contentLayerBackdrop(sceneBackdrop)
            ) {
                BackgroundWallpaperLayer {
                    Box(modifier = Modifier.fillMaxSize()) {
                // 悬浮控件（底栏、药丸）采样「壁纸层 + 主页面层」的组合，
                // 两者都不包含这些控件本身，因此不会形成 RenderNode 自引用。
                // 不能用 sceneBackdrop：它录制的是整棵内容树（含悬浮控件），
                // 控件再采样它就是录制过程中画自己 —— 首帧栈溢出的那个 bug。
                val wallpaperLayer = LocalLiquidBackdrop.current ?: emptyBackdrop()
                val floatingBackdrop = rememberCombinedBackdrop(wallpaperLayer, pageBackdrop)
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
                    // 主页面单独录一层：这一层的子树里没有任何悬浮控件，
                    // 所以底栏/药丸采样它时不会画到自己（见 pageBackdrop 注释）。
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .layerBackdrop(pageBackdrop)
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
                    }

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
                    // 已知取舍：二级页进场采用整幅滑入且全程不透明；在页面尚未
                    // 覆盖左侧区域的阶段，主页面与底栏仍会露出，直到滑入完成。
                    // 这与 iOS 的 push 过渡一致——下层界面在推入过程中本来就可见，
                    // 底栏又属于主页面；相比之下「预览期缺底栏」才是真正的缺陷。
                    if (BottomBarPresentation.shouldCompose(showFullPlayer, expandProgress)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                        ) {
                            FloatingBottomBar(
                                prefs = prefs,
                                backdrop = floatingBackdrop,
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
                                ) && expandProgress == 0f,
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
                                // 只做整幅位移，**不能配 fadeIn**：淡入意味着页面在过渡
                                // 前半段是半透明的，底下的主页面连同底栏会隔着它透出来。
                                // 整幅滑入 + 全程不透明，才能让二级页从第一帧就完全遮住下面。
                                slideInHorizontally(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 300f)) { it }
                        }
                    },
                    exitTransition = {
                        val from = initialState.destination.route?.substringBefore("?")
                        if (from in primaryRoutes) {
                            ExitTransition.None
                        } else {
                            // 二级→二级同样只做整幅位移：旧二级页在推入新页面时
                            // 也必须全程不透明，否则淡出/缩放会露出下面的主页面与底栏。
                            slideOutHorizontally(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 600f)) { -it }
                        }
                    },
                    popEnterTransition = {
                        val to = targetState.destination.route?.substringBefore("?")
                        if (to in primaryRoutes) {
                            EnterTransition.None
                        } else {
                            slideInHorizontally(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 300f)) { -it }
                        }
                    },
                    popExitTransition = {
                        val from = initialState.destination.route?.substringBefore("?")
                        if (from in primaryRoutes) {
                            ExitTransition.None
                        } else {
                            // 返回时**不淡出、不缩放**，只整幅右移：二级页要一路遮住下面，
                            // 直到完全移出屏幕为止。淡出或缩放都会在中途露出被揭开的主界面，
                            // 预测性返回手势的预览观感也会打折。
                            slideOutHorizontally(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 600f)) { it }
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
                        composable(
                            route = Screen.History.destinationRoute,
                            arguments = listOf(navArgument(Screen.History.tabArgument) {
                                type = NavType.StringType
                                defaultValue = Screen.Video.route
                            }),
                        ) { entry ->
                            val tab = if (entry.arguments?.getString(Screen.History.tabArgument) == Screen.Music.route) {
                                com.qihe.clipflow.ui.history.HistoryTab.MUSIC
                            } else {
                                com.qihe.clipflow.ui.history.HistoryTab.VIDEO
                            }
                            SecondaryPageBackground(wallpaperUri, wallpaperOpacityKey) {
                                HistoryScreen(navController, initialTab = tab)
                            }
                        }
                        composable(Screen.Settings.route) {
                            SecondaryPageBackground(wallpaperUri, wallpaperOpacityKey) { SettingsScreen(navController) }
                        }
                        composable(Screen.LyricSettings.route) {
                            SecondaryPageBackground(wallpaperUri, wallpaperOpacityKey) { LyricSettingsScreen() }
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
            CompositionLocalProvider(LocalLiquidBackdrop provides floatingBackdrop) {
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

        if (showTopBarBlur && expandProgress < 0.999f) {
            Box(
                modifier = Modifier
                    .graphicsLayer { alpha = chromeAlpha }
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

        if (showTopBar && expandProgress < 0.999f) {
            Box(
                modifier = Modifier
                    .graphicsLayer { alpha = chromeAlpha }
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

        // ========== 全屏播放器 ==========
        // 页面始终以完整尺寸排版；只有圆角窗口移动，子内容不做非等比缩放。
        BackHandler(enabled = showFullPlayer || playerTransitionActive) {
            if (lyricsVisible) lyricsVisible = false else settlePlayer(false)
        }
        if ((showFullPlayer || playerTransitionActive) && hasTrack) {
            val fullMask = Modifier.graphicsLayer {
                val mini = miniPlayerBounds
                clip = mini != null && expandProgress < 0.999f
                if (clip) {
                    val container = playerContainerBounds(
                        mini!!,
                        Rect(0f, 0f, size.width, size.height),
                        expandProgress,
                    )
                    shape = PlayerRevealShape(
                        bounds = container,
                        cornerRadius = playerCornerRadius(20.dp, expandProgress),
                    )
                    translationX = container.left
                    translationY = container.top
                } else {
                    translationX = 0f
                    translationY = 0f
                }
            }
            MusicPlayerScreen(
                player = musicPlayer,
                onBack = { settlePlayer(false) },
                onCoverBounds = { fullCoverBounds = it },
                expansionProgress = { expandProgress },
                lyricsVisible = lyricsVisible,
                onLyricsVisibilityChange = { lyricsVisible = it },
                sharedCoverVisible = sharedCoverVisible,
                modifier = fullMask,
            )
        }

        // 迷你条必须位于展开页之上，第一帧不能被新出现的背景覆盖。
        val bottomBarHeight = bottomBarOccupiedHeight()
        val miniPlayerBottomPadding by animateDpAsState(
            targetValue = if (miniBarNeedsBottomBarSpace) {
                bottomBarHeight + MINI_PLAYER_GAP_DP.dp
            } else {
                20.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            },
            animationSpec = tween(360, easing = CubicBezierEasing(0f, 0f, 0.2f, 1f)),
            label = "miniPlayerBottomPadding",
        )
        AnimatedVisibility(
            visible = hasTrack && expandProgress == 0f,
            enter = EnterTransition.None,
            exit = fadeOut(tween(PLAYER_EXPAND_MILLIS)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = miniPlayerBottomPadding),
        ) {
            CompositionLocalProvider(LocalLiquidBackdrop provides sceneBackdrop) {
                MiniPlayerBar(
                    player = musicPlayer,
                    onExpand = { settlePlayer(true) },
                    onTogglePlay = musicPlayer::togglePlayPause,
                    onCoverBounds = { miniCoverBounds = it },
                    onPlayButtonBounds = { miniPlayButtonBounds = it },
                    revealProgress = expandProgress,
                    sharedCoverVisible = sharedCoverVisible,
                    modifier = Modifier.onGloballyPositioned { miniPlayerBounds = it.boundsInRoot() },
                )
            }
        }
        val mini = miniPlayerBounds
        if (mini != null && expandProgress > 0f && expandProgress < 0.999f) {
            val container = playerContainerBounds(
                mini,
                Rect(0f, 0f, viewportSize.width.toFloat(), viewportSize.height.toFloat()),
                expandProgress,
            )
            CompositionLocalProvider(LocalLiquidBackdrop provides sceneBackdrop) {
                PlayerExpansionGlass(
                    bounds = container,
                    corner = playerCornerRadius(20.dp, expandProgress),
                    backdrop = sceneBackdrop,
                    glassStyle = glassStyle,
                    coverUrl = currentCoverUrl,
                    progress = expandProgress,
                )
            }
        }
        val miniCover = miniCoverBounds
        val fullCover = fullCoverBounds
        if (sharedCoverVisible && miniCover != null && fullCover != null) {
            SharedPlayerCover(
                coverUrl = currentCoverUrl,
                start = miniCover,
                end = fullCover,
                progress = expandProgress,
            )
        }
        if (hasTrack) {
            val mini = miniPlayerBounds
            val miniCover = miniCoverBounds
            val cover = fullCoverBounds
            val gestureBounds = if (showFullPlayer && !lyricsVisible && miniCover != null && cover != null) {
                playerArtworkBounds(miniCover, cover, expandProgress)
            } else {
                mini
            }
            if (gestureBounds != null) {
                PlayerGestureTarget(
                    bounds = gestureBounds,
                    onDrag = ::movePlayer,
                    onTap = { position ->
                        if (!showFullPlayer && miniPlayButtonBounds?.contains(position) == true) {
                            musicPlayer.togglePlayPause()
                        } else if (!showFullPlayer) {
                            settlePlayer(true)
                        }
                    },
                    onDragEnd = { velocityY ->
                        settlePlayer(
                            shouldExpandPlayer(expandProgress, velocityY, showFullPlayer),
                            velocityY,
                        )
                    },
                )
            }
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
