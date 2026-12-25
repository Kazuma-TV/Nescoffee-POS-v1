# APP_CONTEXT — Nescaffee POS (Android)

> **Tujuan Dokumen**: Referensi konteks tunggal (*single source of truth*) dalam Bahasa Indonesia agar Gemini (atau engineer lain) memahami kondisi aktual aplikasi POS **Nescaffee** saat ini—mulai dari arsitektur UI/UX terbaru (4 tab + tombol tunggal `MorphingIcon` **tanpa** gagang *Peek / Tail*), sistem tema 4 gaya dengan kustomisasi lanjutan, kebijakan *detent* `AppSheet` penuh, sistem audio/TTS/chime/rekam suara QRIS, optimasi performa perangkat low-to-mid, fitur operasional booth, struktur data, hingga aturan larangan ketat—sebelum menyusun prompt *patch update*.

---

## 1. Ringkasan Aplikasi & Identitas Teknis

| Atribut | Nilai Aktual |
| :--- | :--- |
| **Nama Aplikasi** | **Nescaffee** (POS / Kasir kopi booth *offline-first* + backup cloud opsional) |
| **Bahasa UI** | Bahasa Indonesia (seluruh label, tombol, dialog, peringatan) |
| **Platform & Orientasi** | Android native, potret (*portrait*), `enableEdgeToEdge()`, `android:enableOnBackInvokedCallback="true"` |
| **Package / Namespace** | `namespace = "com.example"`, `applicationId = "com.aistudio.nescaffee.rksmpq"` |
| **Versi SDK & Build** | `minSdk = 24`, `targetSdk = 37`, `compileSdk = 37`, `versionName = "1.0"` |
| **Stack Utama** | Kotlin `2.4.21`, AGP `9.1.1`, Jetpack Compose BOM `2026.06.01`, Material 3, Navigation Compose `2.8.9`, Coroutines/Flow, KSP `2.3.14` |
| **Penyimpanan Lokal** | Room `2.7.0` (`nescaffee_pos.db`, **versi skema 13**, 33 entitas, 14 DAO) + Jetpack DataStore Preferences (`nescaffee_settings`) |
| **Layanan & Library Aktif** | WorkManager `2.10.1`, Firebase BOM `35.1.0` (Auth + Firestore untuk backup opsional), Credential Manager + Google Sign-In, Moshi `1.15.2`, ZXing `3.5.3` (QR). *(Catatan: `coil-compose` saat ini dinonaktifkan/dikomentari di `app/build.gradle.kts`.)* |
| **Arsitektur** | MVVM + Repository + Single-owner Navigation (`AppNavigationController` + `SettingsPanelController`) + `AppOverlayHost` |

### Target Pengguna & Konteks Penggunaan
- **Barista / Kasir gerai kopi** yang mengoperasikan ponsel dengan satu tangan di lingkungan terang (luar ruangan/matahari) maupun malam hari.
- **Pemilik toko** yang memantau omzet, stok bahan, HPP, kas tunai/QRIS, promo, gaji karyawan, serta mencadangkan data ke Google/Firebase atau folder lokal (SAF ZIP).
- **Prioritas Desain**: Transaksi kasir cepat (ketuk tambah, tekan lama varian cepat, 1-tap `Ulang terakhir`), angka uang mudah dipindai (`tnum`), kode QR selalu hitam-di-atas-putih, suara konfirmasi QRIS andal (chime offline + TTS/rekam suara), dan animasi adaptif 60/120 fps yang ringan di perangkat RAM kecil/menengah.

---

## 2. Arsitektur Informasi & Navigasi (4 Tab + Panel Pengaturan `MorphingIcon`)

Perubahan arsitektur yang **aktif saat ini**:
- **Pengaturan TIDAK berada di bilah navigasi bawah (*bottom bar*).** Bilah bawah hanya berisi **4 tab utama**.
- **Gagang *Peek / Tail* di tepi kanan layar SUDAH DIHAPUS** dari `MainContainerScreen` beserta *end padding* `20 dp` pada tab utama. Pengaturan dibuka melalui tombol tunggal **`MorphingIcon` (3 garis ↔ X)** di pojok kanan atas atau melalui *deep link* notifikasi. *(Kolom DataStore `showSettingsTail` masih dipertahankan untuk kompatibilitas mundur, namun tidak lagi menampilkan gagang ekor di layar utama.)*

### Diagram Lapisan Kontainer Utama (`MainContainerScreen`)

```
┌─────────────────────────────────────────────────────────────────────────┐
│                    Root AppTransitionHost (SharedTransitionLayout)      │
│  ┌───────────────────────────────────────────────────────────────────┐  │
│  │ Rute Detail Root (push iOS dari tab):                             │  │
│  │ EditOrder, MenuResep, MenuVarian, BahanResep, Pengeluaran, Stok,  │  │
│  │ Kas, Promo, Karyawan, LaporanBulanan, RingkasanMingguan           │  │
│  └───────────────────────────────────────────────────────────────────┘  │
│                                                                         │
│  ┌───────────────────────────────────────────────────────────────────┐  │
│  │ MainContainerScreen (Lapisan Z-Order)                             │  │
│  │                                                                   │  │
│  │  [z = 2] TOP OVERLAY                                              │  │
│  │    • Satu tombol ikon morfik (MorphingIcon: 3 garis ↔ X) di kanan │  │
│  │      atas (tetap di atas lapisan utama & panel)                   │  │
│  │    • AppOverlayHost (AppSheet, AppSideDrawer, BouncyDialog, Menu, │  │
│  │      Banner/Snackbar)                                             │  │
│  │                                                                   │  │
│  │  [z = 1] SETTINGS PANEL LAYER (disusun hanya saat progress > 0    │  │
│  │          atau sedang digeser)                                     │  │
│  │    • Background buram (AppScreen) + sudut kiri membulat saat geser│  │
│  │    • Nested subStack PengaturanHubScreen + 16 sub-rute Pengaturan │  │
│  │    • Strip geser tutup di tepi kiri (24 dp)                       │  │
│  │                                                                   │  │
│  │  [z = 0] MAIN LAYER (4 Tab dalam HorizontalPager)                 │  │
│  │    • Tab: KASIR | PESANAN | LAPORAN | KELOLA                      │  │
│  │    • Bottom Bar kontinu mengikuti offset pager                    │  │
│  │    • beyondViewportPageCount adaptif via DeviceTierClassifier     │  │
│  │    • Saat panel terbuka: menyusut ke skala 0.94, radius 24 dp,    │  │
│  │      dim hitam 12%; saat settled open (progress ≥ 0.999) tetap    │  │
│  │      composed tapi TIDAK digambar, tidak bisa disentuh/TalkBack   │  │
│  └───────────────────────────────────────────────────────────────────┘  │
└─────────────────────────────────────────────────────────────────────────┘
```

### 4 Tab Utama (`AppTab`)
1. `KASIR` — Layar transaksi utama, kategori, menu (grid 1/2/3 kolom), dok keranjang, pembayaran, cetak/bagikan struk PNG.
2. `PESANAN` — Pesanan berjalan, hari ini, riwayat, serta mode tumpukan kartu geser.
3. `LAPORAN` — Ringkasan omzet, grafik (ditunda saat pager bergerak), pemakaian bahan, tutup kasir, mingguan & bulanan.
4. `KELOLA` — Pusat manajemen operasional (Menu/Varian/Resep, Pengeluaran, Stok + daftar belanja WA, Kas, Promo, Karyawan).

### Perilaku Tab, `HorizontalPager` & Performa
- **`beyondViewportPageCount` dinamis** via `DeviceTierClassifier.recommendedBeyondViewportCount(deviceTier, motion.level)`: bernilai **`1`** hanya pada perangkat kelas **`HIGH`** dengan level gerak **`PENUH`**, selain itu **`0`** agar hemat memori & GPU pada perangkat `LOW`/`MID` atau mode gerak hemat/mati.
- Mengetuk tab **bersebelahan** menggeser pager dengan `PrimarySpring`.
- Mengetuk tab **tidak bersebelahan** memakai transisi *fade-through* (keluar 90 ms, pindah halaman, masuk 210 ms dengan skala awal 0.94).
- Mengetuk ulang tab yang **sedang aktif** (*reselect*) menggulir daftar ke paling atas (*scroll to top*).
- Gestur **geser antar tab** dikendalikan oleh pengaturan `swipeBetweenTabs` (*Pengaturan > Tampilan*, bawaan **OFF**).
- `LocalPagerScrolling` digunakan untuk menunda render berat (seperti grafik) selama halaman sedang digeser.
- Indikator aktif di *bottom bar* mengikuti `pagerState.currentPage + currentPageOffsetFraction` secara kontinu.
- Setiap layar tab menyisakan ruang kanan atas (`headerTrailingSpace`) khusus untuk slot tombol `MorphingIcon` (tanpa padding kanan ekstra 20 dp untuk ekor).

### Cara Membuka Panel Pengaturan
1. Mengetuk tombol **ikon morfik (3 garis ↔ X)** di pojok kanan atas setiap header tab utama (target sentuh ≥ 48 dp, aksesibilitas utama).
2. Melalui **deep link notifikasi / banner peringatan** (backup, salinan lokal, pengingat, QRIS, suara QRIS).

### Daftar Lengkap Rute Type-Safe (`AppRoute`)

| Kelompok | Rute (`AppRoute`) | Pemilik Stack | Keterangan |
| :--- | :--- | :--- | :--- |
| **Kasir / Pesanan** | `EditOrder(orderId: Long)` | Root Stack | Ubah item pesanan, bayar kurang / refund, pratinjau struk PNG |
| **Kelola** | `MenuResep` | Root Stack | Hub Menu, Varian, Bahan & Resep |
| **Kelola** | `MenuVarian` | Root Stack | Editor menu, kategori, dan grup varian |
| **Kelola** | `BahanResep` | Root Stack | Bahan baku, resep per menu, default cup |
| **Kelola** | `Pengeluaran` | Root Stack | Pencatatan biaya operasional (sheet penuh) |
| **Kelola** | `Stok` | Root Stack | Stok bahan, prediksi habis, riwayat, daftar belanja (Salin/Kirim WA), dampak harga |
| **Kelola** | `Kas` | Root Stack | Buku kas tunai/QRIS, transfer, penyesuaian |
| **Kelola** | `Promo` | Root Stack | Aturan promo, grup item promo |
| **Kelola** | `Karyawan` | Root Stack | Daftar karyawan, detail, penggajian (`PayrollCalculationSheet` penuh) |
| **Laporan** | `LaporanBulanan` | Root Stack | Laporan bulanan & ekspor PDF |
| **Laporan** | `RingkasanMingguan` | Root Stack | Ringkasan performa mingguan |
| **Pengaturan** | `Toko` | Panel Stack | Nama toko & jam ganti hari (*cutoff*) |
| **Pengaturan** | `Tampilan` | Panel Stack | Gaya, palet, mode warna, kontras, animasi, `TampilanAdvancedSection` (preview, hex WCAG, radius/border/bayangan, grid Kasir, font scale, kepadatan, tier perangkat, 3 preset kustom) |
| **Pengaturan** | `PembayaranQris` | Panel Stack | QRIS Statis/Dinamis, unggah/parse payload QR |
| **Pengaturan** | `SuaraQris` | Panel Stack | Listener notifikasi, chime pembuka 8 varian offline, diagnostik & fallback TTS, rekam/impor suara |
| **Pengaturan** | `Backup` | Panel Stack | Login Google & backup Firestore |
| **Pengaturan** | `SalinanLokal` | Panel Stack | Snapshot ZIP otomatis/manual ke folder SAF |
| **Pengaturan** | `Pengingat` | Panel Stack | Jadwal notifikasi lokal (WorkManager) |
| **Pengaturan** | `Fitur` | Panel Stack | Sakelar modul opsional (Stok, HPP, Kas, dll.) |
| **Pengaturan** | `Data` | Panel Stack | Ekspor & impor berkas JSON |
| **Pengaturan** | `Lainnya` | Panel Stack | Alat tambahan & akses ke diagnosa/galeri |
| **Pengaturan** | `ApaYangBerubah` | Panel Stack | Panduan lokasi fitur setelah redesain 4-tab |
| **Pengaturan** | `DiagnosaTampilan` | Panel Stack | Log 50 event `LayerGuardRegistry` lokal |
| **Pengaturan** | `Tentang` | Panel Stack | Info versi, build date, versi skema DB |
| **Pengaturan** | `Lisensi` | Panel Stack | Lisensi perangkat lunak pihak ketiga |
| **Pengaturan** | `PemeriksaanData` | Panel Stack | Pemeriksaan integritas data (`DataIntegrityChecker`) |
| **Pengaturan** | `GaleriAnimasi` | Panel Stack | Showcase interaktif semua komponen `ui.motion` |

### Pemetaan Deep Link Notifikasi (`resolveNotificationTarget`)
- `"kasir"` → Tab `KASIR`
- `"pesanan"` → Tab `PESANAN`
- `"laporan"` → Tab `LAPORAN`
- `"ringkasan_mingguan"` → Tab `LAPORAN` + push `AppRoute.RingkasanMingguan`
- `"stok"` → Tab `KELOLA` + push `AppRoute.Stok`
- `"kas"` → Tab `KELOLA` + push `AppRoute.Kas`
- `"backup"` → Buka panel Pengaturan + `AppRoute.Backup`
- `"salinan_lokal"` → Buka panel Pengaturan + `AppRoute.SalinanLokal`
- `"pengingat"` → Buka panel Pengaturan + `AppRoute.Pengingat`
- `"suara_qris"` → Buka panel Pengaturan + `AppRoute.SuaraQris`
- `"qris"` → Buka panel Pengaturan + `AppRoute.PembayaranQris`

### Prioritas Tombol Kembali (`BackAction` + Predictive Back)
Urutan eksekusi wajib dari paling tinggi ke rendah:
1. `DISMISS_OVERLAY` — Menutup dialog, menu, sheet, atau drawer yang terbuka.
2. `POP_PANEL_SUBSCREEN` — Pop sub-halaman di dalam panel Pengaturan.
3. `CLOSE_PANEL` — Menutup panel geser Pengaturan (*progress* mengikuti gestur *predictive back*).
4. `POP_ROOT_ROUTE` — Pop halaman detail pada root `AppNavigationController`.
5. `GO_TO_KASIR_TAB` — Jika sedang di tab selain `KASIR`, kembali ke tab `KASIR`.
6. `EXIT` — Keluar dari aplikasi.

### Kontrak Single-Owner & `LayerGuard`
- Root dikelola tunggal oleh `AppNavigationController` (`IDLE → PUSHING/POPPING → IDLE`, *watchdog* 800 ms; maksimal 1 layar saat `IDLE`, maksimal 2 saat transisi).
- Panel Pengaturan dikelola oleh `SettingsPanelController` dengan `subStack` terpisah.
- Setiap destinasi wajib dibungkus `AppScreen` agar menggambar latar buram (*opaque*) sesuai gaya aktif—mencegah layar sebelumnya tembus pandang.
- `PanelLayerRules`:
  - `isMainLayerDrawn(progress)` → `progress < 0.999f`
  - `isMainLayerInteractive(progress, isDragging)` → `!isDragging && progress <= 0.001f`
  - `shouldComposePanel(progress, isDragging)` → `isDragging || progress > 0.001f`
- `LayerGuardRegistry` hanya menghitung lapisan yang *composed* **dan** *drawn*, serta mencatat hingga 50 event tumpang-tindih lokal untuk ditinjau di **Pengaturan > Lainnya > Diagnosa tampilan**.

---

## 3. Sistem Desain, Tema, Kustomisasi Bebas & Gaya Visual

Seluruh token warna, bentuk, jarak, batas, kaca, dan gerak disediakan lewat `AppTheme` (`AppColors`, `AppShapes`, `AppSpacing`, `AppBorders`, `AppGlassTokens`, `AppMotionTokens`). **Jangan hardcode warna hex di dalam composable layar.**

### 4 Gaya Antarmuka (`AppStyle`)
| Gaya | Kunci | Karakteristik Visual |
| :--- | :--- | :--- |
| **Minimalis** *(bawaan)* | `MINIMALIS` | Bersih, lapang, netral (`#FAFAF8` / `#FFFFFF`), garis halus `1.dp`, sudut membulat `16.dp` |
| **Klasik** | `KLASIK` | Nuansa kertas struk hangat (`#F4EFE6` / `#FAF6EE`), garis tinta tegas `2.dp`, sudut `6.dp` |
| **Material 3** | `MATERIAL3` | Standar Android modern, *ripple* aktif, opsi warna dinamis Material You (`dynamicColor`, API 31+) |
| **Kaca** | `KACA` | Permukaan *frosted glass* (`AppGlassBox`) dengan blur `RenderEffect` + *saturation boost* (API 31+, dikontrol `DeviceTierClassifier.shouldAllowGlassBlur`), gradasi lembut + 2 blob paralaks |

### Palet Warna (`PalettePreset`), Hex & Penjaga Kontras (`ContrastGuardCalculator`)
- 6 preset: **Terakota** (`#C4501B`, bawaan), **Samudra** (`#2F6F9F`), **Hutan** (`#2F7D4F`), **Kunyit** (`#C98A12`), **Anggur** (`#9E2A3B`), **Grafit** (`#3B3F45`).
- 1 mode **Kustom** (`CUSTOM`): diatur via `customHue` (default `19f`), `customSaturation` (0.30–1.00, default `0.76f`), **atau** input warna **Hex bebas** (`customAccentHex`).
- **`ContrastGuardCalculator`**: Menghitung luminansi & rasio kontras WCAG 2.1, memeriksa ambang **WCAG AA (`>= 4.5:1`)**, memilih warna teks kontras otomatis (`pickReadableOnColor`), dan menyediakan perbaikan otomatis (`ensureWcagAaAccentOnSurface`).
- Opasitas kaca (`glassOpacity`): konstanta model `0.55f`–`0.95f` (`MIN_GLASS_OPACITY = 0.55f` dijaga untuk kompatibilitas uji unit), slider interaktif di `TampilanScreen` dibatasi `0.60f`–`0.95f` agar teks tetap terbaca.
- Efek grafis (`EffectLevel`): `PENUH`, `HEMAT`, atau `null` (otomatis `HEMAT` jika perangkat RAM rendah atau API < 31).

### Kustomisasi Lanjutan (`TampilanAdvancedSection` + `AppearancePresetStore`)
- **Live Mini Preview**: Pratinjau mini langsung dari kartu, chip, tombol, dan angka uang saat opsi diubah.
- **Override Bentuk & Kedalaman**: `cornerRadiusOverrideDp`, `borderWidthOverrideDp`, `cardShadowEnabled`.
- **Tata Letak Kasir**: Pilihan jumlah kolom kisi menu (`kasirGridColumns`: `1` / `2` / `3`), toggle subjudul menu (`showMenuSubtitle`), dan toggle lencana stok (`showStockBadge`).
- **Skala Font & Kepadatan**: `fontScale` (`0.90f`–`1.20f`) dan `DensityPreset` (`LEGA` `1.15f`, `NORMAL` `1.0f`, `PADAT` `0.85f`). **Aturan keras**: `touchMinSize` selalu dikunci minimal **`48.dp`** di semua kepadatan.
- **Profil Perangkat (`DeviceTierClassifier`)**: Mengklasifikasi perangkat menjadi `LOW` / `MID` / `HIGH` dari kapasitas RAM, jumlah core CPU, dan `isLowRamDevice`, serta menentukan `recommendedBeyondViewportCount` dan `shouldAllowGlassBlur`.
- **3 Slot Preset Kustom** (`AppearancePresetStore`, `SLOT_COUNT = 3`): Simpan, pakai, dan hapus hingga 3 racikan tampilan kustom dalam format JSON (`customPresetsJson`) via `org.json`.

### Mode Warna (`ColorMode`), `DisplayModeSelector` & Kontras Terik (`ContrastMode`)
- **Mode Warna**: `TERANG`, `GELAP`, `SISTEM` (bawaan), `JADWAL` (default gelap `18:00` → `05:30`), didukung utilitas `DisplayModeSelector`.
- **Kontras Terik** (`ContrastMode`): `MATI` (bawaan), `HIDUP`, `OTOMATIS` (memakai `Sensor.TYPE_LIGHT` dengan histeresis `SunContrastHysteresis`: aktif jika ≥ **8.000 lux** selama ≥ 5 detik, nonaktif jika ≤ **3.000 lux** selama ≥ 10 detik).

### Aturan Visual & Aksesibilitas Wajib
- **Angka uang**: Selalu gunakan komponen `AppMoneyText` (font *tabular numerals* / `tnum`) agar nominal sejajar rapi.
- **Kode QR**: Wajib tampil **hitam di atas putih** (`QrisDisplay`), tidak boleh terpengaruh mode gelap atau warna tema.
- **Target sentuh minimal**: **48 dp × 48 dp** untuk semua tombol, ikon sekunder, chip, dan kontrol interaktif (bahkan pada `DensityPreset.PADAT`).
- **Padding konsisten**: Skala `AppSpacing` (`xs=4`, `sm=8`, `md=12`, `lg=16`, `xl=24`, `xxl=32` dp, `screenPadding=16.dp`, `primaryMinHeight=56.dp`).
- **Aksesibilitas**: Semua `Image` dan `IconButton` non-dekoratif memiliki `contentDescription`; judul seksi memakai `semantics { heading() }`; kontrol utama memiliki `Modifier.testTag("snake_case")`.

---

## 4. Sistem Gerak (Motion), Kebijakan Sheet & Komponen Interaktif (`ui.motion`)

### Level Animasi (`MotionMode` → `ResolvedMotionLevel`)
- `IKUTI_SISTEM` *(bawaan)*: membaca `ANIMATOR_DURATION_SCALE` sistem → `≤ 0f` menjadi `MATI`, `< 0.7f` menjadi `HEMAT`, selebihnya `PENUH`.
- `PENUH`: seluruh efek fluida aktif (spring, paralaks, shared bounds, flip 3D, morph, presenter scaling, bounce dialog).
- `HEMAT`: **hanya *fade* 120 ms** (tanpa shared bounds, paralaks, flip, bounce, morph, maupun penyusutan skala presenter; dim overlay tipis tetap diizinkan).
- `MATI`: instan (0 ms).
- **Haptik**: Mengikuti sakelar terpisah `hapticsEnabled` (`rememberAppHaptics()`).
- **Jank Monitor** (`AppJankMonitor`): Memantau frame lambat (>32 ms); jika >10% dalam 3 detik, menawarkan tombol beralih ke *Efek hemat* (dapat ditutup lewat `jankHintDismissed`).

### Kebijakan Detent `AppSheet` (`SheetDetentPolicy`)
Seluruh *half-height sheet* untuk form, kalkulator, daftar panjang, detail pesanan, dan struk telah diaudit dan diangkat ke detent penuh (`LARGE`, `allowMediumDetent = false`, `autoExpandOnIme = true`) dengan *sticky footer* yang menghormati `navigationBarsPadding()` dan `WindowInsets.ime`:

| `SheetDetentPolicy.SheetKind` | `initialDetent` | `allowMediumDetent` | `autoExpandOnIme` | Contoh Pemakaian |
| :--- | :--- | :--- | :--- | :--- |
| `PAYROLL_CALCULATION` | `LARGE` | `false` | `true` | `PayrollCalculationSheet` (sticky `Bayar Rp ...`) |
| `PAYMENT` | `LARGE` | `false` | `true` | `PaymentSheet` (`NewKasirScreen`) |
| `CART` | `LARGE` | `false` | `true` | `CartSheet` (`NewKasirScreen`) |
| `FORM_EDITOR` | `LARGE` | `false` | `true` | Editor pengeluaran, tutup kasir, edit settlement, edit harga |
| `LONG_LIST_OR_HISTORY` | `LARGE` | `false` | `true` | `AddMenuBottomSheet`, `ShoppingListSheetContent`, `StockHistoryDialog`, `PriceUpdateImpactSheetContent` |
| `RECEIPT_PREVIEW` | `LARGE` | `false` | `true` | `ReceiptPreviewSheetContent` (Kasir, Pesanan, EditOrder) |
| `ORDER_DETAIL` | `LARGE` | `false` | `true` | `OrderDetailSheetContent` (`PesananScreen`) |
| `QUICK_VARIANT_PICKER` | `MEDIUM` | `true` | `true` | `QuickVariantSheetContent` (`NewKasirScreen`) |
| `COMPACT_CONFIRM` | `MEDIUM` | `true` | `true` | `PaymentSuccessSheetContent`, `WarningsSheetContent`, `ApaYangBerubahIntroSheet`, demo `GaleriAnimasiScreen` |

### Token Gerak Utama (`MotionTokens`)
| Token | Nilai | Kegunaan |
| :--- | :--- | :--- |
| `PrimarySpring` | `spring(DampingRatioNoBouncy, StiffnessMediumLow)` | Navigasi, panel Pengaturan, sheet, tab, drag |
| `PopSpring` | `spring(DampingRatioMediumBouncy, StiffnessLow)` | Munculnya dialog (`BouncyDialog`) |
| `AlternativeEasing` | `CubicBezierEasing(0.2f, 0f, 0f, 1f)` | Tween alternatif |
| `HematFadeMs` | `120 ms` | Semua transisi saat level `HEMAT` |
| `FadeThroughOutMs / InMs / DelayMs` | `90 / 210 / 90 ms` | Pindah tab tidak bersebelahan |
| `PresenterScale / CornerRadius / Dim` | `0.94f` / `24.dp` / `0.12f` hitam | Efek *stack-over* di belakang panel atau sheet besar |
| `PushParallaxFraction / PushDimAlpha` | `0.30f` (30% lebar) / `0.10f` hitam | Push/pop layar detail ala iOS |
| `SheetMediumDetent / LargeDetent / Radius` | `0.55f` / `0.94f` / `28.dp` | Bottom sheet (`AppSheet`) |
| `ParallaxFactor` | `0.50f` | Parallax header/latar |
| `SwipeMaxRotation / Threshold / Vel` | `±15°` / `35%` lebar / `1000 dp/s` | Kartu geser (`SwipeableCardStack`) |
| `SwipeThrowOutMs` | `250 ms` | Lempar kartu keluar |
| `FlipDurationMs` | `500 ms` | Balik kartu 3D (`FlipCard`) |
| `PanelAnchorThreshold / EdgeDragStrip` | `0.40f` (40%) / `24.dp` | Ambang buka/tutup panel geser Pengaturan |
| `PeekTailWidth / Height / VerticalBias` | `20.dp` / `180.dp` / `0.55f` | *(Tidak lagi dipakai di shell utama; hanya untuk demo di `GaleriAnimasiScreen`)* |

### Daftar Komponen `ui.motion` Siap Pakai
- `AppSheet` — Bottom sheet dengan `SheetInitialDetent`, `allowMediumDetent`, `autoExpandOnIme` (`WindowInsets.ime`), sudut atas 28 dp, handle geser, *interruptible* dengan `Animatable.stop()`, mengirim `onLargeDetentProgress` untuk efek *presenter shrink*. **(Sudah tidak ada `ModalBottomSheet` di codebase; seluruh sheet memakai `AppSheet` dan diteruskan via `AppOverlayHost`.)**
- `AppSideDrawer` — Drawer samping (menu ekspor/laporan di `NewLaporanScreen`).
- `BouncyDialog` — Dialog dengan `PopSpring`.
- `SwipeableCardStack` — Tumpukan kartu geser kiri/kanan dengan rotasi ±15°, ambang 35% atau 1000 dp/s (*Mode kartu* di `PesananScreen`).
- `FlipCard` — Kartu balik 3D 500 ms pada sumbu Y (omzet Laporan dan saldo Kas).
- `Parallax` + `rememberScrollTracker()` — Efek paralaks header/latar saat scroll.
- `MorphingIcon` & `AnimatedChevronCloseIcon` — Ikon Canvas morph (3 garis ↔ X di top overlay, chevron ↔ tutup di dok keranjang).
- `ExpandableSection` — Akordeon tinggi halus dengan `PrimarySpring`.
- `PresenterLayer` (`presentedBehind`) — Modifier penyusutan skala 0.94, sudut 24 dp, dan dim 12% untuk lapisan belakang.
- `SharedElementSupport` (`appSharedBounds`) & `TransitionSpecs` (`SharedAxis.X/Y/Z`, `FadeThrough`, iOS push/pop).
- `GaleriAnimasiScreen` — Layar demo untuk menguji seluruh komponen di atas (*Pengaturan > Lainnya > Galeri animasi*).

> **Catatan Performa**: Seluruh translasi, skala, rotasi, dan alpha animasi wajib dibaca di dalam lambda `Modifier.graphicsLayer { }` atau `drawWithContent` agar tidak memicu rekomposisi per frame.

---

## 5. Rincian UI/UX, Fitur Booth & Audio per Layar

### A. Tab `KASIR` (`NewKasirScreen`)
- **Keep Screen On (Booth)**: `MainActivity` mengaktifkan `FLAG_KEEP_SCREEN_ON` saat `keepScreenOnWhenOpen = true` dan shift kasir sedang buka (`isShiftOpen`), dapat diatur di Pengaturan.
- **Header**: Nama booth (`boothName`), titik indikator status, tombol cepat **Buka kasir** (modal saldo awal shift), pill **Peringatan**, serta slot kanan atas untuk `MorphingIcon`.
- **Filter & Kisi Menu**: Strip chip kategori, kisi menu adaptif **1/2/3 kolom** (`kasirGridColumns`), opsi tampil/sembunyi subjudul (`showMenuSubtitle`) dan lencana stok (`showStockBadge`). `Ketuk` = tambah langsung; `tekan lama` = buka `QuickVariantSheetContent` (`MEDIUM` + `autoExpandOnIme`).
- **Ulang Terakhir (1-Tap)**: Tombol cepat menduplikasi item pesanan terakhir ke keranjang via `DuplicateOrderMapper`.
- **Info Promo & Pesanan Aktif**: Pill pengingat promo aktif dan strip chip pesanan *Berjalan*.
- **Dok Keranjang → `CartSheet` → `PaymentSheet` → Struk PNG**:
  - `CartSheet` & `PaymentSheet` terbuka penuh (`LARGE`, `autoExpandOnIme = true`).
  - `PaymentSheet` dilengkapi tombol hapus semua digit **`C`**, kembalian otomatis untuk **Tunai**, **QRIS** statis/dinamis hitam-di-atas-putih, konfirmasi otomatis dari notifikasi QRIS, banner hitung mundur pencocokan QRIS, dan fallback offline.
  - Pratinjau & bagikan struk gambar PNG native `Canvas` (`ReceiptImageRenderer` + `ReceiptPreviewSheetContent` + `file_paths.xml` via `FileProvider`).

### B. Tab `PESANAN` (`PesananScreen`)
- **3 Segmen**: *Berjalan*, *Hari ini*, dan *Riwayat* (pemilih tanggal dan filter).
- **2 Mode Tampilan**: *Daftar* dan *Mode kartu* (`SwipeableCardStack`: geser kanan *Selesai* / kiri *Lewati* + *Undo*).
- **Rincian, Struk PNG & Ubah Pesanan**: `OrderDetailSheetContent` penuh (`LARGE`), pratinjau/berbagi struk PNG (`ReceiptPreviewSheetContent`), navigasi ke `EditOrderScreen` (tambah/kurang item, kurang bayar / refund, `AddMenuBottomSheet` penuh dengan grid `.weight(1f)`), serta dialog batal (*void*).

### C. Tab `LAPORAN` (`NewLaporanScreen`)
- **Filter Periode**: *Hari ini*, *7 hari*, *Bulan ini*, dan *Kustom*.
- **Menu Aksi Samping**: Ikon menu di top bar membuka `AppSideDrawer` berisi *Ekspor CSV*, *Bagikan WhatsApp*, *Ringkasan Mingguan* (`RingkasanMingguan`), dan *Laporan Bulanan PDF* (`LaporanBulanan`).
- **Konten Utama**: Kartu Hero Omzet & KPI Bento memakai `FlipCard`, grafik penjualan (tertunda saat pager scroll via `LocalPagerScrolling`), rincian per menu, grafik jam sibuk, `ExpandableSection` *Pemakaian Bahan*, pintasan **Pengeluaran**, serta alur **Tutup kasir** (`TutupKasirSheetContent` penuh + `autoExpandOnIme`).

### D. Tab `KELOLA` (`KelolaHubScreen`)
- **Banner Atas**: Peringatan aktif dan kartu ringkasan *Kas tunai* & *Saldo QRIS* (bila `kasEnabled` aktif).
- **Daftar Modul Pengelolaan**:
  1. **Menu, Varian & Resep** (`MenuResep` → `MenuVarian`, `BahanResep`) — Kategori, menu, varian, bahan baku, resep, default cup.
  2. **Pengeluaran** (`Pengeluaran`) — Biaya operasional harian (`ExpenseEditorSheetContent` penuh + `autoExpandOnIme`).
  3. **Stok** (`Stok`) — Saldo stok, prediksi habis (`StockForecastCalculator`), riwayat stok & dampak harga penuh (`LARGE`, `.weight(1f)`), serta `ShoppingListSheetContent` dengan tombol **`Salin WA`** / **`Kirim WA`** via `ShoppingListWhatsAppFormatter`.
  4. **Kas** (`Kas`) — Kartu saldo `FlipCard`, mutasi kas, transfer tunai↔QRIS, penyesuaian saldo, pencatatan manual, dan riwayat edit kas.
  5. **Promo** (`Promo`) — Grup item promo & aturan diskon otomatis (`PromoEngine`).
  6. **Karyawan & Gaji** (`Karyawan`) — Daftar karyawan, `EmployeeDetailScreen`, penyesuaian, dan `PayrollCalculationSheet` penuh (`LARGE`) dengan sticky footer **`Bayar Rp ...`** + `navigationBarsPadding()`.

### E. Panel Geser `PENGATURAN` (`PengaturanHubScreen` + 16 Sub-Rute)
Header besar **"Pengaturan"** (*collapsible `AppTopBar`*) + strip geser tutup di tepi kiri (24 dp).
- **Banner Peringatan & Kartu "Kesiapan toko"**: Persentase kesiapan 7 butir (`ReadinessCalculator`): nama toko, konfigurasi QRIS, akun backup Google, riwayat backup berhasil, folder salinan lokal, pengingat harian, dan pendengar notifikasi Suara QRIS.
- **Grup `Umum`**:
  - **Toko** (`Toko`): Nama booth, jam ganti hari (`cutoffHour`, default `04:00`), dan sakelar **`keepScreenOnWhenOpen`** (layar tetap menyala saat kasir buka).
  - **Tampilan** (`Tampilan`): Gaya (`MINIMALIS`/`KLASIK`/`MATERIAL3`/`KACA`), mode warna (`DisplayModeSelector`: `TERANG`/`GELAP`/`SISTEM`/`JADWAL`), palet (6 preset + kustom hue/sat + **Hex dengan penjaga kontras WCAG AA**), dynamic color, opasitas kaca (`60%–95%`), tingkat efek, kontras terik, level animasi, haptik, `Geser antar tab`, serta **`TampilanAdvancedSection`** (Live Mini Preview, radius/border/bayangan, grid Kasir 1/2/3 kolom, toggle subjudul/lencana stok, font scale `90%–120%`, kepadatan `Lega/Normal/Padat`, indikator `DeviceTier`, dan 3 slot preset kustom). *(Opsi UI ekor Pengaturan telah dihapus.)*
  - **Fitur** (`Fitur`): Sakelar modul opsional (`stockEnabled`, `hppEnabled`, `kasEnabled`, `payrollEnabled`, `promoEnabled`, `qrisSoundEnabled`).
- **Grup `Pembayaran`**:
  - **Pembayaran** (`PembayaranQris`): Mode QRIS Statis / Dinamis, unggah/pindai gambar atau payload QR.
  - **Suara QRIS** (`SuaraQris` — tampil saat `qrisSoundEnabled = ON`):
    - **8 Varian Chime Pembuka Offline** (`QrisChimeSynthesizer`, PCM 16-bit 22,05/24 kHz + enkoding WAV): `none` (*Tanpa Nada*), `kasir_ding` (*Ding Kasir*, bawaan), `ding_dong` (*Ding-Dong Toko*), `kafe_bell` (*Bel Kafe*), `marimba_up` (*Marimba Naik*), `kristal_ping` (*Kristal Halus*), `kapsul_pop` (*Pop Modern*), `konfirmasi_pro` (*Konfirmasi Cepat*). Dilengkapi tombol pratinjau `▶`, slider volume (`20%–100%`), dan tombol **`Tes Chime + Kalimat`**.
    - **Mesin Audio Tahan Banting (`PcmAudioEngine`)**: Fallback multi-rute `MODE_STREAM` (`24k/MEDIA/SPEECH` → `44.1k/MEDIA/MUSIC` → `48k/MEDIA/MUSIC` → `24k/ACCESSIBILITY/SPEECH` → `22.05k/STATIC/MEDIA/SONIFICATION`) dengan resampling otomatis, pengecekan `minBuf > 0`, pelepasan instan saat gagal inisialisasi, serta fallback **`MediaPlayer` WAV** khusus chime. Seluruh jalur audio chime & TTS menggunakan `USAGE_MEDIA`.
    - **TTS Sistem Multi-Engine (`QrisTtsManager` + `TtsLocaleFallbackPolicy`)**: Deklarasi `<queries>` untuk `android.intent.action.TTS_SERVICE` di manifest; fallback engine (`default` → `com.google.android.tts` → engine terpasang lain) & locale (`id-ID` → `in-ID` → `id` → default sistem, terdeduplikasi). Menampilkan diagnostik `activeEnginePackage`, `activeLocaleTag`, `lastError`, plus tombol **`Muat ulang TTS`**, **`Pengaturan TTS HP`**, dan **`Tes Suara QRIS Penuh (Rp 15.000)`**.
    - **Perekam & Paket Suara Lokal** (`VoicePackRecorder`, `VoicePackManager`, `VoiceRecorderValidator`, `VoiceRecorderDialog`): Fallback sumber mikrofon (`MIC` → `VOICE_RECOGNITION` → `DEFAULT`), tolak rekaman `< 500 ms` (`MIN_CLIP_DURATION_MS`) & file korup `<= 512 byte` (`MIN_CLIP_FILE_BYTES`), penulisan atomik + `fd.sync()` + verifikasi ukuran, pembatalan `activeJob` saat dialog ditutup, dan pesan error eksplisit saat tombol **`Putar`** gagal.
    - **Pipeline Segar**: `QrisNotificationPipeline.processPostedNotification` selalu membaca `settingsRepository.getSnapshot()` terbaru di setiap notifikasi masuk.
- **Grup `Backup & Notifikasi`**:
  - **Backup & Pulihkan** (`Backup`): Login Google (Credential Manager) + sinkronisasi Firestore otomatis/manual.
  - **Salinan lokal** (`SalinanLokal`): Snapshot ZIP ke folder pilihan pengguna (SAF, *local-only*).
  - **Pengingat** (`Pengingat`): Jadwal notifikasi lokal buka/tutup kasir, backup, dan ringkasan mingguan (WorkManager).
  - **Data** (`Data`): Ekspor & impor JSON lengkap.
- **Grup `Informasi`**:
  - **Lainnya** (`Lainnya`): Akses **Diagnosa tampilan** (`DiagnosaTampilan`), **Pemeriksaan data** (`PemeriksaanData`), dan **Galeri animasi** (`GaleriAnimasi`).
  - **Apa yang berubah** (`ApaYangBerubah`): Panduan migrasi lokasi fitur bagi pengguna lama.
  - **Tentang** (`Tentang`) & **Lisensi** (`Lisensi`): Info versi, build date, versi skema DB (13), dan lisensi.

---

## 6. Model Data, Kalkulator & Layanan Latar

### Database Lokal: Room (`AppDatabase`, `nescaffee_pos.db`, Versi 13)
- **33 Entitas**:
  - *Menu & Varian*: `CategoryEntity`, `MenuItemEntity`, `VariantGroupEntity`, `VariantOptionEntity`, `MenuItemVariantGroupCrossRef`
  - *Keranjang & Pesanan*: `CartLineEntity`, `CartLineVariantEntity`, `OrderEntity`, `OrderLineEntity`, `OrderLineVariantEntity`, `OrderPaymentEntity`, `OrderEditEntity`, `OrderPromoEntity`
  - *Keuangan & Tutup Kasir*: `ExpenseEntity`, `DailyCloseEntity`, `DayOpenEntity`, `KasEntryEntity`, `KasEntryEditEntity`
  - *Stok & Resep*: `IngredientEntity`, `RecipeLineEntity`, `DefaultCupIngredientEntity`, `VariantOptionIngredientEntity`, `StockMovementEntity`
  - *Karyawan & Gaji*: `EmployeeEntity`, `PayrollPayoutEntity`, `PayrollAdjustmentEntity`
  - *QRIS & Suara*: `QrisNotificationEntity`, `VoicePackEntity`, `VoiceClipEntity`
  - *Promo & Sinkron*: `PromoGroupEntity`, `PromoGroupItemEntity`, `PromoEntity`, `SyncStateEntity`
- **14 DAO**: `menuDao`, `cartDao`, `orderDao`, `reportDao`, `expenseDao`, `dailyCloseDao`, `backupDao`, `syncStateDao`, `inventoryDao`, `kasDao`, `payrollDao`, `qrisNotificationDao`, `promoDao`, `voicePackDao`.
- **Seed Awal (`onCreate`)**: Kategori *Kopi*, *Non-kopi*, *Tambahan*; grup varian *Kopi* (Normal/Strong), *Gula* (Normal/Less sugar), *Suhu* (Es/Panas); serta 6 menu awal termasuk *Caffe Latte* Rp 10.000, *Kopi Susu Gula Aren* Rp 12.000, *Americano* Rp 8.000, *Matcha Latte* Rp 13.000, *Cokelat Susu* Rp 12.000, *Extra Espresso* Rp 3.000.

### Preferensi (`SettingsRepository` / DataStore `nescaffee_settings`)
Seluruh preferensi baru disimpan di DataStore (tanpa mengubah Room v13):
- **`AppSettings`**: Nama toko, jam cutoff, QRIS, akun backup, sakelar modul (`stockEnabled`/`hppEnabled`/`kasEnabled`/`payrollEnabled`/`promoEnabled`/`qrisSoundEnabled`), parameter stok/HPP/penggajian/suara QRIS, **`qrisChimeVariant`** (`DEFAULT_VARIANT_ID = "kasir_ding"`), **`qrisChimeVolume`** (`0.85f`), **`keepScreenOnWhenOpen`** (`true`), `reminders`, metadata snapshot lokal, `whatNewIntroSeen`.
- **`AppearanceSettings`**: `style`, `colorMode`, `scheduleStartMinute`, `scheduleEndMinute`, `palette`, `customHue`, `customSaturation`, **`customAccentHex`**, `dynamicColor`, `glassOpacity`, `effects`, `contrast`, `motion`, `hapticsEnabled`, `jankHintDismissed`, `showSettingsTail` *(legacy, tidak dipakai untuk handle)*, `swipeBetweenTabs`, **`cornerRadiusOverrideDp`**, **`borderWidthOverrideDp`**, **`cardShadowEnabled`**, **`kasirGridColumns`**, **`showMenuSubtitle`**, **`showStockBadge`**, **`fontScale`**, **`densityPreset`**, **`customPresetsJson`**.

### Layanan Latar & Engine Bisnis (`data/`)
- **Kalkulator & Engine Bisnis**: `KasAndOrderEditCalculator`, `PayrollCalculator`, `StockAndHppCalculator`, `PromoEngine`, `StockForecastCalculator`, `IngredientPriceUpdater`, `WeeklySummaryBuilder`, `MonthlyReportDataBuilder`, `MonthlyPdfGenerator`, `DataIntegrityChecker`, `QrisNotificationParser`, `QrisPayloadProcessor`.
- **Utilitas Booth & Tema Baru**: `DuplicateOrderMapper`, `ReceiptImageRenderer`, `ShoppingListWhatsAppFormatter`, `DisplayModeSelector`, `ContrastGuardCalculator`, `DeviceTierClassifier`, `AppearancePresetStore`.
- **Audio, Chime & TTS QRIS**: `QrisChimeSynthesizer`, `PcmAudioEngine`, `QrisTtsManager`, `TtsLocaleFallbackPolicy`, `VoicePackRecorder`, `VoicePackManager`, `VoiceRecorderValidator`, `QrisNotificationPipeline`.
- **Backup & Ekspor**: `BackupSerializer` (Moshi JSON), `SnapshotManager` (SAF ZIP lokal), `FirestoreBackupRepository` + `FirebaseAuthHelper` (Credential Manager Google Sign-In; **tidak** memakai anonymous auth).
- **Layanan Android & Manifest** (`AndroidManifest.xml`):
  - `<queries>`: `MAIN`/`LAUNCHER` dan **`android.intent.action.TTS_SERVICE`** (agar semua engine TTS perangkat terdeteksi di Android 11+).
  - `QrisNotificationListenerService` (`BIND_NOTIFICATION_LISTENER_SERVICE`) + `QrisKeepAliveService` (`FOREGROUND_SERVICE_SPECIAL_USE`, mode andal).
  - `BootReceiver` (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`) + `ReminderScheduler`/`ReminderWorker` (WorkManager).
  - `FileProvider` (`${applicationId}.fileprovider` + `res/xml/file_paths.xml`) untuk berbagi berkas CSV/PDF/ZIP dan struk PNG.

---

## 7. Aturan Wajib & Larangan Ketat untuk Prompt Patch Gemini

> [!CAUTION]
> **Selalu salin atau rujuk aturan di bawah ini saat meminta Gemini membuat prompt *patch* agar tidak merusak database, logika bisnis, audio, maupun stabilitas UI.**

### A. ZONA TERLARANG (DILARANG KERAS untuk Patch UI/UX)
1. **Database Room (Versi 13)**:
   - Jangan menambah, menghapus, atau mengubah nama kolom/tabel pada 33 entitas Room.
   - Jangan mengubah 14 DAO, `DatabaseMigrations`, `CURRENT_SCHEMA_VERSION = 13`, maupun seed awal `AppDatabase.seedInitialData()`. Semua preferensi baru **wajib** di DataStore `nescaffee_settings`.
2. **Logika Bisnis & Kalkulator**:
   - Jangan mengubah rumus atau perilaku pada `KasAndOrderEditCalculator`, `PayrollCalculator`, `StockAndHppCalculator`, `PromoEngine`, `StockForecastCalculator`, `IngredientPriceUpdater`, `WeeklySummaryBuilder`, `MonthlyReportDataBuilder`, `MonthlyPdfGenerator`, `DataIntegrityChecker`, `QrisNotificationParser`, dan `QrisPayloadProcessor`.
3. **Layanan Latar, Backup & Izin**:
   - Jangan mengubah `WorkManager` / `ReminderWorker` / `BackupScheduler` / `BootReceiver`, `QrisNotificationListenerService`, `QrisKeepAliveService`, `BackupSerializer`, `SnapshotManager`, `FirestoreBackupRepository`, maupun izin/queries di `AndroidManifest.xml` (termasuk `<queries>` `TTS_SERVICE`), kecuali patch secara eksplisit menargetkan fitur itu.
4. **Build & Signing**:
   - Jangan menghapus atau memodifikasi `signingConfigs` (`release` dan `debugConfig`), `debug.keystore`, `applicationId`, atau `namespace` di `app/build.gradle.kts`.
   - Jangan menambah library pihak ketiga baru untuk UI/audio/animasi jika bisa diselesaikan dengan AndroidX Compose/SDK resmi.
5. **Paritas Fitur**:
   - Setiap fitur, pengaturan, tombol ekspor, dan deep link notifikasi yang sudah ada hari ini **wajib tetap dapat dijangkau**. Jangan membuang kontrol yang aktif atau meninggalkan tombol mati (*dead-end*).

### B. ATURAN WAJIB UI, NAVIGASI, AUDIO & MOTION
1. **Pertahankan Arsitektur 4 Tab + Tombol `MorphingIcon` (TANPA Peek / Tail)**:
   - **Jangan** mengembalikan tab Pengaturan ke bottom bar.
   - **Jangan** menghidupkan kembali gagang *Peek / Tail* atau padding kanan `20 dp` di tab utama; gunakan tombol tunggal `MorphingIcon` (3 garis ↔ X) di kanan atas.
   - Jangan mengganti `AppNavigationController` atau `SettingsPanelController` dengan navigasi ganda yang bertabrakan.
2. **Aturan Lapisan Buram (`AppScreen`) & `LayerGuard`**:
   - Setiap destinasi dan sub-halaman baru wajib dibungkus `AppScreen` agar latar belakang buram mengikuti gaya aktif.
   - Saat panel Pengaturan *settled open* (`progress ≥ 0.999f`), lapisan utama tetap *composed* tetapi **tidak** digambar, tidak bisa disentuh, dan disembunyikan dari TalkBack (`PanelLayerRules`).
3. **Gunakan Komponen Motion Resmi (`ui.motion`) & `SheetDetentPolicy`**:
   - Gunakan `AppSheet` (bukan `ModalBottomSheet` bawaan M3), `BouncyDialog`, `AppSideDrawer`, `SwipeableCardStack`, `FlipCard`, `ExpandableSection`, `Parallax`, dan token dari `MotionTokens`.
   - Semua sheet form, kalkulator, daftar panjang, detail pesanan, dan pratinjau struk wajib mengikuti `SheetDetentPolicy` (`LARGE`, `allowMediumDetent = false`, `autoExpandOnIme = true`) dengan sticky footer + `navigationBarsPadding()`.
   - Setiap animasi wajib mematuhi **4 level**: `PENUH`, `HEMAT` (fade 120 ms saja), `MATI` (instan), dan `IKUTI_SISTEM`, serta sakelar `hapticsEnabled`.
   - Gunakan `Modifier.graphicsLayer { }` / `drawWithContent` untuk animasi frame-by-frame, dukung gestur *interruptible* (`Animatable.stop()`), dan patuhi `DeviceTierClassifier` untuk `beyondViewportPageCount` dan `shouldAllowGlassBlur`.
4. **Dukung 4 Gaya, Kontras WCAG & Siang/Malam**:
   - Semua UI baru harus tampil rapi di `MINIMALIS`, `KLASIK`, `MATERIAL3`, dan `KACA`, baik mode `TERANG`, `GELAP`, maupun `Kontras terik`, memakai token `AppTheme` (tanpa hex hardcoded).
   - Warna aksen kustom harus divalidasi dengan `ContrastGuardCalculator` (target WCAG AA `>= 4.5:1`).
   - Kode QR **wajib** hitam di atas putih (`QrisDisplay`).
5. **Keamanan Jalur Audio QRIS**:
   - Jangan kembalikan `PcmAudioEngine` ke `MODE_STATIC` tunggal / `USAGE_ASSISTANCE_ACCESSIBILITY`; pertahankan fallback `MODE_STREAM` + `USAGE_MEDIA` + `MediaPlayer` WAV chime, serta validasi `VoiceRecorderValidator` (`>= 500 ms` & `> 512 byte`).
6. **Aksesibilitas & Tata Letak**:
   - Minimal target sentuh **48 dp** (termasuk saat `DensityPreset.PADAT`), beri `contentDescription` pada ikon/gambar penting, gunakan `semantics { heading() }` pada judul seksi, `testTag("snake_case")` pada kontrol utama, dan `AppMoneyText` (`tnum`) untuk angka uang.
7. **Status & Kompatibilitas Uji Unit**:
   - **166/166 unit test JVM lulus**: `ExampleUnitTest` (142), `PatchTahapTest` (7), plus 6 suite baru (`TtsLocaleFallbackPolicyTest`, `QrisChimeSynthesizerTest`, `VoiceRecorderValidationTest`, `SheetDetentPolicyTest`, `ContrastGuardCalculatorTest`, `DeviceTierClassifierTest`).
   - `AppearanceSettings.MIN_GLASS_OPACITY` tetap `0.55f` agar `ExampleUnitTest` tetap lulus (slider `TampilanScreen` membatasi `0.60f..0.95f`).
   - Catatan diketahui: `ExampleRobolectricTest` memiliki kegagalan *pre-existing* karena `WorkManagerInitializer` dinonaktifkan di manifest. Jangan memodifikasi inisialisasi `WorkManager` hanya untuk mengubah hasil uji tersebut.

---

## 8. Template Prompt Patch Siap Pakai untuk Gemini

Salin template di bawah ini, isi bagian di dalam `[...]`, lalu kirim ke Gemini:

```markdown
Buatkan patch UI/UX untuk aplikasi Android POS **Nescaffee** (Kotlin, Jetpack Compose, Material 3).
Gunakan konteks arsitektur dari `APP_CONTEXT.md`.

=== TUJUAN PATCH ===
[Jelaskan perubahan UI/UX, fitur booth, audio, atau optimasi yang diinginkan secara spesifik]

=== LAYAR / KOMPONEN TERDAMPAK ===
[Mis.: Tab Kasir (NewKasirScreen) / Pengaturan > Tampilan / Pengaturan > Suara QRIS / AppSheet]

=== BATASAN WAJIB (JANGAN DILANGGAR) ===
- JANGAN ubah skema Room v13 (33 entitas, 14 DAO, migrasi, seed); semua preferensi baru wajib di DataStore `nescaffee_settings`.
- JANGAN ubah kalkulator/engine bisnis, WorkManager, backup/snapshot, atau signingConfigs/applicationId/namespace.
- Pertahankan arsitektur 4 tab (Kasir, Pesanan, Laporan, Kelola) + panel geser Pengaturan yang dibuka via tombol tunggal MorphingIcon kanan atas (TANPA menghidupkan kembali Peek / Tail maupun padding kanan 20 dp).
- Pertahankan AppScreen buram, PanelLayerRules, LayerGuardRegistry, dan prioritas BackAction (overlay -> sub-rute panel -> tutup panel -> pop root -> tab Kasir -> exit).
- Gunakan komponen `ui.motion` (AppSheet, bukan ModalBottomSheet; BouncyDialog; AppSideDrawer; dll.), patuhi `SheetDetentPolicy` (sheet form/kalkulator/list/detail/struk wajib LARGE + autoExpandOnIme + sticky footer), dan token MotionTokens.
- Patuhi 4 level animasi (PENUH / HEMAT fade 120 ms / MATI instan / IKUTI_SISTEM), sakelar Haptik, `Modifier.graphicsLayer { }`, `Animatable.stop()`, serta `DeviceTierClassifier` untuk `beyondViewportPageCount` & blur kaca.
- Pertahankan jalur audio `PcmAudioEngine` (MODE_STREAM fallback + USAGE_MEDIA + MediaPlayer WAV), `<queries>` `TTS_SERVICE`, dan validasi `VoiceRecorderValidator` bila menyentuh Suara QRIS.
- Jaga tampilan rapi di 4 gaya (MINIMALIS, KLASIK, MATERIAL3, KACA), terang/gelap, kontras terik, WCAG AA (>= 4.5:1), QR hitam-di-atas-putih, angka uang tabular (`AppMoneyText`), dan target sentuh >= 48 dp.
- Jangan ubah `AppearanceSettings.MIN_GLASS_OPACITY = 0.55f` atau inisialisasi WorkManager (kegagalan pre-existing `ExampleRobolectricTest` dibiarkan).
- Setelah selesai, jalankan `compile_applet` dan pastikan 166/166 unit test JVM tetap lulus bila menyentuh logika.
```
