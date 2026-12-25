package com.example.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Root 4-tab Information Architecture for the Nescaffee POS UI.
 * Pengaturan is hosted in the slide-over peek/tail panel inside MainContainerScreen.
 */
enum class AppTab(val label: String, val icon: ImageVector) {
    KASIR("Kasir", Icons.Outlined.PointOfSale),
    PESANAN("Pesanan", Icons.AutoMirrored.Outlined.ReceiptLong),
    LAPORAN("Laporan", Icons.Outlined.Assessment),
    KELOLA("Kelola", Icons.Outlined.GridView)
}

/**
 * Type-safe push routes accessible from the 4 root tabs and slide-over Settings panel.
 */
sealed interface AppRoute {
    data class EditOrder(val orderId: Long) : AppRoute

    // Kelola hub destinations
    data object MenuResep : AppRoute
    data object MenuVarian : AppRoute
    data object BahanResep : AppRoute
    data object Pengeluaran : AppRoute
    data object Stok : AppRoute
    data object Kas : AppRoute
    data object Promo : AppRoute
    data object Karyawan : AppRoute

    // Laporan sub-destinations
    data object LaporanBulanan : AppRoute
    data object RingkasanMingguan : AppRoute

    // Pengaturan panel sub-destinations
    data object Toko : AppRoute
    data object Tampilan : AppRoute
    data object PembayaranQris : AppRoute
    data object SuaraQris : AppRoute
    data object Backup : AppRoute
    data object SalinanLokal : AppRoute
    data object Pengingat : AppRoute
    data object Fitur : AppRoute
    data object Data : AppRoute
    data object Lainnya : AppRoute
    data object ApaYangBerubah : AppRoute
    data object DiagnosaTampilan : AppRoute
    data object Tentang : AppRoute
    data object Lisensi : AppRoute
    data object PemeriksaanData : AppRoute
    data object GaleriAnimasi : AppRoute
}

/**
 * Returns true when this route belongs inside the slide-over Settings panel stack.
 */
fun AppRoute.isSettingsPanelRoute(): Boolean = when (this) {
    AppRoute.Toko,
    AppRoute.Tampilan,
    AppRoute.PembayaranQris,
    AppRoute.SuaraQris,
    AppRoute.Backup,
    AppRoute.SalinanLokal,
    AppRoute.Pengingat,
    AppRoute.Fitur,
    AppRoute.Data,
    AppRoute.Lainnya,
    AppRoute.ApaYangBerubah,
    AppRoute.DiagnosaTampilan,
    AppRoute.Tentang,
    AppRoute.Lisensi,
    AppRoute.PemeriksaanData,
    AppRoute.GaleriAnimasi -> true
    else -> false
}

data class ResolvedNotificationDestination(
    val tab: AppTab? = null,
    val route: AppRoute? = null,
    val openSettingsPanel: Boolean = false
)

/**
 * Re-points all existing notification tap targets (reminders, weekly summary,
 * backup/snapshot/QRIS warnings) to their destinations in the 4-tab + Settings panel IA.
 */
fun resolveNotificationTarget(target: String?): ResolvedNotificationDestination? {
    return when (target) {
        "kasir" -> ResolvedNotificationDestination(tab = AppTab.KASIR)
        "pesanan" -> ResolvedNotificationDestination(tab = AppTab.PESANAN)
        "laporan" -> ResolvedNotificationDestination(tab = AppTab.LAPORAN)
        "ringkasan_mingguan" -> ResolvedNotificationDestination(tab = AppTab.LAPORAN, route = AppRoute.RingkasanMingguan)
        "stok" -> ResolvedNotificationDestination(tab = AppTab.KELOLA, route = AppRoute.Stok)
        "kas" -> ResolvedNotificationDestination(tab = AppTab.KELOLA, route = AppRoute.Kas)
        "backup" -> ResolvedNotificationDestination(route = AppRoute.Backup, openSettingsPanel = true)
        "salinan_lokal" -> ResolvedNotificationDestination(route = AppRoute.SalinanLokal, openSettingsPanel = true)
        "pengingat" -> ResolvedNotificationDestination(route = AppRoute.Pengingat, openSettingsPanel = true)
        "suara_qris" -> ResolvedNotificationDestination(route = AppRoute.SuaraQris, openSettingsPanel = true)
        "qris" -> ResolvedNotificationDestination(route = AppRoute.PembayaranQris, openSettingsPanel = true)
        else -> null
    }
}
