package com.example.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppCard
import com.example.ui.components.AppTopBar
import com.example.ui.navigation.ParityMatrix
import com.example.ui.theme.AppTheme

@Composable
fun ApaYangBerubahScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    Column(modifier = modifier.fillMaxSize()) {
        AppTopBar(
            title = "Apa yang berubah",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("apa_yang_berubah_back")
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
                .padding(horizontal = spacing.screenPadding),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            item {
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Tampilan baru mengelompokkan menu utama ke 4 tab bawah: Kasir, Pesanan, Laporan, dan Kelola. Pengaturan dibuka lewat tombol menu di pojok kanan atas. Semua data dan fitur lama tetap sama.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
                Spacer(Modifier.height(spacing.sm))
            }
            items(
                items = ParityMatrix.movedHighlights,
                key = { it.feature },
                contentType = { "highlight_card" }
            ) { item ->
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = item.feature,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = item.oldPlace,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = "pindah ke",
                                tint = colors.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = item.newPlace,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = colors.primary
                            )
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(spacing.lg))
            }
        }
    }
}

@Composable
fun ApaYangBerubahIntroSheet(
    onOpenDetails: () -> Unit,
    onSkip: () -> Unit
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        Text(
            text = "Tampilan baru tersedia",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface
        )
        Text(
            text = "Sekarang ada 4 tab utama: Kasir, Pesanan, Laporan, dan Kelola. Pengaturan dibuka lewat tombol menu di pojok kanan atas. Stok, Kas, Promo, dan Karyawan berada di tab Kelola. Semua data Anda aman.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ParityMatrix.movedHighlights.take(4).forEach { h ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = h.feature,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = h.newPlace,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.primary
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            AppButton(
                text = "Lewati",
                onClick = onSkip,
                variant = AppButtonVariant.SECONDARY,
                modifier = Modifier
                    .weight(1f)
                    .testTag("what_new_skip_button")
            )
            AppButton(
                text = "Lihat detail",
                onClick = onOpenDetails,
                variant = AppButtonVariant.PRIMARY,
                modifier = Modifier
                    .weight(1f)
                    .testTag("what_new_detail_button")
            )
        }
        Spacer(Modifier.height(spacing.xs))
    }
}
