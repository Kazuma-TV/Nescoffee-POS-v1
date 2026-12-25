package com.example.ui.pengaturan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.backup.BackupPayload
import com.example.data.backup.BackupSerializer
import com.example.data.local.AppSettings
import com.example.data.local.SettingsRepository
import com.example.data.local.dao.KasConsistencyIssue
import com.example.data.local.dao.StockRecomputeDiff
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.MenuItemEntity
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.local.entity.SelectionType
import com.example.data.local.entity.VariantGroupEntity
import com.example.data.local.entity.VariantGroupWithOptions
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.local.entity.VariantOptionIngredientEntity
import com.example.data.repository.PosRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class PengaturanUiState(
    val settings: AppSettings = AppSettings(),
    val categories: List<CategoryEntity> = emptyList(),
    val menuItems: List<MenuItemWithVariantGroups> = emptyList(),
    val variantGroups: List<VariantGroupWithOptions> = emptyList(),
    val ingredients: List<IngredientEntity> = emptyList(),
    val recipeLines: List<RecipeLineEntity> = emptyList(),
    val defaultCupIngredients: List<DefaultCupIngredientEntity> = emptyList(),
    val variantOptionIngredients: List<VariantOptionIngredientEntity> = emptyList(),
    val pendingImportPayload: BackupPayload? = null,
    val recomputeReport: List<StockRecomputeDiff>? = null,
    val kasConsistencyReport: List<KasConsistencyIssue>? = null,
    val showGuidedSetup: Boolean = false,
    val showGuidedKasSetup: Boolean = false,
    val isBusy: Boolean = false
)

sealed interface PengaturanEvent {
    data class Message(val text: String) : PengaturanEvent
    data class ShareJsonUri(val uri: Uri, val fileName: String) : PengaturanEvent
    data class QrisPayloadDecoded(val payload: String) : PengaturanEvent
}

class PengaturanViewModel(
    private val appContext: Context,
    private val posRepository: PosRepository,
    private val settingsRepository: SettingsRepository,
    private val backupSerializer: BackupSerializer
) : ViewModel() {

    private val pendingImportPayload = MutableStateFlow<BackupPayload?>(null)
    private val recomputeReport = MutableStateFlow<List<StockRecomputeDiff>?>(null)
    private val kasConsistencyReport = MutableStateFlow<List<KasConsistencyIssue>?>(null)
    private val showGuidedSetup = MutableStateFlow(false)
    private val showGuidedKasSetup = MutableStateFlow(false)
    private val isBusy = MutableStateFlow(false)
    private val _events = MutableStateFlow<PengaturanEvent?>(null)
    val events: StateFlow<PengaturanEvent?> = _events

    private val inventoryFlows = combine(
        posRepository.observeAllIngredients(),
        posRepository.observeAllRecipeLines(),
        posRepository.observeDefaultCupIngredients(),
        posRepository.observeAllVariantOptionIngredients()
    ) { ingredients, recipes, defaultCup, varIngs ->
        InventoryData(ingredients, recipes, defaultCup, varIngs)
    }

    private val modalStateFlows = combine(
        pendingImportPayload,
        recomputeReport,
        kasConsistencyReport,
        showGuidedSetup,
        showGuidedKasSetup,
        isBusy
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        ModalStates(
            pendingImportPayload = arr[0] as BackupPayload?,
            recomputeReport = arr[1] as List<StockRecomputeDiff>?,
            kasConsistencyReport = arr[2] as List<KasConsistencyIssue>?,
            showGuidedSetup = arr[3] as Boolean,
            showGuidedKasSetup = arr[4] as Boolean,
            isBusy = arr[5] as Boolean
        )
    }

    val uiState: StateFlow<PengaturanUiState> = combine(
        settingsRepository.settingsFlow,
        posRepository.observeAllCategories(),
        posRepository.observeAllMenuItems(),
        posRepository.observeVariantGroups(),
        inventoryFlows,
        modalStateFlows
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val settings = values[0] as AppSettings
        @Suppress("UNCHECKED_CAST")
        val categories = values[1] as List<CategoryEntity>
        @Suppress("UNCHECKED_CAST")
        val menuItems = values[2] as List<MenuItemWithVariantGroups>
        @Suppress("UNCHECKED_CAST")
        val variantGroups = values[3] as List<VariantGroupWithOptions>
        val inv = values[4] as InventoryData
        val modals = values[5] as ModalStates

        PengaturanUiState(
            settings = settings,
            categories = categories,
            menuItems = menuItems,
            variantGroups = variantGroups,
            ingredients = inv.ingredients,
            recipeLines = inv.recipes,
            defaultCupIngredients = inv.defaultCup,
            variantOptionIngredients = inv.varIngs,
            pendingImportPayload = modals.pendingImportPayload,
            recomputeReport = modals.recomputeReport,
            kasConsistencyReport = modals.kasConsistencyReport,
            showGuidedSetup = modals.showGuidedSetup,
            showGuidedKasSetup = modals.showGuidedKasSetup,
            isBusy = modals.isBusy
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = PengaturanUiState()
    )

    fun saveBoothSettings(boothName: String, cutoffHour: Int) {
        viewModelScope.launch {
            settingsRepository.setBoothName(boothName)
            settingsRepository.setCutoffHour(cutoffHour)
            _events.value = PengaturanEvent.Message("Pengaturan kedai disimpan")
        }
    }

    fun setKeepScreenOnWhenOpen(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setKeepScreenOnWhenOpen(enabled)
        }
    }

    // --- Feature Toggles & Stock Maintenance ---
    fun setStockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setStockEnabled(enabled)
            if (enabled && uiState.value.ingredients.none { !it.archived }) {
                showGuidedSetup.value = true
            }
        }
    }

    fun setHppEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setHppEnabled(enabled)
        }
    }

    fun setKasEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && uiState.value.settings.kasStartAtMillis == null) {
                showGuidedKasSetup.value = true
            } else {
                settingsRepository.setKasEnabled(enabled)
            }
        }
    }

    fun setPayrollEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setPayrollEnabled(enabled)
        }
    }

    fun setPromoEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setPromoEnabled(enabled)
        }
    }

    fun setPayrollRounding(rounding: String) {
        viewModelScope.launch {
            settingsRepository.setPayrollRounding(rounding)
        }
    }

    fun openGuidedKasSetup() {
        showGuidedKasSetup.value = true
    }

    fun dismissGuidedKasSetup() {
        showGuidedKasSetup.value = false
    }

    fun confirmOpeningKasBalances(cashBalance: Long, qrisBalance: Long) {
        viewModelScope.launch {
            isBusy.value = true
            try {
                posRepository.enableKasWithOpeningBalances(
                    cashBalance = cashBalance,
                    qrisBalance = qrisBalance
                )
                showGuidedKasSetup.value = false
                _events.value = PengaturanEvent.Message("Kas & saldo aktif")
            } finally {
                isBusy.value = false
            }
        }
    }

    fun verifyKasBalances() {
        viewModelScope.launch {
            isBusy.value = true
            try {
                val issues = withContext(Dispatchers.IO) {
                    posRepository.verifyKasConsistency()
                }
                kasConsistencyReport.value = issues
            } finally {
                isBusy.value = false
            }
        }
    }

    fun dismissKasConsistencyReport() {
        kasConsistencyReport.value = null
    }

    fun setLowStockCupThreshold(threshold: Int) {
        viewModelScope.launch {
            settingsRepository.setLowStockCupThreshold(threshold)
        }
    }

    fun openGuidedSetup() {
        showGuidedSetup.value = true
    }

    fun dismissGuidedSetup() {
        showGuidedSetup.value = false
    }

    fun saveInitialStocksFromGuidedSetup(entries: Map<Long, Long>) {
        viewModelScope.launch {
            var recorded = 0
            entries.forEach { (ingId, qtyMilli) ->
                if (qtyMilli > 0L) {
                    posRepository.recordInitialStock(ingId, qtyMilli)
                    recorded++
                }
            }
            showGuidedSetup.value = false
            _events.value = if (recorded > 0) {
                PengaturanEvent.Message("Stok awal $recorded bahan disimpan")
            } else {
                PengaturanEvent.Message("Pengaturan awal stok selesai")
            }
        }
    }

    fun recomputeStockFromHistory() {
        viewModelScope.launch {
            isBusy.value = true
            try {
                val diffs = withContext(Dispatchers.IO) {
                    posRepository.recomputeStockFromMovements()
                }
                recomputeReport.value = diffs
            } finally {
                isBusy.value = false
            }
        }
    }

    fun dismissRecomputeReport() {
        recomputeReport.value = null
    }

    // --- Ingredients & Default Cup ---
    fun saveIngredient(
        existing: IngredientEntity?,
        name: String,
        unitLabel: String,
        unitCostX100: Long?,
        minStockMilli: Long?,
        initialStockMilli: Long?,
        packQtyMilli: Long? = existing?.packQtyMilli,
        priceUpdateOverride: String? = existing?.priceUpdateOverride
    ) {
        val cleanName = name.trim()
        val cleanUnit = unitLabel.trim().ifEmpty { "sachet" }
        if (cleanName.isEmpty()) return
        val now = System.currentTimeMillis()
        val costChanged = existing == null || existing.unitCostX100 != unitCostX100
        val resolvedCostUpdatedAt = when {
            unitCostX100 == null -> null
            costChanged -> now
            else -> existing.costUpdatedAt ?: now
        }
        val resolvedCostSource = when {
            unitCostX100 == null -> null
            costChanged -> com.example.data.local.entity.IngredientCostSource.MANUAL
            else -> existing.costSource ?: com.example.data.local.entity.IngredientCostSource.MANUAL
        }
        viewModelScope.launch {
            val savedId = posRepository.saveIngredient(
                IngredientEntity(
                    id = existing?.id ?: 0L,
                    name = cleanName,
                    unitLabel = cleanUnit,
                    unitCostX100 = unitCostX100,
                    minStockMilli = minStockMilli,
                    stockQtyMilli = existing?.stockQtyMilli ?: 0L,
                    archived = existing?.archived ?: false,
                    packQtyMilli = packQtyMilli,
                    costUpdatedAt = resolvedCostUpdatedAt,
                    costSource = resolvedCostSource,
                    priceUpdateOverride = priceUpdateOverride
                )
            )
            if (existing == null && initialStockMilli != null && initialStockMilli > 0L) {
                posRepository.recordInitialStock(savedId, initialStockMilli)
            }
        }
    }

    fun setPriceUpdateMode(mode: String) {
        viewModelScope.launch { settingsRepository.setPriceUpdateMode(mode) }
    }

    fun setPriceUpdateThresholdPct(pct: Int) {
        viewModelScope.launch { settingsRepository.setPriceUpdateThresholdPct(pct) }
    }

    fun setCostBasis(basis: String) {
        viewModelScope.launch { settingsRepository.setCostBasis(basis) }
    }

    fun deleteOrArchiveIngredient(ingredient: IngredientEntity) {
        viewModelScope.launch {
            val deleted = posRepository.deleteOrArchiveIngredient(ingredient.id)
            _events.value = if (deleted) {
                PengaturanEvent.Message("${ingredient.name} dihapus")
            } else {
                PengaturanEvent.Message("${ingredient.name} diarsipkan karena dipakai di resep/riwayat")
            }
        }
    }

    fun unarchiveIngredient(ingredientId: Long) {
        viewModelScope.launch {
            posRepository.unarchiveIngredient(ingredientId)
        }
    }

    fun upsertDefaultCupIngredient(ingredientId: Long, qtyMilli: Long) {
        viewModelScope.launch {
            posRepository.upsertDefaultCupIngredient(ingredientId, qtyMilli)
        }
    }

    fun removeDefaultCupIngredient(ingredientId: Long) {
        viewModelScope.launch {
            posRepository.removeDefaultCupIngredient(ingredientId)
        }
    }

    // --- Categories ---
    fun saveCategory(existing: CategoryEntity?, name: String, isVisible: Boolean) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            if (existing == null) {
                val nextOrder = (uiState.value.categories.maxOfOrNull { it.sortOrder } ?: -1) + 1
                posRepository.saveCategory(CategoryEntity(name = clean, sortOrder = nextOrder, isVisible = isVisible))
            } else {
                posRepository.updateCategory(existing.copy(name = clean, isVisible = isVisible))
            }
        }
    }

    fun toggleCategoryVisible(category: CategoryEntity) {
        viewModelScope.launch {
            posRepository.updateCategory(category.copy(isVisible = !category.isVisible))
        }
    }

    fun moveCategory(category: CategoryEntity, delta: Int) {
        val list = uiState.value.categories.toMutableList()
        val idx = list.indexOfFirst { it.id == category.id }
        val target = idx + delta
        if (idx < 0 || target !in list.indices) return
        val swapped = list.removeAt(idx)
        list.add(target, swapped)
        viewModelScope.launch { posRepository.updateCategoriesOrder(list) }
    }

    fun deleteCategory(category: CategoryEntity) {
        viewModelScope.launch {
            val deleted = posRepository.deleteCategoryIfEmpty(category.id)
            if (!deleted) {
                _events.value = PengaturanEvent.Message("Kategori masih memiliki menu. Sembunyikan atau pindahkan menu terlebih dahulu.")
            }
        }
    }

    // --- Menu Items ---
    fun saveMenuItem(input: MenuItemEditInput) {
        val clean = input.name.trim()
        if (clean.isEmpty() || input.price < 0L) return
        viewModelScope.launch {
            val existing = input.existing
            val sortOrder = existing?.sortOrder ?: ((uiState.value.menuItems.maxOfOrNull { it.item.sortOrder } ?: -1) + 1)
            val entity = MenuItemEntity(
                id = existing?.id ?: 0L,
                categoryId = input.categoryId,
                name = clean,
                price = input.price,
                sortOrder = sortOrder,
                isHidden = input.isHidden,
                hppMode = input.hppMode,
                hppManual = input.hppManual,
                otherCostPerCup = input.otherCostPerCup,
                useDefaultCupIngredients = input.useDefaultCupIngredients
            )
            posRepository.saveMenuItem(entity, input.variantGroupIds, input.recipeLines)
        }
    }

    fun toggleMenuItemHidden(item: MenuItemEntity) {
        viewModelScope.launch {
            posRepository.updateMenuItemHidden(item, !item.isHidden)
        }
    }

    fun moveMenuItem(item: MenuItemEntity, delta: Int) {
        val list = uiState.value.menuItems.map { it.item }.toMutableList()
        val idx = list.indexOfFirst { it.id == item.id }
        val target = idx + delta
        if (idx < 0 || target !in list.indices) return
        val swapped = list.removeAt(idx)
        list.add(target, swapped)
        viewModelScope.launch { posRepository.updateMenuItemsOrder(list) }
    }

    fun deleteMenuItem(item: MenuItemEntity) {
        viewModelScope.launch {
            posRepository.deleteMenuItem(item.id)
        }
    }

    // --- Variant Groups & Options ---
    fun saveVariantGroup(existing: VariantGroupEntity?, name: String, selectionType: String, isRequired: Boolean) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val sortOrder = existing?.sortOrder ?: ((uiState.value.variantGroups.maxOfOrNull { it.group.sortOrder } ?: -1) + 1)
            posRepository.saveVariantGroup(
                VariantGroupEntity(
                    id = existing?.id ?: 0L,
                    name = clean,
                    selectionType = selectionType,
                    isRequired = isRequired,
                    sortOrder = sortOrder
                )
            )
        }
    }

    fun deleteVariantGroup(groupId: Long) {
        viewModelScope.launch { posRepository.deleteVariantGroup(groupId) }
    }

    fun saveVariantOption(input: VariantOptionEditInput) {
        val clean = input.name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val optionsInGroup = uiState.value.variantGroups.firstOrNull { it.group.id == input.group.id }?.options.orEmpty()
            val shouldBeDefault = input.isDefault || (input.group.selectionType == SelectionType.SINGLE && optionsInGroup.isEmpty())
            val sortOrder = input.existing?.sortOrder ?: ((optionsInGroup.maxOfOrNull { it.sortOrder } ?: -1) + 1)
            posRepository.saveVariantOption(
                VariantOptionEntity(
                    id = input.existing?.id ?: 0L,
                    groupId = input.group.id,
                    name = clean,
                    priceDelta = input.priceDelta,
                    isDefault = shouldBeDefault,
                    sortOrder = sortOrder,
                    extraCost = input.extraCost
                ),
                isSingleSelect = input.group.selectionType == SelectionType.SINGLE,
                ingredientDeltas = input.ingredientDeltas
            )
        }
    }

    fun setDefaultOption(groupId: Long, optionId: Long) {
        viewModelScope.launch { posRepository.setSingleDefaultOption(groupId, optionId) }
    }

    fun deleteVariantOption(optionId: Long) {
        viewModelScope.launch { posRepository.deleteVariantOption(optionId) }
    }

    // --- QRIS Image Import (downscale max 1024px, private storage) ---
    fun importQrisImage(uri: Uri) {
        viewModelScope.launch {
            isBusy.value = true
            try {
                val savedPath = withContext(Dispatchers.IO) {
                    val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Tidak bisa membaca gambar")

                    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
                    val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
                    var sampleSize = 1
                    while (maxDim / sampleSize > 2048) {
                        sampleSize *= 2
                    }

                    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                        ?: throw IllegalStateException("Format gambar tidak didukung")

                    val w = decoded.width
                    val h = decoded.height
                    val scaled = if (maxOf(w, h) > 1024) {
                        val scale = 1024f / maxOf(w, h).toFloat()
                        val targetW = (w * scale).toInt().coerceAtLeast(1)
                        val targetH = (h * scale).toInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                            if (it != decoded) decoded.recycle()
                        }
                    } else {
                        decoded
                    }

                    val qrisDir = File(appContext.filesDir, "qris").apply { mkdirs() }
                    val outFile = File(qrisDir, "qris_static.jpg")
                    FileOutputStream(outFile).use { fos ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 90, fos)
                    }
                    scaled.recycle()
                    outFile.absolutePath
                }
                settingsRepository.setQrisImagePath(savedPath)
                _events.value = PengaturanEvent.Message("Gambar QRIS berhasil disimpan")
            } catch (e: Exception) {
                _events.value = PengaturanEvent.Message("Gagal impor QRIS: ${e.message ?: "kesalahan"}")
            } finally {
                isBusy.value = false
            }
        }
    }

    fun removeQrisImage() {
        viewModelScope.launch {
            uiState.value.settings.qrisImagePath?.let { File(it).delete() }
            settingsRepository.setQrisImagePath(null)
            _events.value = PengaturanEvent.Message("Gambar QRIS dihapus")
        }
    }

    fun setQrisMode(mode: String) {
        viewModelScope.launch {
            if (mode == com.example.data.local.QrisMode.DINAMIS) {
                val payload = uiState.value.settings.qrisPayload
                if (payload.isNullOrBlank() || !com.example.data.local.QrisPayloadProcessor.parse(payload).isValid) {
                    _events.value = PengaturanEvent.Message("Payload QRIS belum valid")
                    return@launch
                }
            }
            settingsRepository.setQrisMode(mode)
            val label = if (mode == com.example.data.local.QrisMode.DINAMIS) "Dinamis" else "Statis"
            _events.value = PengaturanEvent.Message("Mode QRIS diubah ke $label")
        }
    }

    fun saveQrisDynamicPayload(rawPayload: String, activateDinamis: Boolean) {
        viewModelScope.launch {
            val cleaned = rawPayload.trim()
            val parsed = com.example.data.local.QrisPayloadProcessor.parse(cleaned)
            if (!parsed.isValid) {
                _events.value = PengaturanEvent.Message(parsed.errorReason ?: "Payload QRIS tidak valid")
                return@launch
            }
            settingsRepository.setQrisPayload(cleaned)
            if (activateDinamis) {
                settingsRepository.setQrisMode(com.example.data.local.QrisMode.DINAMIS)
            }
            _events.value = PengaturanEvent.Message(
                if (activateDinamis) "Payload valid disimpan & mode Dinamis diaktifkan"
                else "Payload QRIS valid disimpan"
            )
        }
    }

    fun decodeQrisFromStoredImage() {
        val path = uiState.value.settings.qrisImagePath
        if (path.isNullOrBlank() || !File(path).exists()) {
            _events.value = PengaturanEvent.Message("Impor gambar QRIS statis terlebih dahulu")
            return
        }
        viewModelScope.launch {
            isBusy.value = true
            try {
                val decoded = withContext(Dispatchers.IO) {
                    com.example.util.QrisBitmapHelper.decodeQrFromFile(path).getOrThrow()
                }
                _events.value = PengaturanEvent.QrisPayloadDecoded(decoded)
            } catch (e: Exception) {
                _events.value = PengaturanEvent.Message("Gagal membaca QR dari gambar: ${e.message ?: "tidak terdeteksi"}")
            } finally {
                isBusy.value = false
            }
        }
    }

    fun setQrisSoundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setQrisSoundEnabled(enabled)
        }
    }

    // --- Local JSON Export / Import ---
    fun exportJsonToUri(uri: Uri) {
        viewModelScope.launch {
            isBusy.value = true
            try {
                val json = withContext(Dispatchers.IO) {
                    val snapshot = posRepository.exportSnapshot()
                    val settings = settingsRepository.getSnapshot()
                    backupSerializer.serialize(snapshot, settings)
                }
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(uri)?.use { os ->
                        os.write(json.toByteArray(Charsets.UTF_8))
                    } ?: throw IllegalStateException("Gagal menulis file")
                }
                _events.value = PengaturanEvent.Message("Data berhasil diekspor ke JSON")
            } catch (e: Exception) {
                _events.value = PengaturanEvent.Message("Gagal ekspor: ${e.message ?: "kesalahan"}")
            } finally {
                isBusy.value = false
            }
        }
    }

    fun shareJsonFile() {
        viewModelScope.launch {
            isBusy.value = true
            try {
                val (uri, fileName) = withContext(Dispatchers.IO) {
                    val snapshot = posRepository.exportSnapshot()
                    val settings = settingsRepository.getSnapshot()
                    val json = backupSerializer.serialize(snapshot, settings)
                    val exportDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
                    val name = "nescaffee_backup_${System.currentTimeMillis()}.json"
                    val outFile = File(exportDir, name)
                    outFile.writeText(json, Charsets.UTF_8)
                    val contentUri = FileProvider.getUriForFile(
                        appContext,
                        "${appContext.packageName}.fileprovider",
                        outFile
                    )
                    contentUri to name
                }
                _events.value = PengaturanEvent.ShareJsonUri(uri, fileName)
            } catch (e: Exception) {
                _events.value = PengaturanEvent.Message("Gagal membagikan JSON: ${e.message ?: "kesalahan"}")
            } finally {
                isBusy.value = false
            }
        }
    }

    fun stageJsonImportFromUri(uri: Uri) {
        viewModelScope.launch {
            isBusy.value = true
            try {
                val parsed = withContext(Dispatchers.IO) {
                    val json = appContext.contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        ?: throw IllegalStateException("File tidak bisa dibaca")
                    backupSerializer.parseAndValidate(json).getOrThrow()
                }
                pendingImportPayload.value = parsed
            } catch (e: Exception) {
                _events.value = PengaturanEvent.Message("File backup rusak atau tidak valid: ${e.message ?: ""}")
            } finally {
                isBusy.value = false
            }
        }
    }

    fun dismissImportConfirmation() {
        pendingImportPayload.value = null
    }

    fun confirmImportPayload() {
        val payload = pendingImportPayload.value ?: return
        viewModelScope.launch {
            isBusy.value = true
            try {
                withContext(Dispatchers.IO) {
                    val dbSnapshot = backupSerializer.toDatabaseSnapshot(payload)
                    posRepository.replaceAllData(dbSnapshot)
                    val qrisPath = backupSerializer.restoreQrisImageFile(payload.qrisImageBase64)
                    settingsRepository.setBoothName(payload.boothName)
                    settingsRepository.setCutoffHour(payload.cutoffHour)
                    settingsRepository.setQrisImagePath(qrisPath)
                    settingsRepository.setQrisMode(payload.qrisMode)
                    settingsRepository.setQrisPayload(payload.qrisPayload)
                    settingsRepository.setStockEnabled(payload.stockEnabled)
                    settingsRepository.setHppEnabled(payload.hppEnabled)
                    settingsRepository.setLowStockCupThreshold(payload.lowStockCupThreshold)
                    settingsRepository.setStockForecastWindowDays(payload.stockForecastWindowDays)
                    settingsRepository.setStockShoppingDays(payload.stockShoppingDays)
                    settingsRepository.setStockShoppingBufferPct(payload.stockShoppingBufferPct)
                    settingsRepository.setPriceUpdateMode(payload.priceUpdateMode)
                    settingsRepository.setPriceUpdateThresholdPct(payload.priceUpdateThresholdPct)
                    settingsRepository.setCostBasis(payload.costBasis)
                    settingsRepository.setAppearance(
                        com.example.ui.theme.AppearanceSettings(
                            style = com.example.ui.theme.AppStyle.fromKey(payload.appearanceStyle),
                            colorMode = com.example.ui.theme.ColorMode.fromKey(payload.appearanceColorMode),
                            scheduleStartMinute = payload.appearanceScheduleStart.coerceIn(0, 1439),
                            scheduleEndMinute = payload.appearanceScheduleEnd.coerceIn(0, 1439),
                            palette = com.example.ui.theme.PalettePreset.fromKey(payload.appearancePalette),
                            customHue = payload.appearanceCustomHue.coerceIn(0f, 360f),
                            customSaturation = payload.appearanceCustomSaturation.coerceIn(
                                com.example.ui.theme.AppearanceSettings.MIN_CUSTOM_SATURATION,
                                com.example.ui.theme.AppearanceSettings.MAX_CUSTOM_SATURATION
                            ),
                            dynamicColor = payload.appearanceDynamicColor,
                            glassOpacity = payload.appearanceGlassOpacity.coerceIn(
                                com.example.ui.theme.AppearanceSettings.MIN_GLASS_OPACITY,
                                com.example.ui.theme.AppearanceSettings.MAX_GLASS_OPACITY
                            ),
                            effects = com.example.ui.theme.EffectLevel.fromKey(payload.appearanceEffects),
                            contrast = com.example.ui.theme.ContrastMode.fromKey(payload.appearanceContrast),
                            motion = com.example.ui.theme.MotionMode.fromKey(payload.appearanceMotion),
                            hapticsEnabled = payload.appearanceHapticsEnabled
                        )
                    )
                    settingsRepository.setKasEnabled(payload.kasEnabled)
                    settingsRepository.setKasStartAtMillis(payload.kasStartAtMillis)
                    settingsRepository.setPayrollEnabled(payload.payrollEnabled)
                    settingsRepository.setPayrollRounding(payload.payrollRounding)
                    settingsRepository.setQrisSoundEnabled(payload.qrisSoundEnabled)
                    settingsRepository.setQrisSoundPrefix(payload.qrisSoundPrefix)
                    settingsRepository.setQrisSoundRepeatCount(payload.qrisSoundRepeatCount)
                    settingsRepository.setQrisSoundPackages(payload.qrisSoundPackages.toSet())
                    settingsRepository.setQrisPaymentKeywords(payload.qrisPaymentKeywords)
                    settingsRepository.setQrisIgnoreKeywords(payload.qrisIgnoreKeywords)
                    settingsRepository.setQrisBalanceMarkers(payload.qrisBalanceMarkers)
                    settingsRepository.setQrisAutoConfirmEnabled(payload.qrisAutoConfirmEnabled)
                    settingsRepository.setQrisActiveHours(
                        enabled = payload.qrisActiveHoursEnabled,
                        startMinute = payload.qrisActiveStartMinute,
                        endMinute = payload.qrisActiveEndMinute
                    )
                    settingsRepository.setQrisReliableModeEnabled(payload.qrisReliableModeEnabled)
                    settingsRepository.setQrisVoiceSource(payload.qrisVoiceSource)
                    settingsRepository.setQrisSystemVoiceName(payload.qrisSystemVoiceName)
                    settingsRepository.setQrisVoicePitch(payload.qrisVoicePitch)
                    settingsRepository.setQrisVoiceSpeed(payload.qrisVoiceSpeed)
                    settingsRepository.setQrisChimeEnabled(payload.qrisChimeEnabled)
                    settingsRepository.setQrisPrefixEnabled(payload.qrisPrefixEnabled)
                    settingsRepository.setQrisGapMs(payload.qrisGapMs)
                    settingsRepository.setQrisVoiceGain(payload.qrisVoiceGain)
                    settingsRepository.setQrisMinVolumeEnabled(payload.qrisMinVolumeEnabled)
                    settingsRepository.setPromoEnabled(payload.promoEnabled)
                    if (payload.remindersEncoded.isNotBlank()) {
                        val decoded = com.example.data.reminder.ReminderSettings.decode(payload.remindersEncoded)
                        settingsRepository.setReminderSettings(decoded)
                        val refreshed = settingsRepository.getSnapshot()
                        com.example.data.reminder.ReminderScheduler.rescheduleAll(appContext, refreshed)
                    }
                }
                pendingImportPayload.value = null
                _events.value = PengaturanEvent.Message("Data berhasil dipulihkan dari JSON")
            } catch (e: Exception) {
                _events.value = PengaturanEvent.Message("Gagal memulihkan data: ${e.message ?: "dibatalkan"}")
            } finally {
                isBusy.value = false
            }
        }
    }

    fun consumeEvent() {
        _events.value = null
    }

    private data class InventoryData(
        val ingredients: List<IngredientEntity>,
        val recipes: List<RecipeLineEntity>,
        val defaultCup: List<DefaultCupIngredientEntity>,
        val varIngs: List<VariantOptionIngredientEntity>
    )

    private data class ModalStates(
        val pendingImportPayload: BackupPayload?,
        val recomputeReport: List<StockRecomputeDiff>?,
        val kasConsistencyReport: List<KasConsistencyIssue>?,
        val showGuidedSetup: Boolean,
        val showGuidedKasSetup: Boolean,
        val isBusy: Boolean
    )

    class Factory(
        private val appContext: Context,
        private val posRepository: PosRepository,
        private val settingsRepository: SettingsRepository,
        private val backupSerializer: BackupSerializer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PengaturanViewModel(appContext, posRepository, settingsRepository, backupSerializer) as T
        }
    }
}

