package com.example.ui.navigation

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Immutable

/**
 * Unified identity for any screen layer managed by the single navigation owner.
 */
sealed interface ScreenEntry {
    val routeId: String
    val layerKey: String
    val saveKey: String

    data class Tab(val tab: AppTab) : ScreenEntry {
        override val routeId: String get() = "tab_${tab.name.lowercase()}"
        override val layerKey: String get() = routeId
        override val saveKey: String get() = tab.name
    }

    data class Route(val route: AppRoute, val stackIndex: Int) : ScreenEntry {
        override val routeId: String get() = route.routeId()
        override val layerKey: String get() = "${routeId}_$stackIndex"
        override val saveKey: String get() = layerKey
    }
}

fun AppRoute.routeId(): String = when (this) {
    is AppRoute.EditOrder -> "edit_order_$orderId"
    AppRoute.MenuResep -> "menu_resep"
    AppRoute.MenuVarian -> "menu_varian"
    AppRoute.BahanResep -> "bahan_resep"
    AppRoute.Pengeluaran -> "pengeluaran"
    AppRoute.Stok -> "stok"
    AppRoute.Kas -> "kas"
    AppRoute.Promo -> "promo"
    AppRoute.Karyawan -> "karyawan"
    AppRoute.LaporanBulanan -> "laporan_bulanan"
    AppRoute.RingkasanMingguan -> "ringkasan_mingguan"
    AppRoute.Toko -> "toko"
    AppRoute.Tampilan -> "tampilan"
    AppRoute.PembayaranQris -> "pembayaran_qris"
    AppRoute.SuaraQris -> "suara_qris"
    AppRoute.Backup -> "backup"
    AppRoute.SalinanLokal -> "salinan_lokal"
    AppRoute.Pengingat -> "pengingat"
    AppRoute.Fitur -> "fitur"
    AppRoute.Data -> "data"
    AppRoute.Lainnya -> "lainnya"
    AppRoute.ApaYangBerubah -> "apa_yang_berubah"
    AppRoute.DiagnosaTampilan -> "diagnosa_tampilan"
    AppRoute.Tentang -> "tentang"
    AppRoute.Lisensi -> "lisensi"
    AppRoute.PemeriksaanData -> "pemeriksaan_data"
    AppRoute.GaleriAnimasi -> "galeri_animasi"
}

enum class TransitionPhase {
    IDLE,
    PUSHING,
    POPPING
}

@Immutable
data class RenderLayer(
    val entry: ScreenEntry,
    val zIndex: Float,
    val isTop: Boolean,
    val isOutgoing: Boolean,
    val isIncoming: Boolean
)

/**
 * Single navigation owner with an explicit IDLE -> PUSHING/POPPING -> IDLE state machine.
 * Guarantees:
 * - At most 1 screen layer is rendered during IDLE.
 * - At most 2 screen layers are rendered during an active transition (with explicit z-order).
 * - Any new navigation mid-transition immediately snaps the previous transition to IDLE first.
 * - Cancelled predictive back restores backProgress = 0f without leaving stale layers.
 */
@Stable
class AppNavigationController(
    initialTab: AppTab = AppTab.KASIR
) {
    var activeTab by mutableStateOf(initialTab)
        private set

    private val _backStack = mutableStateListOf<AppRoute>()
    val backStack: List<AppRoute> get() = _backStack

    val currentRoute: AppRoute? get() = _backStack.lastOrNull()

    val topEntry: ScreenEntry
        get() = if (_backStack.isEmpty()) {
            ScreenEntry.Tab(activeTab)
        } else {
            ScreenEntry.Route(_backStack.last(), _backStack.lastIndex)
        }

    var phase by mutableStateOf(TransitionPhase.IDLE)
        private set

    var transitionFrom by mutableStateOf<ScreenEntry?>(null)
        private set

    var transitionTo by mutableStateOf<ScreenEntry?>(null)
        private set

    var transitionId by mutableLongStateOf(0L)
        private set

    /** True when the active transition is a flat tab switch rather than a slide push/pop. */
    var isTabSwitch by mutableStateOf(false)
        private set

    /** Live predictive back progress (0f..1f) while swiping back on a sub-screen. */
    var backProgress by mutableFloatStateOf(0f)

    /** Entry revealed directly under [topEntry] during predictive back gestures. */
    val previousEntry: ScreenEntry?
        get() = when {
            _backStack.isEmpty() -> null
            _backStack.size == 1 -> ScreenEntry.Tab(activeTab)
            else -> ScreenEntry.Route(_backStack[_backStack.lastIndex - 1], _backStack.lastIndex - 1)
        }

    val stackDepth: Int get() = 1 + _backStack.size

    fun push(route: AppRoute) {
        if (_backStack.lastOrNull() == route) return
        settleImmediately()
        val from = topEntry
        _backStack.add(route)
        val to = topEntry
        startTransition(from = from, to = to, newPhase = TransitionPhase.PUSHING, tabSwitch = false)
    }

    fun pop(): Boolean {
        if (_backStack.isEmpty()) return false
        settleImmediately()
        val from = topEntry
        _backStack.removeAt(_backStack.lastIndex)
        val to = topEntry
        startTransition(from = from, to = to, newPhase = TransitionPhase.POPPING, tabSwitch = false)
        return true
    }

    fun selectTab(tab: AppTab) {
        if (_backStack.isEmpty() && activeTab == tab) return
        settleImmediately()
        val from = topEntry
        val hadStack = _backStack.isNotEmpty()
        _backStack.clear()
        activeTab = tab
        val to = topEntry
        if (from.layerKey != to.layerKey) {
            startTransition(
                from = from,
                to = to,
                newPhase = if (hadStack) TransitionPhase.POPPING else TransitionPhase.PUSHING,
                tabSwitch = !hadStack
            )
        }
    }

    fun clearToRoot() {
        if (_backStack.isEmpty()) return
        settleImmediately()
        val from = topEntry
        _backStack.clear()
        val to = topEntry
        startTransition(from = from, to = to, newPhase = TransitionPhase.POPPING, tabSwitch = false)
    }

    fun navigateToTarget(tab: AppTab, route: AppRoute?) {
        settleImmediately()
        val from = topEntry
        activeTab = tab
        _backStack.clear()
        if (route != null) {
            _backStack.add(route)
        }
        val to = topEntry
        if (from.layerKey != to.layerKey) {
            startTransition(
                from = from,
                to = to,
                newPhase = if (route != null) TransitionPhase.PUSHING else TransitionPhase.POPPING,
                tabSwitch = route == null
            )
        }
    }

    /** Restores tab/route state after process recreation without running a transition. */
    fun restoreTabImmediate(tab: AppTab) {
        settleImmediately()
        activeTab = tab
        _backStack.clear()
    }

    /** Synchronizes the active main tab from HorizontalPager without triggering a host transition. */
    fun setActiveTabImmediate(tab: AppTab) {
        if (activeTab == tab) return
        activeTab = tab
    }

    fun updateBackProgress(progress: Float) {
        if (_backStack.isEmpty()) {
            backProgress = 0f
            return
        }
        backProgress = progress.coerceIn(0f, 1f)
    }

    fun cancelPredictiveBack() {
        backProgress = 0f
        if (phase != TransitionPhase.IDLE) {
            settleImmediately()
        }
    }

    fun commitPredictiveBack() {
        backProgress = 0f
        pop()
    }

    private fun startTransition(
        from: ScreenEntry,
        to: ScreenEntry,
        newPhase: TransitionPhase,
        tabSwitch: Boolean
    ) {
        transitionFrom = from
        transitionTo = to
        isTabSwitch = tabSwitch
        backProgress = 0f
        phase = newPhase
        transitionId += 1L
    }

    /** Forces the transition state machine back to IDLE immediately. */
    fun settleImmediately() {
        if (phase != TransitionPhase.IDLE || transitionFrom != null || transitionTo != null || backProgress != 0f) {
            phase = TransitionPhase.IDLE
            transitionFrom = null
            transitionTo = null
            isTabSwitch = false
            backProgress = 0f
            transitionId += 1L
        }
    }

    /** Watchdog / coroutine completion callback — ignores stale transition IDs. */
    fun settleIfCurrent(id: Long): Boolean {
        if (id != transitionId) return false
        settleImmediately()
        return true
    }

    /**
     * Returns the exact list of screen layers that may exist in composition.
     * - IDLE (no predictive back): strictly 1 layer ([topEntry]).
     * - Predictive back in progress: strictly 2 layers (previous revealed below, top leaving above).
     * - PUSHING: [from (z=0), to (z=1)].
     * - POPPING: [to (z=0), from (z=1)].
     */
    fun visibleLayers(): List<RenderLayer> {
        val currentPhase = phase
        val from = transitionFrom
        val to = transitionTo

        if (currentPhase == TransitionPhase.PUSHING && from != null && to != null && from.layerKey != to.layerKey) {
            return listOf(
                RenderLayer(entry = from, zIndex = 0f, isTop = false, isOutgoing = true, isIncoming = false),
                RenderLayer(entry = to, zIndex = 1f, isTop = true, isOutgoing = false, isIncoming = true)
            )
        }
        if (currentPhase == TransitionPhase.POPPING && from != null && to != null && from.layerKey != to.layerKey) {
            return listOf(
                RenderLayer(entry = to, zIndex = 0f, isTop = true, isOutgoing = false, isIncoming = true),
                RenderLayer(entry = from, zIndex = 1f, isTop = false, isOutgoing = true, isIncoming = false)
            )
        }

        val top = topEntry
        val prev = previousEntry
        if (backProgress > 0.001f && prev != null && prev.layerKey != top.layerKey) {
            return listOf(
                RenderLayer(entry = prev, zIndex = 0f, isTop = false, isOutgoing = false, isIncoming = true),
                RenderLayer(entry = top, zIndex = 1f, isTop = true, isOutgoing = true, isIncoming = false)
            )
        }

        return listOf(
            RenderLayer(entry = top, zIndex = 0f, isTop = true, isOutgoing = false, isIncoming = false)
        )
    }

    companion object {
        const val WATCHDOG_TIMEOUT_MS = 800L
        const val LAYER_GUARD_DELAY_MS = 150L
    }
}

/**
 * Explicit back-press priority order for the peek/tail container architecture:
 * 1. Open dialog / menu / sheet
 * 2. Nested sub-screen inside the Settings panel
 * 3. Slide-over Settings panel itself
 * 4. Root detail destination pushed above MainContainerScreen
 * 5. Non-Kasir main tab returns to Kasir
 * 6. Exit app
 */
enum class BackAction {
    DISMISS_OVERLAY,
    POP_PANEL_SUBSCREEN,
    CLOSE_PANEL,
    POP_ROOT_ROUTE,
    GO_TO_KASIR_TAB,
    EXIT
}

fun resolveBackAction(
    hasOverlay: Boolean,
    panelSubStackSize: Int,
    isPanelOpen: Boolean,
    rootBackStackSize: Int,
    activeTab: AppTab
): BackAction = when {
    hasOverlay -> BackAction.DISMISS_OVERLAY
    panelSubStackSize > 0 -> BackAction.POP_PANEL_SUBSCREEN
    isPanelOpen -> BackAction.CLOSE_PANEL
    rootBackStackSize > 0 -> BackAction.POP_ROOT_ROUTE
    activeTab != AppTab.KASIR -> BackAction.GO_TO_KASIR_TAB
    else -> BackAction.EXIT
}

/**
 * Pure presenter-layer helper matching the Phase 2 rule:
 * - MAIN layer stays composed for state when the panel opens,
 *   but skips draw/hit-test/semantics once settled open (progress >= 0.999f).
 * - Panel layer is composed only while progress > 0.001f or actively dragged.
 */
object PanelLayerRules {
    const val MAIN_CONTAINER_LAYER_KEY = "main_container"
    const val SETTINGS_PANEL_ROOT_KEY = "settings_panel_root"
    const val SETTINGS_PANEL_ROOT_ROUTE_ID = "panel_pengaturan"

    fun isMainLayerDrawn(panelProgress: Float): Boolean = panelProgress < 0.999f

    fun isMainLayerInteractive(panelProgress: Float, isDragging: Boolean): Boolean =
        !isDragging && panelProgress <= 0.001f

    fun shouldComposePanel(panelProgress: Float, isDragging: Boolean): Boolean =
        isDragging || panelProgress > 0.001f

    fun expectedDrawnLayerKey(
        rootCurrentRoute: AppRoute?,
        rootLayerKey: String,
        panelProgress: Float,
        panelTopLayerKey: String
    ): Pair<String, String> {
        if (rootCurrentRoute != null) {
            return rootLayerKey to rootCurrentRoute.routeId()
        }
        return if (!isMainLayerDrawn(panelProgress)) {
            panelTopLayerKey to panelTopLayerKey
        } else {
            MAIN_CONTAINER_LAYER_KEY to MAIN_CONTAINER_LAYER_KEY
        }
    }
}

/**
 * Represents a single layer inside the slide-over Settings panel's nested stack.
 * [route] == null represents the root PengaturanHubScreen inside the panel.
 */
@Immutable
data class PanelSubLayer(
    val key: String,
    val route: AppRoute?,
    val zIndex: Float,
    val isTop: Boolean,
    val isOutgoing: Boolean,
    val isIncoming: Boolean
)

/**
 * State holder for the slide-over Settings panel and its nested sub-screen back stack.
 * Includes a deterministic 2-layer IDLE -> PUSHING/POPPING -> IDLE state machine so nested
 * panel sub-screen transitions always settle cleanly even under rapid taps or cancelled back.
 */
@Stable
class SettingsPanelController {
    var isOpen by mutableStateOf(false)
        private set

    var progress by mutableFloatStateOf(0f)

    var isDragging by mutableStateOf(false)

    var openRequestToken by mutableLongStateOf(0L)
        private set

    var closeRequestToken by mutableLongStateOf(0L)
        private set

    private val _subStack = mutableStateListOf<AppRoute>()
    val subStack: List<AppRoute> get() = _subStack

    val currentSubRoute: AppRoute? get() = _subStack.lastOrNull()

    val topLayerKey: String
        get() = currentSubRoute?.let { "panel_${it.routeId()}_${_subStack.lastIndex}" }
            ?: PanelLayerRules.SETTINGS_PANEL_ROOT_KEY

    val topRouteId: String
        get() = currentSubRoute?.routeId() ?: PanelLayerRules.SETTINGS_PANEL_ROOT_ROUTE_ID

    /** Nested sub-stack transition phase (IDLE, PUSHING, POPPING). */
    var subPhase by mutableStateOf(TransitionPhase.IDLE)
        private set

    var subTransitionFromKey by mutableStateOf<String?>(null)
        private set
    var subTransitionFromRoute by mutableStateOf<AppRoute?>(null)
        private set

    var subTransitionToKey by mutableStateOf<String?>(null)
        private set
    var subTransitionToRoute by mutableStateOf<AppRoute?>(null)
        private set

    var subTransitionId by mutableLongStateOf(0L)
        private set

    /** Live predictive back progress (0f..1f) when swiping back inside panel or closing panel. */
    var subBackProgress by mutableFloatStateOf(0f)

    private fun keyForIndex(index: Int): String =
        if (index < 0) PanelLayerRules.SETTINGS_PANEL_ROOT_KEY
        else _subStack.getOrNull(index)?.let { "panel_${it.routeId()}_$index" }
            ?: PanelLayerRules.SETTINGS_PANEL_ROOT_KEY

    fun requestOpen(initialRoute: AppRoute? = null) {
        if (initialRoute != null) {
            settleSubImmediately()
            _subStack.clear()
            _subStack.add(initialRoute)
        }
        isOpen = true
        openRequestToken += 1L
    }

    fun requestClose() {
        subBackProgress = 0f
        settleSubImmediately()
        isOpen = false
        closeRequestToken += 1L
    }

    fun onSettledOpen() {
        isOpen = true
        progress = 1f
        isDragging = false
    }

    fun onSettledClosed() {
        isOpen = false
        progress = 0f
        isDragging = false
        subBackProgress = 0f
        settleSubImmediately()
        _subStack.clear()
    }

    fun pushSub(route: AppRoute) {
        if (_subStack.lastOrNull() == route) return
        settleSubImmediately()
        subBackProgress = 0f
        val fromIdx = _subStack.lastIndex
        val fromKey = keyForIndex(fromIdx)
        val fromRoute = _subStack.lastOrNull()
        _subStack.add(route)
        val toKey = keyForIndex(_subStack.lastIndex)
        subTransitionFromKey = fromKey
        subTransitionFromRoute = fromRoute
        subTransitionToKey = toKey
        subTransitionToRoute = route
        subPhase = TransitionPhase.PUSHING
        subTransitionId += 1L
        if (!isOpen) {
            isOpen = true
            openRequestToken += 1L
        }
    }

    fun popSub(): Boolean {
        if (_subStack.isEmpty()) return false
        settleSubImmediately()
        subBackProgress = 0f
        val fromKey = keyForIndex(_subStack.lastIndex)
        val fromRoute = _subStack.lastOrNull()
        _subStack.removeAt(_subStack.lastIndex)
        val toKey = keyForIndex(_subStack.lastIndex)
        val toRoute = _subStack.lastOrNull()
        subTransitionFromKey = fromKey
        subTransitionFromRoute = fromRoute
        subTransitionToKey = toKey
        subTransitionToRoute = toRoute
        subPhase = TransitionPhase.POPPING
        subTransitionId += 1L
        return true
    }

    fun settleSubImmediately() {
        if (subPhase != TransitionPhase.IDLE || subTransitionFromKey != null || subTransitionToKey != null) {
            subPhase = TransitionPhase.IDLE
            subTransitionFromKey = null
            subTransitionFromRoute = null
            subTransitionToKey = null
            subTransitionToRoute = null
            subBackProgress = 0f
            subTransitionId += 1L
        }
    }

    fun settleSubIfCurrent(id: Long): Boolean {
        if (id != subTransitionId) return false
        settleSubImmediately()
        return true
    }

    fun clearSubStack() {
        subBackProgress = 0f
        settleSubImmediately()
        _subStack.clear()
    }

    /**
     * Returns strictly 1 layer in IDLE (no predictive back), or 2 layers during
     * active push/pop or live predictive back gesture.
     */
    fun visibleSubLayers(): List<PanelSubLayer> {
        val fromKey = subTransitionFromKey
        val toKey = subTransitionToKey
        if (subPhase == TransitionPhase.PUSHING && fromKey != null && toKey != null && fromKey != toKey) {
            return listOf(
                PanelSubLayer(
                    key = fromKey,
                    route = subTransitionFromRoute,
                    zIndex = 0f,
                    isTop = false,
                    isOutgoing = true,
                    isIncoming = false
                ),
                PanelSubLayer(
                    key = toKey,
                    route = subTransitionToRoute,
                    zIndex = 1f,
                    isTop = true,
                    isOutgoing = false,
                    isIncoming = true
                )
            )
        }
        if (subPhase == TransitionPhase.POPPING && fromKey != null && toKey != null && fromKey != toKey) {
            return listOf(
                PanelSubLayer(
                    key = toKey,
                    route = subTransitionToRoute,
                    zIndex = 0f,
                    isTop = true,
                    isOutgoing = false,
                    isIncoming = true
                ),
                PanelSubLayer(
                    key = fromKey,
                    route = subTransitionFromRoute,
                    zIndex = 1f,
                    isTop = false,
                    isOutgoing = true,
                    isIncoming = false
                )
            )
        }

        val currentIdx = _subStack.lastIndex
        val currentKey = keyForIndex(currentIdx)
        val currentRoute = _subStack.lastOrNull()
        if (subBackProgress > 0.001f && currentIdx >= 0) {
            val prevIdx = currentIdx - 1
            val prevKey = keyForIndex(prevIdx)
            val prevRoute = if (prevIdx >= 0) _subStack.getOrNull(prevIdx) else null
            return listOf(
                PanelSubLayer(
                    key = prevKey,
                    route = prevRoute,
                    zIndex = 0f,
                    isTop = false,
                    isOutgoing = false,
                    isIncoming = true
                ),
                PanelSubLayer(
                    key = currentKey,
                    route = currentRoute,
                    zIndex = 1f,
                    isTop = true,
                    isOutgoing = true,
                    isIncoming = false
                )
            )
        }

        return listOf(
            PanelSubLayer(
                key = currentKey,
                route = currentRoute,
                zIndex = 0f,
                isTop = true,
                isOutgoing = false,
                isIncoming = false
            )
        )
    }
}

@Immutable
data class LayerGuardEvent(
    val timestampMillis: Long,
    val expectedRoute: String,
    val composedRoutes: List<String>,
    val styleKey: String,
    val colorModeKey: String,
    val motionLevelKey: String,
    val reason: String
)

/**
 * Local-only runtime guard (max 50 events) checking that exactly one composed-and-drawn
 * screen layer is visible after every transition settles.
 * Hidden state-retained layers (e.g. MAIN behind a fully open Settings panel) are excluded
 * from the overlap check and exposed separately via [hiddenLayers] for diagnostics.
 */
object LayerGuardRegistry {
    const val MAX_EVENTS = 50

    private val _composedLayers = mutableStateListOf<String>()
    private val _hiddenLayers = mutableStateListOf<String>()

    /** Composed AND drawn screen layers. */
    val composedLayers: List<String> get() = _composedLayers

    /** Composed layers intentionally skipped from drawing (presenter rule). */
    val hiddenLayers: List<String> get() = _hiddenLayers

    private val ringBuffer = arrayOfNulls<LayerGuardEvent>(MAX_EVENTS)
    private var ringHead = 0
    private var ringCount = 0
    private var eventsDirty = false
    private var diagnosticsObservers = 0

    private val _events = mutableStateListOf<LayerGuardEvent>()
    val events: List<LayerGuardEvent>
        get() = synchronized(this) {
            if (eventsDirty) {
                rebuildEventsSnapshot()
            }
            _events
        }

    @Synchronized
    fun setDiagnosticsOpen(open: Boolean) {
        if (open) {
            diagnosticsObservers += 1
            if (eventsDirty) {
                rebuildEventsSnapshot()
            }
        } else {
            diagnosticsObservers = (diagnosticsObservers - 1).coerceAtLeast(0)
        }
    }

    @Synchronized
    fun onLayerEntered(layerKey: String, isDrawn: Boolean = true) {
        if (isDrawn) {
            _hiddenLayers.remove(layerKey)
            if (!_composedLayers.contains(layerKey)) {
                _composedLayers.add(layerKey)
            }
        } else {
            _composedLayers.remove(layerKey)
            if (!_hiddenLayers.contains(layerKey)) {
                _hiddenLayers.add(layerKey)
            }
        }
    }

    @Synchronized
    fun onLayerDrawStateChanged(layerKey: String, isDrawn: Boolean) {
        if (isDrawn) {
            _hiddenLayers.remove(layerKey)
            if (!_composedLayers.contains(layerKey)) {
                _composedLayers.add(layerKey)
            }
        } else {
            _composedLayers.remove(layerKey)
            if (!_hiddenLayers.contains(layerKey)) {
                _hiddenLayers.add(layerKey)
            }
        }
    }

    @Synchronized
    fun onLayerExited(layerKey: String) {
        _composedLayers.remove(layerKey)
        _hiddenLayers.remove(layerKey)
    }

    /**
     * Checks whether exactly one composed-and-drawn layer (matching [expectedLayerKey]) is visible.
     * Records an anomaly event if stale or unexpected drawn layers exist.
     * Zero allocations on the healthy path.
     */
    @Synchronized
    fun auditSettled(
        expectedLayerKey: String,
        expectedRouteId: String,
        styleKey: String,
        colorModeKey: String,
        motionLevelKey: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (_composedLayers.size == 1 && _composedLayers[0] == expectedLayerKey) {
            return true
        }
        val snapshot = _composedLayers.toList()
        recordEvent(
            LayerGuardEvent(
                timestampMillis = nowMillis,
                expectedRoute = expectedRouteId,
                composedRoutes = snapshot,
                styleKey = styleKey,
                colorModeKey = colorModeKey,
                motionLevelKey = motionLevelKey,
                reason = if (snapshot.size > 1) "Lapisan ganda (${snapshot.size})" else "Lapisan tidak cocok"
            )
        )
        // Drop stale layer tracking entries after recording
        _composedLayers.clear()
        if (snapshot.contains(expectedLayerKey)) {
            _composedLayers.add(expectedLayerKey)
        }
        return false
    }

    @Synchronized
    fun recordEvent(event: LayerGuardEvent) {
        ringBuffer[ringHead] = event
        ringHead = (ringHead + 1) % MAX_EVENTS
        if (ringCount < MAX_EVENTS) ringCount++
        if (diagnosticsObservers > 0) {
            rebuildEventsSnapshot()
        } else {
            eventsDirty = true
        }
    }

    private fun rebuildEventsSnapshot() {
        _events.clear()
        for (i in 0 until ringCount) {
            val idx = (ringHead - 1 - i + MAX_EVENTS) % MAX_EVENTS
            val item = ringBuffer[idx]
            if (item != null) _events.add(item)
        }
        eventsDirty = false
    }

    @Synchronized
    fun clearForTesting() {
        _composedLayers.clear()
        _hiddenLayers.clear()
        diagnosticsObservers = 0
        clearEvents()
    }

    @Synchronized
    fun clearEvents() {
        for (i in ringBuffer.indices) ringBuffer[i] = null
        ringHead = 0
        ringCount = 0
        eventsDirty = false
        _events.clear()
    }
}
