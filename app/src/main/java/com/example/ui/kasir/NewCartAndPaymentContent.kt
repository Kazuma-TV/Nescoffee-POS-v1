package com.example.ui.kasir

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.CartLineWithVariants
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.VariantGroupWithOptions
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.promo.PromoEvaluationResult
import com.example.ui.components.AppBadge
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppCard
import com.example.ui.components.AppChip
import com.example.ui.components.AppEmptyState
import com.example.ui.components.AppHapticType
import com.example.ui.components.AppMoneyText
import com.example.ui.components.AppSegmented
import com.example.ui.components.AppSuccessCheckmark
import com.example.ui.components.AppTextField
import com.example.ui.components.FullscreenQrisDialog
import com.example.ui.components.QrisDisplay
import com.example.ui.components.QrisRenderContent
import com.example.ui.components.rememberAppHaptics
import com.example.ui.components.resolveQrisRenderContent
import com.example.ui.theme.AppTheme
import com.example.util.formatOrderNumber
import com.example.util.formatRupiah

private enum class NewPayTab(val label: String) {
    TUNAI("Tunai"),
    QRIS("QRIS")
}

/**
 * Pure cash keypad helper so digit clearing, appending, and change calculation remain unit-testable.
 */
object PaymentCashInputLogic {
    const val MAX_DIGITS = 12

    fun clearAll(): String = "0"

    fun deleteOne(current: String): String =
        if (current.length > 1) current.dropLast(1) else "0"

    fun appendKey(current: String, key: String): String {
        val next = if (current == "0" || current.isEmpty()) key else current + key
        return next.trimStart('0').ifEmpty { "0" }.take(MAX_DIGITS)
    }

    fun parseAmount(cashInput: String): Long = cashInput.toLongOrNull() ?: 0L

    fun computeChange(cashInput: String, totalAmount: Long): Long =
        parseAmount(cashInput) - totalAmount
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewCartSheetContent(
    cartLines: List<CartLineWithVariants>,
    menuItemsById: Map<Long, MenuItemWithVariantGroups>,
    variantGroupsById: Map<Long, VariantGroupWithOptions>,
    totalCups: Int,
    totalAmount: Long,
    onIncrement: (CartLineWithVariants) -> Unit,
    onDecrement: (CartLineWithVariants) -> Unit,
    onDelete: (CartLineWithVariants) -> Unit,
    onSelectVariantOption: (CartLineWithVariants, VariantGroupWithOptions, VariantOptionEntity) -> Unit,
    onPayClick: () -> Unit,
    onDismiss: () -> Unit,
    promoEnabled: Boolean = false,
    promoEvaluation: PromoEvaluationResult? = null,
    onDisablePromo: (Long) -> Unit = {},
    onDuplicateLastOrder: (() -> Unit)? = null
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val effectivePromo = if (promoEnabled) promoEvaluation else null
    val totalDiscount = effectivePromo?.totalDiscount ?: 0L
    val grossTotal = effectivePromo?.grossTotal ?: totalAmount

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = spacing.lg, vertical = spacing.sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Keranjang ($totalCups cup)",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                Text(
                    text = "Ketuk varian untuk ubah cepat",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_cart_button")
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "Tutup keranjang", tint = colors.onSurface)
            }
        }

        Spacer(Modifier.height(spacing.sm))

        if (cartLines.isEmpty()) {
            AppEmptyState(
                icon = Icons.Outlined.ShoppingBag,
                message = "Keranjang masih kosong.",
                actionLabel = if (onDuplicateLastOrder != null) "Ulang terakhir" else null,
                onAction = onDuplicateLastOrder
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                items(cartLines, key = { it.line.id }) { cartLine ->
                    val menuItem = menuItemsById[cartLine.line.menuItemId]
                    val groups = menuItem?.variantGroups?.sortedBy { it.group.sortOrder }
                        ?: cartLine.variants
                            .mapNotNull { variantGroupsById[it.variantGroupId] }
                            .distinctBy { it.group.id }
                            .sortedBy { it.group.sortOrder }
                    val promoRes = effectivePromo?.lineResults?.get(cartLine.line.id.toString())
                    val lineDiscount = promoRes?.discountAmount ?: 0L
                    val netLineTotal = (cartLine.lineTotal - lineDiscount).coerceAtLeast(0L)

                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(fadeInSpec = null, placementSpec = AppTheme.motion.smoothSpring.let {
                                androidx.compose.animation.core.spring(dampingRatio = it.dampingRatio, stiffness = it.stiffness)
                            }, fadeOutSpec = null)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(spacing.md),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cartLine.line.itemName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        AppMoneyText(
                                            amount = netLineTotal,
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                                            color = colors.primary
                                        )
                                        if (lineDiscount > 0L) {
                                            Text(
                                                text = formatRupiah(cartLine.lineTotal),
                                                style = AppTheme.moneyTextStyle.copy(
                                                    fontSize = 12.sp,
                                                    textDecoration = TextDecoration.LineThrough
                                                ),
                                                color = colors.onSurfaceVariant
                                            )
                                        }
                                        if ((promoRes?.freeUnits ?: 0) > 0) {
                                            AppBadge(
                                                text = "GRATIS ${promoRes!!.freeUnits}",
                                                containerColor = colors.successContainer,
                                                contentColor = colors.success
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { onDelete(cartLine) },
                                    modifier = Modifier.testTag("delete_cart_line_${cartLine.line.id}")
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "Hapus item",
                                        tint = colors.danger
                                    )
                                }
                            }

                            // Variant quick chips
                            groups.forEach { gwo ->
                                val activeOpts = gwo.options.sortedBy { it.sortOrder }
                                if (activeOpts.isEmpty()) return@forEach
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    activeOpts.forEach { opt ->
                                        val isSelected = cartLine.variants.any {
                                            it.variantGroupId == gwo.group.id && it.variantOptionId == opt.id
                                        }
                                        AppChip(
                                            label = opt.name,
                                            selected = isSelected,
                                            onClick = { onSelectVariantOption(cartLine, gwo, opt) }
                                        )
                                    }
                                }
                            }

                            // Qty stepper
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = AppTheme.shapes.pill,
                                    color = colors.surfaceAlt,
                                    border = AppTheme.borders.cardStroke(colors.outline)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { onDecrement(cartLine) },
                                            modifier = Modifier.testTag("dec_qty_${cartLine.line.id}")
                                        ) {
                                            Icon(Icons.Outlined.Remove, contentDescription = "Kurangi", tint = colors.onSurface)
                                        }
                                        Text(
                                            text = cartLine.line.quantity.toString(),
                                            style = AppTheme.moneyTextStyle.copy(fontSize = 18.sp),
                                            color = colors.onSurface,
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        )
                                        IconButton(
                                            onClick = { onIncrement(cartLine) },
                                            modifier = Modifier.testTag("inc_qty_${cartLine.line.id}")
                                        ) {
                                            Icon(Icons.Outlined.Add, contentDescription = "Tambah", tint = colors.onSurface)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Applied promos + detach
        if (effectivePromo != null && effectivePromo.appliedPromos.isNotEmpty()) {
            Spacer(Modifier.height(spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                effectivePromo.appliedPromos.forEach { ap ->
                    Surface(
                        shape = AppTheme.shapes.pill,
                        color = colors.successContainer,
                        border = AppTheme.borders.cardStroke(colors.success.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${ap.promo.name} (-${formatRupiah(ap.discountAmount)})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.success
                            )
                            TextButton(
                                onClick = { onDisablePromo(ap.promo.id) },
                                modifier = Modifier.testTag("detach_promo_${ap.promo.id}")
                            ) {
                                Text("Lepas promo", style = MaterialTheme.typography.labelSmall, color = colors.onSurface)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(spacing.md))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(AppTheme.borders.hairlineWidth)
                .background(colors.outlineVariant)
        )
        Spacer(Modifier.height(spacing.sm))

        if (totalDiscount > 0L) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Subtotal", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                AppMoneyText(grossTotal, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Diskon promo", style = MaterialTheme.typography.bodyMedium, color = colors.success)
                AppMoneyText(totalDiscount, prefix = "-", style = MaterialTheme.typography.bodyMedium, color = colors.success)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Total",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface
            )
            AppMoneyText(
                amount = totalAmount,
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp),
                color = colors.onSurface
            )
        }

        Spacer(Modifier.height(spacing.md))
        AppButton(
            text = "Bayar • ${formatRupiah(totalAmount)}",
            onClick = onPayClick,
            enabled = cartLines.isNotEmpty(),
            variant = AppButtonVariant.PRIMARY,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("cart_pay_button")
        )
        Spacer(Modifier.height(spacing.xs))
    }
}

@Composable
fun NewPaymentSheetContent(
    totalAmount: Long,
    totalCups: Int,
    qrisMode: String,
    qrisImagePath: String?,
    qrisPayload: String?,
    isSubmitting: Boolean,
    onPayTunai: (Long) -> Unit,
    onPayQris: () -> Unit,
    onOpenSettingsForQris: () -> Unit,
    onDismiss: () -> Unit,
    onQrisTabActiveChanged: (Boolean) -> Unit = {},
    matchedNotificationAmount: Long? = null,
    autoConfirmProgress: Float? = null,
    autoConfirmSecondsLeft: Int? = null,
    onCancelAutoConfirm: (() -> Unit)? = null
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val haptics = rememberAppHaptics()
    var activeTab by remember { mutableStateOf(NewPayTab.TUNAI) }
    var cashInput by remember(totalAmount) { mutableStateOf(totalAmount.toString()) }
    var showFullscreenQris by remember { mutableStateOf(false) }

    val qrisContent = remember(totalAmount, qrisMode, qrisImagePath, qrisPayload) {
        resolveQrisRenderContent(totalAmount, qrisMode, qrisImagePath, qrisPayload)
    }
    val hasQrisAvailable = qrisContent !is QrisRenderContent.Missing

    DisposableEffect(activeTab) {
        onQrisTabActiveChanged(activeTab == NewPayTab.QRIS)
        onDispose { onQrisTabActiveChanged(false) }
    }

    val cashReceived = PaymentCashInputLogic.parseAmount(cashInput)
    val changeAmount = PaymentCashInputLogic.computeChange(cashInput, totalAmount)

    if (showFullscreenQris && hasQrisAvailable) {
        FullscreenQrisDialog(
            totalAmount = totalAmount,
            qrisMode = qrisMode,
            qrisImagePath = qrisImagePath,
            qrisPayload = qrisPayload,
            isSubmitting = isSubmitting,
            onConfirmPaid = {
                showFullscreenQris = false
                onPayQris()
            },
            onDismiss = { showFullscreenQris = false },
            matchedNotificationAmount = matchedNotificationAmount,
            autoConfirmProgress = autoConfirmProgress,
            autoConfirmSecondsLeft = autoConfirmSecondsLeft,
            onCancelAutoConfirm = onCancelAutoConfirm
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .navigationBarsPadding()
            .padding(horizontal = spacing.lg, vertical = spacing.xs),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        // Sticky header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Pembayaran ($totalCups cup)",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                AppMoneyText(
                    amount = totalAmount,
                    prefix = "Tagihan ",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                    color = colors.primary
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_payment_button")
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "Tutup pembayaran", tint = colors.onSurface)
            }
        }

        AppSegmented(
            options = NewPayTab.entries,
            selected = activeTab,
            labelProvider = { it.label },
            onSelect = { activeTab = it },
            modifier = Modifier.testTag("payment_method_segmented")
        )

        // Scrollable middle area so short screens / IME never clip calculator or QR
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            if (activeTab == NewPayTab.TUNAI) {
                // Huge Kembalian display (tabular figures)
                AppCard(
                    modifier = Modifier.fillMaxWidth(),
                    isMoneyCard = true
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.lg, vertical = spacing.md),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (changeAmount >= 0L) "Kembalian" else "Kurang",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (changeAmount >= 0L) colors.onSurfaceVariant else colors.danger
                        )
                        AppMoneyText(
                            amount = kotlin.math.abs(changeAmount),
                            style = MaterialTheme.typography.displayMedium.copy(fontSize = 44.sp, lineHeight = 48.sp),
                            color = if (changeAmount >= 0L) colors.success else colors.danger,
                            modifier = Modifier.testTag("kembalian_text")
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Diterima: ${formatRupiah(cashReceived)}",
                            style = AppTheme.moneyTextStyle.copy(fontSize = 16.sp),
                            color = colors.onSurface
                        )
                    }
                }

                // Quick amounts
                val quickAmounts = listOf(
                    "Uang pas" to totalAmount,
                    "5rb" to 5_000L,
                    "10rb" to 10_000L,
                    "20rb" to 20_000L,
                    "50rb" to 50_000L,
                    "100rb" to 100_000L
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    quickAmounts.chunked(3).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { (label, value) ->
                                AppButton(
                                    text = label,
                                    onClick = {
                                        haptics.perform(AppHapticType.SELECTION)
                                        cashInput = value.toString()
                                    },
                                    variant = AppButtonVariant.SECONDARY,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("quick_cash_${label.lowercase().replace(" ", "_")}")
                                )
                            }
                        }
                    }
                }

                // Touch keypad (includes C to clear all digits and DEL to delete 1 digit)
                val keys = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("000", "0", "C", "DEL")
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    keys.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { key ->
                                val isClearAll = key == "C"
                                val keyBg = if (isClearAll) colors.dangerContainer else colors.surfaceAlt
                                val keyStroke = if (isClearAll) colors.danger.copy(alpha = 0.45f) else colors.outline
                                val keyFg = if (isClearAll) colors.danger else colors.onSurface
                                val keyTag = if (isClearAll) "btn_clear_all_cash" else "keypad_$key"
                                Surface(
                                    onClick = {
                                        haptics.perform(
                                            if (isClearAll || key == "DEL") AppHapticType.LIGHT_IMPACT
                                            else AppHapticType.SELECTION
                                        )
                                        cashInput = when (key) {
                                            "C" -> PaymentCashInputLogic.clearAll()
                                            "DEL" -> PaymentCashInputLogic.deleteOne(cashInput)
                                            else -> PaymentCashInputLogic.appendKey(cashInput, key)
                                        }
                                    },
                                    shape = AppTheme.shapes.button,
                                    color = keyBg,
                                    border = AppTheme.borders.cardStroke(keyStroke),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 56.dp)
                                        .semantics {
                                            if (isClearAll) contentDescription = "Hapus semua digit"
                                            else if (key == "DEL") contentDescription = "Hapus satu digit"
                                        }
                                        .testTag(keyTag)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (key == "DEL") {
                                            Icon(
                                                Icons.AutoMirrored.Outlined.Backspace,
                                                contentDescription = null,
                                                tint = keyFg
                                            )
                                        } else {
                                            Text(
                                                text = key,
                                                style = if (isClearAll) {
                                                    MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                                } else {
                                                    AppTheme.moneyTextStyle.copy(fontSize = 20.sp)
                                                },
                                                color = keyFg
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // QRIS Tab — pure black on white QrisDisplay
                if (!hasQrisAvailable) {
                    AppEmptyState(
                        icon = Icons.Outlined.QrCode2,
                        message = "QRIS belum diatur. Atur di Pengaturan > Pembayaran.",
                        actionLabel = "Atur QRIS",
                        onAction = onOpenSettingsForQris
                    )
                } else {
                    if (matchedNotificationAmount != null) {
                        AppCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = colors.successContainer
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(spacing.md),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Pembayaran ${formatRupiah(matchedNotificationAmount)} terdeteksi!",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.success
                                )
                                if (autoConfirmProgress != null && autoConfirmSecondsLeft != null && autoConfirmSecondsLeft > 0) {
                                    Text(
                                        text = "Konfirmasi otomatis dalam $autoConfirmSecondsLeft dtk...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurface
                                    )
                                    LinearProgressIndicator(
                                        progress = { autoConfirmProgress.coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth(),
                                        color = colors.success
                                    )
                                    onCancelAutoConfirm?.let { cancel ->
                                        TextButton(onClick = cancel) {
                                            Text("Batalkan hitung mundur", color = colors.onSurface)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Pure black-on-white QR surface (never themed!)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AppTheme.shapes.card)
                            .clickable { showFullscreenQris = true }
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        QrisDisplay(
                            amount = totalAmount,
                            qrisMode = qrisMode,
                            qrisImagePath = qrisImagePath,
                            qrisPayload = qrisPayload,
                            onOpenSettingsForQris = onOpenSettingsForQris,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            Spacer(Modifier.height(spacing.xs))
        }

        // Sticky bottom action bar
        if (activeTab == NewPayTab.TUNAI) {
            val debouncedTunai = com.example.ui.components.rememberDebouncedAction { onPayTunai(cashReceived) }
            AppButton(
                text = if (isSubmitting) "Menyimpan..." else "Selesai bayar Tunai",
                onClick = debouncedTunai,
                enabled = changeAmount >= 0L,
                isLoading = isSubmitting,
                variant = AppButtonVariant.PRIMARY,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = spacing.primaryMinHeight)
                    .testTag("confirm_tunai_payment_button")
            )
        } else if (hasQrisAvailable) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm)
            ) {
                AppButton(
                    text = "Layar penuh",
                    onClick = { showFullscreenQris = true },
                    variant = AppButtonVariant.SECONDARY,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = spacing.primaryMinHeight)
                )
                val debouncedQris = com.example.ui.components.rememberDebouncedAction(onAction = onPayQris)
                AppButton(
                    text = if (isSubmitting) "Menyimpan..." else "Sudah masuk",
                    onClick = debouncedQris,
                    isLoading = isSubmitting,
                    variant = AppButtonVariant.PRIMARY,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = spacing.primaryMinHeight)
                        .testTag("confirm_qris_payment_button")
                )
            }
        }
        Spacer(Modifier.height(spacing.sm))
    }
}

@Composable
fun PaymentSuccessSheetContent(
    event: KasirEvent.PaymentSuccess,
    onNewOrder: () -> Unit,
    onShareReceiptPng: (() -> Unit)? = null
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = spacing.xl, vertical = spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        AppSuccessCheckmark(
            color = colors.success,
            modifier = Modifier.size(72.dp)
        )
        Text(
            text = "Pembayaran Berhasil",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface
        )
        AppBadge(
            text = "Pesanan ${formatOrderNumber(event.orderNumber)} • ${event.paymentMethod}",
            containerColor = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer
        )
        if (event.changeAmount > 0L) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Kembalian",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
                AppMoneyText(
                    amount = event.changeAmount,
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 36.sp),
                    color = colors.success
                )
            }
        }
        if (event.lowStockWarnings.isNotEmpty()) {
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = colors.warningContainer
            ) {
                Column(
                    modifier = Modifier.padding(spacing.md),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Peringatan stok menipis:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.warning
                    )
                    event.lowStockWarnings.forEach { warn ->
                        Text(warn, style = MaterialTheme.typography.bodySmall, color = colors.onSurface)
                    }
                }
            }
        }
        Spacer(Modifier.height(spacing.xs))
        if (onShareReceiptPng != null) {
            AppButton(
                text = "Struk PNG / Kirim WA",
                onClick = onShareReceiptPng,
                variant = AppButtonVariant.SECONDARY,
                testTag = "btn_share_receipt_png",
                modifier = Modifier.fillMaxWidth()
            )
        }
        AppButton(
            text = "Pesanan baru",
            onClick = onNewOrder,
            variant = AppButtonVariant.PRIMARY,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("payment_success_new_order_button")
        )
    }
}

@Composable
fun NewBukaKasirDialogContent(
    expectedCash: Long,
    expectedQris: Long,
    onConfirm: (Long, Long?, String?, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    var countedCashStr by remember { mutableStateOf(expectedCash.toString()) }
    var countedQrisStr by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    val countedCash = countedCashStr.trim().toLongOrNull() ?: 0L
    val countedQris = countedQrisStr.trim().takeIf { it.isNotEmpty() }?.toLongOrNull()
    val diffCash = countedCash - expectedCash
    val diffQris = countedQris?.let { it - expectedQris }
    val hasDiff = diffCash != 0L || (diffQris != null && diffQris != 0L)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.sm)
    ) {
        Text(
            text = "Buka Kasir Hari Ini",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface
        )
        Text(
            text = "Kas tunai seharusnya: ${formatRupiah(expectedCash)}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface
        )
        AppTextField(
            value = countedCashStr,
            onValueChange = { countedCashStr = it.filter { ch -> ch.isDigit() } },
            label = "Uang tunai di laci (Rp)",
            modifier = Modifier.fillMaxWidth().testTag("buka_kasir_cash_input")
        )
        if (diffCash != 0L) {
            val sign = if (diffCash > 0L) "+" else "-"
            Text(
                text = "Selisih tunai: $sign${formatRupiah(kotlin.math.abs(diffCash))}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = if (diffCash < 0L) colors.danger else colors.success
            )
        }
        Text(
            text = "Saldo QRIS seharusnya: ${formatRupiah(expectedQris)}",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
        AppTextField(
            value = countedQrisStr,
            onValueChange = { countedQrisStr = it.filter { ch -> ch.isDigit() } },
            label = "Cek saldo QRIS (opsional)",
            modifier = Modifier.fillMaxWidth()
        )
        if (diffQris != null && diffQris != 0L) {
            val sign = if (diffQris > 0L) "+" else "-"
            Text(
                text = "Selisih QRIS: $sign${formatRupiah(kotlin.math.abs(diffQris))}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = if (diffQris < 0L) colors.danger else colors.success
            )
        }
        AppTextField(
            value = note,
            onValueChange = { note = it },
            label = "Catatan (opsional)",
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(spacing.xs))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            AppButton(
                text = "Batal",
                onClick = onDismiss,
                variant = AppButtonVariant.SECONDARY,
                modifier = Modifier.weight(1f)
            )
            AppButton(
                text = if (hasDiff) "Catat koreksi" else "Simpan",
                onClick = { onConfirm(countedCash, countedQris, note.takeIf { it.isNotBlank() }, hasDiff) },
                variant = AppButtonVariant.PRIMARY,
                modifier = Modifier.weight(1f)
            )
        }
        if (hasDiff) {
            AppButton(
                text = "Biarkan selisih",
                onClick = { onConfirm(countedCash, countedQris, note.takeIf { it.isNotBlank() }, false) },
                variant = AppButtonVariant.TEXT,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
