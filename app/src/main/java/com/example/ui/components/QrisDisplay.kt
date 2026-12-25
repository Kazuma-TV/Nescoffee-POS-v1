package com.example.ui.components

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.QrisMode
import com.example.data.local.QrisPayloadProcessor
import com.example.ui.theme.AppTheme
import com.example.ui.theme.MoneyTextStyle
import com.example.ui.theme.PaidGreen
import com.example.ui.theme.PaidGreenSurface
import com.example.ui.theme.VoidRed
import com.example.util.QrisBitmapHelper
import com.example.util.formatRupiah
import java.io.File

sealed interface QrisRenderContent {
    data class DynamicQr(
        val dynamicPayload: String,
        val merchantName: String?,
        val merchantCity: String?
    ) : QrisRenderContent

    data class StaticImage(
        val imagePath: String,
        val fallbackWarning: String? = null
    ) : QrisRenderContent

    data class Missing(
        val message: String
    ) : QrisRenderContent
}

fun resolveQrisRenderContent(
    amount: Long,
    qrisMode: String,
    qrisImagePath: String?,
    qrisPayload: String?
): QrisRenderContent {
    val hasStaticImage = !qrisImagePath.isNullOrBlank() && File(qrisImagePath).exists()
    if (qrisMode == QrisMode.DINAMIS) {
        if (!qrisPayload.isNullOrBlank()) {
            val parsed = QrisPayloadProcessor.parse(qrisPayload)
            if (parsed.isValid) {
                val built = QrisPayloadProcessor.buildDynamicPayload(qrisPayload, amount)
                if (built.isSuccess) {
                    return QrisRenderContent.DynamicQr(
                        dynamicPayload = built.getOrThrow(),
                        merchantName = parsed.merchantName,
                        merchantCity = parsed.merchantCity
                    )
                }
            }
        }
        return if (hasStaticImage) {
            QrisRenderContent.StaticImage(
                imagePath = qrisImagePath!!,
                fallbackWarning = "Payload QRIS dinamis belum diatur atau tidak valid. Menampilkan gambar statis."
            )
        } else {
            QrisRenderContent.Missing(
                "QRIS dinamis belum valid dan gambar statis belum diimpor. Atur di Pengaturan > QRIS."
            )
        }
    }
    return if (hasStaticImage) {
        QrisRenderContent.StaticImage(imagePath = qrisImagePath!!, fallbackWarning = null)
    } else {
        QrisRenderContent.Missing(
            "Gambar QRIS belum diimpor. Atur di Pengaturan > QRIS."
        )
    }
}

/**
 * Reusable QRIS display component shared by Bayar > QRIS and Edit pesanan > Kurang bayar.
 * Always renders QR codes black-on-white regardless of app theme.
 */
@Composable
fun QrisDisplay(
    amount: Long,
    qrisMode: String,
    qrisImagePath: String?,
    qrisPayload: String?,
    modifier: Modifier = Modifier,
    fullscreen: Boolean = false,
    onOpenSettingsForQris: (() -> Unit)? = null
) {
    val resolved = remember(amount, qrisMode, qrisImagePath, qrisPayload) {
        resolveQrisRenderContent(
            amount = amount,
            qrisMode = qrisMode,
            qrisImagePath = qrisImagePath,
            qrisPayload = qrisPayload
        )
    }

    val dynamicBitmap: Bitmap? = remember(resolved) {
        if (resolved is QrisRenderContent.DynamicQr) {
            runCatching { QrisBitmapHelper.generateQrBitmap(resolved.dynamicPayload, sizePx = 800) }.getOrNull()
        } else null
    }
    val staticBitmap: Bitmap? = remember(resolved) {
        if (resolved is QrisRenderContent.StaticImage) {
            BitmapFactory.decodeFile(resolved.imagePath)
        } else null
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (fullscreen) 12.dp else 8.dp)
    ) {
        when (resolved) {
            is QrisRenderContent.DynamicQr -> {
                if (!resolved.merchantName.isNullOrBlank()) {
                    Text(
                        text = resolved.merchantName,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (fullscreen) Color.Black else AppTheme.colors.onSurface,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
                Text(
                    text = formatRupiah(amount),
                    style = MoneyTextStyle.copy(
                        fontSize = if (fullscreen) 46.sp else 32.sp,
                        lineHeight = if (fullscreen) 50.sp else 36.sp
                    ),
                    color = if (fullscreen) Color.Black else AppTheme.colors.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("qris_display_amount")
                )
                if (dynamicBitmap != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (fullscreen) 0.92f else 0.85f)
                            .aspectRatio(1f)
                            .background(Color.White)
                            .border(2.dp, Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = dynamicBitmap.asImageBitmap(),
                            contentDescription = "Kode QRIS dinamis ${formatRupiah(amount)}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("qris_dynamic_image")
                        )
                    }
                    Text(
                        text = "QRIS Dinamis • Nominal otomatis",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (fullscreen) Color.DarkGray else AppTheme.colors.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Gagal membuat kode QRIS dinamis",
                        style = MaterialTheme.typography.titleMedium,
                        color = AppTheme.colors.danger
                    )
                }
            }

            is QrisRenderContent.StaticImage -> {
                resolved.fallbackWarning?.let { warning ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppTheme.shapes.card,
                        color = AppTheme.colors.warningContainer,
                        border = BorderStroke(1.5.dp, AppTheme.colors.warning)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = "Peringatan fallback QRIS",
                                tint = AppTheme.colors.warning,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = warning,
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTheme.colors.warning,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Text(
                    text = formatRupiah(amount),
                    style = MoneyTextStyle.copy(
                        fontSize = if (fullscreen) 42.sp else 30.sp,
                        lineHeight = if (fullscreen) 46.sp else 34.sp
                    ),
                    color = if (fullscreen) Color.Black else AppTheme.colors.onSurface,
                    modifier = Modifier.testTag("qris_display_amount")
                )
                if (staticBitmap != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (fullscreen) Modifier.weight(1f, fill = false) else Modifier.height(240.dp))
                            .background(Color.White)
                            .border(2.dp, Color.Black, ReceiptShape)
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = staticBitmap.asImageBitmap(),
                            contentDescription = "Kode QRIS statis",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("qris_static_image")
                        )
                    }
                } else {
                    Text(
                        text = "Gagal membaca gambar QRIS",
                        style = MaterialTheme.typography.titleMedium,
                        color = AppTheme.colors.danger
                    )
                }
            }

            is QrisRenderContent.Missing -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppTheme.shapes.card,
                    color = AppTheme.colors.surface,
                    border = BorderStroke(1.5.dp, AppTheme.colors.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.QrCode2,
                            contentDescription = "QRIS belum diatur",
                            tint = AppTheme.colors.onSurfaceVariant
                        )
                        Text(
                            text = "QRIS belum diatur",
                            style = MaterialTheme.typography.titleMedium,
                            color = AppTheme.colors.onSurface
                        )
                        Text(
                            text = resolved.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        if (onOpenSettingsForQris != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            PrimaryThumbButton(
                                text = "Ke Pengaturan QRIS",
                                onClick = onOpenSettingsForQris,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "go_to_qris_settings_button"
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Fullscreen QRIS payment dialog: pure white background, max screen brightness, keeps screen on.
 * Optionally supports live QRIS payment notification highlight & auto-confirm countdown.
 */
@Composable
fun FullscreenQrisDialog(
    totalAmount: Long,
    qrisMode: String,
    qrisImagePath: String?,
    qrisPayload: String?,
    isSubmitting: Boolean,
    onConfirmPaid: () -> Unit,
    onDismiss: () -> Unit,
    matchedNotificationAmount: Long? = null,
    autoConfirmProgress: Float? = null,
    autoConfirmSecondsLeft: Int? = null,
    onCancelAutoConfirm: (() -> Unit)? = null
) {
    val context = LocalContext.current

    // Max brightness & keep screen on while QRIS is visible, restore on close
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val originalBrightness = window?.attributes?.screenBrightness ?: -1f
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val lp = window.attributes
            lp.screenBrightness = 1.0f
            window.attributes = lp
        }
        onDispose {
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = originalBrightness
                window.attributes = lp
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (qrisMode == QrisMode.DINAMIS) "Scan QRIS Dinamis" else "Scan QRIS",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.Black
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Tutup QRIS", tint = Color.Black)
                }
            }

            if (matchedNotificationAmount != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .testTag("qris_match_banner"),
                    shape = ReceiptShape,
                    color = PaidGreenSurface,
                    border = BorderStroke(2.dp, PaidGreen)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Pembayaran ${formatRupiah(matchedNotificationAmount)} masuk",
                            style = MaterialTheme.typography.titleMedium,
                            color = PaidGreen,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (autoConfirmProgress != null && autoConfirmSecondsLeft != null) {
                            LinearProgressIndicator(
                                progress = { autoConfirmProgress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(8.dp),
                                color = PaidGreen,
                                trackColor = Color.White
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Konfirmasi otomatis dalam ${autoConfirmSecondsLeft} dtk...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PaidGreen,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (onCancelAutoConfirm != null) {
                                    SecondaryInkButton(
                                        text = "Batal",
                                        minHeight = 48.dp,
                                        contentColor = VoidRed,
                                        onClick = onCancelAutoConfirm,
                                        testTag = "cancel_auto_confirm_button"
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                QrisDisplay(
                    amount = totalAmount,
                    qrisMode = qrisMode,
                    qrisImagePath = qrisImagePath,
                    qrisPayload = qrisPayload,
                    fullscreen = true
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SecondaryInkButton(
                    text = "Kembali",
                    onClick = onDismiss,
                    modifier = Modifier.weight(0.36f),
                    minHeight = 60.dp
                )
                PrimaryThumbButton(
                    text = if (matchedNotificationAmount != null) "✓ Sudah masuk" else "Sudah masuk",
                    onClick = onConfirmPaid,
                    enabled = !isSubmitting,
                    containerColor = PaidGreen,
                    modifier = Modifier.weight(0.64f),
                    minHeight = 64.dp,
                    testTag = "fullscreen_qris_confirm_button"
                )
            }
        }
    }
}
