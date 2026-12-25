package com.example.ui.pengaturan

import com.example.ui.theme.AppTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.StockAndHppCalculator
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.HppMode
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.MenuItemEntity
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.local.entity.SelectionType
import com.example.data.local.entity.VariantGroupEntity
import com.example.data.local.entity.VariantGroupWithOptions
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.local.entity.VariantOptionIngredientEntity
import com.example.ui.components.InkFilterChip
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.SecondaryInkButton
import com.example.util.formatMilliUnits
import com.example.util.formatMilliUnitsInput
import com.example.util.formatRupiah
import com.example.util.parseMilliUnits

data class MenuItemEditInput(
    val existing: MenuItemEntity?,
    val name: String,
    val price: Long,
    val categoryId: Long,
    val isHidden: Boolean,
    val variantGroupIds: List<Long>,
    val hppMode: String,
    val hppManual: Long?,
    val otherCostPerCup: Long,
    val useDefaultCupIngredients: Boolean,
    val recipeLines: List<RecipeLineEntity>?
)

data class VariantOptionEditInput(
    val group: VariantGroupEntity,
    val existing: VariantOptionEntity?,
    val name: String,
    val priceDelta: Long,
    val isDefault: Boolean,
    val extraCost: Long,
    val ingredientDeltas: List<VariantOptionIngredientEntity>?
)

@Composable
fun MenuManagerSection(
    categories: List<CategoryEntity>,
    menuItems: List<MenuItemWithVariantGroups>,
    variantGroups: List<VariantGroupWithOptions>,
    stockEnabled: Boolean,
    hppEnabled: Boolean,
    ingredients: List<IngredientEntity>,
    recipeLines: List<RecipeLineEntity>,
    defaultCupIngredients: List<DefaultCupIngredientEntity>,
    onSaveCategory: (CategoryEntity?, String, Boolean) -> Unit,
    onToggleCategoryVisible: (CategoryEntity) -> Unit,
    onMoveCategory: (CategoryEntity, Int) -> Unit,
    onDeleteCategory: (CategoryEntity) -> Unit,
    onSaveMenuItem: (MenuItemEditInput) -> Unit,
    onToggleMenuHidden: (MenuItemEntity) -> Unit,
    onMoveMenuItem: (MenuItemEntity, Int) -> Unit,
    onDeleteMenuItem: (MenuItemEntity) -> Unit
) {
    var editingCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var showCategoryDialog by remember { mutableStateOf(false) }

    var editingMenu by remember { mutableStateOf<MenuItemWithVariantGroups?>(null) }
    var showMenuDialog by remember { mutableStateOf(false) }

    if (showCategoryDialog) {
        CategoryEditDialog(
            initial = editingCategory,
            onSave = { name, visible ->
                onSaveCategory(editingCategory, name, visible)
                showCategoryDialog = false
            },
            onDismiss = { showCategoryDialog = false }
        )
    }

    if (showMenuDialog) {
        val currentMenuId = editingMenu?.item?.id
        val initialRecipes = if (currentMenuId != null) {
            recipeLines.filter { it.menuItemId == currentMenuId }
        } else {
            emptyList()
        }
        MenuItemEditDialog(
            initial = editingMenu,
            categories = categories,
            variantGroups = variantGroups,
            stockEnabled = stockEnabled,
            hppEnabled = hppEnabled,
            ingredients = ingredients,
            initialRecipes = initialRecipes,
            defaultCupIngredients = defaultCupIngredients,
            onSave = { input ->
                onSaveMenuItem(input)
                showMenuDialog = false
            },
            onDelete = editingMenu?.let { existing ->
                {
                    onDeleteMenuItem(existing.item)
                    showMenuDialog = false
                }
            },
            onDismiss = { showMenuDialog = false }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Categories subsection
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Kategori", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.onSurface)
            SecondaryInkButton(
                text = "+ Kategori",
                minHeight = 48.dp,
                onClick = {
                    editingCategory = null
                    showCategoryDialog = true
                }
            )
        }

        categories.forEachIndexed { idx, cat ->
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = cat.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (cat.isVisible) AppTheme.colors.onSurface else AppTheme.colors.onSurfaceVariant
                        )
                        if (!cat.isVisible) {
                            Text("Disembunyikan", style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.onSurfaceVariant)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onMoveCategory(cat, -1) }, enabled = idx > 0) {
                            Icon(Icons.Outlined.ArrowUpward, contentDescription = "Naikkan kategori")
                        }
                        IconButton(onClick = { onMoveCategory(cat, 1) }, enabled = idx < categories.lastIndex) {
                            Icon(Icons.Outlined.ArrowDownward, contentDescription = "Turunkan kategori")
                        }
                        IconButton(onClick = { onToggleCategoryVisible(cat) }) {
                            Icon(
                                if (cat.isVisible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                contentDescription = "Sembunyikan atau tampilkan kategori"
                            )
                        }
                        IconButton(onClick = {
                            editingCategory = cat
                            showCategoryDialog = true
                        }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit kategori")
                        }
                        IconButton(onClick = { onDeleteCategory(cat) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus kategori", tint = AppTheme.colors.danger)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Menu items subsection
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Daftar Menu (${menuItems.size})", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.onSurface)
            PrimaryThumbButton(
                text = "+ Menu",
                minHeight = 48.dp,
                enabled = categories.isNotEmpty(),
                onClick = {
                    editingMenu = null
                    showMenuDialog = true
                }
            )
        }

        val catNames = categories.associate { it.id to it.name }
        val ingredientsById = ingredients.associateBy { it.id }
        menuItems.forEachIndexed { idx, itemWithGroups ->
            val item = itemWithGroups.item
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name + if (item.isHidden) " (Tersembunyi)" else "",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (item.isHidden) AppTheme.colors.onSurfaceVariant else AppTheme.colors.onSurface
                        )
                        Text(
                            text = "${formatRupiah(item.price)} • ${catNames[item.categoryId] ?: "-"}",
                            style = AppTheme.moneyTextStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                            color = AppTheme.colors.primary
                        )
                        if (hppEnabled) {
                            val hpp = StockAndHppCalculator.computeUnitCogs(
                                menuItem = item,
                                chosenOptions = emptyList(),
                                ingredientsById = ingredientsById,
                                recipeLines = recipeLines,
                                defaultCupIngredients = defaultCupIngredients,
                                variantOptionIngredients = emptyList()
                            )
                            Text(
                                text = if (hpp != null) "HPP ${formatRupiah(hpp)}" else "HPP belum diisi",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (hpp != null) AppTheme.colors.success else AppTheme.colors.onSurfaceVariant
                            )
                        }
                        if (itemWithGroups.variantGroups.isNotEmpty()) {
                            Text(
                                text = "Varian: ${itemWithGroups.variantGroups.joinToString(", ") { it.group.name }}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppTheme.colors.onSurfaceVariant
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onMoveMenuItem(item, -1) }, enabled = idx > 0) {
                            Icon(Icons.Outlined.ArrowUpward, contentDescription = "Naikkan menu")
                        }
                        IconButton(onClick = { onMoveMenuItem(item, 1) }, enabled = idx < menuItems.lastIndex) {
                            Icon(Icons.Outlined.ArrowDownward, contentDescription = "Turunkan menu")
                        }
                        IconButton(onClick = { onToggleMenuHidden(item) }) {
                            Icon(
                                if (item.isHidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = "Tampilkan atau sembunyikan menu"
                            )
                        }
                        IconButton(onClick = {
                            editingMenu = itemWithGroups
                            showMenuDialog = true
                        }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit menu")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VariantManagerSection(
    variantGroups: List<VariantGroupWithOptions>,
    stockEnabled: Boolean,
    hppEnabled: Boolean,
    ingredients: List<IngredientEntity>,
    variantOptionIngredients: List<VariantOptionIngredientEntity>,
    onSaveGroup: (VariantGroupEntity?, String, String, Boolean) -> Unit,
    onDeleteGroup: (Long) -> Unit,
    onSaveOption: (VariantOptionEditInput) -> Unit,
    onSetDefaultOption: (Long, Long) -> Unit,
    onDeleteOption: (Long) -> Unit
) {
    var editingGroup by remember { mutableStateOf<VariantGroupEntity?>(null) }
    var showGroupDialog by remember { mutableStateOf(false) }

    var optionDialogGroup by remember { mutableStateOf<VariantGroupEntity?>(null) }
    var editingOption by remember { mutableStateOf<VariantOptionEntity?>(null) }

    if (showGroupDialog) {
        VariantGroupEditDialog(
            initial = editingGroup,
            onSave = { name, selType, required ->
                onSaveGroup(editingGroup, name, selType, required)
                showGroupDialog = false
            },
            onDismiss = { showGroupDialog = false }
        )
    }

    optionDialogGroup?.let { grp ->
        val existingDeltas = editingOption?.let { opt ->
            variantOptionIngredients.filter { it.variantOptionId == opt.id }
        }.orEmpty()
        VariantOptionEditDialog(
            group = grp,
            initial = editingOption,
            stockEnabled = stockEnabled,
            hppEnabled = hppEnabled,
            ingredients = ingredients,
            initialDeltas = existingDeltas,
            onSave = { input ->
                onSaveOption(input)
                optionDialogGroup = null
            },
            onDismiss = { optionDialogGroup = null }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Grup Varian (${variantGroups.size})", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.onSurface)
            PrimaryThumbButton(
                text = "+ Grup Varian",
                minHeight = 48.dp,
                onClick = {
                    editingGroup = null
                    showGroupDialog = true
                }
            )
        }

        variantGroups.forEach { gwo ->
            val group = gwo.group
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(group.name, style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.onSurface)
                            val typeText = if (group.selectionType == SelectionType.SINGLE) "Pilih satu" else "Pilih banyak"
                            val reqText = if (group.isRequired) "Wajib" else "Opsional"
                            Text("$typeText • $reqText", style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.onSurfaceVariant)
                        }
                        Row {
                            IconButton(onClick = {
                                editingGroup = group
                                showGroupDialog = true
                            }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Edit grup varian")
                            }
                            IconButton(onClick = { onDeleteGroup(group.id) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus grup varian", tint = AppTheme.colors.danger)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    gwo.sortedOptions.forEach { opt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        if (group.selectionType == SelectionType.SINGLE) {
                                            onSetDefaultOption(group.id, opt.id)
                                        }
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (group.selectionType == SelectionType.SINGLE) {
                                    RadioButton(
                                        selected = opt.isDefault,
                                        onClick = { onSetDefaultOption(group.id, opt.id) }
                                    )
                                }
                                Column {
                                    Text(
                                        text = opt.name + if (opt.isDefault) " (Default)" else "",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = AppTheme.colors.onSurface,
                                        fontWeight = if (opt.isDefault) FontWeight.Bold else FontWeight.Normal
                                    )
                                    if (opt.priceDelta != 0L) {
                                        Text(
                                            text = "+${formatRupiah(opt.priceDelta)}",
                                            style = AppTheme.moneyTextStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                            color = AppTheme.colors.primary
                                        )
                                    }
                                    if (hppEnabled && opt.extraCost != 0L) {
                                        Text(
                                            text = "Modal ekstra ${formatRupiah(opt.extraCost)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AppTheme.colors.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Row {
                                IconButton(onClick = {
                                    editingOption = opt
                                    optionDialogGroup = group
                                }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Edit opsi")
                                }
                                IconButton(
                                    onClick = { onDeleteOption(opt.id) },
                                    enabled = gwo.sortedOptions.size > 1 || !group.isRequired
                                ) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus opsi", tint = AppTheme.colors.danger)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    SecondaryInkButton(
                        text = "+ Tambah opsi ${group.name}",
                        minHeight = 48.dp,
                        onClick = {
                            editingOption = null
                            optionDialogGroup = group
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryEditDialog(
    initial: CategoryEntity?,
    onSave: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var visible by remember { mutableStateOf(initial?.isVisible ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text(if (initial == null) "Tambah Kategori" else "Edit Kategori") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama kategori") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tampilkan di Kasir", style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = visible, onCheckedChange = { visible = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, visible) },
                enabled = name.isNotBlank()
            ) {
                Text("Simpan", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MenuItemEditDialog(
    initial: MenuItemWithVariantGroups?,
    categories: List<CategoryEntity>,
    variantGroups: List<VariantGroupWithOptions>,
    stockEnabled: Boolean,
    hppEnabled: Boolean,
    ingredients: List<IngredientEntity>,
    initialRecipes: List<RecipeLineEntity>,
    defaultCupIngredients: List<DefaultCupIngredientEntity>,
    onSave: (MenuItemEditInput) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial?.item?.name ?: "") }
    var priceStr by remember { mutableStateOf(initial?.item?.price?.toString() ?: "") }
    var selectedCategoryId by remember {
        mutableStateOf(initial?.item?.categoryId ?: categories.firstOrNull()?.id ?: 0L)
    }
    var isHidden by remember { mutableStateOf(initial?.item?.isHidden ?: false) }
    var selectedGroupIds by remember {
        mutableStateOf(initial?.variantGroups?.map { it.group.id }?.toSet() ?: emptySet())
    }

    var hppMode by remember { mutableStateOf(initial?.item?.hppMode ?: HppMode.NONE) }
    var hppManualStr by remember { mutableStateOf(initial?.item?.hppManual?.toString() ?: "") }
    var otherCostStr by remember { mutableStateOf((initial?.item?.otherCostPerCup ?: 0L).takeIf { it != 0L }?.toString() ?: "") }
    var useDefaultCup by remember { mutableStateOf(initial?.item?.useDefaultCupIngredients ?: true) }

    val recipeQtyInputs = remember(initial?.item?.id) {
        mutableStateMapOf<Long, String>().apply {
            initialRecipes.forEach { put(it.ingredientId, formatMilliUnitsInput(it.qtyMilli)) }
        }
    }
    var showAddRecipePicker by remember { mutableStateOf(false) }

    val showRecipeOrHpp = stockEnabled || hppEnabled
    val activeIngredients = ingredients.filter { !it.archived }
    val ingredientsById = ingredients.associateBy { it.id }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text(if (initial == null) "Tambah Menu" else "Edit Menu") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama menu") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = priceStr,
                    onValueChange = { input -> priceStr = input.filter { it.isDigit() } },
                    label = { Text("Harga (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Kategori", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.forEach { cat ->
                        InkFilterChip(
                            label = cat.name,
                            selected = selectedCategoryId == cat.id,
                            onClick = { selectedCategoryId = cat.id }
                        )
                    }
                }

                Text("Grup Varian", style = MaterialTheme.typography.labelLarge)
                variantGroups.forEach { gwo ->
                    val checked = gwo.group.id in selectedGroupIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(AppTheme.shapes.card)
                            .background(AppTheme.colors.surface)
                            .border(1.dp, AppTheme.colors.onSurface, AppTheme.shapes.card)
                            .clickable {
                                selectedGroupIds = if (checked) {
                                    selectedGroupIds - gwo.group.id
                                } else {
                                    selectedGroupIds + gwo.group.id
                                }
                            }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selectedGroupIds = if (isChecked) {
                                    selectedGroupIds + gwo.group.id
                                } else {
                                    selectedGroupIds - gwo.group.id
                                }
                            }
                        )
                        Text(gwo.group.name, style = MaterialTheme.typography.bodyLarge)
                    }
                }

                if (showRecipeOrHpp) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Resep Bahan per Cup", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Pakai bahan default tiap cup", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = useDefaultCup, onCheckedChange = { useDefaultCup = it })
                    }

                    recipeQtyInputs.keys.toList().forEach { ingId ->
                        val ing = ingredientsById[ingId]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = recipeQtyInputs[ingId] ?: "",
                                onValueChange = { recipeQtyInputs[ingId] = it },
                                label = { Text("${ing?.name ?: "Bahan #$ingId"} (${ing?.unitLabel ?: ""})") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { recipeQtyInputs.remove(ingId) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus bahan resep", tint = AppTheme.colors.danger)
                            }
                        }
                    }

                    val availableToAdd = activeIngredients.filter { it.id !in recipeQtyInputs.keys }
                    if (availableToAdd.isNotEmpty()) {
                        SecondaryInkButton(
                            text = if (showAddRecipePicker) "Tutup Pilih Bahan" else "+ Tambah Bahan Resep",
                            minHeight = 48.dp,
                            onClick = { showAddRecipePicker = !showAddRecipePicker },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (showAddRecipePicker) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                availableToAdd.forEach { ing ->
                                    InkFilterChip(
                                        label = "+ ${ing.name}",
                                        selected = false,
                                        onClick = {
                                            recipeQtyInputs[ing.id] = "1"
                                            showAddRecipePicker = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                if (hppEnabled) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("HPP (Modal per Cup)", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        InkFilterChip(
                            label = "Tidak diisi",
                            selected = hppMode == HppMode.NONE,
                            onClick = { hppMode = HppMode.NONE }
                        )
                        InkFilterChip(
                            label = "Manual",
                            selected = hppMode == HppMode.MANUAL,
                            onClick = { hppMode = HppMode.MANUAL }
                        )
                        InkFilterChip(
                            label = "Dari bahan",
                            selected = hppMode == HppMode.FROM_INGREDIENTS,
                            onClick = { hppMode = HppMode.FROM_INGREDIENTS }
                        )
                    }
                    if (hppMode == HppMode.MANUAL) {
                        OutlinedTextField(
                            value = hppManualStr,
                            onValueChange = { hppManualStr = it.filter(Char::isDigit) },
                            label = { Text("HPP manual per cup (Rp)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (hppMode != HppMode.NONE) {
                        OutlinedTextField(
                            value = otherCostStr,
                            onValueChange = { otherCostStr = it.filter(Char::isDigit) },
                            label = { Text("Biaya lain per cup (Rp, opsional)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    val previewRecipes = recipeQtyInputs.entries.mapNotNull { (ingId, qtyText) ->
                        val milli = parseMilliUnits(qtyText)
                        if (milli != null && milli > 0L) RecipeLineEntity(initial?.item?.id ?: 0L, ingId, milli) else null
                    }
                    val previewItem = MenuItemEntity(
                        id = initial?.item?.id ?: 0L,
                        categoryId = selectedCategoryId,
                        name = name,
                        price = priceStr.toLongOrNull() ?: 0L,
                        hppMode = hppMode,
                        hppManual = hppManualStr.toLongOrNull(),
                        otherCostPerCup = otherCostStr.toLongOrNull() ?: 0L,
                        useDefaultCupIngredients = useDefaultCup
                    )
                    val computedHpp = StockAndHppCalculator.computeUnitCogs(
                        menuItem = previewItem,
                        chosenOptions = emptyList(),
                        ingredientsById = ingredientsById,
                        recipeLines = previewRecipes,
                        defaultCupIngredients = defaultCupIngredients,
                        variantOptionIngredients = emptyList()
                    )
                    val sellPrice = priceStr.toLongOrNull() ?: 0L
                    val previewText = when {
                        hppMode == HppMode.NONE -> "HPP tidak diisi"
                        computedHpp == null -> "HPP belum lengkap (isi HPP manual / harga bahan)"
                        sellPrice > 0L -> {
                            val margin = sellPrice - computedHpp
                            val pct = ((margin.toDouble() / sellPrice.toDouble()) * 100.0).toInt()
                            "HPP ${formatRupiah(computedHpp)} · Jual ${formatRupiah(sellPrice)} · Margin ${formatRupiah(margin)} ($pct%)"
                        }
                        else -> "HPP ${formatRupiah(computedHpp)}"
                    }
                    Text(
                        text = previewText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (computedHpp != null) AppTheme.colors.success else AppTheme.colors.onSurfaceVariant,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Sembunyikan dari Kasir", style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = isHidden, onCheckedChange = { isHidden = it })
                }

                if (onDelete != null) {
                    SecondaryInkButton(
                        text = "Hapus Menu",
                        contentColor = AppTheme.colors.danger,
                        onClick = onDelete,
                        modifier = Modifier.fillMaxWidth(),
                        minHeight = 48.dp
                    )
                }
            }
        },
        confirmButton = {
            val price = priceStr.toLongOrNull()
            TextButton(
                onClick = {
                    if (price != null) {
                        val recipeOut = if (showRecipeOrHpp) {
                            recipeQtyInputs.entries.mapNotNull { (ingId, qtyText) ->
                                val milli = parseMilliUnits(qtyText)
                                if (milli != null && milli > 0L) {
                                    RecipeLineEntity(initial?.item?.id ?: 0L, ingId, milli)
                                } else null
                            }
                        } else null
                        onSave(
                            MenuItemEditInput(
                                existing = initial?.item,
                                name = name,
                                price = price,
                                categoryId = selectedCategoryId,
                                isHidden = isHidden,
                                variantGroupIds = selectedGroupIds.toList(),
                                hppMode = if (hppEnabled) hppMode else (initial?.item?.hppMode ?: HppMode.NONE),
                                hppManual = if (hppEnabled) hppManualStr.toLongOrNull() else initial?.item?.hppManual,
                                otherCostPerCup = if (hppEnabled) (otherCostStr.toLongOrNull() ?: 0L) else (initial?.item?.otherCostPerCup ?: 0L),
                                useDefaultCupIngredients = if (showRecipeOrHpp) useDefaultCup else (initial?.item?.useDefaultCupIngredients ?: true),
                                recipeLines = recipeOut
                            )
                        )
                    }
                },
                enabled = name.isNotBlank() && price != null && selectedCategoryId != 0L
            ) {
                Text("Simpan", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@Composable
private fun VariantGroupEditDialog(
    initial: VariantGroupEntity?,
    onSave: (String, String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var selectionType by remember { mutableStateOf(initial?.selectionType ?: SelectionType.SINGLE) }
    var isRequired by remember { mutableStateOf(initial?.isRequired ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text(if (initial == null) "Tambah Grup Varian" else "Edit Grup Varian") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama grup (cth: Ukuran, Kopi)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InkFilterChip(
                        label = "Pilih Satu",
                        selected = selectionType == SelectionType.SINGLE,
                        onClick = { selectionType = SelectionType.SINGLE },
                        modifier = Modifier.weight(1f)
                    )
                    InkFilterChip(
                        label = "Pilih Banyak",
                        selected = selectionType == SelectionType.MULTI,
                        onClick = { selectionType = SelectionType.MULTI },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Wajib dipilih", style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = isRequired, onCheckedChange = { isRequired = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, selectionType, isRequired) },
                enabled = name.isNotBlank()
            ) {
                Text("Simpan", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VariantOptionEditDialog(
    group: VariantGroupEntity,
    initial: VariantOptionEntity?,
    stockEnabled: Boolean,
    hppEnabled: Boolean,
    ingredients: List<IngredientEntity>,
    initialDeltas: List<VariantOptionIngredientEntity>,
    onSave: (VariantOptionEditInput) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var deltaStr by remember { mutableStateOf((initial?.priceDelta ?: 0L).toString()) }
    var isDefault by remember { mutableStateOf(initial?.isDefault ?: false) }
    var extraCostStr by remember { mutableStateOf((initial?.extraCost ?: 0L).takeIf { it != 0L }?.toString() ?: "") }

    val deltaInputs = remember(initial?.id) {
        mutableStateMapOf<Long, String>().apply {
            initialDeltas.forEach { put(it.ingredientId, formatMilliUnitsInput(it.deltaQtyMilli)) }
        }
    }
    var showDeltaPicker by remember { mutableStateOf(false) }

    val showIngredientSection = stockEnabled || hppEnabled
    val activeIngredients = ingredients.filter { !it.archived }
    val ingredientsById = ingredients.associateBy { it.id }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text(if (initial == null) "Tambah Opsi ${group.name}" else "Edit Opsi ${group.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama opsi (cth: Strong, Oat milk)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = deltaStr,
                    onValueChange = { input -> deltaStr = input.filter { it.isDigit() } },
                    label = { Text("Tambahan harga (Rp, 0 jika sama)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (hppEnabled) {
                    OutlinedTextField(
                        value = extraCostStr,
                        onValueChange = { input -> extraCostStr = input.filter { it.isDigit() } },
                        label = { Text("Biaya tambahan HPP (Rp, opsional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (showIngredientSection) {
                    Text("Bahan tambah / kurang (opsional)", style = MaterialTheme.typography.labelLarge)
                    deltaInputs.keys.toList().forEach { ingId ->
                        val ing = ingredientsById[ingId]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = deltaInputs[ingId] ?: "",
                                onValueChange = { deltaInputs[ingId] = it },
                                label = { Text("${ing?.name ?: "Bahan"} (+/- ${ing?.unitLabel ?: ""})") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { deltaInputs.remove(ingId) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus bahan varian", tint = AppTheme.colors.danger)
                            }
                        }
                    }
                    val available = activeIngredients.filter { it.id !in deltaInputs.keys }
                    if (available.isNotEmpty()) {
                        SecondaryInkButton(
                            text = if (showDeltaPicker) "Tutup Pilih Bahan" else "+ Tambah / Kurangi Bahan",
                            minHeight = 48.dp,
                            onClick = { showDeltaPicker = !showDeltaPicker },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (showDeltaPicker) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                available.forEach { ing ->
                                    InkFilterChip(
                                        label = ing.name,
                                        selected = false,
                                        onClick = {
                                            deltaInputs[ing.id] = "1"
                                            showDeltaPicker = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Jadikan opsi default", style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = isDefault, onCheckedChange = { isDefault = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val deltasOut = if (showIngredientSection) {
                        deltaInputs.entries.mapNotNull { (ingId, txt) ->
                            val delta = parseMilliUnits(txt, allowNegative = true)
                            if (delta != null && delta != 0L) {
                                VariantOptionIngredientEntity(initial?.id ?: 0L, ingId, delta)
                            } else null
                        }
                    } else null
                    onSave(
                        VariantOptionEditInput(
                            group = group,
                            existing = initial,
                            name = name,
                            priceDelta = deltaStr.toLongOrNull() ?: 0L,
                            isDefault = isDefault,
                            extraCost = if (hppEnabled) (extraCostStr.toLongOrNull() ?: 0L) else (initial?.extraCost ?: 0L),
                            ingredientDeltas = deltasOut
                        )
                    )
                },
                enabled = name.isNotBlank()
            ) {
                Text("Simpan", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

