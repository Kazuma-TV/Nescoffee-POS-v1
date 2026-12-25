package com.example.ui.motion

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.ui.components.AppCard
import com.example.ui.components.AppTopBar
import com.example.ui.theme.AppTheme
import com.example.ui.theme.ResolvedMotionLevel
import kotlinx.coroutines.launch

/**
 * Self-contained interactive demo of the "peek / tail" Settings panel container architecture.
 * Uses dummy data only so users can inspect every fluid interaction inside Galeri animasi.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MainContainerDemo(
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    val demoTabs = listOf("Kasir", "Pesanan", "Laporan", "Kelola")

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(340.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black)
    ) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val anchorState = remember(widthPx) {
            AnchoredDraggableState(
                initialValue = PanelAnchor.CLOSED,
                anchors = DraggableAnchors {
                    PanelAnchor.CLOSED at widthPx
                    PanelAnchor.OPEN at 0f
                }
            )
        }

        val currentOffset = if (anchorState.offset.isNaN()) widthPx else anchorState.offset
        val progress = (1f - (currentOffset / widthPx)).coerceIn(0f, 1f)

        fun togglePanel() {
            scope.launch {
                val target = if (anchorState.currentValue == PanelAnchor.OPEN) {
                    PanelAnchor.CLOSED
                } else {
                    PanelAnchor.OPEN
                }
                if (motion.level == ResolvedMotionLevel.MATI) {
                    anchorState.dispatchRawDelta(if (target == PanelAnchor.OPEN) -widthPx else widthPx)
                } else {
                    anchorState.animateTo(target)
                }
            }
        }

        // Layer 1: MAIN layer with Presenter scale / corner / dim
        PresenterLayer(
            progressProvider = { progress },
            modifier = Modifier
                .fillMaxSize()
                .zIndex(0f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.background)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(start = 16.dp, end = 52.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = demoTabs[selectedTab],
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Konten dummy tab ${demoTabs[selectedTab]}.\nTarik ekor di kanan atau ketuk ikon menu.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                NavigationBar(
                    containerColor = colors.surface,
                    modifier = Modifier.height(60.dp)
                ) {
                    demoTabs.forEachIndexed { idx, label ->
                        NavigationBarItem(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            icon = {},
                            label = { Text(label, maxLines = 1) }
                        )
                    }
                }
            }

            // Peek Tail shortcut on the right edge (20 dp wide, 180 dp max, thumb zone ~55%)
            Surface(
                onClick = { togglePanel() },
                shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp),
                color = colors.surface,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 96.dp)
                    .width(MotionTokens.PeekTailWidthDp.dp)
                    .height(148.dp)
                    .systemGestureExclusion()
                    .semantics { contentDescription = "Buka panel Pengaturan" }
                    .anchoredDraggable(
                        state = anchorState,
                        orientation = Orientation.Horizontal
                    )
                    .testTag("demo_peek_tail")
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(28.dp)
                            .clip(CircleShape)
                            .background(colors.onSurfaceVariant.copy(alpha = 0.45f))
                    )
                    Spacer(Modifier.height(6.dp))
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        // Layer 2: Slide-over Settings panel
        if (progress > 0.001f) {
            Surface(
                color = colors.background,
                shape = RoundedCornerShape(
                    topStart = (MotionTokens.PresenterCornerRadiusDp * (1f - progress)).coerceAtLeast(0f).dp,
                    bottomStart = (MotionTokens.PresenterCornerRadiusDp * (1f - progress)).coerceAtLeast(0f).dp
                ),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(1f)
                    .graphicsLayer {
                        translationX = currentOffset.coerceIn(0f, widthPx)
                    }
                    .anchoredDraggable(
                        state = anchorState,
                        orientation = Orientation.Horizontal
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Pengaturan",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground
                    )
                    Text(
                        text = "Panel geser penuh (progress: ${(progress * 100).toInt()}%). Geser ke kanan atau ketuk X untuk menutup.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    listOf("Toko", "Tampilan", "Pembayaran", "Backup").forEach { item ->
                        AppCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = item,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        // Layer 3: Single morphing toggle icon pinned in top overlay above both layers
        IconButton(
            onClick = { togglePanel() },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .zIndex(2f)
                .testTag("demo_morph_toggle")
        ) {
            MorphingIcon(
                progress = progress,
                color = colors.onBackground,
                size = 22.dp
            )
        }
    }
}

@Composable
fun GaleriAnimasiScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val motion = AppTheme.motion
    val scrollTracker = rememberScrollTracker()

    var showSheet by remember { mutableStateOf(false) }
    var sheetPresenterProgress by remember { mutableStateOf(0f) }
    var showDrawer by remember { mutableStateOf(false) }
    var showDialog by remember { mutableStateOf(false) }
    var cardFlipped by remember { mutableStateOf(false) }
    var expandedSmall by remember { mutableStateOf(false) }
    var expandedLarge by remember { mutableStateOf(false) }
    var avdAtEnd by remember { mutableStateOf(false) }
    var morphManual by remember { mutableStateOf(false) }
    val demoCards = remember {
        mutableStateListOf("#201 Kopi Susu Aren", "#202 Matcha Latte", "#203 Americano Es")
    }
    var lastSwipeMsg by remember { mutableStateOf("Geser kartu atau gunakan tombol di bawah.") }

    PresenterLayer(
        progressProvider = { sheetPresenterProgress },
        modifier = modifier.fillMaxSize()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                AppTopBar(
                    title = "Galeri animasi",
                    collapseFraction = 1f,
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("galeri_animasi_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Kembali",
                                tint = colors.onSurface
                            )
                        }
                    }
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(scrollTracker.connection),
                    contentPadding = PaddingValues(
                        start = spacing.screenPadding,
                        end = spacing.screenPadding,
                        top = spacing.sm,
                        bottom = 48.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(spacing.lg)
                ) {
                    item(key = "level_info") {
                        AppCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(spacing.md),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Level animasi aktif: ${motion.level.name}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onSurface
                                )
                                Text(
                                    text = "Penuh: pegas iOS tanpa pantul & semua interaksi · Hemat: fade 120 ms · Mati: instan.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }

                    item(key = "main_container_demo") {
                        GallerySection("MainContainerDemo (Peek / Tail)") {
                            MainContainerDemo()
                        }
                    }

                    item(key = "overlays_demo") {
                        GallerySection("AppSheet, AppSideDrawer & BouncyDialog") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { showSheet = true },
                                    modifier = Modifier.weight(1f).testTag("galeri_open_sheet")
                                ) { Text("Sheet", maxLines = 1) }
                                OutlinedButton(
                                    onClick = { showDrawer = true },
                                    modifier = Modifier.weight(1f).testTag("galeri_open_drawer")
                                ) { Text("Drawer", maxLines = 1) }
                                OutlinedButton(
                                    onClick = { showDialog = true },
                                    modifier = Modifier.weight(1f).testTag("galeri_open_dialog")
                                ) { Text("Dialog", maxLines = 1) }
                            }
                        }
                    }

                    item(key = "parallax_demo") {
                        GallerySection("Paralaks 0.5x") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(72.dp)
                                    .clip(AppTheme.shapes.card)
                                    .background(colors.surfaceAlt),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.75f)
                                        .height(40.dp)
                                        .parallax(scrollProvider = { scrollTracker.scrollY * 0.12f })
                                        .clip(AppTheme.shapes.chip)
                                        .background(colors.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Gulir halaman untuk efek 0.5x",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }

                    item(key = "morph_demo") {
                        GallerySection("MorphingIcon & AVD Chevron") {
                            AppCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(spacing.md),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = { morphManual = !morphManual }) {
                                        MorphingIcon(
                                            progress = if (morphManual) 1f else 0f,
                                            color = colors.primary
                                        )
                                    }
                                    Text("Canvas", style = MaterialTheme.typography.bodySmall)
                                    IconButton(onClick = { avdAtEnd = !avdAtEnd }) {
                                        AnimatedChevronCloseIcon(
                                            atEnd = avdAtEnd,
                                            contentDescription = "Ubah ikon chevron ke tutup",
                                            tint = colors.primary
                                        )
                                    }
                                    Text("AVD", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }

                    item(key = "flip_card_demo") {
                        GallerySection("FlipCard (0°–180°)") {
                            FlipCard(
                                flipped = cardFlipped,
                                onToggleFlip = { cardFlipped = !cardFlipped },
                                front = {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = "Saldo Kas Tunai",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.onSurfaceVariant
                                        )
                                        Text(
                                            text = "Rp 1.250.000",
                                            style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.onSurface
                                        )
                                    }
                                },
                                back = {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text("Penjualan kotor: Rp 1.400.000", style = MaterialTheme.typography.bodySmall)
                                        Text("Diskon promo: -Rp 50.000", style = MaterialTheme.typography.bodySmall)
                                        Text("Pengeluaran: -Rp 100.000", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            )
                        }
                    }

                    item(key = "swipe_stack_demo") {
                        GallerySection("SwipeableCardStack") {
                            SwipeableCardStack(
                                items = demoCards.toList(),
                                itemKey = { it },
                                onSwipeRight = { item ->
                                    demoCards.remove(item)
                                    lastSwipeMsg = "Selesai: $item"
                                },
                                onSwipeLeft = { item ->
                                    demoCards.remove(item)
                                    demoCards.add(item)
                                    lastSwipeMsg = "Dilewati sementara: $item"
                                },
                                rightActionLabel = "Selesai",
                                leftActionLabel = "Lewati",
                                emptyContent = {
                                    OutlinedButton(onClick = {
                                        demoCards.addAll(
                                            listOf("#201 Kopi Susu Aren", "#202 Matcha Latte", "#203 Americano Es")
                                        )
                                        lastSwipeMsg = "Kartu demo direset."
                                    }) {
                                        Text("Muat ulang kartu demo")
                                    }
                                }
                            ) { title ->
                                Column(modifier = Modifier.padding(20.dp)) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.onSurface
                                    )
                                    Text(
                                        text = lastSwipeMsg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    item(key = "accordion_demo") {
                        GallerySection("ExpandableSection (Accordion)") {
                            AppCard(modifier = Modifier.fillMaxWidth()) {
                                Column {
                                    ExpandableSection(
                                        title = "Bagian kecil (animateContentSize)",
                                        expanded = expandedSmall,
                                        onToggle = { expandedSmall = !expandedSmall }
                                    ) {
                                        Text(
                                            text = "Detail singkat resep kopi susu gula aren.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                    ExpandableSection(
                                        title = "Bagian besar (AnimatedVisibility)",
                                        expanded = expandedLarge,
                                        onToggle = { expandedLarge = !expandedLarge },
                                        isLargeContent = true
                                    ) {
                                        Text(
                                            text = "Konten panjang menggunakan expandVertically/shrinkVertically agar tetap mulus pada 60/120 fps.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AppSheet(
                visible = showSheet,
                onDismiss = { showSheet = false },
                twoDetents = true,
                onLargeDetentProgress = { sheetPresenterProgress = it }
            ) { dismiss ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "AppSheet dua detent (55% / 94%)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Tarik ke atas untuk efek presenter pada layar di belakang.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    Button(onClick = dismiss, modifier = Modifier.fillMaxWidth()) {
                        Text("Tutup")
                    }
                }
            }

            AppSideDrawer(
                visible = showDrawer,
                onDismiss = { showDrawer = false }
            ) {
                Text(
                    text = "Panel Filter & Ekspor",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Ketuk area gelap di luar untuk menutup.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = { showDrawer = false }) { Text("Tutup") }
            }

            BouncyDialog(
                visible = showDialog,
                onDismissRequest = { showDialog = false }
            ) {
                Text(
                    text = "Dialog Pegas Memantul",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Menggunakan spring(MediumBouncy, Low) dan menunggu animasi keluar selesai.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(onClick = { showDialog = false }) { Text("OK") }
                }
            }
        }
    }
}

@Composable
private fun GallerySection(
    title: String,
    content: @Composable () -> Unit
) {
    val colors = AppTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = colors.onBackground
        )
        content()
    }
}

@Preview(showBackground = true)
@Composable
private fun GaleriAnimasiPreview() {
    GaleriAnimasiScreen(onBack = {})
}
