package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.report.ReceiptData
import com.example.data.report.ReceiptImageRenderer
import com.example.ui.theme.AppTheme
import com.example.util.formatOrderNumber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ReceiptPreviewSheetContent(
    receiptData: ReceiptData,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val scope = rememberCoroutineScope()
    val overlayState = LocalAppOverlayState.current
    val haptics = rememberAppHaptics()

    var previewBitmap by remember(receiptData) { mutableStateOf<Bitmap?>(null) }
    var isSharing by remember { mutableStateOf(false) }

    LaunchedEffect(receiptData) {
        val bmp = withContext(Dispatchers.Default) {
            ReceiptImageRenderer.renderBitmap(receiptData)
        }
        previewBitmap = bmp
    }

    DisposableEffect(previewBitmap) {
        val current = previewBitmap
        onDispose {
            if (current != null && !current.isRecycled) {
                current.recycle()
            }
        }
    }

    fun triggerShare(preferWhatsApp: Boolean) {
        if (isSharing) return
        isSharing = true
        haptics.perform(AppHapticType.LIGHT_IMPACT)
        scope.launch {
            val result = runCatching {
                val pngFile = withContext(Dispatchers.IO) {
                    ReceiptImageRenderer.saveReceiptPngToCache(context, receiptData)
                }
                ReceiptImageRenderer.shareReceiptImage(context, pngFile, preferWhatsApp = preferWhatsApp)
            }
            isSharing = false
            result.onFailure {
                overlayState.showBanner(
                    AppBannerData(
                        message = "Gagal membuat atau membagikan struk PNG.",
                        isWarning = true
                    )
                )
            }
        }
    }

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
                    text = "Struk Digital ${formatOrderNumber(receiptData.orderNumber)}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                Text(
                    text = "Siap dikirim sebagai gambar PNG",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_receipt_preview_button")
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "Tutup pratinjau struk", tint = colors.onSurface)
            }
        }

        Spacer(Modifier.height(spacing.sm))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .clip(AppTheme.shapes.card)
                .background(Color.White)
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.Center
        ) {
            val bmp = previewBitmap
            if (bmp == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = colors.primary
                    )
                }
            } else {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Pratinjau struk digital pesanan ${formatOrderNumber(receiptData.orderNumber)}",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(Modifier.height(spacing.md))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            AppButton(
                text = "Bagikan",
                onClick = { triggerShare(preferWhatsApp = false) },
                enabled = !isSharing && previewBitmap != null,
                variant = AppButtonVariant.SECONDARY,
                testTag = "btn_receipt_share",
                modifier = Modifier.weight(1f)
            )
            AppButton(
                text = if (isSharing) "Menyiapkan..." else "Kirim WhatsApp",
                onClick = { triggerShare(preferWhatsApp = true) },
                enabled = !isSharing && previewBitmap != null,
                isLoading = isSharing,
                variant = AppButtonVariant.PRIMARY,
                testTag = "btn_receipt_send_wa",
                modifier = Modifier.weight(1.3f)
            )
        }
        Spacer(Modifier.height(spacing.sm))
    }
}
