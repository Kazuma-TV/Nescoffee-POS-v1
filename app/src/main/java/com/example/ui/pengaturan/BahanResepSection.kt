package com.example.ui.pengaturan

import com.example.ui.theme.AppTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.CostBasis
import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.PriceUpdateMode
import com.example.data.stock.IngredientPriceUpdater
import com.example.ui.components.InkFilterChip
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.SecondaryInkButton
import com.example.util.computePackUnitCostX100
import com.example.util.formatMilliUnits
import com.example.util.formatMilliUnitsInput
import com.example.util.formatUnitCostX100
import com.example.util.formatUnitCostX100Input
import com.example.util.parseMilliUnits
import com.example.util.parseUnitCostX100

@Composable
fun BahanResepSection(
    stockEnabled: Boolean,
    hppEnabled: Boolean,
    priceUpdateMode: String = PriceUpdateMode.TANYA,
    priceUpdateThresholdPct: Int = 5,
    costBasis: String = CostBasis.TERAKHIR,
    onSetPriceUpdateMode: (String) -> Unit = {},
    onSetPriceUpdateThresholdPct: (Int) -> Unit = {},
    onSetCostBasis: (String) -> Unit = {},
    ingredients: List<IngredientEntity>,
    defaultCupIngredients: List<DefaultCupIngredientEntity>,
    onSaveIngredient: (IngredientEntity?, String, String, Long?, Long?, Long?, Long?, String?) -> Unit,
    onDeleteOrArchiveIngredient: (IngredientEntity) -> Unit,
    onUnarchiveIngredient: (Long) -> Unit,
    onUpsertDefaultCupIngredient: (Long, Long) -> Unit,
    onRemoveDefaultCupIngredient: (Long) -> Unit
) {
    val activeIngredients = ingredients.filter { !it.archived }
    val archivedIngredients = ingredients.filter { it.archived }
    val activeById = activeIngredients.associateBy { it.id }

    var editingIngredient by remember { mutableStateOf<IngredientEntity?>(null) }
    var showIngredientDialog by remember { mutableStateOf(false) }

    var showDefaultCupDialog by remember { mutableStateOf(false) }
    var editingDefaultCup by remember { mutableStateOf<DefaultCupIngredientEntity?>(null) }

    if (showIngredientDialog) {
        IngredientEditDialog(
            initial = editingIngredient,
            stockEnabled = stockEnabled,
            hppEnabled = hppEnabled,
            onSave = { name, unit, costX100, minStockMilli, initialStockMilli, packQtyMilli, override ->
                onSaveIngredient(editingIngredient, name, unit, costX100, minStockMilli, initialStockMilli, packQtyMilli, override)
                showIngredientDialog = false
            },
            onDeleteOrArchive = editingIngredient?.let { existing ->
                {
                    onDeleteOrArchiveIngredient(existing)
                    showIngredientDialog = false
                }
            },
            onDismiss = { showIngredientDialog = false }
        )
    }

    if (showDefaultCupDialog) {
        DefaultCupIngredientDialog(
            activeIngredients = activeIngredients,
            existing = editingDefaultCup,
            onSave = { ingredientId, qtyMilli ->
                onUpsertDefaultCupIngredient(ingredientId, qtyMilli)
                showDefaultCupDialog = false
            },
            onDismiss = { showDefaultCupDialog = false }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (stockEnabled) {
            PriceUpdateSettingsCard(
                priceUpdateMode = priceUpdateMode,
                priceUpdateThresholdPct = priceUpdateThresholdPct,
                costBasis = costBasis,
                onSetMode = onSetPriceUpdateMode,
                onSetThresholdPct = onSetPriceUpdateThresholdPct,
                onSetCostBasis = onSetCostBasis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Daftar Bahan (${activeIngredients.size})",
                style = MaterialTheme.typography.titleMedium,
                color = AppTheme.colors.onSurface
            )
            PrimaryThumbButton(
                text = "+ Bahan",
                minHeight = 48.dp,
                onClick = {
                    editingIngredient = null
                    showIngredientDialog = true
                }
            )
        }

        if (activeIngredients.isEmpty()) {
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Belum ada bahan. Tekan '+ Bahan' untuk mulai menambah sachet, susu, cup, atau bahan lain.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.colors.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            activeIngredients.forEach { ing ->
                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ing.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = AppTheme.colors.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                            val costText = ing.unitCostX100?.let { "${formatUnitCostX100(it)}/${ing.unitLabel}" }
                                ?: "Harga bahan belum diisi"
                            val stockText = if (stockEnabled) {
                                " • Stok ${formatMilliUnits(ing.stockQtyMilli)} ${ing.unitLabel}"
                            } else ""
                            val isStale = IngredientPriceUpdater.isPriceStale(ing)
                            val staleDays = IngredientPriceUpdater.daysSinceUpdate(ing.costUpdatedAt)
                            Text(
                                text = costText + stockText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (ing.unitCostX100 == null && hppEnabled) AppTheme.colors.primary else AppTheme.colors.onSurfaceVariant
                            )
                            if (isStale && staleDays != null) {
                                Text(
                                    text = "Harga belum diperbarui $staleDays hari",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppTheme.colors.warning
                                )
                            }
                        }
                        IconButton(onClick = {
                            editingIngredient = ing
                            showIngredientDialog = true
                        }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit bahan")
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Bahan Default Tiap Cup", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.onSurface)
                Text(
                    "Otomatis dipakai setiap cup terjual (cth: cup, tutup, sedotan).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.colors.onSurfaceVariant
                )
            }
            SecondaryInkButton(
                text = "+ Cup",
                minHeight = 48.dp,
                enabled = activeIngredients.isNotEmpty(),
                onClick = {
                    editingDefaultCup = null
                    showDefaultCupDialog = true
                }
            )
        }

        if (defaultCupIngredients.isEmpty()) {
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Belum ada bahan default cup.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.colors.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            defaultCupIngredients.forEach { dc ->
                val ing = activeById[dc.ingredientId] ?: ingredients.firstOrNull { it.id == dc.ingredientId }
                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${ing?.name ?: "Bahan #${dc.ingredientId}"} • ${formatMilliUnits(dc.qtyMilli)} ${ing?.unitLabel ?: ""}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = AppTheme.colors.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Row {
                            IconButton(onClick = {
                                editingDefaultCup = dc
                                showDefaultCupDialog = true
                            }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Edit bahan default cup")
                            }
                            IconButton(onClick = { onRemoveDefaultCupIngredient(dc.ingredientId) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus bahan default cup", tint = AppTheme.colors.danger)
                            }
                        }
                    }
                }
            }
        }

        if (archivedIngredients.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text("Bahan Diarsipkan (${archivedIngredients.size})", style = MaterialTheme.typography.titleSmall, color = AppTheme.colors.onSurfaceVariant)
            archivedIngredients.forEach { ing ->
                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${ing.name} (${ing.unitLabel})", color = AppTheme.colors.onSurfaceVariant, modifier = Modifier.weight(1f))
                        SecondaryInkButton(
                            text = "Aktifkan",
                            minHeight = 48.dp,
                            onClick = { onUnarchiveIngredient(ing.id) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PriceUpdateSettingsCard(
    priceUpdateMode: String,
    priceUpdateThresholdPct: Int,
    costBasis: String,
    onSetMode: (String) -> Unit,
    onSetThresholdPct: (Int) -> Unit,
    onSetCostBasis: (String) -> Unit
) {
    val thresholds = listOf(1, 3, 5, 10, 15)
    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Pembaruan Harga Bahan Otomatis",
                style = MaterialTheme.typography.titleMedium,
                color = AppTheme.colors.onSurface,
                fontWeight = FontWeight.Bold
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Saat belanja stok baru", style = MaterialTheme.typography.labelLarge, color = AppTheme.colors.onSurface)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InkFilterChip(
                        label = "Tanya",
                        selected = priceUpdateMode == PriceUpdateMode.TANYA,
                        onClick = { onSetMode(PriceUpdateMode.TANYA) }
                    )
                    InkFilterChip(
                        label = "Otomatis",
                        selected = priceUpdateMode == PriceUpdateMode.OTOMATIS,
                        onClick = { onSetMode(PriceUpdateMode.OTOMATIS) }
                    )
                    InkFilterChip(
                        label = "Mati",
                        selected = priceUpdateMode == PriceUpdateMode.MATI,
                        onClick = { onSetMode(PriceUpdateMode.MATI) }
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Batas perubahan minimum", style = MaterialTheme.typography.labelLarge, color = AppTheme.colors.onSurface)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    thresholds.forEach { pct ->
                        InkFilterChip(
                            label = "$pct%",
                            selected = priceUpdateThresholdPct == pct,
                            onClick = { onSetThresholdPct(pct) }
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Dasar harga satuan", style = MaterialTheme.typography.labelLarge, color = AppTheme.colors.onSurface)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InkFilterChip(
                        label = "Pembelian terakhir",
                        selected = costBasis == CostBasis.TERAKHIR,
                        onClick = { onSetCostBasis(CostBasis.TERAKHIR) }
                    )
                    InkFilterChip(
                        label = "Rata-rata 3 terakhir",
                        selected = costBasis == CostBasis.RATA_RATA_3,
                        onClick = { onSetCostBasis(CostBasis.RATA_RATA_3) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IngredientEditDialog(
    initial: IngredientEntity?,
    stockEnabled: Boolean,
    hppEnabled: Boolean,
    onSave: (String, String, Long?, Long?, Long?, Long?, String?) -> Unit,
    onDeleteOrArchive: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var unitLabel by remember { mutableStateOf(initial?.unitLabel ?: "sachet") }
    var costStr by remember { mutableStateOf(initial?.unitCostX100?.let(::formatUnitCostX100Input) ?: "") }
    var minStockStr by remember { mutableStateOf(initial?.minStockMilli?.let(::formatMilliUnitsInput) ?: "") }
    var initialStockStr by remember { mutableStateOf("") }
    var priceUpdateOverride by remember { mutableStateOf(initial?.priceUpdateOverride) }

    var showPackHelper by remember { mutableStateOf(false) }
    var packPriceStr by remember { mutableStateOf("") }
    var packQtyStr by remember { mutableStateOf(initial?.packQtyMilli?.let(::formatMilliUnitsInput) ?: "") }

    val unitSuggestions = listOf("sachet", "gram", "ml", "pcs")
    val computedPackCost = computePackUnitCostX100(
        packPriceRupiah = packPriceStr.toLongOrNull() ?: -1L,
        packQtyMilli = parseMilliUnits(packQtyStr) ?: 0L
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text(if (initial == null) "Tambah Bahan" else "Edit Bahan") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama bahan (cth: Sachet Kopi, Susu)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = unitLabel,
                    onValueChange = { unitLabel = it },
                    label = { Text("Satuan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    unitSuggestions.forEach { suggestion ->
                        InkFilterChip(
                            label = suggestion,
                            selected = unitLabel.equals(suggestion, ignoreCase = true),
                            onClick = { unitLabel = suggestion }
                        )
                    }
                }

                if (hppEnabled || initial?.unitCostX100 != null) {
                    OutlinedTextField(
                        value = costStr,
                        onValueChange = { costStr = it },
                        label = { Text("Harga per ${unitLabel.ifBlank { "satuan" }} (Rp, opsional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecondaryInkButton(
                        text = if (showPackHelper) "Tutup Hitung Kemasan" else "Hitung dari Kemasan",
                        minHeight = 48.dp,
                        onClick = { showPackHelper = !showPackHelper },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (showPackHelper) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = packPriceStr,
                                onValueChange = { packPriceStr = it.filter(Char::isDigit) },
                                label = { Text("Harga pak (Rp)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = packQtyStr,
                                onValueChange = { packQtyStr = it },
                                label = { Text("Isi (${unitLabel.ifBlank { "unit" }})") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (computedPackCost != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "= ${formatUnitCostX100(computedPackCost)} / ${unitLabel.ifBlank { "satuan" }}",
                                    style = AppTheme.moneyTextStyle.copy(fontSize = 14.sp),
                                    color = AppTheme.colors.primary
                                )
                                TextButton(onClick = {
                                    costStr = formatUnitCostX100Input(computedPackCost)
                                    showPackHelper = false
                                }) {
                                    Text("Pakai", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                if (stockEnabled) {
                    if (initial == null) {
                        OutlinedTextField(
                            value = initialStockStr,
                            onValueChange = { initialStockStr = it },
                            label = { Text("Stok awal (opsional)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = minStockStr,
                        onValueChange = { minStockStr = it },
                        label = { Text("Batas minimum menipis (opsional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = packQtyStr,
                        onValueChange = { packQtyStr = it },
                        label = { Text("Isi per kemasan (${unitLabel.ifBlank { "unit" }}, opsional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (stockEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Aturan pembaruan harga bahan ini",
                            style = MaterialTheme.typography.labelLarge,
                            color = AppTheme.colors.onSurface
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            InkFilterChip(
                                label = "Ikuti global",
                                selected = priceUpdateOverride == null,
                                onClick = { priceUpdateOverride = null }
                            )
                            InkFilterChip(
                                label = "Otomatis",
                                selected = priceUpdateOverride == PriceUpdateMode.OTOMATIS,
                                onClick = { priceUpdateOverride = PriceUpdateMode.OTOMATIS }
                            )
                            InkFilterChip(
                                label = "Mati",
                                selected = priceUpdateOverride == PriceUpdateMode.MATI,
                                onClick = { priceUpdateOverride = PriceUpdateMode.MATI }
                            )
                        }
                    }
                }

                if (onDeleteOrArchive != null) {
                    SecondaryInkButton(
                        text = "Hapus / Arsipkan Bahan",
                        contentColor = AppTheme.colors.danger,
                        minHeight = 48.dp,
                        onClick = onDeleteOrArchive,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanUnit = unitLabel.trim().ifEmpty { "sachet" }
                    val costX100 = parseUnitCostX100(costStr)
                    val minStockMilli = parseMilliUnits(minStockStr)
                    val initStockMilli = if (initial == null) parseMilliUnits(initialStockStr) else null
                    val packQtyMilli = parseMilliUnits(packQtyStr)?.takeIf { it > 0L }
                    onSave(name.trim(), cleanUnit, costX100, minStockMilli, initStockMilli, packQtyMilli, priceUpdateOverride)
                },
                enabled = name.isNotBlank()
            ) {
                Text("Simpan", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DefaultCupIngredientDialog(
    activeIngredients: List<IngredientEntity>,
    existing: DefaultCupIngredientEntity?,
    onSave: (Long, Long) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedIngredientId by remember {
        mutableStateOf(existing?.ingredientId ?: activeIngredients.firstOrNull()?.id ?: 0L)
    }
    var qtyStr by remember {
        mutableStateOf(existing?.qtyMilli?.let(::formatMilliUnitsInput) ?: "1")
    }
    val selectedIng = activeIngredients.firstOrNull { it.id == selectedIngredientId }
    val parsedQty = parseMilliUnits(qtyStr)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text(if (existing == null) "Tambah Bahan Default Cup" else "Edit Bahan Default Cup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Pilih bahan", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    activeIngredients.forEach { ing ->
                        InkFilterChip(
                            label = ing.name,
                            selected = selectedIngredientId == ing.id,
                            onClick = { if (existing == null) selectedIngredientId = ing.id }
                        )
                    }
                }
                OutlinedTextField(
                    value = qtyStr,
                    onValueChange = { qtyStr = it },
                    label = { Text("Jumlah per cup (${selectedIng?.unitLabel ?: "unit"})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (selectedIngredientId != 0L && parsedQty != null && parsedQty > 0L) {
                        onSave(selectedIngredientId, parsedQty)
                    }
                },
                enabled = selectedIngredientId != 0L && parsedQty != null && parsedQty > 0L
            ) {
                Text("Simpan", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
