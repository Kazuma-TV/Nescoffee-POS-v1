package com.example.ui.kasir

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrightnessHigh
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.motion.SheetInitialDetent
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.OrderWithLines
import com.example.ui.components.AppBadge
import com.example.ui.components.AppBannerData
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppCard
import com.example.ui.components.AppChip
import com.example.ui.components.AppEmptyState
import com.example.ui.components.AppGlassBox
import com.example.ui.components.AppHapticType
import com.example.ui.components.AppMoneyText
import com.example.ui.components.LocalAppOverlayState
import com.example.ui.components.appPressScale
import com.example.ui.components.rememberAppHaptics
import com.example.ui.motion.AnimatedChevronCloseIcon
import com.example.ui.motion.MotionTokens
import com.example.ui.shell.WarningsPill
import com.example.ui.shell.WarningsSheetContent
import com.example.ui.theme.AppStyle
import com.example.ui.theme.AppTheme
import com.example.util.formatDayMonth
import com.example.util.formatOrderNumber
import com.example.util.formatRupiah
import kotlinx.coroutines.launch

@Composable
fun NewKasirScreen(
    viewModel: KasirViewModel,
    snackbarHostState: SnackbarHostState,
    onNavigateToBackup: () -> Unit,
    onNavigateToQrisSettings: () -> Unit,
    onEditOrder: (Long) -> Unit = {},
    onNavigateToSuaraQrisSettings: () -> Unit = {},
    onNavigateToSalinanLokal: () -> Unit = {},
    qrisNotificationPipeline: com.example.data.qris.QrisNotificationPipeline? = null,
    keepScreenOnActive: Boolean = false,
    headerTrailingSpace: androidx.compose.ui.unit.Dp = 0.dp,
    reselectCounter: Int = 0,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()
    val overlayState = LocalAppOverlayState.current
    val haptics = rememberAppHaptics()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing

    val listenerConnected = qrisNotificationPipeline?.isListenerConnected
        ?.collectAsStateWithLifecycle()?.value ?: false

    var cartSheetOpen by remember { mutableStateOf(false) }
    var paymentSheetOpen by remember { mutableStateOf(false) }
    var qrisTabActive by remember { mutableStateOf(false) }
    var qrisOpenedAt by remember { mutableStateOf(0L) }
    var matchedNotifId by remember { mutableStateOf<Long?>(null) }
    var matchedAmount by remember { mutableStateOf<Long?>(null) }
    var autoConfirmCancelled by remember { mutableStateOf(false) }
    var autoConfirmProgress by remember { mutableStateOf<Float?>(null) }
    var autoConfirmSecondsLeft by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(overlayState.activeSheet) {
        if (overlayState.activeSheet == null && cartSheetOpen) {
            cartSheetOpen = false
        }
    }

    val warnings = remember(
        uiState.backupWarning,
        uiState.snapshotWarning,
        uiState.settings.qrisSoundEnabled,
        listenerConnected
    ) {
        buildKasirWarnings(
            backupWarning = uiState.backupWarning,
            snapshotWarning = uiState.snapshotWarning,
            qrisSoundEnabled = uiState.settings.qrisSoundEnabled,
            listenerConnected = listenerConnected
        )
    }

    val cartQtyMap = remember(uiState.cartLines) { uiState.cartQtyByMenuId }

    // QRIS live notification matching & auto-confirm countdown
    LaunchedEffect(paymentSheetOpen, qrisTabActive, uiState.totalCartAmount) {
        if (paymentSheetOpen && qrisTabActive) {
            qrisOpenedAt = System.currentTimeMillis()
        } else {
            matchedNotifId?.let { qrisNotificationPipeline?.releaseClaimedNotification(it) }
            matchedNotifId = null
            matchedAmount = null
            autoConfirmCancelled = false
            autoConfirmProgress = null
            autoConfirmSecondsLeft = null
        }
    }

    LaunchedEffect(qrisNotificationPipeline, paymentSheetOpen, qrisTabActive, uiState.totalCartAmount, qrisOpenedAt) {
        val pipeline = qrisNotificationPipeline ?: return@LaunchedEffect
        if (!paymentSheetOpen || !qrisTabActive || qrisOpenedAt <= 0L) return@LaunchedEffect
        pipeline.livePayments.collect { incoming ->
            if (matchedNotifId != null) return@collect
            if (incoming.amount == uiState.totalCartAmount &&
                incoming.receivedAt >= qrisOpenedAt &&
                pipeline.tryClaimNotificationForSheet(incoming.notificationId)
            ) {
                matchedNotifId = incoming.notificationId
                matchedAmount = incoming.amount
                autoConfirmCancelled = false
            }
        }
    }

    LaunchedEffect(matchedNotifId, uiState.settings.qrisAutoConfirmEnabled, autoConfirmCancelled, paymentSheetOpen) {
        if (paymentSheetOpen && matchedNotifId != null && uiState.settings.qrisAutoConfirmEnabled && !autoConfirmCancelled) {
            val totalMs = 3_000L
            val stepMs = 100L
            var elapsed = 0L
            while (elapsed < totalMs) {
                autoConfirmProgress = 1f - (elapsed.toFloat() / totalMs.toFloat())
                autoConfirmSecondsLeft = (((totalMs - elapsed) + 999L) / 1000L).toInt().coerceAtLeast(1)
                kotlinx.coroutines.delay(stepMs)
                elapsed += stepMs
            }
            autoConfirmProgress = 0f
            autoConfirmSecondsLeft = 0
            viewModel.submitQrisPayment(matchedNotifId)
        } else {
            autoConfirmProgress = null
            autoConfirmSecondsLeft = null
        }
    }

    fun openPaymentSheet() {
        cartSheetOpen = false
        paymentSheetOpen = true
        overlayState.showSheet(
            twoDetents = false,
            initialDetent = SheetInitialDetent.LARGE,
            allowMediumDetent = false,
            forceLargeOnly = true,
            autoExpandOnIme = true,
            largeDetentFraction = MotionTokens.SheetPaymentDetentFraction,
            onDismissed = {
                matchedNotifId?.let { qrisNotificationPipeline?.releaseClaimedNotification(it) }
                paymentSheetOpen = false
                qrisTabActive = false
            }
        ) { dismiss ->
            val current by viewModel.uiState.collectAsStateWithLifecycle()
            NewPaymentSheetContent(
                totalAmount = current.totalCartAmount,
                totalCups = current.totalCartCups,
                qrisMode = current.settings.qrisMode,
                qrisImagePath = current.settings.qrisImagePath,
                qrisPayload = current.settings.qrisPayload,
                isSubmitting = current.isCheckingOut,
                onPayTunai = viewModel::submitCashPayment,
                onPayQris = { viewModel.submitQrisPayment(matchedNotifId) },
                onOpenSettingsForQris = {
                    matchedNotifId?.let { qrisNotificationPipeline?.releaseClaimedNotification(it) }
                    paymentSheetOpen = false
                    qrisTabActive = false
                    dismiss()
                    onNavigateToQrisSettings()
                },
                onDismiss = {
                    matchedNotifId?.let { qrisNotificationPipeline?.releaseClaimedNotification(it) }
                    paymentSheetOpen = false
                    qrisTabActive = false
                    dismiss()
                },
                onQrisTabActiveChanged = { qrisTabActive = it },
                matchedNotificationAmount = matchedAmount,
                autoConfirmProgress = autoConfirmProgress,
                autoConfirmSecondsLeft = autoConfirmSecondsLeft,
                onCancelAutoConfirm = { autoConfirmCancelled = true }
            )
        }
    }

    fun openCartSheet() {
        if (uiState.totalCartCups <= 0) return
        cartSheetOpen = true
        overlayState.showSheet(
            twoDetents = false,
            initialDetent = SheetInitialDetent.LARGE,
            allowMediumDetent = false,
            forceLargeOnly = true,
            onDismissed = {
                cartSheetOpen = false
            }
        ) { dismiss ->
            val current by viewModel.uiState.collectAsStateWithLifecycle()
            NewCartSheetContent(
                cartLines = current.cartLines,
                menuItemsById = current.menuItems.associateBy { it.item.id },
                variantGroupsById = current.variantGroupsById,
                totalCups = current.totalCartCups,
                totalAmount = current.totalCartAmount,
                onIncrement = viewModel::incrementCartLine,
                onDecrement = viewModel::decrementCartLine,
                onDelete = viewModel::deleteCartLine,
                onSelectVariantOption = viewModel::selectVariantOption,
                onPayClick = {
                    cartSheetOpen = false
                    openPaymentSheet()
                },
                onDismiss = {
                    cartSheetOpen = false
                    dismiss()
                },
                promoEnabled = current.settings.promoEnabled,
                promoEvaluation = current.promoEvaluation,
                onDisablePromo = viewModel::disablePromo,
                onDuplicateLastOrder = {
                    cartSheetOpen = false
                    dismiss()
                    viewModel.duplicateLastOrder()
                }
            )
        }
    }

    LaunchedEffect(event) {
        val currentEvent = event ?: return@LaunchedEffect
        viewModel.consumeEvent()
        when (currentEvent) {
            is KasirEvent.OrderCompletedSnackbar -> {
                if (colors.style == AppStyle.MATERIAL3) {
                    val res = snackbarHostState.showSnackbar(
                        message = "Pesanan ${formatOrderNumber(currentEvent.orderNumber)} selesai",
                        actionLabel = "Urungkan",
                        duration = SnackbarDuration.Short
                    )
                    if (res == SnackbarResult.ActionPerformed) viewModel.undoOrderCompleted(currentEvent.orderId)
                } else {
                    overlayState.showBanner(
                        AppBannerData(
                            message = "Pesanan ${formatOrderNumber(currentEvent.orderNumber)} selesai",
                            actionLabel = "Urungkan",
                            onAction = { viewModel.undoOrderCompleted(currentEvent.orderId) }
                        )
                    )
                }
            }
            is KasirEvent.CartLineRemovedSnackbar -> {
                if (colors.style == AppStyle.MATERIAL3) {
                    val res = snackbarHostState.showSnackbar(
                        message = "${currentEvent.removedLine.line.itemName} dihapus",
                        actionLabel = "Urungkan",
                        duration = SnackbarDuration.Short
                    )
                    if (res == SnackbarResult.ActionPerformed) viewModel.undoRemoveCartLine(currentEvent.removedLine)
                } else {
                    overlayState.showBanner(
                        AppBannerData(
                            message = "${currentEvent.removedLine.line.itemName} dihapus",
                            actionLabel = "Urungkan",
                            onAction = { viewModel.undoRemoveCartLine(currentEvent.removedLine) }
                        )
                    )
                }
            }
            is KasirEvent.PaymentSuccess -> {
                paymentSheetOpen = false
                cartSheetOpen = false
                qrisTabActive = false
                overlayState.showSheet(twoDetents = false) { dismiss ->
                    PaymentSuccessSheetContent(
                        event = currentEvent,
                        onShareReceiptPng = if (currentEvent.orderId > 0L) {
                            {
                                scope.launch {
                                    val loaded = viewModel.getOrderWithLinesById(currentEvent.orderId)
                                    if (loaded == null) {
                                        overlayState.showBanner(
                                            AppBannerData(message = "Data pesanan tidak ditemukan.", isWarning = true)
                                        )
                                    } else {
                                        val data = com.example.data.report.ReceiptImageRenderer.buildReceiptData(
                                            boothName = uiState.settings.boothName,
                                            orderWithLines = loaded
                                        )
                                        overlayState.showSheet(
                                            twoDetents = false,
                                            initialDetent = SheetInitialDetent.LARGE,
                                            allowMediumDetent = false,
                                            forceLargeOnly = true
                                        ) { closePreview ->
                                            com.example.ui.components.ReceiptPreviewSheetContent(
                                                receiptData = data,
                                                onDismiss = closePreview
                                            )
                                        }
                                    }
                                }
                            }
                        } else null,
                        onNewOrder = dismiss
                    )
                }
            }
            is KasirEvent.InfoMessage -> {
                overlayState.showBanner(
                    AppBannerData(message = currentEvent.message)
                )
            }
            is KasirEvent.ErrorMessage -> {
                overlayState.showBanner(
                    AppBannerData(message = currentEvent.message, isWarning = true)
                )
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        // Compact Header
        AppGlassBox(
            shape = androidx.compose.ui.graphics.RectangleShape,
            applyBorder = false,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenPadding, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = uiState.settings.boothName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Small backup & QRIS sound status dots
                        val backupOk = uiState.backupWarning == BackupWarningState.NONE
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (backupOk) colors.success else colors.warning)
                        )
                        if (uiState.settings.qrisSoundEnabled) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (listenerConnected) colors.primary else colors.danger)
                            )
                        }
                        if (keepScreenOnActive) {
                            Icon(
                                imageVector = Icons.Outlined.BrightnessHigh,
                                contentDescription = "Layar tetap nyala aktif",
                                tint = colors.primary,
                                modifier = Modifier
                                    .size(14.dp)
                                    .testTag("keep_screen_on_indicator")
                            )
                        }
                    }
                    if (uiState.todayBusinessDate.isNotBlank()) {
                        Text(
                            text = formatDayMonth(uiState.todayBusinessDate),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (uiState.settings.kasEnabled && uiState.todayDayOpen == null) {
                        AppButton(
                            text = "Buka kasir",
                            onClick = {
                                overlayState.showDialog { dismiss ->
                                    NewBukaKasirDialogContent(
                                        expectedCash = uiState.expectedKasCash,
                                        expectedQris = uiState.expectedKasQris,
                                        onConfirm = { cCash, cQris, note, createCorr ->
                                            viewModel.recordDayOpen(cCash, cQris, note, createCorr)
                                            dismiss()
                                        },
                                        onDismiss = dismiss
                                    )
                                }
                            },
                            variant = AppButtonVariant.SECONDARY,
                            modifier = Modifier.testTag("buka_kasir_header_button")
                        )
                    }
                    WarningsPill(
                        warningCount = warnings.size,
                        onClick = {
                            overlayState.showSheet(twoDetents = false) { dismiss ->
                                WarningsSheetContent(
                                    warnings = warnings,
                                    onAction = { target ->
                                        when (target) {
                                            KasirWarningTarget.BACKUP -> onNavigateToBackup()
                                            KasirWarningTarget.SALINAN_LOKAL -> onNavigateToSalinanLokal()
                                            KasirWarningTarget.SUARA_QRIS -> onNavigateToSuaraQrisSettings()
                                        }
                                    },
                                    onDismiss = dismiss
                                )
                            }
                        }
                    )
                    if (headerTrailingSpace > 0.dp) {
                        Spacer(Modifier.width(headerTrailingSpace))
                    }
                }
            }
        }

        // Category chips
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = spacing.screenPadding, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            item(key = "cat_all") {
                AppChip(
                    label = "Semua",
                    selected = uiState.selectedCategoryId == null,
                    onClick = { viewModel.selectCategory(null) },
                    testTag = "category_chip_all"
                )
            }
            items(uiState.categories, key = { it.id }) { cat ->
                AppChip(
                    label = cat.name,
                    selected = uiState.selectedCategoryId == cat.id,
                    onClick = { viewModel.selectCategory(cat.id) },
                    testTag = "category_chip_${cat.id}"
                )
            }
            item(key = "action_duplicate_last") {
                Surface(
                    onClick = {
                        haptics.perform(AppHapticType.LIGHT_IMPACT)
                        viewModel.duplicateLastOrder()
                    },
                    shape = AppTheme.shapes.pill,
                    color = colors.surfaceAlt,
                    border = AppTheme.borders.cardStroke(colors.outlineVariant),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("btn_duplicate_last_order")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Replay,
                            contentDescription = "Ulang pesanan terakhir",
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Ulang terakhir",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.primary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 2-Column menu grid
        if (uiState.filteredMenuItems.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                AppEmptyState(
                    icon = Icons.Outlined.RestaurantMenu,
                    message = "Belum ada menu di kategori ini."
                )
            }
        } else {
            val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
            LaunchedEffect(reselectCounter) {
                if (reselectCounter > 0) gridState.animateScrollToItem(0)
            }
            val kasirCols = uiState.settings.appearance.clampedKasirColumns()
            val showStockBadges = uiState.settings.stockEnabled && uiState.settings.appearance.showStockBadge
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(kasirCols),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("kasir_menu_grid"),
                contentPadding = PaddingValues(
                    start = spacing.screenPadding,
                    end = spacing.screenPadding,
                    top = 6.dp,
                    bottom = 12.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.md)
            ) {
                items(
                    items = uiState.filteredMenuItems,
                    key = { it.item.id },
                    contentType = { "menu_tile" }
                ) { item ->
                    val estCups = if (showStockBadges) uiState.estimatedCupsByMenuId[item.item.id] else null
                    val isPromo = uiState.settings.promoEnabled && item.item.id in uiState.promoMenuItemIds
                    val qtyInCart = cartQtyMap[item.item.id] ?: 0
                    MenuTile(
                        item = item,
                        estimatedCups = estCups,
                        isPromo = isPromo,
                        qtyInCart = qtyInCart,
                        onTap = {
                            haptics.perform(AppHapticType.LIGHT_IMPACT)
                            viewModel.addMenuItem(item)
                        },
                        onLongPress = {
                            haptics.perform(AppHapticType.SELECTION)
                            overlayState.showSheet(
                                twoDetents = false,
                                initialDetent = SheetInitialDetent.MEDIUM,
                                autoExpandOnIme = true
                            ) { dismiss ->
                                QuickVariantSheetContent(
                                    item = item,
                                    onAdd = { picked ->
                                        viewModel.addMenuItemWithVariants(item, picked)
                                        haptics.perform(AppHapticType.LIGHT_IMPACT)
                                        dismiss()
                                    },
                                    onDismiss = dismiss
                                )
                            }
                        }
                    )
                }
            }
        }

        // Promo hint strip
        val promoHint = uiState.promoEvaluation?.hints?.firstOrNull()?.message
        if (uiState.settings.promoEnabled && !promoHint.isNullOrBlank()) {
            Surface(
                color = colors.primaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenPadding, vertical = 4.dp),
                shape = AppTheme.shapes.pill
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Outlined.LocalOffer,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = promoHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onPrimaryContainer,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Compact "Berjalan (n)" strip
        if (uiState.activeOrders.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Berjalan (${uiState.activeOrders.size})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = spacing.screenPadding)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = spacing.screenPadding),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(uiState.activeOrders, key = { it.order.id }) { order ->
                        BerjalanOrderChip(
                            order = order,
                            onComplete = {
                                haptics.perform(AppHapticType.LIGHT_IMPACT)
                                viewModel.markOrderCompleted(order)
                            },
                            onEdit = { onEditOrder(order.order.id) }
                        )
                    }
                }
            }
        }

        // Bottom Cart Dock (tap or swipe up on summary area to open Cart sheet)
        val hasItems = uiState.totalCartCups > 0
        AppGlassBox(
            shape = AppTheme.shapes.card,
            isMoneyCard = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenPadding, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 56.dp)
                        .clip(AppTheme.shapes.button)
                        .pointerInput(hasItems) {
                            if (!hasItems) return@pointerInput
                            var dragSum = 0f
                            detectVerticalDragGestures(
                                onDragStart = { dragSum = 0f },
                                onVerticalDrag = { change, dragAmount ->
                                    dragSum += dragAmount
                                    if (dragSum < -28f) {
                                        change.consume()
                                        dragSum = 0f
                                        haptics.perform(AppHapticType.SELECTION)
                                        openCartSheet()
                                    }
                                }
                            )
                        }
                        .combinedClickable(
                            enabled = hasItems,
                            onClick = {
                                haptics.perform(AppHapticType.SELECTION)
                                openCartSheet()
                            }
                        )
                        .padding(horizontal = 6.dp)
                        .testTag("bottom_cart_summary"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ShoppingBag,
                        contentDescription = "Keranjang",
                        tint = if (hasItems) colors.primary else colors.onSurfaceVariant
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        val sub = when {
                            !hasItems -> "Ketuk menu untuk mulai"
                            uiState.totalPromoDiscount > 0L -> "${uiState.totalCartCups} cup • Hemat ${formatRupiah(uiState.totalPromoDiscount)}"
                            else -> "${uiState.totalCartCups} cup • Ketuk / geser"
                        }
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (uiState.totalPromoDiscount > 0L) colors.success else colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        AppMoneyText(
                            amount = uiState.totalCartAmount,
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp),
                            color = colors.onSurface
                        )
                    }
                    if (hasItems) {
                        Spacer(Modifier.weight(1f))
                        AnimatedChevronCloseIcon(
                            atEnd = cartSheetOpen,
                            contentDescription = if (cartSheetOpen) "Tutup keranjang" else "Buka keranjang",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.testTag("bottom_cart_chevron_icon")
                        )
                    }
                }
                AppButton(
                    text = "Bayar",
                    onClick = { openPaymentSheet() },
                    enabled = hasItems,
                    variant = AppButtonVariant.PRIMARY,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 104.dp, minHeight = 56.dp)
                        .testTag("bottom_pay_button")
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MenuTile(
    item: MenuItemWithVariantGroups,
    estimatedCups: Int?,
    isPromo: Boolean,
    qtyInCart: Int,
    onTap: () -> Unit,
    onLongPress: () -> Unit
) {
    val colors = AppTheme.colors
    val shapes = AppTheme.shapes
    val borders = AppTheme.borders
    val isOutOfStock = estimatedCups != null && estimatedCups <= 0
    val interactionSource = remember { MutableInteractionSource() }

    val stroke = borders.cardStroke(if (qtyInCart > 0) colors.primary else colors.outline)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 112.dp)
            .appPressScale(interactionSource = interactionSource)
            .clip(shapes.card)
            .background(if (AppTheme.glass.enabled) colors.surface.copy(alpha = AppTheme.glass.opacity.coerceAtLeast(0.75f)) else colors.surface)
            .then(if (stroke != null) Modifier.border(stroke, shapes.card) else Modifier)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = if (AppTheme.tokens.useRipple) androidx.compose.material3.ripple() else null,
                onClick = onTap,
                onLongClick = onLongPress
            )
            .testTag("menu_tile_${item.item.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 112.dp)
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                val badgeEndPadding = when {
                    qtyInCart >= 100 -> 44.dp
                    qtyInCart >= 10 -> 36.dp
                    qtyInCart > 0 -> 30.dp
                    else -> 0.dp
                }
                Text(
                    text = item.item.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = badgeEndPadding)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (estimatedCups != null) {
                        AppBadge(
                            text = if (isOutOfStock) "Habis" else "Sisa $estimatedCups",
                            containerColor = if (isOutOfStock) colors.dangerContainer else colors.warningContainer,
                            contentColor = if (isOutOfStock) colors.danger else colors.warning
                        )
                    }
                    if (isPromo) {
                        AppBadge(
                            text = "Promo",
                            containerColor = colors.successContainer,
                            contentColor = colors.success
                        )
                    }
                }
                AppMoneyText(
                    amount = item.item.price,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                    color = colors.primary
                )
            }
        }

        // Quantity badge when item is in the cart
        if (qtyInCart > 0) {
            Surface(
                shape = CircleShape,
                color = colors.primary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .defaultMinSize(minWidth = 26.dp, minHeight = 26.dp)
                    .testTag("menu_qty_badge_${item.item.id}")
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Text(
                        text = qtyInCart.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun BerjalanOrderChip(
    order: OrderWithLines,
    onComplete: () -> Unit,
    onEdit: () -> Unit
) {
    val colors = AppTheme.colors
    val hasFree = order.lines.any { it.line.freeUnits > 0 }
    val cupCount = order.lines.sumOf { it.line.quantity }

    AppCard(
        onClick = onComplete,
        modifier = Modifier.testTag("berjalan_order_${order.order.id}")
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formatOrderNumber(order.order.orderNumber),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    if (hasFree) {
                        AppBadge(
                            text = "GRATIS",
                            containerColor = colors.successContainer,
                            contentColor = colors.success
                        )
                    }
                }
                Text(
                    text = "$cupCount cup • ketuk selesai",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier.testTag("berjalan_edit_${order.order.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "Edit pesanan",
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
