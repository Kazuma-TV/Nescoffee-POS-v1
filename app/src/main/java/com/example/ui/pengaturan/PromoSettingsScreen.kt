package com.example.ui.pengaturan

import com.example.ui.theme.AppTheme
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.StockAndHppCalculator
import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.PromoEntity
import com.example.data.local.entity.PromoGroupEntity
import com.example.data.local.entity.PromoGroupWithItems
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.promo.PromoEngine
import com.example.data.repository.PosRepository
import com.example.ui.components.AppSegmented
import com.example.ui.components.AppTopBar
import com.example.ui.components.InkFilterChip
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.ReceiptDivider
import com.example.ui.components.SecondaryInkButton
import com.example.util.formatRupiah
import kotlinx.coroutines.launch

private enum class PromoTab(val label: String) {
    PROMO("Promo"),
    KELOMPOK("Kelompok")
}

private val DAY_LABELS = listOf(
    1 to "Sen",
    2 to "Sel",
    3 to "Rab",
    4 to "Kam",
    5 to "Jum",
    6 to "Sab",
    7 to "Min"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PromoSettingsScreen(
    posRepository: PosRepository,
    hppEnabled: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val promos by posRepository.observeAllPromos().collectAsStateWithLifecycle(initialValue = emptyList())
    val groups by posRepository.observePromoGroupsWithItems().collectAsStateWithLifecycle(initialValue = emptyList())
    val menuItems by posRepository.observeAllMenuItems().collectAsStateWithLifecycle(initialValue = emptyList())
    val ingredients by posRepository.observeAllIngredients().collectAsStateWithLifecycle(initialValue = emptyList())
    val recipeLines by posRepository.observeAllRecipeLines().collectAsStateWithLifecycle(initialValue = emptyList())
    val defaultCupIngredients by posRepository.observeDefaultCupIngredients().collectAsStateWithLifecycle(initialValue = emptyList())

    var activeTab by remember { mutableStateOf(PromoTab.PROMO) }
    var editingGroup by remember { mutableStateOf<PromoGroupWithItems?>(null) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var editingPromo by remember { mutableStateOf<PromoEntity?>(null) }
    var showCreatePromoDialog by remember { mutableStateOf(false) }
    var deletePromoTarget by remember { mutableStateOf<PromoEntity?>(null) }

    BackHandler { onBack() }

    val menuById = remember(menuItems) { menuItems.associateBy { it.item.id } }
    val groupById = remember(groups) { groups.associateBy { it.group.id } }

    if (showCreateGroupDialog || editingGroup != null) {
        PromoGroupEditorDialog(
            existing = editingGroup,
            menuItems = menuItems,
            onSave = { name, selectedIds ->
                scope.launch {
                    val entity = editingGroup?.group?.copy(name = name.trim())
                        ?: PromoGroupEntity(name = name.trim())
                    posRepository.savePromoGroup(entity, selectedIds)
                    showCreateGroupDialog = false
                    editingGroup = null
                    snackbarHostState.showSnackbar("Kelompok promo disimpan", duration = SnackbarDuration.Short)
                }
            },
            onDismiss = {
                showCreateGroupDialog = false
                editingGroup = null
            }
        )
    }

    if (showCreatePromoDialog || editingPromo != null) {
        PromoEditorDialog(
            existing = editingPromo,
            groups = groups,
            menuById = menuById,
            hppEnabled = hppEnabled,
            ingredients = ingredients,
            recipeLines = recipeLines,
            defaultCupIngredients = defaultCupIngredients,
            onSave = { promo ->
                scope.launch {
                    posRepository.savePromo(promo)
                    showCreatePromoDialog = false
                    editingPromo = null
                    snackbarHostState.showSnackbar("Promo disimpan", duration = SnackbarDuration.Short)
                }
            },
            onDismiss = {
                showCreatePromoDialog = false
                editingPromo = null
            }
        )
    }

    deletePromoTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deletePromoTarget = null },
            containerColor = AppTheme.colors.background,
            title = { Text("Hapus Promo?") },
            text = { Text("Promo \"${target.name}\" akan dihapus. Riwayat transaksi lama tidak berubah.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        posRepository.deletePromo(target.id)
                        deletePromoTarget = null
                        snackbarHostState.showSnackbar("Promo dihapus", duration = SnackbarDuration.Short)
                    }
                }) {
                    Text("Hapus", color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletePromoTarget = null }) { Text("Batal") }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        AppTopBar(
            title = "Promo",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("promo_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Kembali",
                        tint = AppTheme.colors.onSurface
                    )
                }
            }
        )

        AppSegmented(
            options = PromoTab.entries,
            selected = activeTab,
            labelProvider = { it.label },
            onSelect = { activeTab = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppTheme.spacing.screenPadding, vertical = AppTheme.spacing.sm)
                .testTag("promo_tab_segmented")
        )

        when (activeTab) {
            PromoTab.PROMO -> {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    PrimaryThumbButton(
                        text = "+ Tambah Promo",
                        onClick = {
                            if (groups.isEmpty()) {
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        "Buat minimal 1 kelompok menu terlebih dahulu.",
                                        duration = SnackbarDuration.Short
                                    )
                                }
                                activeTab = PromoTab.KELOMPOK
                            } else {
                                showCreatePromoDialog = true
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "add_promo_button"
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (promos.isEmpty()) {
                        item {
                            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Belum ada promo. Contoh: Beli 2 Kopi gratis 1 Kopi.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AppTheme.colors.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(promos, key = { it.id }) { promo ->
                            val buyName = groupById[promo.buyGroupId]?.group?.name ?: "?"
                            val freeName = groupById[promo.freeGroupId]?.group?.name ?: "?"
                            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = promo.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = AppTheme.colors.onSurface
                                            )
                                            Text(
                                                text = "Beli ${promo.buyQty} $buyName → Gratis ${promo.freeQty} $freeName",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = AppTheme.colors.primary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        Switch(
                                            checked = promo.active,
                                            onCheckedChange = { active ->
                                                scope.launch { posRepository.setPromoActive(promo.id, active) }
                                            },
                                            modifier = Modifier.testTag("promo_active_switch_${promo.id}")
                                        )
                                    }

                                    val metaParts = buildList {
                                        add("Prioritas: ${promo.priority}")
                                        promo.maxFreePerOrder?.let { add("Maks gratis: $it") }
                                        if (!promo.startDate.isNullOrBlank() || !promo.endDate.isNullOrBlank()) {
                                            add("Tgl: ${promo.startDate ?: "awal"} s/d ${promo.endDate ?: "seterusnya"}")
                                        }
                                        promo.daysOfWeek?.takeIf { it.isNotBlank() }?.let { csv ->
                                            val labels = PromoEngine.parseDaysOfWeek(csv)
                                                .sorted()
                                                .mapNotNull { d -> DAY_LABELS.firstOrNull { it.first == d }?.second }
                                            if (labels.isNotEmpty()) add(labels.joinToString(", "))
                                        }
                                        if (promo.startHour != null && promo.endHour != null) {
                                            add("Jam ${promo.startHour.toString().padStart(2, '0')}:00–${promo.endHour.toString().padStart(2, '0')}:59")
                                        }
                                    }
                                    Text(
                                        text = metaParts.joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AppTheme.colors.onSurfaceVariant
                                    )

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SecondaryInkButton(
                                            text = "Ubah",
                                            minHeight = 48.dp,
                                            onClick = { editingPromo = promo },
                                            modifier = Modifier.weight(1f),
                                            testTag = "edit_promo_${promo.id}"
                                        )
                                        Surface(
                                            onClick = { deletePromoTarget = promo },
                                            modifier = Modifier
                                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                                .testTag("delete_promo_${promo.id}"),
                                            shape = AppTheme.shapes.card,
                                            color = AppTheme.colors.background,
                                            border = BorderStroke(1.5.dp, AppTheme.colors.danger)
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus promo", tint = AppTheme.colors.danger)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }

            PromoTab.KELOMPOK -> {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    PrimaryThumbButton(
                        text = "+ Tambah Kelompok",
                        onClick = { showCreateGroupDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "add_promo_group_button"
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (groups.isEmpty()) {
                        item {
                            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Belum ada kelompok menu. Buat kelompok seperti 'Semua Kopi' atau 'Kopi Susu'.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AppTheme.colors.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(groups, key = { it.group.id }) { g ->
                            val itemNames = g.items.mapNotNull { menuById[it.menuItemId]?.item?.name }
                            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = g.group.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = AppTheme.colors.onSurface
                                        )
                                        Text(
                                            text = if (itemNames.isEmpty()) {
                                                "Belum ada menu dipilih"
                                            } else {
                                                "${itemNames.size} menu: ${itemNames.joinToString(", ")}"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AppTheme.colors.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { editingGroup = g },
                                        modifier = Modifier.testTag("edit_promo_group_${g.group.id}")
                                    ) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "Edit kelompok", tint = AppTheme.colors.onSurface)
                                    }
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                val res = posRepository.deletePromoGroup(g.group.id)
                                                res.onSuccess {
                                                    snackbarHostState.showSnackbar("Kelompok dihapus", duration = SnackbarDuration.Short)
                                                }.onFailure { err ->
                                                    snackbarHostState.showSnackbar(
                                                        err.message ?: "Kelompok sedang dipakai",
                                                        duration = SnackbarDuration.Short
                                                    )
                                                }
                                            }
                                        },
                                        modifier = Modifier.testTag("delete_promo_group_${g.group.id}")
                                    ) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus kelompok", tint = AppTheme.colors.danger)
                                    }
                                }
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun PromoGroupEditorDialog(
    existing: PromoGroupWithItems?,
    menuItems: List<MenuItemWithVariantGroups>,
    onSave: (String, Set<Long>) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(existing) { mutableStateOf(existing?.group?.name.orEmpty()) }
    var selectedIds by remember(existing) {
        mutableStateOf(existing?.items?.map { it.menuItemId }?.toSet() ?: emptySet())
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text(if (existing == null) "Kelompok Baru" else "Edit Kelompok") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorMsg = null
                    },
                    label = { Text("Nama kelompok") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("promo_group_name_input")
                )
                Text(
                    text = "Pilih menu (${selectedIds.size} dipilih):",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.colors.onSurface
                )
                menuItems.forEach { m ->
                    val checked = m.item.id in selectedIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable {
                                selectedIds = if (checked) selectedIds - m.item.id else selectedIds + m.item.id
                                errorMsg = null
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selectedIds = if (isChecked) selectedIds + m.item.id else selectedIds - m.item.id
                                errorMsg = null
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(m.item.name, style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.onSurface)
                            Text(formatRupiah(m.item.price), style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant)
                        }
                    }
                }
                errorMsg?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    name.isBlank() -> errorMsg = "Nama kelompok wajib diisi."
                    selectedIds.isEmpty() -> errorMsg = "Pilih minimal 1 menu."
                    else -> onSave(name.trim(), selectedIds)
                }
            }) {
                Text("Simpan", fontWeight = FontWeight.Bold, color = AppTheme.colors.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PromoEditorDialog(
    existing: PromoEntity?,
    groups: List<PromoGroupWithItems>,
    menuById: Map<Long, MenuItemWithVariantGroups>,
    hppEnabled: Boolean,
    ingredients: List<IngredientEntity>,
    recipeLines: List<RecipeLineEntity>,
    defaultCupIngredients: List<DefaultCupIngredientEntity>,
    onSave: (PromoEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var active by remember(existing) { mutableStateOf(existing?.active ?: true) }
    var buyGroupId by remember(existing, groups) { mutableStateOf(existing?.buyGroupId ?: groups.firstOrNull()?.group?.id) }
    var freeGroupId by remember(existing, groups) { mutableStateOf(existing?.freeGroupId ?: groups.firstOrNull()?.group?.id) }
    var buyQtyStr by remember(existing) { mutableStateOf((existing?.buyQty ?: 2).toString()) }
    var freeQtyStr by remember(existing) { mutableStateOf((existing?.freeQty ?: 1).toString()) }
    var maxFreeStr by remember(existing) { mutableStateOf(existing?.maxFreePerOrder?.toString().orEmpty()) }
    var priorityStr by remember(existing) { mutableStateOf((existing?.priority ?: 0).toString()) }
    var startDate by remember(existing) { mutableStateOf(existing?.startDate.orEmpty()) }
    var endDate by remember(existing) { mutableStateOf(existing?.endDate.orEmpty()) }
    var selectedDays by remember(existing) {
        mutableStateOf(existing?.daysOfWeek?.let { PromoEngine.parseDaysOfWeek(it) } ?: emptySet())
    }
    var startHourStr by remember(existing) { mutableStateOf(existing?.startHour?.toString().orEmpty()) }
    var endHourStr by remember(existing) { mutableStateOf(existing?.endHour?.toString().orEmpty()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val buyQty = buyQtyStr.toIntOrNull() ?: 0
    val freeQty = freeQtyStr.toIntOrNull() ?: 0
    val maxFree = maxFreeStr.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
    val priority = priorityStr.trim().toIntOrNull() ?: 0
    val startHour = startHourStr.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
    val endHour = endHourStr.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()

    val hppPreview = remember(hppEnabled, buyGroupId, freeGroupId, buyQty, freeQty, groups, ingredients, recipeLines, defaultCupIngredients) {
        if (!hppEnabled || buyQty <= 0 || freeQty <= 0) null
        else {
            val ingById = ingredients.associateBy { it.id }
            fun avgPriceAndHpp(gId: Long?): Pair<Long, Long>? {
                val g = groups.firstOrNull { it.group.id == gId } ?: return null
                val items = g.items.mapNotNull { menuById[it.menuItemId] }
                if (items.isEmpty()) return null
                val avgPrice = items.map { it.item.price }.average().toLong()
                val hpps = items.mapNotNull { m ->
                    StockAndHppCalculator.computeUnitCogs(
                        menuItem = m.item,
                        chosenOptions = emptyList(),
                        ingredientsById = ingById,
                        recipeLines = recipeLines,
                        defaultCupIngredients = defaultCupIngredients,
                        variantOptionIngredients = emptyList()
                    )
                }
                if (hpps.isEmpty()) return null
                return avgPrice to hpps.average().toLong()
            }
            val buyStats = avgPriceAndHpp(buyGroupId)
            val freeStats = avgPriceAndHpp(freeGroupId)
            if (buyStats != null && freeStats != null) {
                val rev = buyStats.first * buyQty
                val cost = buyStats.second * buyQty + freeStats.second * freeQty
                val profit = rev - cost
                rev to profit
            } else null
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text(if (existing == null) "Promo Baru" else "Edit Promo") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorMsg = null },
                    label = { Text("Nama promo (cth: Beli 2 Gratis 1)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("promo_name_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Aktif", style = MaterialTheme.typography.titleSmall, color = AppTheme.colors.onSurface)
                    Switch(checked = active, onCheckedChange = { active = it })
                }

                Text("Kelompok Beli:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    groups.forEach { g ->
                        InkFilterChip(
                            label = g.group.name,
                            selected = buyGroupId == g.group.id,
                            onClick = { buyGroupId = g.group.id; errorMsg = null }
                        )
                    }
                }

                OutlinedTextField(
                    value = buyQtyStr,
                    onValueChange = { buyQtyStr = it.filter { ch -> ch.isDigit() }; errorMsg = null },
                    label = { Text("Jumlah Beli (X)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Kelompok Gratis:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    groups.forEach { g ->
                        InkFilterChip(
                            label = g.group.name,
                            selected = freeGroupId == g.group.id,
                            onClick = { freeGroupId = g.group.id; errorMsg = null }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = freeQtyStr,
                        onValueChange = { freeQtyStr = it.filter { ch -> ch.isDigit() }; errorMsg = null },
                        label = { Text("Gratis (Y)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = maxFreeStr,
                        onValueChange = { maxFreeStr = it.filter { ch -> ch.isDigit() }; errorMsg = null },
                        label = { Text("Maks gratis (opsional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = priorityStr,
                    onValueChange = { priorityStr = it.filter { ch -> ch.isDigit() || ch == '-' } },
                    label = { Text("Prioritas (lebih besar didahulukan)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                ReceiptDivider()
                Text("Jadwal (opsional):", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startDate,
                        onValueChange = { startDate = it.trim(); errorMsg = null },
                        label = { Text("Mulai (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endDate,
                        onValueChange = { endDate = it.trim(); errorMsg = null },
                        label = { Text("Selesai (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Hari berlaku (kosong = setiap hari):", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DAY_LABELS.forEach { (dayNum, label) ->
                        val selected = dayNum in selectedDays
                        InkFilterChip(
                            label = label,
                            selected = selected,
                            onClick = {
                                selectedDays = if (selected) selectedDays - dayNum else selectedDays + dayNum
                            }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startHourStr,
                        onValueChange = { startHourStr = it.filter { ch -> ch.isDigit() }; errorMsg = null },
                        label = { Text("Jam mulai (0–23)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endHourStr,
                        onValueChange = { endHourStr = it.filter { ch -> ch.isDigit() }; errorMsg = null },
                        label = { Text("Jam selesai (0–23)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                hppPreview?.let { (rev, profit) ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AppTheme.colors.surface, AppTheme.shapes.card)
                            .border(1.dp, AppTheme.colors.onSurface, AppTheme.shapes.card)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "Estimasi per paket (rata-rata): Pendapatan ${formatRupiah(rev)}, Laba ${formatRupiah(profit)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (profit >= 0L) AppTheme.colors.success else AppTheme.colors.danger,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                errorMsg?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val counts = groups.associate { it.group.id to it.items.size }
                    val validationError = PromoEngine.validatePromo(
                        name = name,
                        buyGroupId = buyGroupId,
                        buyQty = buyQty,
                        freeGroupId = freeGroupId,
                        freeQty = freeQty,
                        maxFreePerOrder = maxFree,
                        startDate = startDate.takeIf { it.isNotBlank() },
                        endDate = endDate.takeIf { it.isNotBlank() },
                        startHour = startHour,
                        endHour = endHour,
                        groupItemCounts = counts
                    )
                    if (validationError != null) {
                        errorMsg = validationError
                    } else {
                        val daysCsv = selectedDays.takeIf { it.isNotEmpty() }?.sorted()?.joinToString(",")
                        val entity = PromoEntity(
                            id = existing?.id ?: 0L,
                            name = name.trim(),
                            active = active,
                            buyGroupId = buyGroupId!!,
                            buyQty = buyQty,
                            freeGroupId = freeGroupId!!,
                            freeQty = freeQty,
                            maxFreePerOrder = maxFree,
                            priority = priority,
                            startDate = startDate.takeIf { it.isNotBlank() },
                            endDate = endDate.takeIf { it.isNotBlank() },
                            daysOfWeek = daysCsv,
                            startHour = startHour,
                            endHour = endHour,
                            createdAtMillis = existing?.createdAtMillis ?: System.currentTimeMillis()
                        )
                        onSave(entity)
                    }
                }
            ) {
                Text("Simpan", fontWeight = FontWeight.Bold, color = AppTheme.colors.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
