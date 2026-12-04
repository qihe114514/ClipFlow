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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.qihe.clipflow.data.preferences.AppPreferences
import com.qihe.clipflow.ui.components.PrivacyConsentDialog
import com.qihe.clipflow.util.IncomingShare
import com.qihe.clipflow.ui.components.DownloadPill
import com.qihe.clipflow.ClipFlowApp
import com.qihe.clipflow.ui.components.DownloadPillState
import com.qihe.clipflow.ui.history.HistoryScreen
import com.qihe.clipflow.ui.settings.SettingsScreen
import com.qihe.clipflow.ui.settings.LyricSettingsScreen
import com.qihe.clipflow.ui.personalization.PersonalizationScreen
import com.qihe.clipflow.ui.about.AboutScreen
import com.qihe.clipflow.ui.about.OpenSourceScreen
import com.qihe.clipflow.data.music.player.MusicPlayerHolder
import com.qihe.clipflow.ui.music.player.MiniPlayerBar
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import coil.compose.AsyncImage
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

    Box(modifier = Modifier.fillMaxSize().onGloballyPositioned { viewportSize = it.size }) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {},
        ) { innerPadding ->
            Box(Modifier.fillMaxSize().padding(innerPadding)) {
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

                if (BottomBarPresentation.shouldCompose(showFullPlayer, expandProgress)) {
                    BottomNavigationBar(
                        prefs = prefs,
                        primaryPagerState = primaryPagerState,
                        onTabSelected = { index ->
                            val route = primaryItems.getOrNull(index)?.route
                            if (route != null) {
                                if (currentRoute == route) primaryPagerState.animateToPage(index)
                                else navController.navigateToPrimary(route)
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter),
                        interactive = BottomBarPresentation.isInteractive(currentRoute, primaryRoutes) && expandProgress == 0f,
                    )
                }

                NavHost(
                    navController = navController,
                    startDestination = primaryRoutes.firstOrNull { it == defaultPage } ?: primaryRoutes.first(),
                    modifier = Modifier.fillMaxSize(),
                    enterTransition = {
                        val to = targetState.destination.route?.substringBefore("?")
                        if (to in primaryRoutes) EnterTransition.None
                        else slideInHorizontally(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 300f)) { it }
                    },
                    exitTransition = {
                        val from = initialState.destination.route?.substringBefore("?")
                        if (from in primaryRoutes) ExitTransition.None
                        else slideOutHorizontally(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 600f)) { -it }
                    },
                    popEnterTransition = {
                        val to = targetState.destination.route?.substringBefore("?")
                        if (to in primaryRoutes) EnterTransition.None
                        else slideInHorizontally(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 300f)) { -it }
                    },
                    popExitTransition = {
                        val from = initialState.destination.route?.substringBefore("?")
                        if (from in primaryRoutes) ExitTransition.None
                        else slideOutHorizontally(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 600f)) { it }
                    },
                ) {
                    composable(Screen.Home.route) { Spacer(Modifier.fillMaxSize()) }
                    composable(
                        route = Screen.Video.destinationRoute,
                        arguments = listOf(navArgument(Screen.Video.sourceUrlArgument) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }),
                    ) { Spacer(Modifier.fillMaxSize()) }
                    composable(
                        route = Screen.Music.destinationRoute,
                        arguments = listOf(navArgument(Screen.Music.sourceUrlArgument) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }),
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
                        SecondaryPageBackground { HistoryScreen(navController, initialTab = tab) }
                    }
                    composable(Screen.Settings.route) {
                        SecondaryPageBackground { SettingsScreen(navController) }
                    }
                    composable(Screen.LyricSettings.route) {
                        SecondaryPageBackground { LyricSettingsScreen() }
                    }
                    composable(Screen.Personalization.route) {
                        SecondaryPageBackground { PersonalizationScreen() }
                    }
                    composable(Screen.About.route) {
                        SecondaryPageBackground { AboutScreen(navController) }
                    }
                    composable(Screen.OpenSource.route) {
                        SecondaryPageBackground { OpenSourceScreen() }
                    }
                }
            }
        }

        val pillVisible by DownloadPillState.visible.collectAsState()
        val pillProgress by DownloadPillState.progress.collectAsState()
        val pillSpeed by DownloadPillState.speedText.collectAsState()
        DownloadPill(
            progress = pillProgress,
            speedText = pillSpeed,
            visible = pillVisible,
            onClick = {
                navController.navigateToPrimary(Screen.Video.route)
                DownloadPillState.performClick()
            },
            modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(top = 8.dp),
        )

    if (showTopBar && expandProgress < 0.999f) {
        Box(
            modifier = Modifier
                .graphicsLayer { alpha = chromeAlpha }
                .fillMaxWidth()
                .height(TOP_BAR_CONTENT_START_DP.dp)
                .align(Alignment.TopCenter),
        ) {
            ClipFlowTopBar(
                currentRoute = currentRoute,
                navController = navController,
                modifier = Modifier.align(Alignment.TopCenter),
            )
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

@Composable
private fun SecondaryPageBackground(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        content()
    }
}
