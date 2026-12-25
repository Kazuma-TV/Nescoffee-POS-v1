package com.example.ui.pengaturan

import com.example.ui.theme.AppTheme
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.QrisMode
import com.example.data.local.QrisPayloadProcessor
import com.example.ui.components.AppTopBar
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.SecondaryInkButton
import com.example.util.QrisBitmapHelper
import com.example.util.formatRupiah
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun QrisSettingsScreen(
    viewModel: PengaturanViewModel,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var selectedMode by remember(uiState.settings.qrisMode) { mutableStateOf(uiState.settings.qrisMode) }
    var payloadInput by remember(uiState.settings.qrisPayload) { mutableStateOf(uiState.settings.qrisPayload.orEmpty()) }
    var testAmountInput by remember { mutableStateOf("15000") }
    var testPreviewData by remember { mutableStateOf<QrisTestPreviewData?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importQrisImage(uri)
        }
    }

    BackHandler { onBack() }

    LaunchedEffect(event) {
        val current = event ?: return@LaunchedEffect
        viewModel.consumeEvent()
        when (current) {
            is PengaturanEvent.Message -> {
                snackbarHostState.showSnackbar(current.text, duration = SnackbarDuration.Short)
            }
            is PengaturanEvent.QrisPayloadDecoded -> {
                payloadInput = current.payload
                snackbarHostState.showSnackbar("Payload berhasil dibaca dari gambar QRIS", duration = SnackbarDuration.Short)
            }
            else -> Unit
        }
    }

    val parsedInfo = remember(payloadInput) {
        if (payloadInput.isBlank()) null else QrisPayloadProcessor.parse(payloadInput)
    }
    val qrisPath = uiState.settings.qrisImagePath
    val staticBitmap = remember(qrisPath) {
        qrisPath?.takeIf { File(it).exists() }?.let { BitmapFactory.decodeFile(it) }
    }

    testPreviewData?.let { preview ->
        QrisTestPreviewDialog(
            preview = preview,
            onDismiss = {
                preview.bitmap.recycle()
                testPreviewData = null
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        AppTopBar(
            title = "Pembayaran & QRIS",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(onClick = onBack, modifier = Modifier.testTag("qris_settings_back_button")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali", tint = AppTheme.colors.onSurface)
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Mode selector: Statis vs Dinamis
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Mode QRIS", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QrisModeOption(
                            label = "Statis (gambar)",
                            selected = selectedMode == QrisMode.STATIS,
                            onClick = {
                                selectedMode = QrisMode.STATIS
                                viewModel.setQrisMode(QrisMode.STATIS)
                            },
                            modifier = Modifier.weight(1f).testTag("qris_mode_statis")
                        )
                        QrisModeOption(
                            label = "Dinamis (payload)",
                            selected = selectedMode == QrisMode.DINAMIS,
                            onClick = {
                                selectedMode = QrisMode.DINAMIS
                            },
                            modifier = Modifier.weight(1f).testTag("qris_mode_dinamis")
                        )
                    }
                    if (selectedMode == QrisMode.DINAMIS && uiState.settings.qrisMode != QrisMode.DINAMIS) {
                        Text(
                            text = "Masukkan payload valid lalu tekan \"Simpan & Aktifkan Mode Dinamis\" agar aktif.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppTheme.colors.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Static image importer (always accessible for fallback & reading payload)
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.QrCode2, contentDescription = null, tint = AppTheme.colors.onSurface)
                        Text("Gambar QRIS Statis", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        if (selectedMode == QrisMode.STATIS) {
                            "Dipakai saat pembayaran QRIS layar penuh. Gambar otomatis diperkecil maks 1024px."
                        } else {
                            "Disimpan sebagai cadangan otomatis bila payload dinamis belum valid & sumber baca payload."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppTheme.colors.onSurfaceVariant
                    )
                    if (staticBitmap != null) {
                        Image(
                            bitmap = staticBitmap.asImageBitmap(),
                            contentDescription = "Preview QRIS statis",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .background(Color.White, AppTheme.shapes.card)
                                .border(1.5.dp, AppTheme.colors.onSurface, AppTheme.shapes.card)
                                .padding(8.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PrimaryThumbButton(
                            text = if (staticBitmap == null) "Impor QRIS" else "Ganti QRIS",
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "import_qris_button"
                        )
                        if (staticBitmap != null) {
                            SecondaryInkButton(
                                text = "Hapus",
                                contentColor = AppTheme.colors.danger,
                                onClick = viewModel::removeQrisImage,
                                modifier = Modifier.weight(0.45f),
                                testTag = "remove_qris_button"
                            )
                        }
                    }
                }
            }

            // Dynamic QRIS payload configuration
            if (selectedMode == QrisMode.DINAMIS) {
                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Payload QRIS Dinamis", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = payloadInput,
                            onValueChange = { payloadInput = it },
                            label = { Text("Payload QRIS (diawali 000201)") },
                            placeholder = { Text("000201010211...") },
                            minLines = 3,
                            maxLines = 6,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("qris_payload_input")
                        )

                        SecondaryInkButton(
                            text = "Baca dari gambar QRIS",
                            enabled = staticBitmap != null && !uiState.isBusy,
                            onClick = viewModel::decodeQrisFromStoredImage,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "decode_qris_from_image_button"
                        )

                        // Validation card
                        if (parsedInfo != null) {
                            val valid = parsedInfo.isValid
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("qris_validation_card"),
                                shape = AppTheme.shapes.card,
                                color = if (valid) AppTheme.colors.successContainer else AppTheme.colors.dangerContainer,
                                border = BorderStroke(1.5.dp, if (valid) AppTheme.colors.success else AppTheme.colors.danger)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (valid) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                            contentDescription = null,
                                            tint = if (valid) AppTheme.colors.success else AppTheme.colors.danger
                                        )
                                        Text(
                                            text = if (valid) "CRC valid" else "CRC tidak valid",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (valid) AppTheme.colors.success else AppTheme.colors.danger
                                        )
                                    }
                                    if (!parsedInfo.errorReason.isNullOrBlank()) {
                                        Text(
                                            text = parsedInfo.errorReason,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AppTheme.colors.danger
                                        )
                                    }
                                    if (parsedInfo.isWellFormed) {
                                        Text(
                                            text = "Nama merchant: ${parsedInfo.merchantName ?: "-"}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = AppTheme.colors.onSurface
                                        )
                                        Text(
                                            text = "Kota: ${parsedInfo.merchantCity ?: "-"}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = AppTheme.colors.onSurface
                                        )
                                        Text(
                                            text = "Jenis: ${parsedInfo.jenisLabel}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = AppTheme.colors.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        PrimaryThumbButton(
                            text = "Simpan & Aktifkan Mode Dinamis",
                            enabled = parsedInfo?.isValid == true && !uiState.isBusy,
                            onClick = { viewModel.saveQrisDynamicPayload(payloadInput, activateDinamis = true) },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "save_qris_dynamic_button"
                        )
                    }
                }

                // Test QR generation + ZXing round-trip decode check
                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Uji QR", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Masukkan nominal uji untuk pratinjau QR layar penuh dan verifikasi baca ulang dengan ZXing.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = testAmountInput,
                            onValueChange = { s -> testAmountInput = s.filter { it.isDigit() } },
                            label = { Text("Nominal uji (Rp)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("qris_test_amount_input")
                        )
                        SecondaryInkButton(
                            text = "Uji QR",
                            enabled = parsedInfo?.isValid == true,
                            onClick = {
                                val amount = testAmountInput.toLongOrNull() ?: 0L
                                if (amount <= 0L) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Masukkan nominal uji > 0")
                                    }
                                    return@SecondaryInkButton
                                }
                                scope.launch {
                                    val result = withContext(Dispatchers.Default) {
                                        val dyn = QrisPayloadProcessor.buildDynamicPayload(payloadInput, amount)
                                            .getOrThrow()
                                        val bmp = QrisBitmapHelper.generateQrBitmap(dyn, sizePx = 800)
                                        val decoded = QrisBitmapHelper.decodeQrFromBitmap(bmp).getOrNull()
                                        val merchant = QrisPayloadProcessor.parse(dyn).merchantName
                                        QrisTestPreviewData(
                                            amount = amount,
                                            merchantName = merchant,
                                            generatedPayload = dyn,
                                            decodedPayload = decoded,
                                            bitmap = bmp
                                        )
                                    }
                                    testPreviewData = result
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "qris_test_qr_button"
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

private data class QrisTestPreviewData(
    val amount: Long,
    val merchantName: String?,
    val generatedPayload: String,
    val decodedPayload: String?,
    val bitmap: Bitmap
)

@Composable
private fun QrisModeOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp)
            .clip(AppTheme.shapes.card)
            .background(if (selected) AppTheme.colors.onSurface else AppTheme.colors.surface)
            .border(1.5.dp, AppTheme.colors.onSurface, AppTheme.shapes.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (selected) AppTheme.colors.background else AppTheme.colors.onSurface,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun QrisTestPreviewDialog(
    preview: QrisTestPreviewData,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val matches = remember(preview.decodedPayload, preview.generatedPayload) {
        val decoded = preview.decodedPayload
        decoded != null &&
            decoded == preview.generatedPayload &&
            QrisPayloadProcessor.parse(decoded).isValid
    }

    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val orig = window?.attributes?.screenBrightness ?: -1f
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val lp = window.attributes
            lp.screenBrightness = 1.0f
            window.attributes = lp
        }
        onDispose {
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = orig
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
                Text("Uji QRIS Dinamis", style = MaterialTheme.typography.headlineSmall, color = Color.Black)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Tutup", tint = Color.Black)
                }
            }

            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (!preview.merchantName.isNullOrBlank()) {
                    Text(
                        text = preview.merchantName,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.Black,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = formatRupiah(preview.amount),
                    style = AppTheme.moneyTextStyle.copy(fontSize = 42.sp),
                    color = Color.Black
                )
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .aspectRatio(1f)
                        .background(Color.White)
                        .border(2.dp, Color.Black)
                ) {
                    Image(
                        bitmap = preview.bitmap.asImageBitmap(),
                        contentDescription = "Preview uji QR",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = AppTheme.shapes.card,
                    color = if (matches) AppTheme.colors.successContainer else AppTheme.colors.dangerContainer,
                    border = BorderStroke(1.5.dp, if (matches) AppTheme.colors.success else AppTheme.colors.danger)
                ) {
                    Text(
                        text = if (matches) {
                            "Verifikasi ZXing: COCOK dengan payload"
                        } else {
                            "Verifikasi ZXing: TIDAK COCOK"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (matches) AppTheme.colors.success else AppTheme.colors.danger,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("qris_test_decode_status")
                    )
                }
            }

            PrimaryThumbButton(
                text = "Tutup Uji QR",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
