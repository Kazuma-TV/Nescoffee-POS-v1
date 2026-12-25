package com.example.ui.kasir

import com.example.ui.theme.AppTheme
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.EditableOrderLine
import com.example.ui.components.LocalAppOverlayState
import com.example.ui.motion.AppSheet
import com.example.ui.motion.SheetInitialDetent
import com.example.ui.motion.appSharedBounds
import com.example.data.local.entity.KasAccount
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.VariantGroupWithOptions
import com.example.data.local.entity.VariantOptionEntity
import com.example.ui.components.AppTopBar
import com.example.ui.components.InkFilterChip
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.ReceiptDivider
import com.example.ui.components.SecondaryInkButton
import com.example.util.formatOrderNumber
import com.example.util.formatRupiah
import java.io.File
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditOrderScreen(
    viewModel: EditOrderViewModel,
    snackbarHostState: SnackbarHostState,
    onDone: (String?) -> Unit,
    onBack: () -> Unit,
    onOpenSettingsForQris: () -> Unit = {},
    qrisNotificationPipeline: com.example.data.qris.QrisNotificationPipeline? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()
    val overlayState = LocalAppOverlayState.current

    var showAddMenuSheet by remember { mutableStateOf(false) }
    var showEmptyVoidDialog by remember { mutableStateOf(false) }
    var showEarlierDayConfirm by remember { mutableStateOf(false) }
    var showSettlementSheet by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    LaunchedEffect(event) {
        val ev = event ?: return@LaunchedEffect
        viewModel.consumeEvent()
        when (ev) {
            EditOrderEvent.SavedAndClose -> onDone("Perubahan pesanan disimpan")
            EditOrderEvent.VoidedAndClose -> onDone("Pesanan dibatalkan (void)")
            is EditOrderEvent.Error -> snackbarHostState.showSnackbar(ev.message, duration = SnackbarDuration.Short)
        }
    }

    val proceedAfterWarnings = {
        when {
            uiState.draftLines.isEmpty() -> showEmptyVoidDialog = true
            uiState.difference != 0L -> showSettlementSheet = true
            else -> viewModel.commitEdit(settlementAccount = null, settlementTendered = null)
        }
    }

    if (showEmptyVoidDialog) {
        var voidReason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showEmptyVoidDialog = false },
            containerColor = AppTheme.colors.background,
            title = { Text("Semua menu dihapus") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Menghapus semua item akan membatalkan (void) pesanan ini dan mengembalikan dana sebesar ${formatRupiah(uiState.totalBefore)}."
                    )
                    OutlinedTextField(
                        value = voidReason,
                        onValueChange = { voidReason = it },
                        label = { Text("Alasan void (opsional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEmptyVoidDialog = false
                        viewModel.voidBecauseEmpty(voidReason)
                    }
                ) {
                    Text("Ya, Void Pesanan", color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyVoidDialog = false }) { Text("Batal") }
            }
        )
    }

    if (showEarlierDayConfirm) {
        val dayMsg = buildString {
            append("Pesanan ini berasal dari hari sebelumnya")
            if (uiState.isDayAlreadyClosed) append(" yang sudah tutup kasir")
            append(". Omzet tetap dihitung di hari asal pesanan, sedangkan mutasi stok/kas dicatat hari ini.")
        }
        AlertDialog(
            onDismissRequest = { showEarlierDayConfirm = false },
            containerColor = AppTheme.colors.background,
            title = { Text("Konfirmasi Edit Pesanan Lama") },
            text = { Text(dayMsg) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEarlierDayConfirm = false
                        proceedAfterWarnings()
                    }
                ) {
                    Text("Lanjutkan", color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEarlierDayConfirm = false }) { Text("Batal") }
            }
        )
    }

    val menuItemsById = remember(uiState.menuItems) { uiState.menuItems.associateBy { it.item.id } }

    val sharedOrderModifier = uiState.originalOrder?.order?.id?.let { id ->
        Modifier.appSharedBounds("order_card_$id")
    } ?: Modifier
    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(sharedOrderModifier)
        ) {
        AppTopBar(
            title = uiState.originalOrder?.let { "Edit ${formatOrderNumber(it.order.orderNumber)}" } ?: "Edit Pesanan",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(onClick = onBack, modifier = Modifier.testTag("edit_order_back_button")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali", tint = AppTheme.colors.onSurface)
                }
            },
            actions = {
                uiState.originalOrder?.let { orig ->
                    IconButton(
                        onClick = {
                            val data = com.example.data.report.ReceiptImageRenderer.buildReceiptData(
                                boothName = uiState.settings.boothName,
                                orderWithLines = orig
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
                        modifier = Modifier.testTag("btn_share_receipt_png")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ReceiptLong,
                            contentDescription = "Struk PNG",
                            tint = AppTheme.colors.onSurface
                        )
                    }
                }
                SecondaryInkButton(
                    text = "+ Menu",
                    minHeight = 48.dp,
                    onClick = { showAddMenuSheet = true },
                    testTag = "edit_order_add_menu_button"
                )
            }
        )
        uiState.originalOrder?.let { order ->
            Text(
                text = "${order.order.businessDayKey} • ${order.order.paymentMethod}",
                style = MaterialTheme.typography.bodySmall,
                color = AppTheme.colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        if (uiState.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AppTheme.colors.primary)
            }
            return@Column
        }

        if (uiState.errorMessage != null || uiState.originalOrder == null) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(uiState.errorMessage ?: "Pesanan tidak ditemukan", color = AppTheme.colors.danger)
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (uiState.isEarlierBusinessDay || uiState.isDayAlreadyClosed) {
                item(key = "warning_banner") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AppTheme.colors.warningContainer, AppTheme.shapes.card)
                            .border(1.5.dp, AppTheme.colors.onSurface, AppTheme.shapes.card)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = if (uiState.isDayAlreadyClosed) {
                                "Hari pesanan sudah ditutup. Setelah disimpan, hari tersebut ditandai 'diedit setelah tutup kasir'."
                            } else {
                                "Pesanan dari hari sebelumnya. Perubahan omzet masuk hari asal; mutasi stok/kas dicatat hari ini."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = AppTheme.colors.warning,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (uiState.draftLines.isEmpty()) {
                item(key = "empty_hint") {
                    ReceiptCard(modifier = Modifier.fillMaxWidth(), containerColor = AppTheme.colors.dangerContainer) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "Semua item dihapus",
                                style = MaterialTheme.typography.titleMedium,
                                color = AppTheme.colors.danger,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Tambah menu lagi atau tekan Simpan untuk membatalkan (void) pesanan ini.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppTheme.colors.onSurface,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(uiState.draftLines, key = { it.tempId }) { line ->
                    val menuItem = menuItemsById[line.menuItemId]
                    EditableOrderLineCard(
                        line = line,
                        variantGroups = menuItem?.variantGroups.orEmpty(),
                        onIncrement = { viewModel.incrementLine(line.tempId) },
                        onDecrement = { viewModel.decrementLine(line.tempId) },
                        onRemove = { viewModel.removeLine(line.tempId) },
                        onSelectVariant = { group, option ->
                            viewModel.selectVariantOption(line.tempId, group, option)
                        }
                    )
                }
            }

            item(key = "edit_note") {
                OutlinedTextField(
                    value = uiState.note,
                    onValueChange = viewModel::setNote,
                    label = { Text("Catatan perubahan (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_order_note_input")
                )
            }
        }

        // Bottom live diff summary & save button
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppTheme.colors.onSurface)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val diff = uiState.difference
            val diffText = when {
                diff > 0L -> "+${formatRupiah(diff)} (kurang bayar)"
                diff < 0L -> "-${formatRupiah(abs(diff))} (kembalikan)"
                else -> "Rp 0 (sama)"
            }
            val diffColor = when {
                diff > 0L -> AppTheme.colors.warningContainer
                diff < 0L -> AppTheme.colors.dangerContainer
                else -> AppTheme.colors.background
            }
            Column {
                Text(
                    text = "Total awal ${formatRupiah(uiState.totalBefore)} → Total baru ${formatRupiah(uiState.totalAfter)}",
                    style = AppTheme.moneyTextStyle.copy(fontSize = 15.sp),
                    color = AppTheme.colors.background,
                    modifier = Modifier.testTag("edit_order_diff_summary")
                )
                Text(
                    text = "Selisih: $diffText",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = diffColor
                )
            }

            val buttonLabel = when {
                uiState.draftLines.isEmpty() -> "Void Pesanan"
                diff > 0L -> "Lanjut Tagih ${formatRupiah(diff)}"
                diff < 0L -> "Lanjut Kembalikan ${formatRupiah(abs(diff))}"
                else -> "Simpan Perubahan"
            }

            PrimaryThumbButton(
                text = buttonLabel,
                containerColor = if (uiState.draftLines.isEmpty()) AppTheme.colors.danger else AppTheme.colors.primary,
                enabled = !uiState.isSaving && (uiState.draftLines.isEmpty() || uiState.hasAnyChanges),
                onClick = {
                    if (uiState.isEarlierBusinessDay || uiState.isDayAlreadyClosed) {
                        showEarlierDayConfirm = true
                    } else {
                        proceedAfterWarnings()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                minHeight = 56.dp,
                testTag = "edit_order_save_button"
            )
        }
        }

        if (showAddMenuSheet) {
            AddMenuBottomSheet(
                menuItems = uiState.menuItems,
                onPickMenu = { item ->
                    viewModel.addMenuItem(item)
                    showAddMenuSheet = false
                },
                onDismiss = { showAddMenuSheet = false }
            )
        }

        if (showSettlementSheet && uiState.difference != 0L) {
            val defaultAccount = KasAccount.fromPaymentMethod(uiState.originalOrder?.order?.paymentMethod ?: "TUNAI")
            val isExtra = uiState.difference > 0L
            val extraAbs = abs(uiState.difference)
            var qrisTabActive by remember { mutableStateOf(defaultAccount == KasAccount.QRIS && isExtra) }
            var qrisOpenedAt by remember { mutableStateOf(System.currentTimeMillis()) }
            var matchedNotifId by remember { mutableStateOf<Long?>(null) }
            var matchedAmount by remember { mutableStateOf<Long?>(null) }
            var autoConfirmCancelled by remember { mutableStateOf(false) }
            var autoConfirmProgress by remember { mutableStateOf<Float?>(null) }
            var autoConfirmSecondsLeft by remember { mutableStateOf<Int?>(null) }

            LaunchedEffect(qrisTabActive) {
                if (qrisTabActive) {
                    qrisOpenedAt = System.currentTimeMillis()
                } else {
                    matchedNotifId?.let { qrisNotificationPipeline?.releaseClaimedNotification(it) }
                    matchedNotifId = null
                    matchedAmount = null
                    autoConfirmCancelled = false
                }
            }

            LaunchedEffect(qrisNotificationPipeline, qrisTabActive, extraAbs, qrisOpenedAt) {
                val pipeline = qrisNotificationPipeline ?: return@LaunchedEffect
                if (!isExtra || !qrisTabActive) return@LaunchedEffect
                pipeline.livePayments.collect { incoming ->
                    if (matchedNotifId != null) return@collect
                    if (incoming.amount == extraAbs &&
                        incoming.receivedAt >= qrisOpenedAt &&
                        pipeline.tryClaimNotificationForSheet(incoming.notificationId)
                    ) {
                        matchedNotifId = incoming.notificationId
                        matchedAmount = incoming.amount
                        autoConfirmCancelled = false
                    }
                }
            }

            LaunchedEffect(matchedNotifId, uiState.settings.qrisAutoConfirmEnabled, autoConfirmCancelled) {
                if (matchedNotifId != null && uiState.settings.qrisAutoConfirmEnabled && !autoConfirmCancelled) {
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
                    val nId = matchedNotifId
                    val oId = uiState.originalOrder?.order?.id
                    if (nId != null && oId != null) {
                        qrisNotificationPipeline?.markNotificationMatchedOrder(nId, oId)
                    }
                    showSettlementSheet = false
                    viewModel.commitEdit(
                        settlementAccount = KasAccount.QRIS,
                        settlementTendered = null,
                        matchedNotificationId = nId
                    )
                } else {
                    autoConfirmProgress = null
                    autoConfirmSecondsLeft = null
                }
            }

            EditSettlementBottomSheet(
                difference = uiState.difference,
                defaultAccount = defaultAccount,
                qrisMode = uiState.settings.qrisMode,
                qrisImagePath = uiState.settings.qrisImagePath,
                qrisPayload = uiState.settings.qrisPayload,
                isSubmitting = uiState.isSaving,
                onConfirm = { account, tendered ->
                    val nId = matchedNotifId
                    val oId = uiState.originalOrder?.order?.id
                    if (account == KasAccount.QRIS && nId != null && oId != null) {
                        qrisNotificationPipeline?.markNotificationMatchedOrder(nId, oId)
                    }
                    showSettlementSheet = false
                    viewModel.commitEdit(
                        settlementAccount = account,
                        settlementTendered = tendered,
                        matchedNotificationId = if (account == KasAccount.QRIS) nId else null
                    )
                },
                onDismiss = {
                    matchedNotifId?.let { qrisNotificationPipeline?.releaseClaimedNotification(it) }
                    showSettlementSheet = false
                },
                onQrisTabActiveChanged = { qrisTabActive = it },
                matchedNotificationAmount = matchedAmount,
                autoConfirmProgress = autoConfirmProgress,
                autoConfirmSecondsLeft = autoConfirmSecondsLeft,
                onCancelAutoConfirm = { autoConfirmCancelled = true },
                onOpenSettingsForQris = {
                    showSettlementSheet = false
                    onOpenSettingsForQris()
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditableOrderLineCard(
    line: EditableOrderLine,
    variantGroups: List<VariantGroupWithOptions>,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onRemove: () -> Unit,
    onSelectVariant: (VariantGroupWithOptions, VariantOptionEntity) -> Unit
) {
    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = line.effectiveItemName,
                        style = MaterialTheme.typography.titleMedium,
                        color = AppTheme.colors.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = formatRupiah(line.effectiveLineTotal) +
                            if (line.isUnchangedFromOriginal) " • harga awal" else " • harga baru",
                        style = AppTheme.moneyTextStyle.copy(fontSize = 14.sp),
                        color = AppTheme.colors.primary
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("edit_line_remove_${line.tempId}")
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus item", tint = AppTheme.colors.danger)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = onDecrement,
                        shape = AppTheme.shapes.card,
                        color = AppTheme.colors.surfaceAlt,
                        border = BorderStroke(1.5.dp, AppTheme.colors.onSurface),
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Remove, contentDescription = "Kurangi jumlah", tint = AppTheme.colors.onSurface)
                        }
                    }
                    Text(
                        text = line.quantity.toString(),
                        style = AppTheme.moneyTextStyle.copy(fontSize = 20.sp),
                        color = AppTheme.colors.onSurface,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    Surface(
                        onClick = onIncrement,
                        shape = AppTheme.shapes.card,
                        color = AppTheme.colors.primary,
                        border = BorderStroke(1.5.dp, AppTheme.colors.onSurface),
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Add, contentDescription = "Tambah jumlah", tint = AppTheme.colors.background)
                        }
                    }
                }
                Text(
                    text = "${formatRupiah(line.effectiveUnitPriceWithVariants)} / cup",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant
                )
            }

            variantGroups.forEach { gwo ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = gwo.group.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = AppTheme.colors.onSurfaceVariant,
                        fontWeight = FontWeight.Bold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        gwo.sortedOptions.forEach { opt ->
                            val selected = line.variants.any {
                                it.variantGroupId == gwo.group.id && it.variantOptionId == opt.id
                            }
                            val deltaLabel = if (opt.priceDelta != 0L) " (+${formatRupiah(opt.priceDelta)})" else ""
                            InkFilterChip(
                                label = opt.name + deltaLabel,
                                selected = selected,
                                onClick = { onSelectVariant(gwo, opt) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddMenuBottomSheet(
    menuItems: List<MenuItemWithVariantGroups>,
    onPickMenu: (MenuItemWithVariantGroups) -> Unit,
    onDismiss: () -> Unit
) {
    val overlayState = LocalAppOverlayState.current
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { overlayState.updateSheetLargeProgress(0f) }
    }
    AppSheet(
        visible = true,
        twoDetents = false,
        initialDetent = SheetInitialDetent.LARGE,
        allowMediumDetent = false,
        forceLargeOnly = true,
        onLargeDetentProgress = { overlayState.updateSheetLargeProgress(it) },
        onDismiss = {
            overlayState.updateSheetLargeProgress(0f)
            onDismiss()
        }
    ) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Tambah Menu", style = MaterialTheme.typography.titleLarge, color = AppTheme.colors.onSurface)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Tutup", tint = AppTheme.colors.onSurface)
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(menuItems, key = { it.item.id }) { item ->
                    Surface(
                        onClick = { onPickMenu(item) },
                        shape = AppTheme.shapes.card,
                        color = AppTheme.colors.surface,
                        border = BorderStroke(1.5.dp, AppTheme.colors.onSurface),
                        modifier = Modifier.defaultMinSize(minHeight = 76.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = item.item.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatRupiah(item.item.price),
                                style = AppTheme.moneyTextStyle.copy(fontSize = 15.sp),
                                color = AppTheme.colors.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditSettlementBottomSheet(
    difference: Long,
    defaultAccount: String,
    qrisMode: String,
    qrisImagePath: String?,
    qrisPayload: String?,
    isSubmitting: Boolean,
    onConfirm: (account: String, tendered: Long?) -> Unit,
    onDismiss: () -> Unit,
    onQrisTabActiveChanged: (Boolean) -> Unit = {},
    matchedNotificationAmount: Long? = null,
    autoConfirmProgress: Float? = null,
    autoConfirmSecondsLeft: Int? = null,
    onCancelAutoConfirm: (() -> Unit)? = null,
    onOpenSettingsForQris: (() -> Unit)? = null
) {
    val isExtraPayment = difference > 0L
    val amountAbs = abs(difference)
    val overlayState = LocalAppOverlayState.current
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { overlayState.updateSheetLargeProgress(0f) }
    }
    var selectedAccount by remember { mutableStateOf(defaultAccount) }
    var cashInputString by remember(amountAbs) { mutableStateOf(amountAbs.toString()) }
    var showFullscreenQris by remember { mutableStateOf(false) }

    androidx.compose.runtime.DisposableEffect(selectedAccount, isExtraPayment) {
        onQrisTabActiveChanged(isExtraPayment && selectedAccount == KasAccount.QRIS)
        onDispose { onQrisTabActiveChanged(false) }
    }

    val qrisContent = remember(amountAbs, qrisMode, qrisImagePath, qrisPayload) {
        com.example.ui.components.resolveQrisRenderContent(
            amount = amountAbs,
            qrisMode = qrisMode,
            qrisImagePath = qrisImagePath,
            qrisPayload = qrisPayload
        )
    }
    val hasQrisAvailable = qrisContent !is com.example.ui.components.QrisRenderContent.Missing

    val cashReceived = cashInputString.toLongOrNull() ?: 0L
    val changeAmount = cashReceived - amountAbs

    if (showFullscreenQris && isExtraPayment && hasQrisAvailable) {
        com.example.ui.components.FullscreenQrisDialog(
            totalAmount = amountAbs,
            qrisMode = qrisMode,
            qrisImagePath = qrisImagePath,
            qrisPayload = qrisPayload,
            isSubmitting = isSubmitting,
            onConfirmPaid = {
                showFullscreenQris = false
                onConfirm(KasAccount.QRIS, null)
            },
            onDismiss = { showFullscreenQris = false },
            matchedNotificationAmount = matchedNotificationAmount,
            autoConfirmProgress = autoConfirmProgress,
            autoConfirmSecondsLeft = autoConfirmSecondsLeft,
            onCancelAutoConfirm = onCancelAutoConfirm
        )
    }

    AppSheet(
        visible = true,
        twoDetents = false,
        initialDetent = SheetInitialDetent.LARGE,
        allowMediumDetent = false,
        forceLargeOnly = true,
        onLargeDetentProgress = { overlayState.updateSheetLargeProgress(it) },
        onDismiss = {
            overlayState.updateSheetLargeProgress(0f)
            onDismiss()
        }
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (isExtraPayment) "Kurang bayar ${formatRupiah(amountAbs)}" else "Kembalikan ${formatRupiah(amountAbs)}",
                        style = MaterialTheme.typography.titleLarge,
                        color = if (isExtraPayment) AppTheme.colors.primary else AppTheme.colors.danger,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isExtraPayment) "Pilih metode tambahan" else "Pilih sumber pengembalian",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Tutup", tint = AppTheme.colors.onSurface)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ModeTabButton(
                    label = "Tunai",
                    selected = selectedAccount == KasAccount.CASH,
                    onClick = { selectedAccount = KasAccount.CASH },
                    modifier = Modifier.weight(1f).testTag("settlement_tab_tunai")
                )
                ModeTabButton(
                    label = "QRIS",
                    selected = selectedAccount == KasAccount.QRIS,
                    onClick = {
                        selectedAccount = KasAccount.QRIS
                        if (isExtraPayment && hasQrisAvailable) {
                            showFullscreenQris = true
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("settlement_tab_qris")
                )
            }

            if (isExtraPayment && selectedAccount == KasAccount.CASH) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppTheme.shapes.card,
                    color = AppTheme.colors.surface,
                    border = BorderStroke(2.dp, AppTheme.colors.onSurface)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (changeAmount >= 0) "Kembalian" else "Kurang",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (changeAmount >= 0) AppTheme.colors.onSurfaceVariant else AppTheme.colors.danger
                        )
                        Text(
                            text = formatRupiah(abs(changeAmount)),
                            style = AppTheme.moneyTextStyle.copy(fontSize = 36.sp),
                            color = if (changeAmount >= 0) AppTheme.colors.success else AppTheme.colors.danger
                        )
                        Text(
                            text = "Diterima: ${formatRupiah(cashReceived)}",
                            style = AppTheme.moneyTextStyle.copy(fontSize = 16.sp),
                            color = AppTheme.colors.onSurface
                        )
                    }
                }

                val quickAmounts = listOf(
                    "Uang pas" to amountAbs,
                    "5rb" to 5_000L,
                    "10rb" to 10_000L,
                    "20rb" to 20_000L,
                    "50rb" to 50_000L,
                    "100rb" to 100_000L
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    quickAmounts.chunked(3).forEach { rowItems ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowItems.forEach { (label, value) ->
                                QuickCashButton(
                                    label = label,
                                    selected = cashReceived == value,
                                    onClick = { cashInputString = value.toString() },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                NumericKeypad(
                    onDigit = { digits ->
                        val next = if (cashInputString == "0") digits else cashInputString + digits
                        if (next.length <= 10) cashInputString = next
                    },
                    onBackspace = {
                        cashInputString = if (cashInputString.length <= 1) "0" else cashInputString.dropLast(1)
                    },
                    onClear = { cashInputString = "0" }
                )

                PrimaryThumbButton(
                    text = "Terima Tambahan • ${formatRupiah(amountAbs)}",
                    enabled = !isSubmitting && cashReceived >= amountAbs,
                    onClick = { onConfirm(KasAccount.CASH, cashReceived) },
                    modifier = Modifier.fillMaxWidth(),
                    minHeight = 56.dp,
                    testTag = "settlement_confirm_button"
                )
            } else {
                ReceiptDivider()
                if (isExtraPayment && selectedAccount == KasAccount.QRIS) {
                    if (matchedNotificationAmount != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().testTag("edit_qris_match_banner"),
                            shape = AppTheme.shapes.card,
                            color = AppTheme.colors.successContainer,
                            border = BorderStroke(2.dp, AppTheme.colors.success)
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Pembayaran ${formatRupiah(matchedNotificationAmount)} masuk",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = AppTheme.colors.success,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (autoConfirmProgress != null && autoConfirmSecondsLeft != null) {
                                    androidx.compose.material3.LinearProgressIndicator(
                                        progress = { autoConfirmProgress.coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(8.dp),
                                        color = AppTheme.colors.success,
                                        trackColor = AppTheme.colors.surface
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Otomatis selesai dalam ${autoConfirmSecondsLeft} dtk...",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AppTheme.colors.success
                                        )
                                        if (onCancelAutoConfirm != null) {
                                            SecondaryInkButton(
                                                text = "Batal",
                                                minHeight = 48.dp,
                                                contentColor = AppTheme.colors.danger,
                                                onClick = onCancelAutoConfirm
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    com.example.ui.components.QrisDisplay(
                        amount = amountAbs,
                        qrisMode = qrisMode,
                        qrisImagePath = qrisImagePath,
                        qrisPayload = qrisPayload,
                        fullscreen = false,
                        onOpenSettingsForQris = onOpenSettingsForQris
                    )
                    if (hasQrisAvailable) {
                        SecondaryInkButton(
                            text = "Buka QRIS Layar Penuh",
                            onClick = { showFullscreenQris = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                PrimaryThumbButton(
                    text = if (isExtraPayment) {
                        if (matchedNotificationAmount != null) {
                            "✓ Sudah masuk QRIS • ${formatRupiah(amountAbs)}"
                        } else {
                            "Sudah masuk QRIS • ${formatRupiah(amountAbs)}"
                        }
                    } else {
                        "Kembalikan ${formatRupiah(amountAbs)} (${KasAccount.displayLabel(selectedAccount)})"
                    },
                    containerColor = if (isExtraPayment) AppTheme.colors.success else AppTheme.colors.danger,
                    enabled = !isSubmitting,
                    onClick = { onConfirm(selectedAccount, null) },
                    modifier = Modifier.fillMaxWidth(),
                    minHeight = 56.dp,
                    testTag = "settlement_confirm_button"
                )
            }
        }
    }
}

@Composable
private fun ModeTabButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        shape = AppTheme.shapes.button,
        color = if (selected) AppTheme.colors.primary else AppTheme.colors.surfaceAlt,
        border = BorderStroke(
            width = if (selected) AppTheme.borders.strongWidth else AppTheme.borders.cardWidth,
            color = if (selected) AppTheme.colors.primary else AppTheme.colors.outline
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (selected) AppTheme.colors.onPrimary else AppTheme.colors.onSurface
            )
        }
    }
}

@Composable
private fun QuickCashButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        shape = AppTheme.shapes.chip,
        color = if (selected) AppTheme.colors.primaryContainer else AppTheme.colors.surfaceAlt,
        border = BorderStroke(
            width = AppTheme.borders.cardWidth,
            color = if (selected) AppTheme.colors.primary else AppTheme.colors.outlineVariant
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) AppTheme.colors.onPrimaryContainer else AppTheme.colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NumericKeypad(
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("000", "0", "⌫")
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { key ->
                    Surface(
                        onClick = {
                            if (key == "⌫") onBackspace() else onDigit(key)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 52.dp),
                        shape = AppTheme.shapes.button,
                        color = AppTheme.colors.surface,
                        border = BorderStroke(AppTheme.borders.cardWidth, AppTheme.colors.outlineVariant)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = key,
                                style = AppTheme.moneyTextStyle.copy(fontSize = 20.sp),
                                color = AppTheme.colors.onSurface
                            )
                        }
                    }
                }
            }
        }
        Surface(
            onClick = onClear,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
            shape = AppTheme.shapes.button,
            color = AppTheme.colors.surfaceAlt,
            border = BorderStroke(AppTheme.borders.cardWidth, AppTheme.colors.outlineVariant)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "Hapus (C)",
                    style = MaterialTheme.typography.labelLarge,
                    color = AppTheme.colors.onSurfaceVariant
                )
            }
        }
    }
}
