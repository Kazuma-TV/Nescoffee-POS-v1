package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.AppSettings
import com.example.data.reminder.ReminderScheduler
import com.example.ui.components.AppBannerData
import com.example.ui.components.AppJankMonitor
import com.example.ui.components.AppOverlayHost
import com.example.ui.components.AppScaffold
import com.example.ui.components.AppTransitionHost
import com.example.ui.components.LocalAppOverlayState
import com.example.ui.components.rememberResolvedHighContrast
import com.example.ui.karyawan.KaryawanViewModel
import com.example.ui.karyawan.PayoutDetailDialog
import com.example.ui.kas.KasViewModel
import com.example.ui.kasir.KasirViewModel
import com.example.ui.kasir.KasirWarningTarget
import com.example.ui.kasir.buildKasirWarnings
import com.example.ui.laporan.LaporanViewModel
import com.example.ui.navigation.AppNavigationController
import com.example.ui.navigation.AppRoute
import com.example.ui.navigation.AppTab
import com.example.ui.navigation.LegacyBridgeRouteContent
import com.example.ui.navigation.PanelLayerRules
import com.example.ui.navigation.ScreenEntry
import com.example.ui.navigation.SettingsPanelController
import com.example.ui.navigation.isSettingsPanelRoute
import com.example.ui.navigation.resolveNotificationTarget
import com.example.ui.pesanan.PesananViewModel
import com.example.ui.pengaturan.BackupViewModel
import com.example.ui.pengaturan.PengaturanViewModel
import com.example.ui.shell.ApaYangBerubahIntroSheet
import com.example.ui.shell.KelolaHubSummaries
import com.example.ui.shell.MainContainerScreen
import com.example.ui.shell.WarningsSheetContent
import com.example.ui.stok.StokViewModel
import com.example.ui.theme.AppTheme
import com.example.ui.theme.AppThemeProvider
import com.example.ui.theme.ColorMode
import com.example.ui.theme.ColorModeLogic
import com.example.ui.theme.EffectLevel
import com.example.ui.theme.MotionResolver
import com.example.ui.theme.ResolvedMotionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val pendingNavigateTarget = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingNavigateTarget.value = intent?.getStringExtra(ReminderScheduler.EXTRA_NAVIGATE_TARGET)
        val app = application as NescaffeeApp
        setContent {
            val target by pendingNavigateTarget
            val settings by app.settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
            val todayKey = remember(settings.cutoffHour) {
                com.example.util.BusinessCalendar.businessDayKey(System.currentTimeMillis(), settings.cutoffHour)
            }
            val dayOpen by remember(todayKey) {
                app.posRepository.observeDayOpen(todayKey)
            }.collectAsStateWithLifecycle(initialValue = null)
            val dailyClose by remember(todayKey) {
                app.posRepository.observeDailyClose(todayKey)
            }.collectAsStateWithLifecycle(initialValue = null)
            val isShiftOpen = if (settings.kasEnabled) {
                dayOpen != null && dailyClose == null
            } else {
                dailyClose == null
            }
            val keepScreenOnActive = settings.keepScreenOnWhenOpen && isShiftOpen
            KeepScreenAwakeEffect(enabled = keepScreenOnActive)
            val systemDark = isSystemInDarkTheme()
            val context = LocalContext.current
            val isLowRam = remember { MotionResolver.isLowRamDevice(context) }

            var nowMinute by remember { mutableIntStateOf(ColorModeLogic.currentMinuteOfDay()) }
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                        nowMinute = ColorModeLogic.currentMinuteOfDay()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(obs)
                onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
            }

            // Re-evaluate JADWAL dark mode while app is in the foreground
            LaunchedEffect(
                settings.appearance.colorMode,
                settings.appearance.scheduleStartMinute,
                settings.appearance.scheduleEndMinute
            ) {
                if (settings.appearance.colorMode == ColorMode.JADWAL) {
                    while (true) {
                        nowMinute = ColorModeLogic.currentMinuteOfDay()
                        val waitMs = ColorModeLogic.millisUntilNextBoundary(
                            settings.appearance.scheduleStartMinute,
                            settings.appearance.scheduleEndMinute
                        )
                        delay(waitMs)
                    }
                }
            }

            val isDark = ColorModeLogic.isDarkNow(
                colorMode = settings.appearance.colorMode,
                systemDark = systemDark,
                scheduleStartMinute = settings.appearance.scheduleStartMinute,
                scheduleEndMinute = settings.appearance.scheduleEndMinute,
                nowMinuteOfDay = nowMinute
            )
            val highContrast = rememberResolvedHighContrast(settings.appearance.contrast)
            val sysAnimScale = remember(settings.appearance.motion) { MotionResolver.readSystemAnimatorScale(context) }
            val resolvedMotion = MotionResolver.resolve(settings.appearance.motion, sysAnimScale)

            LaunchedEffect(resolvedMotion, settings.appearance.effects) {
                runCatching {
                    val powerManager = context.getSystemService(android.os.PowerManager::class.java)
                    val isPowerSave = powerManager?.isPowerSaveMode == true
                    val deviceTier = com.example.ui.theme.DeviceTierClassifier.detect(context)
                    val highRefreshAllowed = resolvedMotion == ResolvedMotionLevel.PENUH &&
                        settings.appearance.effects != EffectLevel.HEMAT &&
                        deviceTier != com.example.ui.theme.DeviceTier.LOW &&
                        !isPowerSave
                    val displayManager = context.getSystemService(android.hardware.display.DisplayManager::class.java)
                    val display = displayManager?.getDisplay(android.view.Display.DEFAULT_DISPLAY) ?: return@runCatching
                    val modes = display.supportedModes.map {
                        com.example.ui.theme.DisplayModeInfo(
                            modeId = it.modeId,
                            physicalWidth = it.physicalWidth,
                            physicalHeight = it.physicalHeight,
                            refreshRate = it.refreshRate
                        )
                    }
                    val targetModeId = com.example.ui.theme.DisplayModeSelector.selectPreferredModeId(
                        modes = modes,
                        currentModeId = display.mode.modeId,
                        highRefreshAllowed = highRefreshAllowed
                    )
                    if (targetModeId != null && targetModeId != window.attributes.preferredDisplayModeId) {
                        val lp = window.attributes
                        lp.preferredDisplayModeId = targetModeId
                        window.attributes = lp
                    }
                }
            }

            AppThemeProvider(
                settings = settings.appearance,
                isDark = isDark,
                highContrast = highContrast,
                resolvedMotionLevel = resolvedMotion,
                isLowRamDevice = isLowRam
            ) {
                AppOverlayHost {
                    NescaffeeRoot(
                        app = app,
                        settings = settings,
                        isCurrentlyDark = isDark,
                        resolvedMotion = resolvedMotion,
                        keepScreenOnActive = keepScreenOnActive,
                        navigateTarget = target,
                        onNavigateTargetConsumed = { pendingNavigateTarget.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingNavigateTarget.value = intent.getStringExtra(ReminderScheduler.EXTRA_NAVIGATE_TARGET)
    }

    @Composable
    private fun KeepScreenAwakeEffect(enabled: Boolean) {
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(enabled, lifecycleOwner) {
            fun applyFlag(active: Boolean) {
                if (active) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            applyFlag(enabled)
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                when (event) {
                    androidx.lifecycle.Lifecycle.Event.ON_RESUME -> applyFlag(enabled)
                    androidx.lifecycle.Lifecycle.Event.ON_STOP -> applyFlag(false)
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                applyFlag(false)
            }
        }
    }
}

@Composable
fun NescaffeeRoot(
    app: NescaffeeApp,
    settings: AppSettings,
    isCurrentlyDark: Boolean,
    resolvedMotion: ResolvedMotionLevel,
    keepScreenOnActive: Boolean = false,
    navigateTarget: String? = null,
    onNavigateTargetConsumed: () -> Unit = {}
) {
    val navController = remember { AppNavigationController(AppTab.KASIR) }
    val panelController = remember { SettingsPanelController() }
    val activeTab = navController.activeTab
    val currentRoute: AppRoute? = navController.currentRoute
    var savedTabName by rememberSaveable { mutableStateOf(AppTab.KASIR.name) }
    var activeBanner by remember { mutableStateOf<com.example.data.qris.QrisIncomingBanner?>(null) }
    var unseenCrash by remember { mutableStateOf<com.example.util.CrashLogRecord?>(null) }
    LaunchedEffect(app) {
        unseenCrash = withContext(Dispatchers.IO) {
            runCatching { com.example.util.LocalCrashLogger.latestUnseen(app) }.getOrNull()
        }
    }
    var showCrashDialog by remember { mutableStateOf(false) }
    var introAttempted by rememberSaveable { mutableStateOf(false) }

    val clipboard = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val overlayState = LocalAppOverlayState.current
    val scope = rememberCoroutineScope()

    // Restore tab selection after process recreation without transition
    LaunchedEffect(Unit) {
        val restoredTab = runCatching { AppTab.valueOf(savedTabName) }.getOrDefault(AppTab.KASIR)
        if (navController.currentRoute == null && navController.activeTab != restoredTab) {
            navController.restoreTabImmediate(restoredTab)
        }
    }

    LaunchedEffect(activeTab) {
        savedTabName = activeTab.name
    }

    // Owner-scoped overlay cleanup whenever the top screen changes
    val currentLayerKey = if (currentRoute != null) {
        navController.topEntry.layerKey
    } else if (!PanelLayerRules.isMainLayerDrawn(panelController.progress)) {
        panelController.topLayerKey
    } else {
        PanelLayerRules.MAIN_CONTAINER_LAYER_KEY
    }
    LaunchedEffect(currentLayerKey) {
        overlayState.onOwnerScreenChanged(currentLayerKey)
    }

    fun openSettingsRoute(route: AppRoute?) {
        if (navController.currentRoute != null) {
            navController.clearToRoot()
        }
        panelController.requestOpen(route)
    }

    fun pushRoute(route: AppRoute) {
        if (route.isSettingsPanelRoute()) {
            openSettingsRoute(route)
        } else {
            navController.push(route)
        }
    }

    fun popRoute() {
        navController.pop()
    }

    fun navigateToTabAndRoute(tab: AppTab, route: AppRoute? = null) {
        if (route != null && route.isSettingsPanelRoute()) {
            openSettingsRoute(route)
            return
        }
        panelController.onSettledClosed()
        navController.navigateToTarget(tab, route)
    }

    // One-time non-blocking "Apa yang berubah" intro after update
    LaunchedEffect(settings.whatNewIntroSeen) {
        if (!settings.whatNewIntroSeen && !introAttempted) {
            introAttempted = true
            delay(450L)
            overlayState.showSheet(twoDetents = false, ownerKey = currentLayerKey) { dismiss ->
                ApaYangBerubahIntroSheet(
                    onOpenDetails = {
                        dismiss()
                        scope.launch { app.settingsRepository.setWhatNewIntroSeen(true) }
                        openSettingsRoute(AppRoute.ApaYangBerubah)
                    },
                    onSkip = {
                        dismiss()
                        scope.launch { app.settingsRepository.setWhatNewIntroSeen(true) }
                    }
                )
            }
        }
    }

    // Jank safety net: suggests "Aktifkan efek hemat?" once if frames > 32ms exceed 10% over 3s
    AppJankMonitor(
        enabled = resolvedMotion == ResolvedMotionLevel.PENUH &&
            settings.appearance.effects != EffectLevel.HEMAT &&
            !settings.appearance.jankHintDismissed,
        onJankDetected = {
            scope.launch {
                app.settingsRepository.setJankHintDismissed(true)
                overlayState.showBanner(
                    AppBannerData(
                        message = "Animasi terasa lambat. Aktifkan efek hemat?",
                        actionLabel = "Aktifkan",
                        onAction = {
                            scope.launch {
                                app.settingsRepository.setAppearance(
                                    settings.appearance.copy(effects = EffectLevel.HEMAT, jankHintDismissed = true)
                                )
                            }
                        },
                        isWarning = true,
                        durationMs = 5_000L
                    )
                )
            }
        }
    )

    // Notification tap targets re-pointed to 4-tab + slide-over Settings panel IA
    LaunchedEffect(navigateTarget) {
        val resolved = resolveNotificationTarget(navigateTarget) ?: return@LaunchedEffect
        if (resolved.openSettingsPanel) {
            openSettingsRoute(resolved.route)
        } else {
            navigateToTabAndRoute(resolved.tab ?: navController.activeTab, resolved.route)
        }
        onNavigateTargetConsumed()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                app.qrisNotificationPipeline.isAppInForeground = true
                scope.launch(Dispatchers.IO) {
                    app.qrisNotificationPipeline.requestRebindIfGranted()
                }
                app.snapshotManager.maybeRunDailySnapshotOnResume()
            } else if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
                app.qrisNotificationPipeline.isAppInForeground = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            app.qrisNotificationPipeline.isAppInForeground = false
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(app.qrisNotificationPipeline) {
        app.qrisNotificationPipeline.bannerEvents.collect { banner ->
            activeBanner = banner
        }
    }

    LaunchedEffect(activeBanner) {
        if (activeBanner != null) {
            delay(4_000L)
            activeBanner = null
        }
    }

    var pendingOpenOrderId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingOpenExpenseId by rememberSaveable { mutableStateOf<Long?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(settings.qrisSoundEnabled, settings.qrisReliableModeEnabled) {
        com.example.data.qris.QrisKeepAliveService.syncState(
            app,
            qrisSoundEnabled = settings.qrisSoundEnabled,
            reliableModeEnabled = settings.qrisReliableModeEnabled
        )
    }

    val kasirViewModel: KasirViewModel = viewModel(
        factory = KasirViewModel.Factory(app.posRepository, app.settingsRepository)
    )
    val stokViewModel: StokViewModel = viewModel(
        factory = StokViewModel.Factory(app.posRepository, app.settingsRepository)
    )
    val kasViewModel: KasViewModel = viewModel(
        factory = KasViewModel.Factory(app.posRepository, app.settingsRepository)
    )
    val laporanViewModel: LaporanViewModel = viewModel(
        factory = LaporanViewModel.Factory(app, app.posRepository, app.settingsRepository)
    )
    val pengaturanViewModel: PengaturanViewModel = viewModel(
        factory = PengaturanViewModel.Factory(app, app.posRepository, app.settingsRepository, app.backupSerializer)
    )
    val backupViewModel: BackupViewModel = viewModel(
        factory = BackupViewModel.Factory(
            app.posRepository,
            app.settingsRepository,
            app.firebaseAuthHelper,
            app.firestoreBackupRepository,
            app.backupDiagnosticsStore
        )
    )
    val karyawanViewModel: KaryawanViewModel = viewModel(
        factory = KaryawanViewModel.Factory(app.posRepository, app.settingsRepository)
    )
    val pesananViewModel: PesananViewModel = viewModel(
        factory = PesananViewModel.Factory(app.posRepository, app.settingsRepository)
    )

    val kasirUiState by kasirViewModel.uiState.collectAsStateWithLifecycle()
    val stokUiState by stokViewModel.uiState.collectAsStateWithLifecycle()
    val kasUiState by kasViewModel.uiState.collectAsStateWithLifecycle()
    val laporanUiState by laporanViewModel.uiState.collectAsStateWithLifecycle()
    val karyawanUiState by karyawanViewModel.uiState.collectAsStateWithLifecycle()
    val isListenerConnected by app.qrisNotificationPipeline.isListenerConnected.collectAsStateWithLifecycle()

    val warnings = remember(
        kasirUiState.backupWarning,
        kasirUiState.snapshotWarning,
        settings.qrisSoundEnabled,
        isListenerConnected
    ) {
        buildKasirWarnings(
            backupWarning = kasirUiState.backupWarning,
            snapshotWarning = kasirUiState.snapshotWarning,
            qrisSoundEnabled = settings.qrisSoundEnabled,
            listenerConnected = isListenerConnected
        )
    }

    val kelolaSummaries = remember(
        kasirUiState.menuItems,
        laporanUiState.expenses,
        laporanUiState.totalExpense,
        stokUiState.activeIngredients,
        stokUiState.forecastsByIngredientId,
        kasUiState.cashBalance,
        kasUiState.qrisBalance,
        karyawanUiState.activeEmployees
    ) {
        val lowCount = stokUiState.activeIngredients.count { ing ->
            val minStock = ing.minStockMilli
            val daysRem = stokUiState.forecastsByIngredientId[ing.id]?.daysRemaining
            ing.stockQtyMilli <= 0L ||
                (minStock != null && ing.stockQtyMilli <= minStock) ||
                (daysRem != null && daysRem <= 3)
        }
        KelolaHubSummaries(
            menuCount = kasirUiState.menuItems.size,
            expenseTotalToday = laporanUiState.totalExpense,
            expenseCountToday = laporanUiState.expenses.size,
            ingredientCount = stokUiState.activeIngredients.size,
            lowStockCount = lowCount,
            kasCashBalance = kasUiState.cashBalance,
            kasQrisBalance = kasUiState.qrisBalance,
            activeEmployeeCount = karyawanUiState.activeEmployees.size
        )
    }

    fun openWarningsSheet() {
        overlayState.showSheet(twoDetents = false, ownerKey = currentLayerKey) { dismiss ->
            WarningsSheetContent(
                warnings = warnings,
                onAction = { target ->
                    dismiss()
                    when (target) {
                        KasirWarningTarget.BACKUP -> openSettingsRoute(AppRoute.Backup)
                        KasirWarningTarget.SALINAN_LOKAL -> openSettingsRoute(AppRoute.SalinanLokal)
                        KasirWarningTarget.SUARA_QRIS -> openSettingsRoute(AppRoute.SuaraQris)
                    }
                },
                onDismiss = dismiss
            )
        }
    }

    val stateHolder = rememberSaveableStateHolder()
    val colors = AppTheme.colors
    val expectedLayerOverride = PanelLayerRules.expectedDrawnLayerKey(
        rootCurrentRoute = currentRoute,
        rootLayerKey = navController.topEntry.layerKey,
        panelProgress = panelController.progress,
        panelTopLayerKey = panelController.topLayerKey
    )
    val isPanelActive = currentRoute == null && (
        panelController.isOpen || panelController.subStack.isNotEmpty() || panelController.progress > 0.01f
        )

    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = colors.onBackground,
                    contentColor = colors.background,
                    actionColor = colors.primary
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AppTransitionHost(
                navController = navController,
                useSingleRootContainer = true,
                expectedLayerKeyOverride = expectedLayerOverride,
                isRootOverlayActive = isPanelActive,
                modifier = Modifier.fillMaxSize()
            ) { entry, _ ->
                stateHolder.SaveableStateProvider(
                    key = if (entry is ScreenEntry.Tab) PanelLayerRules.MAIN_CONTAINER_LAYER_KEY else entry.saveKey
                ) {
                    when (entry) {
                        is ScreenEntry.Tab -> MainContainerScreen(
                            app = app,
                            settings = settings,
                            isCurrentlyDark = isCurrentlyDark,
                            navController = navController,
                            panelController = panelController,
                            snackbarHostState = snackbarHostState,
                            kasirViewModel = kasirViewModel,
                            pesananViewModel = pesananViewModel,
                            laporanViewModel = laporanViewModel,
                            stokViewModel = stokViewModel,
                            kasViewModel = kasViewModel,
                            pengaturanViewModel = pengaturanViewModel,
                            backupViewModel = backupViewModel,
                            karyawanViewModel = karyawanViewModel,
                            warnings = warnings,
                            kelolaSummaries = kelolaSummaries,
                            isListenerConnected = isListenerConnected,
                            keepScreenOnActive = keepScreenOnActive,
                            pendingOpenOrderId = pendingOpenOrderId,
                            onOrderSourceOpened = { pendingOpenOrderId = null },
                            pendingOpenExpenseId = pendingOpenExpenseId,
                            onExpenseSourceOpened = { pendingOpenExpenseId = null },
                            onOpenWarnings = ::openWarningsSheet,
                            onPushRootRoute = ::pushRoute,
                            onOpenOrderSource = { orderId ->
                                pendingOpenOrderId = orderId
                                navigateToTabAndRoute(AppTab.PESANAN, null)
                            },
                            onOpenExpenseSource = { expenseId ->
                                pendingOpenExpenseId = expenseId
                                navigateToTabAndRoute(AppTab.LAPORAN, null)
                            },
                            onOpenPayrollPayoutSource = { payoutId ->
                                karyawanViewModel.openPayoutDetail(payoutId, readOnly = true)
                            }
                        )

                        is ScreenEntry.Route -> LegacyBridgeRouteContent(
                            route = entry.route,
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
                            onPop = ::popRoute,
                            onNavigate = ::pushRoute,
                            onOpenOrderSource = { orderId ->
                                pendingOpenOrderId = orderId
                                navigateToTabAndRoute(AppTab.PESANAN, null)
                            },
                            onOpenExpenseSource = { expenseId ->
                                pendingOpenExpenseId = expenseId
                                navigateToTabAndRoute(AppTab.LAPORAN, null)
                            },
                            onOpenPayrollPayoutSource = { payoutId ->
                                karyawanViewModel.openPayoutDetail(payoutId, readOnly = true)
                            }
                        )
                    }
                }
            }

            // Non-blocking foreground top banner for incoming QRIS payments
            activeBanner?.let { banner ->
                Surface(
                    onClick = { activeBanner = null },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("foreground_qris_banner"),
                    shape = AppTheme.shapes.card,
                    color = if (banner.isSimulation) colors.warningContainer else colors.successContainer,
                    border = BorderStroke(
                        2.dp,
                        if (banner.isSimulation) colors.warning else colors.success
                    )
                ) {
                    Text(
                        text = banner.message,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (banner.isSimulation) colors.warning else colors.success,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            }
            // Non-blocking top banner when a previous crash log was recorded locally
            unseenCrash?.let { crash ->
                if (activeBanner == null) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("local_crash_banner"),
                        shape = AppTheme.shapes.card,
                        color = colors.dangerContainer,
                        border = BorderStroke(1.5.dp, colors.danger)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Aplikasi sempat berhenti",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.danger
                            )
                            Text(
                                text = crash.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurface,
                                maxLines = 2
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(
                                    onClick = { showCrashDialog = true },
                                    modifier = Modifier.testTag("local_crash_banner_view")
                                ) {
                                    Text("Lihat", color = colors.danger, fontWeight = FontWeight.Bold)
                                }
                                TextButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(crash.fullText))
                                        com.example.util.LocalCrashLogger.markSeen(app, crash.fileName)
                                        unseenCrash = null
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Crash log disalin", duration = SnackbarDuration.Short)
                                        }
                                    },
                                    modifier = Modifier.testTag("local_crash_banner_copy")
                                ) {
                                    Text("Salin", color = colors.primary, fontWeight = FontWeight.Bold)
                                }
                                TextButton(
                                    onClick = {
                                        com.example.util.LocalCrashLogger.markSeen(app, crash.fileName)
                                        unseenCrash = null
                                    },
                                    modifier = Modifier.testTag("local_crash_banner_dismiss")
                                ) {
                                    Text("Tutup", color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCrashDialog) {
        val crash = unseenCrash
        if (crash != null) {
            AlertDialog(
                onDismissRequest = { showCrashDialog = false },
                containerColor = colors.background,
                title = { Text("Aplikasi sempat berhenti") },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = crash.fullText,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurface
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(crash.fullText))
                        com.example.util.LocalCrashLogger.markSeen(app, crash.fileName)
                        showCrashDialog = false
                        unseenCrash = null
                        scope.launch {
                            snackbarHostState.showSnackbar("Crash log disalin", duration = SnackbarDuration.Short)
                        }
                    }) {
                        Text("Salin", color = colors.primary, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        com.example.util.LocalCrashLogger.markSeen(app, crash.fileName)
                        showCrashDialog = false
                        unseenCrash = null
                    }) {
                        Text("Tutup")
                    }
                }
            )
        }
    }

    // Dismiss stray read-only payout detail when navigating away from Kas/Karyawan
    LaunchedEffect(currentRoute) {
        if (currentRoute != AppRoute.Karyawan && currentRoute != AppRoute.Kas && karyawanUiState.payoutDetail != null) {
            karyawanViewModel.dismissPayoutDetail()
        }
    }

    if (currentRoute == AppRoute.Kas) {
        karyawanUiState.payoutDetail?.let { detail ->
            PayoutDetailDialog(
                detail = detail,
                onUpdateNote = {},
                onVoid = {},
                onDismiss = karyawanViewModel::dismissPayoutDetail
            )
        }
    }
}
