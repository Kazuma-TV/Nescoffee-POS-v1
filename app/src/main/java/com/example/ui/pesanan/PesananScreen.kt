package com.example.ui.pesanan

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.motion.SheetInitialDetent
import com.example.data.local.entity.OrderEditEntity
import com.example.data.local.entity.OrderWithLines
import com.example.data.local.entity.PaymentMethod
import com.example.ui.components.AppBadge
import com.example.ui.components.AppBannerData
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppCard
import com.example.ui.components.AppChip
import com.example.ui.components.AppEmptyState
import com.example.ui.components.AppMoneyText
import com.example.ui.components.AppSegmented
import com.example.ui.components.AppTextField
import com.example.ui.components.AppTopBar
import com.example.ui.components.LocalAppOverlayState
import com.example.ui.motion.SharedAxis
import com.example.ui.motion.SwipeableCardStack
import com.example.ui.motion.TransitionSpecs
import com.example.ui.motion.appSharedBounds
import com.example.ui.theme.AppStyle
import com.example.ui.theme.AppTheme
import com.example.util.BusinessCalendar
import com.example.util.formatDateTimeShort
import com.example.util.formatDayMonth
import com.example.util.formatOrderNumber
import com.example.util.formatRupiah
import com.example.util.formatTimeShort

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PesananScreen(
    viewModel: PesananViewModel,
    snackbarHostState: SnackbarHostState,
    onEditOrder: (Long) -> Unit,
    openOrderSourceId: Long? = null,
    onOrderSourceOpened: () -> Unit = {},
    headerTrailingSpace: androidx.compose.ui.unit.Dp = 0.dp,
    reselectCounter: Int = 0,
    isPageSettled: Boolean = true,
    modifier: Modifier = Modifier
) {
    var historyReady by remember { mutableStateOf(isPageSettled) }
    LaunchedEffect(isPageSettled) {
        if (isPageSettled) historyReady = true
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()
    val overlayState = LocalAppOverlayState.current
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val listState = rememberLazyListState()
    LaunchedEffect(reselectCounter) {
        if (reselectCounter > 0) listState.animateScrollToItem(0)
    }
    val collapseFraction by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / 120f).coerceIn(0f, 1f)
        }
    }

    var showDatePicker by remember { mutableStateOf(false) }
    var cardModeEnabled by remember { mutableStateOf(false) }
    var skippedActiveIds by remember { mutableStateOf<List<Long>>(emptyList()) }

    LaunchedEffect(openOrderSourceId) {
        if (openOrderSourceId != null) {
            viewModel.openOrderByIdDeepLink(openOrderSourceId)
            onOrderSourceOpened()
        }
    }

    LaunchedEffect(event) {
        val ev = event ?: return@LaunchedEffect
        viewModel.consumeEvent()
        when (ev) {
            is PesananEvent.Message -> {
                overlayState.showBanner(AppBannerData(message = ev.text))
            }
            is PesananEvent.CompletedUndo -> {
                if (colors.style == AppStyle.MATERIAL3) {
                    val res = snackbarHostState.showSnackbar(
                        message = "Pesanan ${formatOrderNumber(ev.orderNumber)} selesai",
                        actionLabel = "Urungkan",
                        duration = SnackbarDuration.Short
                    )
                    if (res == SnackbarResult.ActionPerformed) viewModel.undoCompleted(ev.orderId)
                } else {
                    overlayState.showBanner(
                        AppBannerData(
                            message = "Pesanan ${formatOrderNumber(ev.orderNumber)} selesai",
                            actionLabel = "Urungkan",
                            onAction = { viewModel.undoCompleted(ev.orderId) }
                        )
                    )
                }
            }
        }
    }

    // Open OrderDetail sheet inside AppOverlayHost when an order is selected
    LaunchedEffect(uiState.selectedOrder?.order?.id) {
        val selected = uiState.selectedOrder ?: return@LaunchedEffect
        overlayState.showSheet(
            twoDetents = false,
            initialDetent = SheetInitialDetent.LARGE,
            allowMediumDetent = false,
            forceLargeOnly = true,
            onDismissed = { viewModel.dismissOrderDetail() }
        ) { dismiss ->
            val current by viewModel.uiState.collectAsStateWithLifecycle()
            val detail = current.selectedOrder ?: selected
            OrderDetailSheetContent(
                orderWithLines = detail,
                edits = current.selectedOrderEdits,
                onMarkCompleted = { done ->
                    viewModel.markCompleted(detail, done)
                    dismiss()
                    viewModel.dismissOrderDetail()
                },
                onEditOrder = {
                    dismiss()
                    viewModel.dismissOrderDetail()
                    onEditOrder(detail.order.id)
                },
                onChangePaymentMethod = { next ->
                    viewModel.changePaymentMethod(detail.order.id, next)
                },
                onRequestVoid = {
                    overlayState.showDialog { closeDialog ->
                        VoidOrderDialogContent(
                            orderNumber = detail.order.orderNumber,
                            onConfirm = { reason ->
                                closeDialog()
                                dismiss()
                                viewModel.voidOrder(detail.order.id, reason)
                            },
                            onDismiss = closeDialog
                        )
                    }
                },
                onShareReceiptPng = {
                    val data = com.example.data.report.ReceiptImageRenderer.buildReceiptData(
                        boothName = current.settings.boothName,
                        orderWithLines = detail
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
                },
                onDismiss = {
                    dismiss()
                    viewModel.dismissOrderDetail()
                }
            )
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val millis = pickerState.selectedDateMillis
                    if (millis != null) {
                        val localStart = BusinessCalendar.utcMillisToLocalBusinessStart(millis, uiState.settings.cutoffHour)
                        val key = BusinessCalendar.businessDayKey(localStart, uiState.settings.cutoffHour)
                        viewModel.selectHistoryDateKey(key)
                    }
                    showDatePicker = false
                }) {
                    Text("Pilih")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Batal") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        AppTopBar(
            title = "Pesanan",
            collapseFraction = collapseFraction,
            actions = {
                if (headerTrailingSpace > 0.dp) {
                    Spacer(Modifier.width(headerTrailingSpace))
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenPadding, vertical = spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            AppSegmented(
                options = PesananSegment.entries,
                selected = uiState.segment,
                labelProvider = { seg ->
                    if (seg == PesananSegment.BERJALAN && uiState.activeOrders.isNotEmpty()) {
                        "${seg.label} (${uiState.activeOrders.size})"
                    } else seg.label
                },
                onSelect = viewModel::selectSegment,
                modifier = Modifier.testTag("pesanan_segmented")
            )

            if (uiState.segment == PesananSegment.RIWAYAT) {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = { viewModel.shiftHistoryDate(-1) }) {
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Hari sebelumnya", tint = colors.onSurface)
                        }
                        TextButton(onClick = { showDatePicker = true }) {
                            Icon(
                                Icons.Outlined.CalendarToday,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Text(
                                text = uiState.selectedDateKey.ifBlank { "Pilih tanggal" }.let {
                                    if (it.length >= 10) formatDayMonth(it) else it
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                        }
                        IconButton(onClick = { viewModel.shiftHistoryDate(1) }) {
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Hari berikutnya", tint = colors.onSurface)
                        }
                    }
                }
            }

            if (uiState.segment == PesananSegment.BERJALAN && uiState.activeOrders.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppChip(
                        label = "Daftar",
                        selected = !cardModeEnabled,
                        onClick = { cardModeEnabled = false },
                        testTag = "pesanan_mode_list"
                    )
                    AppChip(
                        label = "Mode kartu",
                        selected = cardModeEnabled,
                        onClick = { cardModeEnabled = true },
                        testTag = "pesanan_mode_card"
                    )
                }
            }

            if (uiState.segment != PesananSegment.BERJALAN) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    items(
                        items = PesananFilter.entries,
                        key = { it.name },
                        contentType = { "filter_chip" }
                    ) { filter ->
                        AppChip(
                            label = filter.label,
                            selected = filter in uiState.activeFilters,
                            onClick = { viewModel.toggleFilter(filter) },
                            testTag = "pesanan_filter_${filter.name.lowercase()}"
                        )
                    }
                }
            }
        }

        if (!historyReady) {
            Spacer(modifier = Modifier.weight(1f).fillMaxWidth())
        } else {
        val orders = uiState.displayedOrders
        val motionLevel = AppTheme.motion.level
        AnimatedContent(
            targetState = uiState.segment,
            transitionSpec = {
                val forward = targetState.ordinal >= initialState.ordinal
                TransitionSpecs.sharedAxisContentTransform(
                    axis = SharedAxis.X,
                    forward = forward,
                    level = motionLevel
                )
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            label = "pesanan_segment_content"
        ) { targetSegment ->
            if (orders.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val msg = when {
                        uiState.activeFilters.isNotEmpty() -> "Tidak ada pesanan sesuai filter."
                        targetSegment == PesananSegment.BERJALAN -> "Tidak ada pesanan berjalan saat ini."
                        targetSegment == PesananSegment.HARI_INI -> "Belum ada pesanan hari ini."
                        else -> "Tidak ada pesanan pada tanggal ini."
                    }
                    AppEmptyState(
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        message = msg,
                        actionLabel = if (uiState.activeFilters.isNotEmpty()) "Hapus filter" else null,
                        onAction = if (uiState.activeFilters.isNotEmpty()) viewModel::clearFilters else null
                    )
                }
            } else if (targetSegment == PesananSegment.BERJALAN && cardModeEnabled) {
                val activeIds = orders.map { it.order.id }.toSet()
                val validSkipped = skippedActiveIds.filter { it in activeIds }
                val queue = remember(orders, validSkipped) {
                    val skippedSet = validSkipped.toSet()
                    orders.filter { it.order.id !in skippedSet } +
                        validSkipped.mapNotNull { id -> orders.firstOrNull { it.order.id == id } }
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = spacing.screenPadding, vertical = spacing.sm)
                        .testTag("pesanan_card_stack_mode"),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    Text(
                        text = "Geser kanan untuk selesai, kiri untuk lewati sementara.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    SwipeableCardStack(
                        items = queue,
                        itemKey = { it.order.id },
                        onSwipeRight = { order ->
                            viewModel.markCompleted(order, true)
                        },
                        onSwipeLeft = { order ->
                            val id = order.order.id
                            val previous = skippedActiveIds
                            skippedActiveIds = previous.filterNot { it == id } + id
                            overlayState.showBanner(
                                AppBannerData(
                                    message = "Pesanan ${formatOrderNumber(order.order.orderNumber)} dilewati",
                                    actionLabel = "Urungkan",
                                    onAction = { skippedActiveIds = previous }
                                )
                            )
                        },
                        rightActionLabel = "Selesai",
                        leftActionLabel = "Lewati",
                        rightHintLabel = "SELESAI",
                        leftHintLabel = "LEWATI"
                    ) { order ->
                        PesananOrderCard(
                            orderWithLines = order,
                            onClick = { viewModel.openOrderDetail(order.order.id) }
                        )
                    }
                }
            } else {
                val smoothSpring = AppTheme.motion.smoothSpring
                val itemPlacementSpec = remember(motionLevel, smoothSpring) {
                    if (motionLevel == com.example.ui.theme.ResolvedMotionLevel.PENUH) {
                        androidx.compose.animation.core.spring<androidx.compose.ui.unit.IntOffset>(
                            dampingRatio = smoothSpring.dampingRatio,
                            stiffness = smoothSpring.stiffness,
                            visibilityThreshold = androidx.compose.ui.unit.IntOffset(1, 1)
                        )
                    } else null
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("pesanan_list"),
                    contentPadding = PaddingValues(
                        start = spacing.screenPadding,
                        end = spacing.screenPadding,
                        top = spacing.xs,
                        bottom = 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    items(orders, key = { it.order.id }, contentType = { "order_card" }) { order ->
                        PesananOrderCard(
                            orderWithLines = order,
                            onClick = { viewModel.openOrderDetail(order.order.id) },
                            modifier = if (itemPlacementSpec != null) {
                                Modifier.animateItem(
                                    fadeInSpec = null,
                                    placementSpec = itemPlacementSpec,
                                    fadeOutSpec = null
                                )
                            } else {
                                Modifier
                            }
                        )
                    }
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PesananOrderCard(
    orderWithLines: OrderWithLines,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val order = orderWithLines.order
    val hasFree = orderWithLines.lines.any { it.line.freeUnits > 0 }
    val summary = orderWithLines.lines.joinToString(", ") { lwv ->
        val vars = lwv.variants.joinToString("/") { it.optionNameSnapshot }
        val base = "${lwv.line.quantity}x ${lwv.line.itemNameSnapshot}"
        if (vars.isNotEmpty()) "$base ($vars)" else base
    }

    AppCard(
        modifier = modifier
            .fillMaxWidth()
            .appSharedBounds("order_card_${order.id}")
            .testTag("pesanan_card_${order.id}"),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = formatOrderNumber(order.orderNumber),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Text(
                        text = formatTimeShort(order.createdAtMillis),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                AppMoneyText(
                    amount = order.totalAmount,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        textDecoration = if (order.isVoided) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    color = if (order.isVoided) colors.danger else colors.onSurface
                )
            }

            Text(
                text = summary.ifBlank { "Pesanan tanpa item" },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AppBadge(
                    text = order.paymentMethod,
                    containerColor = if (order.paymentMethod == PaymentMethod.QRIS) colors.primaryContainer else colors.surfaceAlt,
                    contentColor = if (order.paymentMethod == PaymentMethod.QRIS) colors.onPrimaryContainer else colors.onSurface
                )
                if (order.isVoided) {
                    AppBadge("VOID", containerColor = colors.dangerContainer, contentColor = colors.danger)
                } else if (!order.isCompleted) {
                    AppBadge("Berjalan", containerColor = colors.warningContainer, contentColor = colors.warning)
                } else {
                    AppBadge("Selesai", containerColor = colors.successContainer, contentColor = colors.success)
                }
                if (order.editCount > 0) {
                    AppBadge("Diedit ${order.editCount}x", containerColor = colors.warningContainer, contentColor = colors.warning)
                }
                if (hasFree) {
                    AppBadge("GRATIS", containerColor = colors.successContainer, contentColor = colors.success)
                }
            }
        }
    }
}

@Composable
private fun OrderDetailSheetContent(
    orderWithLines: OrderWithLines,
    edits: List<OrderEditEntity>,
    onMarkCompleted: (Boolean) -> Unit,
    onEditOrder: () -> Unit,
    onChangePaymentMethod: (String) -> Unit,
    onRequestVoid: () -> Unit,
    onShareReceiptPng: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val order = orderWithLines.order
    val nextMethod = if (order.paymentMethod == PaymentMethod.TUNAI) PaymentMethod.QRIS else PaymentMethod.TUNAI

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Pesanan ${formatOrderNumber(order.orderNumber)}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                Text(
                    text = "${formatDateTimeShort(order.createdAtMillis)} • ${order.paymentMethod}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.Close, contentDescription = "Tutup", tint = colors.onSurface)
            }
        }

        // Items + variants + promo/free marks
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                orderWithLines.lines.forEach { lwv ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${lwv.line.quantity}x ${lwv.line.itemNameSnapshot}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.onSurface
                                )
                                if (lwv.line.freeUnits > 0) {
                                    AppBadge("GRATIS ${lwv.line.freeUnits}", containerColor = colors.successContainer, contentColor = colors.success)
                                }
                            }
                            if (lwv.variants.isNotEmpty()) {
                                Text(
                                    text = lwv.variants.joinToString(" • ") { it.optionNameSnapshot },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            if (lwv.line.discountAmount > 0L && !lwv.line.promoNameSnapshot.isNullOrBlank()) {
                                Text(
                                    text = "Promo ${lwv.line.promoNameSnapshot} (-${formatRupiah(lwv.line.discountAmount)})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.success
                                )
                            }
                        }
                        AppMoneyText(
                            amount = (lwv.line.lineTotalSnapshot - lwv.line.discountAmount).coerceAtLeast(0L),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(AppTheme.borders.hairlineWidth)
                        .background(colors.outlineVariant)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Total", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.onSurface)
                    AppMoneyText(
                        amount = order.totalAmount,
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp),
                        color = if (order.isVoided) colors.danger else colors.primary
                    )
                }
                if (order.paymentMethod == PaymentMethod.TUNAI) {
                    Text(
                        text = "Diterima ${formatRupiah(order.cashReceived)} • Kembalian ${formatRupiah(order.changeAmount)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }

        // Void reason
        if (order.isVoided) {
            AppCard(modifier = Modifier.fillMaxWidth(), containerColor = colors.dangerContainer) {
                Text(
                    text = "Dibatalkan (void)${if (!order.voidReason.isNullOrBlank()) ": ${order.voidReason}" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.danger,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(spacing.md)
                )
            }
        }

        // Edit history
        if (edits.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Riwayat edit (${edits.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                edits.forEach { edit ->
                    AppCard(modifier = Modifier.fillMaxWidth(), containerColor = colors.surfaceAlt) {
                        Column(
                            modifier = Modifier.padding(spacing.md),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = formatDateTimeShort(edit.editedAtMillis),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant
                            )
                            Text(
                                text = "${formatRupiah(edit.totalBefore)} → ${formatRupiah(edit.totalAfter)}",
                                style = AppTheme.moneyTextStyle.copy(fontSize = 14.sp),
                                color = colors.onSurface
                            )
                            if (!edit.note.isNullOrBlank()) {
                                Text(edit.note, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // Actions
        if (!order.isVoided) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                AppButton(
                    text = if (order.isCompleted) "Kembalikan ke Berjalan" else "Tandai Selesai",
                    onClick = { onMarkCompleted(!order.isCompleted) },
                    variant = AppButtonVariant.PRIMARY,
                    modifier = Modifier.fillMaxWidth().testTag("detail_toggle_complete_button")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    AppButton(
                        text = "Edit pesanan",
                        onClick = onEditOrder,
                        variant = AppButtonVariant.SECONDARY,
                        modifier = Modifier.weight(1f).testTag("detail_edit_order_button")
                    )
                    AppButton(
                        text = "Ubah ke $nextMethod",
                        onClick = { onChangePaymentMethod(nextMethod) },
                        variant = AppButtonVariant.SECONDARY,
                        modifier = Modifier.weight(1f).testTag("detail_change_payment_button")
                    )
                }
                AppButton(
                    text = "Struk PNG / Kirim WA",
                    onClick = onShareReceiptPng,
                    variant = AppButtonVariant.SECONDARY,
                    testTag = "btn_share_receipt_png",
                    modifier = Modifier.fillMaxWidth()
                )
                AppButton(
                    text = "Void pesanan",
                    onClick = onRequestVoid,
                    variant = AppButtonVariant.TEXT,
                    modifier = Modifier.fillMaxWidth().testTag("detail_void_order_button")
                )
            }
        } else {
            AppButton(
                text = "Struk PNG (bukti batal)",
                onClick = onShareReceiptPng,
                variant = AppButtonVariant.SECONDARY,
                testTag = "btn_share_receipt_png",
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(spacing.xs))
    }
}

@Composable
private fun VoidOrderDialogContent(
    orderNumber: Int,
    onConfirm: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    var reason by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        Text(
            text = "Void ${formatOrderNumber(orderNumber)}?",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = colors.danger
        )
        Text(
            text = "Pesanan akan dibatalkan dan stok bahan dikembalikan otomatis jika Stok aktif.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant
        )
        AppTextField(
            value = reason,
            onValueChange = { reason = it },
            label = "Alasan (opsional)",
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            val debouncedVoid = com.example.ui.components.rememberDebouncedAction {
                onConfirm(reason.takeIf { it.isNotBlank() })
            }
            AppButton("Batal", onDismiss, modifier = Modifier.weight(1f), variant = AppButtonVariant.SECONDARY)
            AppButton(
                text = "Void pesanan",
                onClick = debouncedVoid,
                containerColor = colors.danger,
                contentColor = colors.onDanger,
                modifier = Modifier.weight(1f),
                variant = AppButtonVariant.PRIMARY,
                testTag = "confirm_void_order_button"
            )
        }
    }
}
