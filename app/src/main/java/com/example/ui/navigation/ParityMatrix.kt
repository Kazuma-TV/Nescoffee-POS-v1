package com.example.ui.navigation

enum class ParityKind {
    SCREEN,
    TAB,
    DIALOG_SHEET,
    SETTING,
    TOGGLE,
    NOTIFICATION
}

data class ParityEntry(
    val id: String,
    val feature: String,
    val kind: ParityKind,
    val oldLocation: String,
    val newLocation: String,
    val phase: Int,
    val moved: Boolean = oldLocation != newLocation,
    val requiresToggle: String? = null
)

data class MovedLocationHighlight(
    val feature: String,
    val oldPlace: String,
    val newPlace: String
)

/**
 * Complete Phase 0 parity matrix ensuring 100% of existing screens, tabs,
 * dialogs/sheets, settings, feature toggles, and notification entry points
 * remain reachable in the new 5-tab IA.
 */
object ParityMatrix {

    val entries: List<ParityEntry> = listOf(
        // Root screens & tabs
        ParityEntry("kasir_screen", "Kasir (menu grid, kategori, dock)", ParityKind.TAB, "Tab Kasir", "Tab Kasir", 1),
        ParityEntry("pesanan_berjalan", "Pesanan berjalan (tandai selesai, undo, edit)", ParityKind.SCREEN, "Strip di Kasir", "Kasir strip + Tab Pesanan > Berjalan", 1, moved = true),
        ParityEntry("pesanan_hari_ini", "Daftar pesanan hari ini & filter", ParityKind.TAB, "Tab Laporan > Pesanan", "Tab Pesanan > Hari ini", 1, moved = true),
        ParityEntry("pesanan_riwayat", "Riwayat pesanan & date picker", ParityKind.TAB, "Tab Laporan > Riwayat", "Tab Pesanan > Riwayat", 1, moved = true),
        ParityEntry("edit_order", "Edit pesanan + settlement Kurang bayar / Kembalikan", ParityKind.SCREEN, "Push dari Kasir/Laporan", "Push dari Kasir/Pesanan", 1, moved = true),
        ParityEntry("laporan_screen", "Laporan ringkasan, KPI, grafik, per-menu, jam ramai", ParityKind.TAB, "Tab Laporan", "Tab Laporan", 2),
        ParityEntry("laporan_bulanan", "Laporan bulanan (PDF/CSV)", ParityKind.SCREEN, "Push dari Laporan", "Tab Laporan > Laporan bulanan", 2),
        ParityEntry("ringkasan_mingguan", "Ringkasan mingguan", ParityKind.SCREEN, "Push dari Laporan", "Tab Laporan > Ringkasan mingguan", 2),
        ParityEntry("stok_screen", "Stok bahan, riwayat, prediksi, daftar belanja", ParityKind.TAB, "Tab Stok", "Tab Kelola > Stok bahan", 3, moved = true, requiresToggle = "stockEnabled"),
        ParityEntry("kas_screen", "Kas & saldo (2 saldo, ledger, edit manual)", ParityKind.TAB, "Tab Kas", "Tab Kelola > Kas & saldo", 3, moved = true, requiresToggle = "kasEnabled"),
        ParityEntry("pengaturan_menu", "Kelola menu & kategori", ParityKind.TAB, "Pengaturan > Kelola Menu", "Tab Kelola > Menu & Resep", 3, moved = true),
        ParityEntry("pengaturan_varian", "Kelola grup & opsi varian", ParityKind.TAB, "Pengaturan > Varian", "Tab Kelola > Menu & Resep (Varian)", 3, moved = true),
        ParityEntry("pengaturan_bahan_resep", "Bahan, resep, HPP, cup default", ParityKind.TAB, "Pengaturan > Bahan & Resep", "Tab Kelola > Menu & Resep (Bahan & Resep)", 3, moved = true, requiresToggle = "stockEnabled || hppEnabled"),
        ParityEntry("pengeluaran", "Daftar & tambah pengeluaran", ParityKind.SCREEN, "Tab Laporan / Kasir", "Tab Kelola > Pengeluaran", 3, moved = true),
        ParityEntry("promo_screen", "Grup promo & aturan promo", ParityKind.SCREEN, "Pengaturan > Promo", "Tab Kelola > Promo", 3, moved = true, requiresToggle = "promoEnabled"),
        ParityEntry("karyawan_screen", "Karyawan, hitung gaji, bayar & riwayat", ParityKind.SCREEN, "Pengaturan > Karyawan & gaji", "Tab Kelola > Karyawan & Gaji", 3, moved = true, requiresToggle = "payrollEnabled"),
        ParityEntry("pengaturan_toko", "Nama booth & jam pergantian hari", ParityKind.SETTING, "Pengaturan > Umum & QRIS", "Pengaturan > Toko", 4, moved = true),
        ParityEntry("tampilan_screen", "Gaya, mode warna, palet, kaca, kontras, animasi, haptik", ParityKind.SCREEN, "Pengaturan > Tampilan", "Pengaturan > Tampilan", 0),
        ParityEntry("qris_settings", "Pembayaran QRIS Statis/Dinamis", ParityKind.SCREEN, "Pengaturan > QRIS", "Pengaturan > Pembayaran", 4, moved = true),
        ParityEntry("suara_qris", "Suara QRIS, simulasi, log, rekonsiliasi, paket suara", ParityKind.SCREEN, "Pengaturan > Suara QRIS", "Pengaturan > Suara QRIS", 4, requiresToggle = "qrisSoundEnabled"),
        ParityEntry("backup_screen", "Backup cloud Google, pulihkan & Diagnosa", ParityKind.SCREEN, "Pengaturan > Backup & Data", "Pengaturan > Backup & Pulihkan", 4, moved = true),
        ParityEntry("salinan_lokal", "Salinan lokal ZIP SAF", ParityKind.SCREEN, "Pengaturan > Salinan lokal", "Pengaturan > Salinan lokal", 4),
        ParityEntry("pengingat_screen", "Pengingat jadwal & izin notifikasi", ParityKind.SCREEN, "Pengaturan > Pengingat", "Pengaturan > Pengingat", 4),
        ParityEntry("fitur_toggles", "Semua toggle fitur", ParityKind.TOGGLE, "Pengaturan > Fitur", "Pengaturan > Fitur", 4),
        ParityEntry("data_json", "Ekspor & impor JSON", ParityKind.SETTING, "Pengaturan > Backup & Data", "Pengaturan > Data", 4, moved = true),
        ParityEntry("lainnya", "Pengaturan tambahan & informasi", ParityKind.SETTING, "Pengaturan > Umum", "Pengaturan > Lainnya", 4, moved = true),
        ParityEntry("apa_yang_berubah", "Panduan lokasi baru (Apa yang berubah)", ParityKind.SCREEN, "Baru", "Pengaturan > Apa yang berubah", 0),

        // Dialogs & Sheets
        ParityEntry("cart_sheet", "Sheet keranjang, stepper, catatan, lepas promo", ParityKind.DIALOG_SHEET, "Kasir > CartSheet", "Kasir > CartSheet", 1),
        ParityEntry("payment_sheet", "Sheet pembayaran Tunai/QRIS, keypad, kembalian, sukses", ParityKind.DIALOG_SHEET, "Kasir > PaymentSheet", "Kasir > PaymentSheet", 1),
        ParityEntry("variant_picker", "Pilih varian item", ParityKind.DIALOG_SHEET, "Kasir > Variant dialog", "Kasir > Long-press menu cepat", 1, moved = true),
        ParityEntry("warnings_center", "Pusat peringatan (N peringatan)", ParityKind.DIALOG_SHEET, "Kasir > Banner peringatan", "Pill di Kasir + Banner di Kelola & Pengaturan", 0, moved = true),
        ParityEntry("buka_kasir_dialog", "Dialog Buka kasir (modal awal)", ParityKind.DIALOG_SHEET, "Kasir / Kas", "Kasir header (saat belum buka)", 1, requiresToggle = "kasEnabled"),
        ParityEntry("order_detail_sheet", "Detail pesanan (Selesai, Edit, Ubah bayar, Void)", ParityKind.DIALOG_SHEET, "Laporan > Detail pesanan", "Pesanan > Detail pesanan", 1, moved = true),
        ParityEntry("settlement_sheets", "Sheet Kurang bayar & Kembalikan", ParityKind.DIALOG_SHEET, "EditOrderScreen", "EditOrderScreen", 1),
        ParityEntry("tutup_kasir_dialog", "Dialog Tutup kasir", ParityKind.DIALOG_SHEET, "Laporan > Tutup kasir", "Laporan (Hari ini) > Tutup kasir", 2),
        ParityEntry("stock_action_dialogs", "Tambah stok, koreksi, terbuang, belanja, update harga", ParityKind.DIALOG_SHEET, "StokScreen", "Kelola > Stok bahan", 3, moved = true, requiresToggle = "stockEnabled"),
        ParityEntry("kas_action_dialogs", "Tambah/ambil/transfer/koreksi/edit kas", ParityKind.DIALOG_SHEET, "KasScreen", "Kelola > Kas & saldo", 3, moved = true, requiresToggle = "kasEnabled"),
        ParityEntry("payroll_sheets", "Hitung gaji, bayar Tunai/QRIS, detail & void", ParityKind.DIALOG_SHEET, "KaryawanRootScreen", "Kelola > Karyawan & Gaji", 3, moved = true, requiresToggle = "payrollEnabled"),
        ParityEntry("voice_dialogs", "Rekam suara, efek suara, render TTS, impor klip", ParityKind.DIALOG_SHEET, "SuaraQrisScreen", "Pengaturan > Suara QRIS", 4, requiresToggle = "qrisSoundEnabled"),
        ParityEntry("backup_dialogs", "Konfirmasi backup/pulihkan/diagnosa", ParityKind.DIALOG_SHEET, "BackupScreen", "Pengaturan > Backup & Pulihkan", 4),
        ParityEntry("promo_dialogs", "Dialog grup & aturan promo", ParityKind.DIALOG_SHEET, "PromoSettingsScreen", "Kelola > Promo", 3, moved = true, requiresToggle = "promoEnabled"),

        // Feature toggles
        ParityEntry("toggle_stock", "Toggle Stok bahan", ParityKind.TOGGLE, "Pengaturan > Fitur", "Pengaturan > Fitur", 4),
        ParityEntry("toggle_hpp", "Toggle HPP & Laba kotor", ParityKind.TOGGLE, "Pengaturan > Fitur", "Pengaturan > Fitur", 4),
        ParityEntry("toggle_kas", "Toggle Kas & saldo", ParityKind.TOGGLE, "Pengaturan > Fitur", "Pengaturan > Fitur", 4),
        ParityEntry("toggle_payroll", "Toggle Karyawan & gaji", ParityKind.TOGGLE, "Pengaturan > Fitur", "Pengaturan > Fitur", 4),
        ParityEntry("toggle_promo", "Toggle Promo", ParityKind.TOGGLE, "Pengaturan > Fitur", "Pengaturan > Fitur", 4),
        ParityEntry("toggle_qris_sound", "Toggle Suara QRIS", ParityKind.TOGGLE, "Pengaturan > Fitur", "Pengaturan > Fitur", 4),

        // Notification tap targets
        ParityEntry("notif_buka_kasir", "Notifikasi Buka kasir", ParityKind.NOTIFICATION, "target=kasir", "Tab Kasir", 4),
        ParityEntry("notif_tutup_kasir", "Notifikasi Tutup kasir", ParityKind.NOTIFICATION, "target=laporan", "Tab Laporan", 4),
        ParityEntry("notif_backup", "Notifikasi Backup online", ParityKind.NOTIFICATION, "target=backup", "Pengaturan > Backup & Pulihkan", 4, moved = true),
        ParityEntry("notif_salinan_lokal", "Notifikasi Salinan lokal", ParityKind.NOTIFICATION, "target=salinan_lokal", "Pengaturan > Salinan lokal", 4, moved = true),
        ParityEntry("notif_stok_menipis", "Notifikasi Stok menipis", ParityKind.NOTIFICATION, "target=stok", "Kelola > Stok bahan", 4, moved = true),
        ParityEntry("notif_ringkasan_mingguan", "Notifikasi Ringkasan mingguan", ParityKind.NOTIFICATION, "target=ringkasan_mingguan", "Laporan > Ringkasan mingguan", 4, moved = true),
        ParityEntry("notif_uji_pengingat", "Notifikasi uji Pengingat", ParityKind.NOTIFICATION, "target=pengingat", "Pengaturan > Pengingat", 4, moved = true)
    )

    val movedHighlights: List<MovedLocationHighlight> = listOf(
        MovedLocationHighlight("Stok bahan", "Tab bawah Stok", "Kelola > Stok bahan"),
        MovedLocationHighlight("Kas & saldo", "Tab bawah Kas", "Kelola > Kas & saldo"),
        MovedLocationHighlight("Daftar & riwayat pesanan", "Di dalam Laporan", "Tab bawah Pesanan"),
        MovedLocationHighlight("Menu, Varian, Bahan & Resep", "Tab di dalam Pengaturan", "Kelola > Menu & Resep"),
        MovedLocationHighlight("Promo & Karyawan/Gaji", "Di dalam Pengaturan", "Kelola > Promo / Karyawan & Gaji"),
        MovedLocationHighlight("Pengeluaran", "Kasir / Laporan", "Kelola > Pengeluaran"),
        MovedLocationHighlight("QRIS Statis/Dinamis", "Pengaturan > Umum", "Pengaturan > Pembayaran"),
        MovedLocationHighlight("Backup & Diagnosa", "Pengaturan > Backup & Data", "Pengaturan > Backup & Pulihkan"),
        MovedLocationHighlight("Ekspor/Impor JSON", "Pengaturan > Backup & Data", "Pengaturan > Data")
    )

    val totalCount: Int get() = entries.size
    val movedCount: Int get() = entries.count { it.moved }
    fun countForPhase(phase: Int): Int = entries.count { it.phase == phase }
}
