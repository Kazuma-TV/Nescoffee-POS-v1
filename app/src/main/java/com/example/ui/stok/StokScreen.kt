package com.example.ui.stok

import com.example.ui.theme.AppTheme
import android.content.Intent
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.IngredientCostSource
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.KasAccount
import com.example.data.local.entity.MovementType
import com.example.data.local.entity.StockMovementEntity
import com.example.data.stock.IngredientForecast
import com.example.data.stock.IngredientPriceUpdater
import com.example.ui.components.LocalAppOverlayState
import com.example.ui.motion.AppSheet
import com.example.ui.motion.SheetInitialDetent
import com.example.ui.motion.appSharedBounds
import com.example.data.stock.PriceHistoryRow
import com.example.data.stock.PriceUpdateDecision
import android.content.ActivityNotFoundException
import com.example.data.stock.ShoppingListItem
import com.example.data.stock.ShoppingListSummary
import com.example.data.stock.ShoppingListWhatsAppFormatter
import com.example.data.stock.StockForecastCalculator
import com.example.ui.components.AppBannerData
import com.example.ui.components.AppHapticType
import com.example.ui.components.InkFilterChip
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.SecondaryInkButton
import com.example.ui.components.rememberAppHaptics
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.example.util.formatDateShort
import com.example.util.formatDateTimeShort
import com.example.util.formatMilliUnits
import com.example.util.formatMilliUnitsInput
import com.example.util.formatRupiah
import com.example.util.formatUnitCostX100
import com.example.util.parseMilliUnits
import java.util.Locale
import kotlin.math.abs

private enum class StockActionMode {
    BELI,
    KOREKSI,
    TERBUANG
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StokScreen(
    viewModel: StokViewModel,
    snackbarHostState: SnackbarHostState,
    onOpenIngredientsSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()

    var actionIngredient by remember { mutableStateOf<IngredientEntity?>(null) }
    var actionMode by remember { mutableStateOf(StockActionMode.BELI) }
    var prefillQtyMilli by remember { mutableStateOf<Long?>(null) }
    var prefillTotalPrice by remember { mutableStateOf<Long?>(null) }
    var showShoppingSheet by remember { mutableStateOf(false) }

    LaunchedEffect(event) {
        val ev = event ?: return@LaunchedEffect
        viewModel.consumeEvent()
        when (ev) {
            is StokEvent.Message -> {
                snackbarHostState.showSnackbar(ev.text, duration = SnackbarDuration.Short)
            }
            is StokEvent.AutoUpdatedWithUndo -> {
                val res = snackbarHostState.showSnackbar(
                    message = ev.text,
                    actionLabel = "Urungkan",
                    duration = SnackbarDuration.Long
                )
                if (res == SnackbarResult.ActionPerformed) {
                    viewModel.undoAutoPriceUpdate(
                        ingredientId = ev.ingredientId,
                        previousUnitCostX100 = ev.previousUnitCostX100,
                        previousCostUpdatedAt = ev.previousCostUpdatedAt,
                        previousCostSource = ev.previousCostSource
                    )
                }
            }
        }
    }

    actionIngredient?.let { ing ->
        when (actionMode) {
            StockActionMode.BELI -> AddStockDialog(
                ingredient = ing,
                kasEnabled = uiState.settings.kasEnabled && uiState.settings.kasStartAtMillis != null,
                initialQtyMilli = prefillQtyMilli,
                initialTotalPrice = prefillTotalPrice,
                onConfirm = { qtyMilli, totalPrice, note, paidFrom ->
                    viewModel.addStockPurchase(ing.id, qtyMilli, totalPrice, note, paidFrom)
                    actionIngredient = null
                    prefillQtyMilli = null
                    prefillTotalPrice = null
                },
                onDismiss = {
                    actionIngredient = null
                    prefillQtyMilli = null
                    prefillTotalPrice = null
                }
            )
            StockActionMode.KOREKSI -> CorrectStockDialog(
                ingredient = ing,
                onConfirm = { actualMilli, note ->
                    viewModel.correctStock(ing.id, actualMilli, note)
                    actionIngredient = null
                },
                onDismiss = { actionIngredient = null }
            )
            StockActionMode.TERBUANG -> WasteStockDialog(
                ingredient = ing,
                onConfirm = { qtyMilli, note ->
                    viewModel.recordWaste(ing.id, qtyMilli, note)
                    actionIngredient = null
                },
                onDismiss = { actionIngredient = null }
            )
        }
    }

    val overlayState = LocalAppOverlayState.current
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { overlayState.updateSheetLargeProgress(0f) }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Stok Bahan",
                style = MaterialTheme.typography.headlineMedium,
                color = AppTheme.colors.onSurface
            )
            SecondaryInkButton(
                text = "Atur Bahan",
                minHeight = 48.dp,
                onClick = onOpenIngredientsSettings,
                testTag = "stok_manage_ingredients_button"
            )
        }

        if (uiState.activeIngredients.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Belum ada bahan tercatat", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Tambahkan bahan (misal: sachet kopi, susu, cup, es) dan atur resep di menu untuk melacak stok otomatis.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                        PrimaryThumbButton(
                            text = "Tambah Bahan & Resep",
                            onClick = onOpenIngredientsSettings,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "forecast_controls_card") {
                    ForecastControlsCard(
                        windowDays = uiState.forecastWindowDays,
                        openDaysCount = uiState.forecastOpenDays,
                        shoppingItemCount = if (uiState.shoppingList.insufficientData) 0 else uiState.shoppingList.items.size,
                        onSelectWindowDays = viewModel::setForecastWindowDays,
                        onOpenShoppingList = { showShoppingSheet = true }
                    )
                }

                if (uiState.menuEstimates.isNotEmpty()) {
                    item(key = "estimates_card") {
                        ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Perkiraan Sisa Cup",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AppTheme.colors.onSurface
                                )
                                uiState.menuEstimates.forEach { est ->
                                    val isEmpty = est.estimatedCups <= 0
                                    val isLow = est.estimatedCups in 1..uiState.settings.lowStockCupThreshold
                                    val countColor = when {
                                        isEmpty -> AppTheme.colors.danger
                                        isLow -> AppTheme.colors.warning
                                        else -> AppTheme.colors.onSurface
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = est.menuName,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = AppTheme.colors.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = if (isEmpty) "Habis (0 cup)" else "~${est.estimatedCups} cup",
                                            style = AppTheme.moneyTextStyle.copy(fontSize = 15.sp),
                                            color = countColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                items(uiState.activeIngredients, key = { it.id }) { ing ->
                    IngredientStockCard(
                        ingredient = ing,
                        forecast = uiState.forecastsByIngredientId[ing.id],
                        onAddStock = {
                            prefillQtyMilli = null
                            prefillTotalPrice = null
                            actionIngredient = ing
                            actionMode = StockActionMode.BELI
                        },
                        onCorrectStock = {
                            actionIngredient = ing
                            actionMode = StockActionMode.KOREKSI
                        },
                        onWasteStock = {
                            actionIngredient = ing
                            actionMode = StockActionMode.TERBUANG
                        },
                        onOpenHistory = { viewModel.openHistory(ing.id) }
                    )
                }
            }
        }
        }

        when (val decision = uiState.pendingPriceDecision) {
            is PriceUpdateDecision.OfferInitialPrice -> {
                InitialPriceOfferDialog(
                    decision = decision,
                    onConfirm = { viewModel.confirmPriceUpdate(alwaysAuto = false) },
                    onDismiss = viewModel::dismissPriceDecision
                )
            }
            is PriceUpdateDecision.AskConfirmation -> {
                AppSheet(
                    visible = true,
                    twoDetents = false,
                    initialDetent = SheetInitialDetent.LARGE,
                    allowMediumDetent = false,
                    forceLargeOnly = true,
                    onLargeDetentProgress = { overlayState.updateSheetLargeProgress(it) },
                    onDismiss = {
                        overlayState.updateSheetLargeProgress(0f)
                        viewModel.dismissPriceDecision()
                    }
                ) { _ ->
                    PriceUpdateImpactSheetContent(
                        decision = decision,
                        hppEnabled = uiState.settings.hppEnabled,
                        onConfirm = { alwaysAuto -> viewModel.confirmPriceUpdate(alwaysAuto) },
                        onDismiss = viewModel::dismissPriceDecision
                    )
                }
            }
            else -> Unit
        }

        uiState.selectedHistoryIngredient?.let { histIng ->
            StockHistoryDialog(
                ingredient = histIng,
                typeFilter = uiState.historyTypeFilter,
                movements = uiState.selectedIngredientMovements,
                priceHistory = uiState.selectedIngredientPriceHistory,
                onSelectFilter = viewModel::setHistoryTypeFilter,
                onLargeDetentProgress = { overlayState.updateSheetLargeProgress(it) },
                onDismiss = {
                    overlayState.updateSheetLargeProgress(0f)
                    viewModel.closeHistory()
                }
            )
        }

        if (showShoppingSheet) {
            val clipboardManager = LocalClipboardManager.current
            val haptics = rememberAppHaptics()
            AppSheet(
                visible = true,
                twoDetents = false,
                initialDetent = SheetInitialDetent.LARGE,
                allowMediumDetent = false,
                forceLargeOnly = true,
                onLargeDetentProgress = { overlayState.updateSheetLargeProgress(it) },
                onDismiss = {
                    overlayState.updateSheetLargeProgress(0f)
                    showShoppingSheet = false
                }
            ) { _ ->
                ShoppingListSheetContent(
                    summary = uiState.shoppingList,
                    onSelectTargetDays = viewModel::setShoppingDays,
                    onSelectBufferPct = viewModel::setShoppingBufferPct,
                    onCopyWa = {
                        val waText = ShoppingListWhatsAppFormatter.format(
                            boothName = uiState.settings.boothName,
                            summary = uiState.shoppingList,
                            dateLabel = formatDateShort(System.currentTimeMillis()),
                            forecastsByIngredientId = uiState.forecastsByIngredientId
                        )
                        if (waText == null) {
                            overlayState.showBanner(
                                AppBannerData(message = "Daftar belanja masih kosong.", isWarning = true)
                            )
                        } else {
                            haptics.perform(AppHapticType.LIGHT_IMPACT)
                            clipboardManager.setText(AnnotatedString(waText))
                            overlayState.showBanner(
                                AppBannerData(message = "Daftar belanja disalin")
                            )
                        }
                    },
                    onSendWa = {
                        val waText = ShoppingListWhatsAppFormatter.format(
                            boothName = uiState.settings.boothName,
                            summary = uiState.shoppingList,
                            dateLabel = formatDateShort(System.currentTimeMillis()),
                            forecastsByIngredientId = uiState.forecastsByIngredientId
                        )
                        if (waText == null) {
                            overlayState.showBanner(
                                AppBannerData(message = "Daftar belanja masih kosong.", isWarning = true)
                            )
                        } else {
                            haptics.perform(AppHapticType.LIGHT_IMPACT)
                            val baseIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, waText)
                            }
                            var sentDirect = false
                            for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
                                val waIntent = Intent(baseIntent).apply { setPackage(pkg) }
                                try {
                                    context.startActivity(waIntent)
                                    sentDirect = true
                                    break
                                } catch (_: ActivityNotFoundException) {
                                    // Try next package or chooser
                                }
                            }
                            if (!sentDirect) {
                                context.startActivity(Intent.createChooser(baseIntent, "Kirim daftar belanja"))
                            }
                        }
                    },
                    onShare = {
                        val shareText = StockForecastCalculator.formatShoppingListShareText(
                            boothName = uiState.settings.boothName,
                            summary = uiState.shoppingList,
                            dateLabel = formatDateShort(System.currentTimeMillis())
                        )
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(Intent.createChooser(intent, "Bagikan daftar belanja"))
                    },
                    onRecordPurchase = { item ->
                        showShoppingSheet = false
                        overlayState.updateSheetLargeProgress(0f)
                        prefillQtyMilli = item.orderQtyMilli
                        prefillTotalPrice = item.estimatedCostRupiah
                        actionMode = StockActionMode.BELI
                        actionIngredient = item.ingredient
                    },
                    onClose = {
                        overlayState.updateSheetLargeProgress(0f)
                        showShoppingSheet = false
                    }
                )
            }
        }
    }
}

@Composable
private fun ForecastControlsCard(
    windowDays: Int,
    openDaysCount: Int,
    shoppingItemCount: Int,
    onSelectWindowDays: (Int) -> Unit,
    onOpenShoppingList: () -> Unit
) {
    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Prediksi Pemakaian",
                        style = MaterialTheme.typography.titleMedium,
                        color = AppTheme.colors.onSurface
                    )
                    Text(
                        text = if (openDaysCount < StockForecastCalculator.MIN_OPEN_DAYS) {
                            "Data belum cukup ($openDaysCount hari buka, min. 3)"
                        } else {
                            "Rata-rata dari $openDaysCount hari buka"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant
                    )
                }
                PrimaryThumbButton(
                    text = if (shoppingItemCount > 0) "Belanja ($shoppingItemCount)" else "Daftar belanja",
                    minHeight = 48.dp,
                    onClick = onOpenShoppingList,
                    testTag = "stok_shopping_list_button"
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StockForecastCalculator.ALLOWED_WINDOWS.forEach { days ->
                    InkFilterChip(
                        label = "$days hari",
                        selected = windowDays == days,
                        onClick = { onSelectWindowDays(days) }
                    )
                }
            }
        }
    }
}

@Composable
private fun IngredientStockCard(
    ingredient: IngredientEntity,
    forecast: IngredientForecast?,
    onAddStock: () -> Unit,
    onCorrectStock: () -> Unit,
    onWasteStock: () -> Unit,
    onOpenHistory: () -> Unit
) {
    val isNegative = ingredient.stockQtyMilli < 0L
    val isEmpty = ingredient.stockQtyMilli == 0L
    val isLow = ingredient.minStockMilli != null && ingredient.stockQtyMilli <= ingredient.minStockMilli
    val (statusLabel, statusBg, statusFg) = when {
        isNegative -> Triple("Kurang", AppTheme.colors.dangerContainer, AppTheme.colors.danger)
        isEmpty -> Triple("Habis", AppTheme.colors.dangerContainer, AppTheme.colors.danger)
        isLow -> Triple("Menipis", AppTheme.colors.warningContainer, AppTheme.colors.warning)
        else -> Triple("Aman", AppTheme.colors.successContainer, AppTheme.colors.success)
    }

    ReceiptCard(
        modifier = Modifier
            .fillMaxWidth()
            .appSharedBounds("stok_row_${ingredient.id}")
            .testTag("stok_card_${ingredient.id}"),
        borderStroke = BorderStroke(if (isNegative || isEmpty || isLow) 2.dp else 1.5.dp, AppTheme.colors.onSurface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ingredient.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = AppTheme.colors.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    ingredient.minStockMilli?.let { minMilli ->
                        Text(
                            text = "Minimum: ${formatMilliUnits(minMilli)} ${ingredient.unitLabel}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                    }
                    if (IngredientPriceUpdater.isPriceStale(ingredient)) {
                        val staleDays = IngredientPriceUpdater.daysSinceUpdate(ingredient.costUpdatedAt)
                        if (staleDays != null) {
                            Text(
                                text = "Harga belum diperbarui $staleDays hari",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTheme.colors.warning
                            )
                        }
                    }
                    if (forecast != null) {
                        val (forecastText, forecastColor) = when {
                            forecast.insufficientData -> "Data belum cukup" to AppTheme.colors.onSurfaceVariant
                            forecast.daysRemaining == null -> "Belum ada pemakaian" to AppTheme.colors.onSurfaceVariant
                            forecast.daysRemaining <= 0 -> "Cukup 0 hari buka" to AppTheme.colors.danger
                            forecast.daysRemaining <= 3 -> "Cukup ${forecast.daysRemaining} hari buka" to AppTheme.colors.warning
                            else -> "Cukup ${forecast.daysRemaining} hari buka" to AppTheme.colors.onSurfaceVariant
                        }
                        Text(
                            text = forecastText,
                            style = MaterialTheme.typography.bodySmall,
                            color = forecastColor,
                            fontWeight = if (forecast.daysRemaining != null && forecast.daysRemaining <= 3) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${formatMilliUnits(ingredient.stockQtyMilli)} ${ingredient.unitLabel}",
                        style = AppTheme.moneyTextStyle.copy(fontSize = 18.sp),
                        color = if (isNegative || isEmpty) AppTheme.colors.danger else AppTheme.colors.onSurface
                    )
                    Box(
                        modifier = Modifier
                            .background(statusBg, AppTheme.shapes.card)
                            .border(1.dp, statusFg, AppTheme.shapes.card)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = statusFg,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PrimaryThumbButton(
                    text = "+ Beli",
                    minHeight = 48.dp,
                    onClick = onAddStock,
                    modifier = Modifier.weight(1f),
                    testTag = "stok_beli_${ingredient.id}"
                )
                SecondaryInkButton(
                    text = "Koreksi",
                    minHeight = 48.dp,
                    onClick = onCorrectStock,
                    modifier = Modifier.weight(1f),
                    testTag = "stok_koreksi_${ingredient.id}"
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SecondaryInkButton(
                    text = "Terbuang",
                    minHeight = 48.dp,
                    contentColor = AppTheme.colors.danger,
                    onClick = onWasteStock,
                    modifier = Modifier.weight(1f),
                    testTag = "stok_terbuang_${ingredient.id}"
                )
                SecondaryInkButton(
                    text = "Riwayat",
                    minHeight = 48.dp,
                    onClick = onOpenHistory,
                    modifier = Modifier.weight(1f),
                    testTag = "stok_riwayat_${ingredient.id}"
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShoppingListSheetContent(
    summary: ShoppingListSummary,
    onSelectTargetDays: (Int) -> Unit,
    onSelectBufferPct: (Int) -> Unit,
    onCopyWa: () -> Unit,
    onSendWa: () -> Unit,
    onShare: () -> Unit,
    onRecordPurchase: (ShoppingListItem) -> Unit,
    onClose: () -> Unit
) {
    val dayChoices = listOf(1, 3, 7, 14)
    val bufferChoices = listOf(0, 10, 20, 30)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .padding(bottom = 24.dp)
            .testTag("stok_shopping_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Daftar Belanja",
                style = MaterialTheme.typography.titleLarge,
                color = AppTheme.colors.onSurface,
                fontWeight = FontWeight.Bold
            )
            TextButton(onClick = onClose) {
                Text("Tutup")
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Kebutuhan untuk berapa hari buka?", style = MaterialTheme.typography.labelLarge, color = AppTheme.colors.onSurface)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                dayChoices.forEach { d ->
                    InkFilterChip(
                        label = "$d hari",
                        selected = summary.targetDays == d,
                        onClick = { onSelectTargetDays(d) }
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Cadangan tambahan (%)", style = MaterialTheme.typography.labelLarge, color = AppTheme.colors.onSurface)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                bufferChoices.forEach { pct ->
                    InkFilterChip(
                        label = "$pct%",
                        selected = summary.bufferPct == pct,
                        onClick = { onSelectBufferPct(pct) }
                    )
                }
            }
        }

        if (summary.insufficientData) {
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Data belum cukup untuk membuat daftar belanja (minimal 3 hari buka tercatat).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.colors.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else if (summary.items.isEmpty()) {
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Semua bahan cukup untuk ${summary.targetDays} hari buka ke depan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.colors.success,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(summary.items, key = { it.ingredient.id }) { item ->
                    val qtyText = if (item.packsNeeded != null) {
                        "${item.packsNeeded} kemasan (${formatMilliUnits(item.orderQtyMilli)} ${item.ingredient.unitLabel})"
                    } else {
                        "${formatMilliUnits(item.orderQtyMilli)} ${item.ingredient.unitLabel}"
                    }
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
                                        text = item.ingredient.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = AppTheme.colors.onSurface,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Beli: $qtyText",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = AppTheme.colors.onSurface
                                    )
                                    Text(
                                        text = "Sisa: ${formatMilliUnits(item.ingredient.stockQtyMilli)} • Pakai ~${formatMilliUnits(item.avgDailyUsageMilli)}/hari",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AppTheme.colors.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = item.estimatedCostRupiah?.let(::formatRupiah) ?: "Tanpa harga",
                                    style = AppTheme.moneyTextStyle.copy(fontSize = 14.sp),
                                    color = if (item.estimatedCostRupiah != null) AppTheme.colors.onSurface else AppTheme.colors.onSurfaceVariant
                                )
                            }
                            SecondaryInkButton(
                                text = "Catat pembelian",
                                minHeight = 48.dp,
                                onClick = { onRecordPurchase(item) },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "shopping_buy_${item.ingredient.id}"
                            )
                        }
                    }
                }
            }

            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Total perkiraan", style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.onSurfaceVariant)
                        if (summary.missingCostCount > 0) {
                            Text(
                                "${summary.missingCostCount} bahan belum ada harga satuan",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTheme.colors.warning
                            )
                        }
                    }
                    Text(
                        text = formatRupiah(summary.totalEstimatedCostRupiah),
                        style = AppTheme.moneyTextStyle.copy(fontSize = 18.sp),
                        color = AppTheme.colors.onSurface
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SecondaryInkButton(
                    text = "Salin WA",
                    minHeight = 48.dp,
                    onClick = onCopyWa,
                    modifier = Modifier.weight(1f),
                    testTag = "btn_copy_shopping_list_wa"
                )
                PrimaryThumbButton(
                    text = "Kirim WA",
                    minHeight = 48.dp,
                    onClick = onSendWa,
                    modifier = Modifier.weight(1f),
                    testTag = "btn_send_shopping_list_wa"
                )
            }

            SecondaryInkButton(
                text = "Bagikan teks biasa",
                minHeight = 48.dp,
                onClick = onShare,
                modifier = Modifier.fillMaxWidth(),
                testTag = "shopping_share_button"
            )
        }
    }
}

@Composable
private fun AddStockDialog(
    ingredient: IngredientEntity,
    kasEnabled: Boolean,
    initialQtyMilli: Long? = null,
    initialTotalPrice: Long? = null,
    onConfirm: (Long, Long?, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var qtyStr by remember(ingredient.id, initialQtyMilli) {
        mutableStateOf(initialQtyMilli?.let(::formatMilliUnitsInput) ?: "")
    }
    var totalPriceStr by remember(ingredient.id, initialTotalPrice) {
        mutableStateOf(initialTotalPrice?.toString() ?: "")
    }
    var note by remember { mutableStateOf("") }
    var paidFrom by remember { mutableStateOf(KasAccount.CASH) }
    val parsedQty = parseMilliUnits(qtyStr)
    val parsedPrice = totalPriceStr.trim().takeIf { it.isNotEmpty() }?.toLongOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text("Tambah Stok • ${ingredient.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = qtyStr,
                    onValueChange = { qtyStr = it },
                    label = { Text("Jumlah masuk (${ingredient.unitLabel})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = totalPriceStr,
                    onValueChange = { totalPriceStr = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Total belanja (Rp, opsional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (kasEnabled && parsedPrice != null && parsedPrice > 0L) {
                    Text(
                        text = "Dibayar dari",
                        style = MaterialTheme.typography.labelLarge,
                        color = AppTheme.colors.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        InkFilterChip(
                            label = "Tunai",
                            selected = paidFrom == KasAccount.CASH,
                            onClick = { paidFrom = KasAccount.CASH }
                        )
                        InkFilterChip(
                            label = "QRIS",
                            selected = paidFrom == KasAccount.QRIS,
                            onClick = { paidFrom = KasAccount.QRIS }
                        )
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Catatan (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = if (kasEnabled && parsedPrice != null && parsedPrice > 0L) {
                        "Otomatis mengurangi saldo Kas (${KasAccount.displayLabel(paidFrom)}), tidak masuk Pengeluaran."
                    } else {
                        "Total belanja dicatat di riwayat stok, tidak otomatis masuk Pengeluaran."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (parsedQty != null && parsedQty > 0L) {
                        onConfirm(parsedQty, parsedPrice, note, paidFrom)
                    }
                },
                enabled = parsedQty != null && parsedQty > 0L
            ) {
                Text("Simpan", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun CorrectStockDialog(
    ingredient: IngredientEntity,
    onConfirm: (Long, String) -> Unit,
    onDismiss: () -> Unit
) {
    var actualStr by remember { mutableStateOf(formatMilliUnitsInput(ingredient.stockQtyMilli)) }
    var note by remember { mutableStateOf("") }
    val parsedActual = parseMilliUnits(actualStr, allowNegative = false)
    val diff = parsedActual?.let { it - ingredient.stockQtyMilli }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text("Koreksi Stok • ${ingredient.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Catatan saat ini: ${formatMilliUnits(ingredient.stockQtyMilli)} ${ingredient.unitLabel}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.colors.onSurfaceVariant
                )
                OutlinedTextField(
                    value = actualStr,
                    onValueChange = { actualStr = it },
                    label = { Text("Hitungan fisik (${ingredient.unitLabel})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (diff != null) {
                    val sign = if (diff > 0) "+" else ""
                    Text(
                        text = "Selisih dicatat: $sign${formatMilliUnits(diff)} ${ingredient.unitLabel}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (diff < 0) AppTheme.colors.danger else AppTheme.colors.success,
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Alasan koreksi (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (parsedActual != null) onConfirm(parsedActual, note) },
                enabled = parsedActual != null && diff != 0L
            ) {
                Text("Simpan", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun WasteStockDialog(
    ingredient: IngredientEntity,
    onConfirm: (Long, String) -> Unit,
    onDismiss: () -> Unit
) {
    var qtyStr by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val parsedQty = parseMilliUnits(qtyStr)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text("Bahan Terbuang • ${ingredient.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = qtyStr,
                    onValueChange = { qtyStr = it },
                    label = { Text("Jumlah terbuang (${ingredient.unitLabel})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Alasan (tumpah, basi, rusak)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (parsedQty != null && parsedQty > 0L) onConfirm(parsedQty, note)
                },
                enabled = parsedQty != null && parsedQty > 0L
            ) {
                Text("Catat", color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun StockHistoryDialog(
    ingredient: IngredientEntity,
    typeFilter: String?,
    movements: List<StockMovementEntity>,
    priceHistory: List<PriceHistoryRow>,
    onSelectFilter: (String?) -> Unit,
    onLargeDetentProgress: (Float) -> Unit = {},
    onDismiss: () -> Unit
) {
    val filters = listOf(
        null to "Semua",
        MovementType.STOK_AWAL to "Awal",
        MovementType.BELI to "Beli",
        MovementType.JUAL to "Jual",
        MovementType.VOID to "Void",
        MovementType.KOREKSI to "Koreksi",
        MovementType.TERBUANG to "Terbuang"
    )
    var showPriceTab by remember(ingredient.id) { mutableStateOf(false) }

    val updatedDays = IngredientPriceUpdater.daysSinceUpdate(ingredient.costUpdatedAt)
    val sourceLabel = when (ingredient.costSource) {
        IngredientCostSource.PEMBELIAN -> "Pembelian"
        IngredientCostSource.MANUAL -> "Manual"
        else -> null
    }

    AppSheet(
        visible = true,
        twoDetents = false,
        initialDetent = SheetInitialDetent.LARGE,
        allowMediumDetent = false,
        forceLargeOnly = true,
        onLargeDetentProgress = onLargeDetentProgress,
        onDismiss = onDismiss
    ) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .appSharedBounds("stok_row_${ingredient.id}")
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Riwayat • ${ingredient.name}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = AppTheme.colors.onSurface
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = ingredient.unitCostX100?.let {
                                "Harga saat ini: ${formatUnitCostX100(it)}/${ingredient.unitLabel}"
                            } ?: "Harga saat ini: belum diisi",
                            style = AppTheme.moneyTextStyle.copy(fontSize = 14.sp),
                            color = AppTheme.colors.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                        val metaParts = buildList {
                            updatedDays?.let { add(if (it == 0L) "diperbarui hari ini" else "diperbarui $it hari lalu") }
                            sourceLabel?.let { add(it) }
                        }
                        if (metaParts.isNotEmpty()) {
                            Text(
                                text = metaParts.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (IngredientPriceUpdater.isPriceStale(ingredient)) AppTheme.colors.warning else AppTheme.colors.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InkFilterChip(
                        label = "Mutasi stok",
                        selected = !showPriceTab,
                        onClick = { showPriceTab = false }
                    )
                    InkFilterChip(
                        label = "Riwayat harga (${priceHistory.size})",
                        selected = showPriceTab,
                        onClick = { showPriceTab = true }
                    )
                }

                if (showPriceTab) {
                    if (priceHistory.isEmpty()) {
                        Text(
                            text = "Belum ada pembelian dengan harga tercatat.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(priceHistory, key = { it.movementId }) { row ->
                                val pctText = row.changePctVsPrevious?.let { pct ->
                                    val sign = if (pct >= 0.0) "+" else "-"
                                    String.format(Locale.US, "%s%.1f%%", sign, abs(pct))
                                }
                                val pctColor = when {
                                    row.changePctVsPrevious == null -> AppTheme.colors.onSurfaceVariant
                                    row.changePctVsPrevious > 0.0 -> AppTheme.colors.danger
                                    row.changePctVsPrevious < 0.0 -> AppTheme.colors.success
                                    else -> AppTheme.colors.onSurfaceVariant
                                }
                                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${formatDateShort(row.createdAtMillis)} · ${formatMilliUnits(row.qtyMilli)} ${ingredient.unitLabel}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = AppTheme.colors.onSurface
                                            )
                                            Text(
                                                text = "Total ${formatRupiah(row.totalPrice)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = AppTheme.colors.onSurfaceVariant
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "${formatUnitCostX100(row.unitCostX100)}/${ingredient.unitLabel}",
                                                style = AppTheme.moneyTextStyle.copy(fontSize = 13.sp),
                                                color = AppTheme.colors.onSurface
                                            )
                                            if (pctText != null) {
                                                Text(
                                                    text = pctText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = pctColor,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(
                            items = filters,
                            key = { it.first ?: "all" },
                            contentType = { "filter_chip" }
                        ) { (key, label) ->
                            InkFilterChip(
                                label = label,
                                selected = typeFilter == key,
                                onClick = { onSelectFilter(key) }
                            )
                        }
                    }
                    if (movements.isEmpty()) {
                        Text(
                            text = "Belum ada catatan mutasi.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(movements, key = { it.id }) { m ->
                                val sign = if (m.qtyMilli > 0L) "+" else ""
                                val qtyColor = if (m.qtyMilli < 0L) AppTheme.colors.danger else AppTheme.colors.success
                                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = movementTypeLabel(m.type) +
                                                    if (m.note.isNotBlank()) " · ${m.note}" else "",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = AppTheme.colors.onSurface
                                            )
                                            Text(
                                                text = formatDateTimeShort(m.createdAtMillis) +
                                                    (m.totalPrice?.let { " · ${formatRupiah(it)}" } ?: ""),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = AppTheme.colors.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = "$sign${formatMilliUnits(m.qtyMilli)} ${ingredient.unitLabel}",
                                            style = AppTheme.moneyTextStyle.copy(fontSize = 14.sp),
                                            color = qtyColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = dismiss) {
                    Text("Tutup", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun movementTypeLabel(type: String): String = when (type) {
    MovementType.STOK_AWAL -> "Stok Awal"
    MovementType.BELI -> "Beli"
    MovementType.JUAL -> "Jual"
    MovementType.VOID -> "Void"
    MovementType.KOREKSI -> "Koreksi"
    MovementType.TERBUANG -> "Terbuang"
    else -> type
}
