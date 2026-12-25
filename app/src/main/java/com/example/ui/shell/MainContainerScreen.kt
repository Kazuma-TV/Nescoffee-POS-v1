package com.example.ui.shell

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.NescaffeeApp
import com.example.data.local.AppSettings
import com.example.ui.components.AppBottomBar
import com.example.ui.components.AppHapticType
import com.example.ui.components.AppNavTab
import com.example.ui.components.AppScreen
import com.example.ui.components.LocalAppOverlayState
import com.example.ui.components.rememberAppHaptics
import com.example.ui.karyawan.KaryawanViewModel
import com.example.ui.kas.KasViewModel
import com.example.ui.kasir.KasirViewModel
import com.example.ui.kasir.KasirWarningItem
import com.example.ui.kasir.NewKasirScreen
import com.example.ui.laporan.LaporanViewModel
import com.example.ui.laporan.NewLaporanScreen
import com.example.ui.motion.MorphingIcon
import com.example.ui.motion.MotionTokens
import com.example.ui.motion.PanelAnchor
import com.example.ui.motion.TransitionSpecs
import com.example.ui.motion.presentedBehind
import com.example.ui.navigation.AppNavigationController
import com.example.ui.navigation.AppRoute
import com.example.ui.navigation.AppTab
import com.example.ui.navigation.LayerGuardRegistry
import com.example.ui.navigation.LegacyBridgeRouteContent
import com.example.ui.navigation.PanelLayerRules
import com.example.ui.navigation.SettingsPanelController
import com.example.ui.navigation.TransitionPhase
import com.example.ui.navigation.isSettingsPanelRoute
import com.example.ui.navigation.routeId
import com.example.ui.pengaturan.BackupViewModel
import com.example.ui.pengaturan.PengaturanViewModel
import com.example.ui.pesanan.PesananScreen
import com.example.ui.pesanan.PesananViewModel
import com.example.ui.stok.StokViewModel
import com.example.ui.theme.AppStyle
import com.example.ui.theme.AppTheme
import com.example.ui.theme.MotionResolver
import com.example.ui.theme.ResolvedMotionLevel
import com.example.ui.components.LocalPagerScrolling
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val PANEL_CORNER_SHAPES: Array<RoundedCornerShape> = Array(25) { radius ->
    RoundedCornerShape(topStart = radius.dp, bottomStart = radius.dp)
}

/**
 * Root container implementing the 4-tab + slide-over Settings panel architecture:
 * - Layer 1 (z=0): MAIN layer hosting the 4-tab HorizontalPager + continuous bottom bar.
 *   Stays composed for state when the panel settles open, but skips draw, hit-testing, and semantics.
 * - Layer 2 (z=1): Opaque slide-over Settings panel (AnchoredDraggable + nested sub-screen stack),
 *   composed strictly while progress > 0 or drag is active.
 * - Layer 3 (z=2): Single top-right morphing menu <-> X toggle button (pinned above both layers).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MainContainerScreen(
    app: NescaffeeApp,
    settings: AppSettings,
    isCurrentlyDark: Boolean,
    navController: AppNavigationController,
    panelController: SettingsPanelController,
    snackbarHostState: SnackbarHostState,
    kasirViewModel: KasirViewModel,
    pesananViewModel: PesananViewModel,
    laporanViewModel: LaporanViewModel,
    stokViewModel: StokViewModel,
    kasViewModel: KasViewModel,
    pengaturanViewModel: PengaturanViewModel,
    backupViewModel: BackupViewModel,
    karyawanViewModel: KaryawanViewModel,
    warnings: List<KasirWarningItem>,
    kelolaSummaries: KelolaHubSummaries,
    isListenerConnected: Boolean,
    keepScreenOnActive: Boolean = false,
    pendingOpenOrderId: Long?,
    onOrderSourceOpened: () -> Unit,
    pendingOpenExpenseId: Long?,
    onExpenseSourceOpened: () -> Unit,
    onOpenWarnings: () -> Unit,
    onPushRootRoute: (AppRoute) -> Unit,
    onOpenOrderSource: (Long) -> Unit,
    onOpenExpenseSource: (Long) -> Unit,
    onOpenPayrollPayoutSource: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val density = LocalDensity.current
    val context = LocalContext.current
    val isLowRam = remember(context) { MotionResolver.isLowRamDevice(context) }
    val scope = rememberCoroutineScope()
    val overlayState = LocalAppOverlayState.current
    val haptics = rememberAppHaptics()

    val tabs = remember { AppTab.entries }
    val navTabs = remember {
        tabs.map { AppNavTab(id = it.name, label = it.label, icon = it.icon) }
    }

    val pagerState = rememberPagerState(
        initialPage = tabs.indexOf(navController.activeTab).coerceAtLeast(0),
        pageCount = { tabs.size }
    )
    val reselectCounters = remember { mutableStateMapOf<AppTab, Int>() }
    val tabContentAlpha = remember { Animatable(1f) }
    var startupFrameSettled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        startupFrameSettled = true
    }

    // Sync pager -> navController activeTab (without running AppTransitionHost transition)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                tabs.getOrNull(page)?.let { tab ->
                    navController.setActiveTabImmediate(tab)
                }
            }
    }

    // Sync external navController tab changes (e.g. notification deep link) -> pager
    val activeTab = navController.activeTab
    LaunchedEffect(activeTab) {
        val targetIdx = tabs.indexOf(activeTab).coerceAtLeast(0)
        if (pagerState.currentPage != targetIdx && !pagerState.isScrollInProgress) {
            pagerState.scrollToPage(targetIdx)
        }
    }

    fun selectTab(tab: AppTab) {
        val targetIdx = tabs.indexOf(tab).coerceAtLeast(0)
        val currentIdx = pagerState.currentPage
        if (targetIdx == currentIdx) {
            reselectCounters[tab] = (reselectCounters[tab] ?: 0) + 1
            return
        }
        scope.launch {
            tabContentAlpha.stop()
            val distance = abs(targetIdx - currentIdx)
            when {
                motion.isOff -> {
                    tabContentAlpha.snapTo(1f)
                    pagerState.scrollToPage(targetIdx)
                }
                distance == 1 && !motion.isReduced -> {
                    tabContentAlpha.snapTo(1f)
                    pagerState.animateScrollToPage(
                        page = targetIdx,
                        animationSpec = MotionTokens.PrimarySpring
                    )
                }
                motion.isReduced -> {
                    pagerState.scrollToPage(targetIdx)
                    tabContentAlpha.snapTo(0.75f)
                    tabContentAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = 100,
                            easing = FastOutSlowInEasing
                        )
                    )
                }
                else -> {
                    // Fast GPU cross-fade without offscreen scale pass
                    pagerState.scrollToPage(targetIdx)
                    tabContentAlpha.snapTo(0.82f)
                    tabContentAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = 140,
                            easing = FastOutSlowInEasing
                        )
                    )
                }
            }
            navController.setActiveTabImmediate(tab)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)

        val anchorState = remember(widthPx) {
            AnchoredDraggableState(
                initialValue = if (panelController.isOpen) PanelAnchor.OPEN else PanelAnchor.CLOSED,
                anchors = DraggableAnchors {
                    PanelAnchor.CLOSED at widthPx
                    PanelAnchor.OPEN at 0f
                }
            )
        }

        val currentOffsetPx by remember(anchorState, widthPx) {
            derivedStateOf {
                val raw = anchorState.offset
                if (raw.isNaN()) {
                    if (panelController.isOpen) 0f else widthPx
                } else {
                    raw.coerceIn(0f, widthPx)
                }
            }
        }
        val panelProgress by remember(widthPx) {
            derivedStateOf { (1f - (currentOffsetPx / widthPx)).coerceIn(0f, 1f) }
        }
        val isDragging by remember(anchorState, widthPx) {
            derivedStateOf {
                anchorState.isAnimationRunning || (panelProgress > 0.001f && panelProgress < 0.999f)
            }
        }

        // Keep panelController synchronized with live anchor motion
        LaunchedEffect(panelProgress, isDragging) {
            panelController.progress = panelProgress
            panelController.isDragging = isDragging
            if (!isDragging) {
                when {
                    panelProgress >= 0.999f -> panelController.onSettledOpen()
                    panelProgress <= 0.001f -> panelController.onSettledClosed()
                }
            }
        }

        // Programmatic open requests (header icon, tail tap, deep links, warnings)
        LaunchedEffect(panelController.openRequestToken) {
            if (panelController.openRequestToken > 0L && panelController.isOpen) {
                if (motion.isOff) {
                    anchorState.snapTo(PanelAnchor.OPEN)
                    panelController.onSettledOpen()
                } else {
                    anchorState.animateTo(PanelAnchor.OPEN)
                    panelController.onSettledOpen()
                }
            }
        }

        // Programmatic close requests (toggle X, back press, etc.)
        LaunchedEffect(panelController.closeRequestToken) {
            if (panelController.closeRequestToken > 0L && !panelController.isOpen) {
                if (motion.isOff) {
                    anchorState.snapTo(PanelAnchor.CLOSED)
                    panelController.onSettledClosed()
                } else {
                    anchorState.animateTo(PanelAnchor.CLOSED)
                    panelController.onSettledClosed()
                }
            }
        }

        // Predictive back handling following strict priority order (overlays handled by AppOverlayHost above)
        val hasModalOverlay = overlayState.hasModalOverlay || overlayState.activeMenu != null
        val shouldHandleBack = !hasModalOverlay && (
            panelController.subStack.isNotEmpty() ||
                panelController.isOpen ||
                panelProgress > 0.01f ||
                activeTab != AppTab.KASIR
            )
        if (shouldHandleBack) {
            PredictiveBackHandler { events ->
                when {
                    panelController.subStack.isNotEmpty() -> {
                        try {
                            events.collect { event: BackEventCompat ->
                                panelController.subBackProgress = event.progress.coerceIn(0f, 1f)
                            }
                            panelController.popSub()
                        } catch (_: CancellationException) {
                            panelController.subBackProgress = 0f
                        }
                    }

                    panelController.isOpen || panelProgress > 0.01f -> {
                        try {
                            events.collect { event: BackEventCompat ->
                                val targetPx = widthPx * event.progress.coerceIn(0f, 1f)
                                if (motion.level == ResolvedMotionLevel.PENUH) {
                                    anchorState.dispatchRawDelta(targetPx - currentOffsetPx)
                                }
                            }
                            panelController.requestClose()
                        } catch (_: CancellationException) {
                            scope.launch {
                                if (motion.isOff) anchorState.snapTo(PanelAnchor.OPEN)
                                else anchorState.animateTo(PanelAnchor.OPEN)
                            }
                        }
                    }

                    else -> {
                        try {
                            events.collect { }
                            selectTab(AppTab.KASIR)
                        } catch (_: CancellationException) {
                            // Keep current tab
                        }
                    }
                }
            }
        }

        // Route owner cleanup for overlays when top active layer changes
        val activeLayerKey = if (!PanelLayerRules.isMainLayerDrawn(panelProgress)) {
            panelController.topLayerKey
        } else {
            PanelLayerRules.MAIN_CONTAINER_LAYER_KEY
        }
        LaunchedEffect(activeLayerKey) {
            overlayState.onOwnerScreenChanged(activeLayerKey)
        }

        val isMainDrawn by remember(anchorState, widthPx) {
            derivedStateOf { PanelLayerRules.isMainLayerDrawn(panelProgress) }
        }
        val isMainInteractive by remember(anchorState, widthPx) {
            derivedStateOf { PanelLayerRules.isMainLayerInteractive(panelProgress, isDragging) }
        }
        val maxTabIndex = (tabs.size - 1).coerceAtLeast(0).toFloat()
        val continuousTabPositionProvider: () -> Float = remember(pagerState, maxTabIndex) {
            { (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, maxTabIndex) }
        }

        // ======================== LAYER 1: MAIN LAYER (4-Tab Pager) ========================
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(0f)
                .presentedBehind(progressProvider = { panelProgress }, motionLevel = motion.level)
                .drawWithContent {
                    if (PanelLayerRules.isMainLayerDrawn(panelProgress)) {
                        drawContent()
                    }
                }
                .then(
                    if (isMainInteractive) Modifier
                    else Modifier.semantics { invisibleToUser() }
                )
        ) {
            AppScreen(
                routeId = PanelLayerRules.MAIN_CONTAINER_LAYER_KEY,
                layerKey = PanelLayerRules.MAIN_CONTAINER_LAYER_KEY,
                isInteractive = isMainInteractive,
                isDrawn = isMainDrawn,
                backgroundParallaxOffsetPx = {
                    if (motion.level == ResolvedMotionLevel.PENUH) {
                        -(continuousTabPositionProvider() - 1.5f) * 36f * MotionTokens.ParallaxFactor
                    } else 0f
                }
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    val deviceTier = remember(context) { com.example.ui.theme.DeviceTierClassifier.detect(context) }
                    val smartBeyondCount = if (startupFrameSettled) {
                        com.example.ui.theme.DeviceTierClassifier.recommendedBeyondViewportCount(deviceTier, motion.level)
                    } else 0
                    CompositionLocalProvider(
                        LocalPagerScrolling provides (pagerState.isScrollInProgress || isDragging || panelProgress > 0.001f)
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = smartBeyondCount,
                            userScrollEnabled = settings.appearance.swipeBetweenTabs && isMainInteractive,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = tabContentAlpha.value
                                }
                        ) { page ->
                            val tab = tabs[page]
                            val reselectCount = reselectCounters[tab] ?: 0
                            val onRouteFromTab: (AppRoute) -> Unit = { route ->
                                if (route.isSettingsPanelRoute()) {
                                    panelController.requestOpen(route)
                                } else {
                                    onPushRootRoute(route)
                                }
                            }

                            when (tab) {
                                AppTab.KASIR -> NewKasirScreen(
                                    viewModel = kasirViewModel,
                                    snackbarHostState = snackbarHostState,
                                    onNavigateToBackup = { panelController.requestOpen(AppRoute.Backup) },
                                    onNavigateToQrisSettings = { panelController.requestOpen(AppRoute.PembayaranQris) },
                                    onNavigateToSuaraQrisSettings = { panelController.requestOpen(AppRoute.SuaraQris) },
                                    onNavigateToSalinanLokal = { panelController.requestOpen(AppRoute.SalinanLokal) },
                                    qrisNotificationPipeline = app.qrisNotificationPipeline,
                                    onEditOrder = { orderId -> onPushRootRoute(AppRoute.EditOrder(orderId)) },
                                    keepScreenOnActive = keepScreenOnActive,
                                    headerTrailingSpace = 48.dp,
                                    reselectCounter = reselectCount
                                )

                                AppTab.PESANAN -> PesananScreen(
                                    viewModel = pesananViewModel,
                                    snackbarHostState = snackbarHostState,
                                    onEditOrder = { orderId -> onPushRootRoute(AppRoute.EditOrder(orderId)) },
                                    openOrderSourceId = pendingOpenOrderId,
                                    onOrderSourceOpened = onOrderSourceOpened,
                                    headerTrailingSpace = 48.dp,
                                    reselectCounter = reselectCount,
                                    isPageSettled = pagerState.settledPage == page && !pagerState.isScrollInProgress
                                )

                                AppTab.LAPORAN -> NewLaporanScreen(
                                    viewModel = laporanViewModel,
                                    snackbarHostState = snackbarHostState,
                                    openExpenseSourceId = pendingOpenExpenseId,
                                    onExpenseSourceOpened = onExpenseSourceOpened,
                                    onOpenMonthlyReport = { onPushRootRoute(AppRoute.LaporanBulanan) },
                                    onOpenWeeklySummary = { onPushRootRoute(AppRoute.RingkasanMingguan) },
                                    onOpenPengeluaran = { onPushRootRoute(AppRoute.Pengeluaran) },
                                    headerTrailingSpace = 48.dp,
                                    reselectCounter = reselectCount,
                                    isPageSettled = pagerState.settledPage == page && !pagerState.isScrollInProgress
                                )

                                AppTab.KELOLA -> KelolaHubScreen(
                                    settings = settings,
                                    summaries = kelolaSummaries,
                                    warnings = warnings,
                                    onOpenWarnings = onOpenWarnings,
                                    onNavigate = onRouteFromTab,
                                    headerTrailingSpace = 48.dp,
                                    reselectCounter = reselectCount
                                )
                            }
                        }
                    }

                    AppBottomBar(
                        tabs = navTabs,
                        activeTabId = activeTab.name,
                        selectedPositionProvider = continuousTabPositionProvider,
                        onSelectTab = { id -> selectTab(AppTab.valueOf(id)) },
                        onReselectTab = { id ->
                            val tab = AppTab.valueOf(id)
                            reselectCounters[tab] = (reselectCounters[tab] ?: 0) + 1
                        }
                    )
                }
            }
        }

        // ======================== LAYER 2: SETTINGS PANEL (Slide-Over) ========================
        if (PanelLayerRules.shouldComposePanel(panelProgress, isDragging)) {
            val isPanelInteractive = !isDragging && panelProgress >= 0.999f

            // Track drawn panel layer in LayerGuardRegistry strictly while visible
            val panelTopKey = panelController.topLayerKey
            DisposableEffect(panelTopKey) {
                LayerGuardRegistry.onLayerEntered(panelTopKey, isDrawn = true)
                onDispose {
                    LayerGuardRegistry.onLayerExited(panelTopKey)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(1f)
                    .graphicsLayer {
                        translationX = currentOffsetPx
                        if (motion.level == ResolvedMotionLevel.PENUH) {
                            val roundedCorner = (MotionTokens.PresenterCornerRadiusDp * (1f - panelProgress))
                                .toInt()
                                .coerceIn(0, 24)
                            clip = roundedCorner > 0
                            if (roundedCorner > 0) {
                                shape = PANEL_CORNER_SHAPES[roundedCorner]
                            }
                            shadowElevation = if (panelProgress in 0.01f..0.99f) 12.dp.toPx() else 0f
                        } else {
                            clip = false
                            shadowElevation = 0f
                        }
                    }
            ) {
                val subProgress = remember { Animatable(1f) }
                val subTransitionId = panelController.subTransitionId
                val subPhase = panelController.subPhase
                val subBackProgress = panelController.subBackProgress

                LaunchedEffect(subTransitionId, subPhase) {
                    if (subPhase == TransitionPhase.IDLE) {
                        subProgress.snapTo(1f)
                        return@LaunchedEffect
                    }
                    try {
                        if (motion.isOff) {
                            subProgress.snapTo(1f)
                        } else {
                            subProgress.snapTo(0f)
                            if (motion.isReduced) {
                                subProgress.animateTo(
                                    1f,
                                    tween(durationMillis = MotionTokens.HematFadeMs, easing = FastOutSlowInEasing)
                                )
                            } else {
                                subProgress.animateTo(1f, MotionTokens.PrimarySpring)
                            }
                        }
                    } finally {
                        subProgress.snapTo(1f)
                        panelController.settleSubIfCurrent(subTransitionId)
                    }
                }

                LaunchedEffect(subTransitionId, subPhase) {
                    if (subPhase != TransitionPhase.IDLE) {
                        delay(AppNavigationController.WATCHDOG_TIMEOUT_MS)
                        panelController.settleSubIfCurrent(subTransitionId)
                    }
                }

                val subLayers = panelController.visibleSubLayers()
                Box(modifier = Modifier.fillMaxSize()) {
                    subLayers.forEach { subLayer ->
                        key(subLayer.key) {
                            val layerInteractive = isPanelInteractive &&
                                subLayer.isTop &&
                                subPhase == TransitionPhase.IDLE &&
                                subBackProgress <= 0.001f

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .zIndex(subLayer.zIndex)
                                    .graphicsLayer {
                                        val sp = if (subPhase == TransitionPhase.IDLE) 1f else subProgress.value.coerceIn(0f, 1f)
                                        when {
                                            subPhase == TransitionPhase.IDLE && subBackProgress > 0.001f -> {
                                                if (motion.isReduced) {
                                                    translationX = 0f
                                                    alpha = if (subLayer.isOutgoing) 1f - subBackProgress else 1f
                                                } else {
                                                    val m = TransitionSpecs.computePredictiveBackMetrics(
                                                        isOutgoing = subLayer.isOutgoing,
                                                        backProgress = subBackProgress,
                                                        widthPx = size.width,
                                                        level = motion.level
                                                    )
                                                    translationX = m.translationX
                                                    alpha = m.alpha
                                                }
                                            }

                                            subPhase == TransitionPhase.PUSHING || subPhase == TransitionPhase.POPPING -> {
                                                if (motion.isReduced) {
                                                    translationX = 0f
                                                    alpha = if (subLayer.isIncoming) sp else 1f
                                                } else {
                                                    val m = TransitionSpecs.computeIosPushPopMetrics(
                                                        isPush = subPhase == TransitionPhase.PUSHING,
                                                        isIncoming = subLayer.isIncoming,
                                                        progress = sp,
                                                        widthPx = size.width,
                                                        level = motion.level
                                                    )
                                                    translationX = m.translationX
                                                    alpha = m.alpha
                                                }
                                            }

                                            else -> {
                                                translationX = 0f
                                                alpha = 1f
                                            }
                                        }
                                    }
                                    .then(
                                        if (motion.isReduced || motion.isOff) Modifier
                                        else Modifier.drawWithContent {
                                            drawContent()
                                            val sp = if (subPhase == TransitionPhase.IDLE) 1f else subProgress.value.coerceIn(0f, 1f)
                                            val dimAlpha = when {
                                                subPhase == TransitionPhase.IDLE && subBackProgress > 0.001f ->
                                                    TransitionSpecs.computePredictiveBackMetrics(
                                                        isOutgoing = subLayer.isOutgoing,
                                                        backProgress = subBackProgress,
                                                        widthPx = size.width,
                                                        level = motion.level
                                                    ).dimAlpha
                                                subPhase == TransitionPhase.PUSHING || subPhase == TransitionPhase.POPPING ->
                                                    TransitionSpecs.computeIosPushPopMetrics(
                                                        isPush = subPhase == TransitionPhase.PUSHING,
                                                        isIncoming = subLayer.isIncoming,
                                                        progress = sp,
                                                        widthPx = size.width,
                                                        level = motion.level
                                                    ).dimAlpha
                                                else -> 0f
                                            }
                                            if (dimAlpha > 0.001f) {
                                                drawRect(Color.Black.copy(alpha = dimAlpha))
                                            }
                                        }
                                    )
                            ) {
                                AppScreen(
                                    routeId = subLayer.route?.routeId() ?: PanelLayerRules.SETTINGS_PANEL_ROOT_ROUTE_ID,
                                    layerKey = subLayer.key,
                                    isInteractive = layerInteractive,
                                    registerInLayerGuard = false
                                ) {
                                    val route = subLayer.route
                                    if (route == null) {
                                        Box(modifier = Modifier.fillMaxSize()) {
                                            PengaturanHubScreen(
                                                settings = settings,
                                                warnings = warnings,
                                                onOpenWarnings = onOpenWarnings,
                                                onNavigate = { target ->
                                                    if (target.isSettingsPanelRoute()) {
                                                        panelController.pushSub(target)
                                                    } else {
                                                        panelController.requestClose()
                                                        onPushRootRoute(target)
                                                    }
                                                },
                                                isListenerConnected = isListenerConnected,
                                                isPanelSettled = isPanelInteractive,
                                                headerTrailingSpace = 48.dp
                                            )
                                            // Header right-drag handle so dragging the top title bar right closes the panel
                                            if (subPhase == TransitionPhase.IDLE && panelController.subStack.isEmpty()) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopStart)
                                                        .fillMaxWidth()
                                                        .padding(end = 56.dp)
                                                        .height(56.dp)
                                                        .anchoredDraggable(
                                                            state = anchorState,
                                                            orientation = Orientation.Horizontal
                                                        )
                                                )
                                            }
                                        }
                                    } else {
                                        LegacyBridgeRouteContent(
                                            route = route,
                                            app = app,
                                            settings = settings,
                                            isCurrentlyDark = isCurrentlyDark,
                                            snackbarHostState = snackbarHostState,
                                            stokViewModel = stokViewModel,
                                            kasViewModel = kasViewModel,
                                            laporanViewModel = laporanViewModel,
                                            pengaturanViewModel = pengaturanViewModel,
                                            backupViewModel = backupViewModel,
                                            karyawanViewModel = karyawanViewModel,
                                            navController = navController,
                                            onPop = { panelController.popSub() },
                                            onNavigate = { nextRoute ->
                                                if (nextRoute.isSettingsPanelRoute()) {
                                                    panelController.pushSub(nextRoute)
                                                } else {
                                                    panelController.requestClose()
                                                    onPushRootRoute(nextRoute)
                                                }
                                            },
                                            onOpenOrderSource = onOpenOrderSource,
                                            onOpenExpenseSource = onOpenExpenseSource,
                                            onOpenPayrollPayoutSource = onOpenPayrollPayoutSource
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 24 dp left-edge drag strip to smoothly pull the Settings panel closed
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(MotionTokens.PanelEdgeDragStripDp.dp)
                        .fillMaxHeight()
                        .systemGestureExclusion()
                        .anchoredDraggable(
                            state = anchorState,
                            orientation = Orientation.Horizontal
                        )
                )

                // Consume stray touches while panel is mid-drag
                if (!isPanelInteractive) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                    )
                }
            }
        }

        // ======================== LAYER 3: TOP OVERLAY (MorphingIcon Toggle) ========================
        val showToggleButton = panelController.subStack.isEmpty()
        if (showToggleButton) {
            IconButton(
                onClick = {
                    haptics.perform(AppHapticType.SELECTION)
                    if (panelController.isOpen || panelProgress > 0.5f) {
                        panelController.requestClose()
                    } else {
                        panelController.requestOpen()
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .zIndex(2f)
                    .padding(top = 4.dp, end = 4.dp)
                    .semantics {
                        contentDescription = if (panelProgress > 0.5f) "Tutup Pengaturan" else "Buka Pengaturan"
                    }
                    .testTag("settings_panel_toggle_button")
            ) {
                MorphingIcon(
                    progress = panelProgress,
                    color = colors.onSurface,
                    size = 24.dp
                )
            }
        }
    }
}
