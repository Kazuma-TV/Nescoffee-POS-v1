package com.example.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.MoneyOff
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AppSettings
import com.example.ui.components.AppBadge
import com.example.ui.components.AppCard
import com.example.ui.components.AppMoneyText
import com.example.ui.components.AppTopBar
import com.example.ui.kasir.KasirWarningItem
import com.example.ui.motion.MotionTokens
import com.example.ui.motion.appSharedBounds
import com.example.ui.motion.parallax
import com.example.ui.motion.rememberScrollTracker
import com.example.ui.navigation.AppRoute
import com.example.ui.theme.AppTheme
import com.example.util.formatRupiah

data class KelolaHubSummaries(
    val menuCount: Int = 0,
    val expenseTotalToday: Long = 0L,
    val expenseCountToday: Int = 0,
    val ingredientCount: Int = 0,
    val lowStockCount: Int = 0,
    val kasCashBalance: Long = 0L,
    val kasQrisBalance: Long = 0L,
    val activeEmployeeCount: Int = 0
)

@Composable
fun KelolaHubScreen(
    settings: AppSettings,
    summaries: KelolaHubSummaries,
    warnings: List<KasirWarningItem>,
    onOpenWarnings: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
    headerTrailingSpace: androidx.compose.ui.unit.Dp = 0.dp,
    reselectCounter: Int = 0,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val listState = rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(reselectCounter) {
        if (reselectCounter > 0) listState.animateScrollToItem(0)
    }
    val scrollTracker = rememberScrollTracker()
    val collapseFraction by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / 120f).coerceIn(0f, 1f)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .parallax(scrollProvider = { scrollTracker.scrollY }, factor = MotionTokens.ParallaxFactor)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            colors.primary.copy(alpha = 0.08f),
                            Color.Transparent
                        )
                    )
                )
        )
        Column(modifier = Modifier.fillMaxSize()) {
            AppTopBar(
                title = "Kelola",
                collapseFraction = collapseFraction,
                actions = {
                    if (headerTrailingSpace > 0.dp) {
                        Spacer(Modifier.size(width = headerTrailingSpace, height = 1.dp))
                    }
                }
            )
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollTracker.connection),
                contentPadding = PaddingValues(
                    start = spacing.screenPadding,
                    end = spacing.screenPadding,
                    top = spacing.sm,
                    bottom = 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(spacing.md)
            ) {
            if (warnings.isNotEmpty()) {
                item(key = "warnings_banner") {
                    WarningsBannerRow(
                        warnings = warnings,
                        onClick = onOpenWarnings
                    )
                }
            }

            if (settings.kasEnabled) {
                item(key = "kas_quick_overview") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        AppCard(
                            modifier = Modifier.weight(1f),
                            isMoneyCard = true,
                            onClick = { onNavigate(AppRoute.Kas) }
                        ) {
                            Column(
                                modifier = Modifier.padding(spacing.md),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Kas tunai",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.onSurfaceVariant
                                )
                                AppMoneyText(
                                    amount = summaries.kasCashBalance,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.onSurface
                                )
                            }
                        }
                        AppCard(
                            modifier = Modifier.weight(1f),
                            isMoneyCard = true,
                            onClick = { onNavigate(AppRoute.Kas) }
                        ) {
                            Column(
                                modifier = Modifier.padding(spacing.md),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Saldo QRIS",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.onSurfaceVariant
                                )
                                AppMoneyText(
                                    amount = summaries.kasQrisBalance,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.primary
                                )
                            }
                        }
                    }
                }
            }

            item(key = "menu_resep") {
                KelolaCard(
                    title = "Menu & Resep",
                    subtitle = if (settings.stockEnabled || settings.hppEnabled) {
                        "${summaries.menuCount} menu · varian, resep & HPP"
                    } else {
                        "${summaries.menuCount} menu · kategori & varian"
                    },
                    icon = Icons.Outlined.RestaurantMenu,
                    onClick = { onNavigate(AppRoute.MenuResep) },
                    testTag = "kelola_menu_resep",
                    sharedKey = "kelola_card_menu_resep"
                )
            }

            item(key = "pengeluaran") {
                KelolaCard(
                    title = "Pengeluaran",
                    subtitle = if (summaries.expenseCountToday > 0) {
                        "${summaries.expenseCountToday} catatan hari ini · ${formatRupiah(summaries.expenseTotalToday)}"
                    } else {
                        "Catat & lihat pengeluaran booth"
                    },
                    icon = Icons.Outlined.MoneyOff,
                    onClick = { onNavigate(AppRoute.Pengeluaran) },
                    testTag = "kelola_pengeluaran",
                    sharedKey = "kelola_card_pengeluaran"
                )
            }

            if (settings.stockEnabled) {
                item(key = "stok") {
                    KelolaCard(
                        title = "Stok bahan",
                        subtitle = if (summaries.lowStockCount > 0) {
                            "${summaries.ingredientCount} bahan · ${summaries.lowStockCount} menipis/habis"
                        } else {
                            "${summaries.ingredientCount} bahan · prediksi & belanja"
                        },
                        badgeText = if (summaries.lowStockCount > 0) "${summaries.lowStockCount} rendah" else null,
                        icon = Icons.Outlined.Inventory2,
                        onClick = { onNavigate(AppRoute.Stok) },
                        testTag = "kelola_stok",
                        sharedKey = "kelola_card_stok"
                    )
                }
            }

            if (settings.kasEnabled) {
                item(key = "kas") {
                    KelolaCard(
                        title = "Kas & saldo",
                        subtitle = "Tunai ${formatRupiah(summaries.kasCashBalance)} · QRIS ${formatRupiah(summaries.kasQrisBalance)}",
                        icon = Icons.Outlined.AccountBalanceWallet,
                        onClick = { onNavigate(AppRoute.Kas) },
                        testTag = "kelola_kas",
                        sharedKey = "kelola_card_kas"
                    )
                }
            }

            if (settings.promoEnabled) {
                item(key = "promo") {
                    KelolaCard(
                        title = "Promo",
                        subtitle = "Grup promo & aturan diskon otomatis",
                        icon = Icons.Outlined.LocalOffer,
                        onClick = { onNavigate(AppRoute.Promo) },
                        testTag = "kelola_promo",
                        sharedKey = "kelola_card_promo"
                    )
                }
            }

            if (settings.payrollEnabled) {
                item(key = "karyawan") {
                    KelolaCard(
                        title = "Karyawan & Gaji",
                        subtitle = "${summaries.activeEmployeeCount} karyawan aktif · hitung & riwayat bayar",
                        icon = Icons.Outlined.Badge,
                        onClick = { onNavigate(AppRoute.Karyawan) },
                        testTag = "kelola_karyawan",
                        sharedKey = "kelola_card_karyawan"
                    )
                }
            }

            item { Spacer(Modifier.height(spacing.md)) }
            }
        }
    }
}

@Composable
private fun KelolaCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String,
    sharedKey: String? = null,
    badgeText: String? = null
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val sharedModifier = if (sharedKey != null) Modifier.appSharedBounds(sharedKey) else Modifier
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(sharedModifier)
            .testTag(testTag),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.lg, vertical = spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            Surface(
                shape = AppTheme.shapes.badge,
                color = colors.primaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.onPrimaryContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (badgeText != null) {
                        AppBadge(
                            text = badgeText,
                            containerColor = colors.warningContainer,
                            contentColor = colors.warning
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "Buka $title",
                tint = colors.onSurfaceVariant
            )
        }
    }
}
