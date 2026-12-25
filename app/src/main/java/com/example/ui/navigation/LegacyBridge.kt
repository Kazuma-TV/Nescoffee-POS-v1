package com.example.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.NescaffeeApp
import com.example.data.local.AppSettings
import com.example.ui.components.AppCard
import com.example.ui.components.AppListItem
import com.example.ui.components.AppTopBar
import com.example.ui.karyawan.KaryawanRootScreen
import com.example.ui.karyawan.KaryawanViewModel
import com.example.ui.kas.KasScreen
import com.example.ui.kas.KasViewModel
import com.example.ui.kasir.EditOrderScreen
import com.example.ui.kasir.EditOrderViewModel
import com.example.ui.motion.GaleriAnimasiScreen
import com.example.ui.motion.appSharedBounds
import com.example.ui.kelola.MenuResepHubScreen
import com.example.ui.kelola.PengeluaranScreen
import com.example.ui.laporan.LaporanViewModel
import com.example.ui.laporan.NewLaporanBulananScreen
import com.example.ui.laporan.NewRingkasanMingguanScreen
import com.example.ui.pengaturan.BackupScreen
import com.example.ui.pengaturan.BackupViewModel
import com.example.ui.pengaturan.PengaturanScreen
import com.example.ui.pengaturan.PengaturanViewModel
import com.example.ui.pengaturan.PengingatScreen
import com.example.ui.pengaturan.PromoSettingsScreen
import com.example.ui.pengaturan.QrisSettingsScreen
import com.example.ui.pengaturan.SalinanLokalScreen
import com.example.ui.pengaturan.SuaraQrisScreen
import com.example.ui.pengaturan.TampilanScreen
import com.example.ui.shell.ApaYangBerubahScreen
import com.example.ui.shell.DiagnosaTampilanScreen
import com.example.ui.shell.LisensiScreen
import com.example.ui.shell.PemeriksaanDataScreen
import com.example.ui.shell.TentangScreen
import com.example.ui.stok.StokScreen
import com.example.ui.stok.StokViewModel
import com.example.ui.theme.AppTheme
import kotlinx.coroutines.launch

/**
 * Central AppRoute dispatcher connecting the 5-tab shell to every secondary screen.
 * Preserves existing ViewModel scoping, snackbar feedback, and source deep-links.
 */
@Composable
fun LegacyBridgeRouteContent(
    route: AppRoute,
    app: NescaffeeApp,
    settings: AppSettings,
    isCurrentlyDark: Boolean,
    snackbarHostState: SnackbarHostState,
    stokViewModel: StokViewModel,
    kasViewModel: KasViewModel,
    laporanViewModel: LaporanViewModel,
    pengaturanViewModel: PengaturanViewModel,
    backupViewModel: BackupViewModel,
    karyawanViewModel: KaryawanViewModel,
    navController: AppNavigationController,
    onPop: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
    onOpenOrderSource: (Long) -> Unit,
    onOpenExpenseSource: (Long) -> Unit,
    onOpenPayrollPayoutSource: (Long) -> Unit
) {
    val scope = rememberCoroutineScope()

    when (route) {
        is AppRoute.EditOrder -> {
            val editOrderViewModel: EditOrderViewModel = viewModel(
                key = "edit_order_${route.orderId}",
                factory = EditOrderViewModel.Factory(
                    orderId = route.orderId,
                    posRepository = app.posRepository,
                    settingsRepository = app.settingsRepository
                )
            )
            EditOrderScreen(
                viewModel = editOrderViewModel,
                snackbarHostState = snackbarHostState,
                onDone = { msg ->
                    onPop()
                    if (!msg.isNullOrBlank()) {
                        scope.launch { snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short) }
                    }
                },
                onBack = onPop,
                onOpenSettingsForQris = {
                    onNavigate(AppRoute.PembayaranQris)
                },
                qrisNotificationPipeline = app.qrisNotificationPipeline
            )
        }

        AppRoute.Tampilan -> TampilanScreen(
            appearance = settings.appearance,
            isCurrentlyDark = isCurrentlyDark,
            onUpdate = { updated -> scope.launch { app.settingsRepository.setAppearance(updated) } },
            onResetToClassic = { scope.launch { app.settingsRepository.resetAppearanceToDefault() } },
            onBack = onPop
        )

        AppRoute.ApaYangBerubah -> ApaYangBerubahScreen(onBack = onPop)

        AppRoute.DiagnosaTampilan -> DiagnosaTampilanScreen(
            navController = navController,
            snackbarHostState = snackbarHostState,
            onBack = onPop
        )

        AppRoute.GaleriAnimasi -> GaleriAnimasiScreen(
            onBack = onPop
        )

        AppRoute.Tentang -> TentangScreen(
            snackbarHostState = snackbarHostState,
            onOpenLisensi = { onNavigate(AppRoute.Lisensi) },
            onBack = onPop
        )

        AppRoute.Lisensi -> LisensiScreen(
            onBack = onPop
        )

        AppRoute.Backup -> BackupScreen(
            viewModel = backupViewModel,
            snackbarHostState = snackbarHostState,
            onBack = onPop,
            onOpenPemeriksaanData = { onNavigate(AppRoute.PemeriksaanData) }
        )

        AppRoute.PemeriksaanData -> PemeriksaanDataScreen(
            database = app.database,
            snackbarHostState = snackbarHostState,
            onBack = onPop
        )

        AppRoute.Karyawan -> Box(
            modifier = Modifier
                .fillMaxSize()
                .appSharedBounds("kelola_card_karyawan")
        ) {
            KaryawanRootScreen(
                viewModel = karyawanViewModel,
                snackbarHostState = snackbarHostState,
                onBackToSettings = onPop
            )
        }

        AppRoute.PembayaranQris -> QrisSettingsScreen(
            viewModel = pengaturanViewModel,
            snackbarHostState = snackbarHostState,
            onBack = onPop
        )

        AppRoute.SuaraQris -> SuaraQrisScreen(
            settingsRepository = app.settingsRepository,
            posRepository = app.posRepository,
            pipeline = app.qrisNotificationPipeline,
            snackbarHostState = snackbarHostState,
            onBack = onPop
        )

        AppRoute.SalinanLokal -> SalinanLokalScreen(
            snapshotManager = app.snapshotManager,
            settingsRepository = app.settingsRepository,
            snackbarHostState = snackbarHostState,
            onBack = onPop
        )

        AppRoute.Promo -> Box(
            modifier = Modifier
                .fillMaxSize()
                .appSharedBounds("kelola_card_promo")
        ) {
            PromoSettingsScreen(
                posRepository = app.posRepository,
                hppEnabled = settings.hppEnabled,
                snackbarHostState = snackbarHostState,
                onBack = onPop
            )
        }

        AppRoute.Pengingat -> PengingatScreen(
            settingsRepository = app.settingsRepository,
            snackbarHostState = snackbarHostState,
            onBack = onPop
        )

        AppRoute.LaporanBulanan -> NewLaporanBulananScreen(
            posRepository = app.posRepository,
            settingsRepository = app.settingsRepository,
            snackbarHostState = snackbarHostState,
            onBack = onPop
        )

        AppRoute.RingkasanMingguan -> NewRingkasanMingguanScreen(
            posRepository = app.posRepository,
            settingsRepository = app.settingsRepository,
            snackbarHostState = snackbarHostState,
            onBack = onPop
        )

        AppRoute.Stok -> Box(
            modifier = Modifier
                .fillMaxSize()
                .appSharedBounds("kelola_card_stok")
        ) {
            LegacySubscreenScaffold(title = "Stok bahan", onBack = onPop) {
                StokScreen(
                    viewModel = stokViewModel,
                    snackbarHostState = snackbarHostState,
                    onOpenIngredientsSettings = { onNavigate(AppRoute.BahanResep) }
                )
            }
        }

        AppRoute.Kas -> Box(
            modifier = Modifier
                .fillMaxSize()
                .appSharedBounds("kelola_card_kas")
        ) {
            LegacySubscreenScaffold(title = "Kas & saldo", onBack = onPop) {
                KasScreen(
                    viewModel = kasViewModel,
                    snackbarHostState = snackbarHostState,
                    onOpenOrderSource = onOpenOrderSource,
                    onOpenExpenseSource = onOpenExpenseSource,
                    onOpenPayrollPayoutSource = onOpenPayrollPayoutSource
                )
            }
        }

        AppRoute.Pengeluaran -> Box(
            modifier = Modifier
                .fillMaxSize()
                .appSharedBounds("kelola_card_pengeluaran")
        ) {
            PengeluaranScreen(
                viewModel = laporanViewModel,
                snackbarHostState = snackbarHostState,
                onBack = onPop
            )
        }

        AppRoute.MenuResep -> Box(
            modifier = Modifier
                .fillMaxSize()
                .appSharedBounds("kelola_card_menu_resep")
        ) {
            MenuResepHubScreen(
                pengaturanViewModel = pengaturanViewModel,
                snackbarHostState = snackbarHostState,
                showBahanResep = settings.stockEnabled || settings.hppEnabled,
                initialSectionKey = "menu",
                onNavigate = onNavigate,
                onBack = onPop
            )
        }

        AppRoute.MenuVarian -> MenuResepHubScreen(
            pengaturanViewModel = pengaturanViewModel,
            snackbarHostState = snackbarHostState,
            showBahanResep = settings.stockEnabled || settings.hppEnabled,
            initialSectionKey = "varian",
            onNavigate = onNavigate,
            onBack = onPop
        )

        AppRoute.BahanResep -> MenuResepHubScreen(
            pengaturanViewModel = pengaturanViewModel,
            snackbarHostState = snackbarHostState,
            showBahanResep = settings.stockEnabled || settings.hppEnabled,
            initialSectionKey = "bahan_resep",
            onNavigate = onNavigate,
            onBack = onPop
        )

        AppRoute.Toko -> LegacySubscreenScaffold(
            title = "Toko",
            onBack = onPop
        ) {
            LegacyPengaturanWrapper(
                pengaturanViewModel = pengaturanViewModel,
                snackbarHostState = snackbarHostState,
                initialSection = "umum",
                onNavigate = onNavigate
            )
        }

        AppRoute.Lainnya -> LegacySubscreenScaffold(
            title = "Lainnya",
            onBack = onPop
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                AppCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppTheme.spacing.screenPadding, vertical = AppTheme.spacing.sm)
                ) {
                    AppListItem(
                        title = "Diagnosa tampilan",
                        subtitle = "Kedalaman stack, lapisan aktif & log tumpang tindih",
                        leading = {
                            Icon(
                                imageVector = Icons.Outlined.Layers,
                                contentDescription = null,
                                tint = AppTheme.colors.primary
                            )
                        },
                        trailing = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = "Buka Diagnosa tampilan",
                                tint = AppTheme.colors.onSurfaceVariant
                            )
                        },
                        onClick = { onNavigate(AppRoute.DiagnosaTampilan) },
                        modifier = Modifier.testTag("lainnya_diagnosa_tampilan_row")
                    )
                    AppListItem(
                        title = "Galeri animasi",
                        subtitle = "Pratinjau komponen gerak & demo panel Pengaturan",
                        leading = {
                            Icon(
                                imageVector = Icons.Outlined.Animation,
                                contentDescription = null,
                                tint = AppTheme.colors.primary
                            )
                        },
                        trailing = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = "Buka Galeri animasi",
                                tint = AppTheme.colors.onSurfaceVariant
                            )
                        },
                        onClick = { onNavigate(AppRoute.GaleriAnimasi) },
                        modifier = Modifier.testTag("lainnya_galeri_animasi_row")
                    )
                }
                LegacyPengaturanWrapper(
                    pengaturanViewModel = pengaturanViewModel,
                    snackbarHostState = snackbarHostState,
                    initialSection = "umum",
                    onNavigate = onNavigate
                )
            }
        }

        AppRoute.Fitur -> LegacySubscreenScaffold(title = "Fitur", onBack = onPop) {
            LegacyPengaturanWrapper(
                pengaturanViewModel = pengaturanViewModel,
                snackbarHostState = snackbarHostState,
                initialSection = "fitur",
                onNavigate = onNavigate
            )
        }

        AppRoute.Data -> LegacySubscreenScaffold(title = "Data", onBack = onPop) {
            LegacyPengaturanWrapper(
                pengaturanViewModel = pengaturanViewModel,
                snackbarHostState = snackbarHostState,
                initialSection = "data",
                onNavigate = onNavigate
            )
        }
    }
}

@Composable
private fun LegacyPengaturanWrapper(
    pengaturanViewModel: PengaturanViewModel,
    snackbarHostState: SnackbarHostState,
    initialSection: String,
    onNavigate: (AppRoute) -> Unit
) {
    PengaturanScreen(
        viewModel = pengaturanViewModel,
        snackbarHostState = snackbarHostState,
        onOpenBackupScreen = { onNavigate(AppRoute.Backup) },
        onOpenKaryawanScreen = { onNavigate(AppRoute.Karyawan) },
        onOpenQrisScreen = { onNavigate(AppRoute.PembayaranQris) },
        onOpenSuaraQrisScreen = { onNavigate(AppRoute.SuaraQris) },
        onOpenSalinanLokalScreen = { onNavigate(AppRoute.SalinanLokal) },
        onOpenPromoScreen = { onNavigate(AppRoute.Promo) },
        onOpenPengingatScreen = { onNavigate(AppRoute.Pengingat) },
        onOpenTampilanScreen = { onNavigate(AppRoute.Tampilan) },
        initialSectionKey = initialSection,
        hideHeaderAndTabs = true
    )
}

@Composable
fun LegacySubscreenScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(
            title = title,
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Kembali",
                        tint = AppTheme.colors.onSurface
                    )
                }
            }
        )
        content()
    }
}
