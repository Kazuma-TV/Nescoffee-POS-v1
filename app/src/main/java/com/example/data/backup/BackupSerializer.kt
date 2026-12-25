package com.example.data.backup

import android.content.Context
import android.util.Base64
import com.example.data.local.AppSettings
import com.example.data.local.QrisMode
import com.example.data.local.QrisSoundDefaults
import com.example.data.local.dao.FullDatabaseSnapshot
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.DailyCloseEntity
import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.EmployeeEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.HppMode
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.KasAccount
import com.example.data.local.entity.KasEntryEditEntity
import com.example.data.local.entity.KasEntryEntity
import com.example.data.local.entity.MenuItemEntity
import com.example.data.local.entity.MenuItemVariantGroupCrossRef
import com.example.data.local.entity.OrderEditEntity
import com.example.data.local.entity.OrderEntity
import com.example.data.local.entity.OrderLineEntity
import com.example.data.local.entity.OrderLineVariantEntity
import com.example.data.local.entity.OrderPaymentEntity
import com.example.data.local.entity.PayrollAdjustmentEntity
import com.example.data.local.entity.PayrollPayoutEntity
import com.example.data.local.entity.PayrollPeriodType
import com.example.data.local.entity.PayrollRounding
import com.example.data.local.entity.PayrollStatus
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.VariantGroupEntity
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.local.entity.VariantOptionIngredientEntity
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.io.File

@JsonClass(generateAdapter = true)
data class BackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val createdAtMillis: Long,
    val boothName: String,
    val cutoffHour: Int,
    val qrisImageBase64: String? = null,
    val qrisMode: String = QrisMode.STATIS,
    val qrisPayload: String? = null,
    val stockEnabled: Boolean = false,
    val hppEnabled: Boolean = false,
    val lowStockCupThreshold: Int = 5,
    val stockForecastWindowDays: Int = 14,
    val stockShoppingDays: Int = 3,
    val stockShoppingBufferPct: Int = 10,
    val kasEnabled: Boolean = false,
    val kasStartAtMillis: Long? = null,
    val payrollEnabled: Boolean = false,
    val payrollRounding: String = PayrollRounding.TIDAK,
    val qrisSoundEnabled: Boolean = false,
    val qrisSoundPrefix: String = QrisSoundDefaults.DEFAULT_PREFIX,
    val qrisSoundRepeatCount: Int = 1,
    val qrisSoundPackages: List<String> = emptyList(),
    val qrisPaymentKeywords: List<String> = QrisSoundDefaults.PAYMENT_KEYWORDS,
    val qrisIgnoreKeywords: List<String> = QrisSoundDefaults.IGNORE_KEYWORDS,
    val qrisBalanceMarkers: List<String> = QrisSoundDefaults.BALANCE_MARKERS,
    val qrisAutoConfirmEnabled: Boolean = false,
    val qrisActiveHoursEnabled: Boolean = false,
    val qrisActiveStartMinute: Int = 6 * 60,
    val qrisActiveEndMinute: Int = 22 * 60,
    val qrisReliableModeEnabled: Boolean = false,
    val qrisVoiceSource: String = com.example.data.local.QrisVoiceSource.SYSTEM,
    val qrisSystemVoiceName: String? = null,
    val qrisVoicePitch: Float = 1.0f,
    val qrisVoiceSpeed: Float = 1.0f,
    val qrisChimeEnabled: Boolean = true,
    val qrisPrefixEnabled: Boolean = true,
    val qrisGapMs: Int = 60,
    val qrisVoiceGain: Float = 1.25f,
    val qrisMinVolumeEnabled: Boolean = false,
    val categories: List<BackupCategory>,
    val menuItems: List<BackupMenuItem>,
    val variantGroups: List<BackupVariantGroup>,
    val variantOptions: List<BackupVariantOption>,
    val menuItemVariantGroups: List<BackupMenuItemVariantGroup>,
    val orders: List<BackupOrder>,
    val orderLines: List<BackupOrderLine>,
    val orderLineVariants: List<BackupOrderLineVariant>,
    val expenses: List<BackupExpense>,
    val dailyCloses: List<BackupDailyClose>,
    val ingredients: List<BackupIngredient> = emptyList(),
    val recipeLines: List<BackupRecipeLine> = emptyList(),
    val defaultCupIngredients: List<BackupDefaultCupIngredient> = emptyList(),
    val variantOptionIngredients: List<BackupVariantOptionIngredient> = emptyList(),
    val stockMovements: List<BackupStockMovement> = emptyList(),
    val orderPayments: List<BackupOrderPayment> = emptyList(),
    val orderEdits: List<BackupOrderEdit> = emptyList(),
    val kasEntries: List<BackupKasEntry> = emptyList(),
    val kasEntryEdits: List<BackupKasEntryEdit> = emptyList(),
    val employees: List<BackupEmployee> = emptyList(),
    val payrollPayouts: List<BackupPayrollPayout> = emptyList(),
    val payrollAdjustments: List<BackupPayrollAdjustment> = emptyList(),
    val promoEnabled: Boolean = false,
    val promoGroups: List<BackupPromoGroup> = emptyList(),
    val promoGroupItems: List<BackupPromoGroupItem> = emptyList(),
    val promos: List<BackupPromo> = emptyList(),
    val orderPromos: List<BackupOrderPromo> = emptyList(),
    val dayOpens: List<BackupDayOpen> = emptyList(),
    val remindersEncoded: String = "",
    val priceUpdateMode: String = com.example.data.local.entity.PriceUpdateMode.TANYA,
    val priceUpdateThresholdPct: Int = 5,
    val costBasis: String = com.example.data.local.entity.CostBasis.TERAKHIR,
    val appearanceStyle: String = "KLASIK",
    val appearanceColorMode: String = "TERANG",
    val appearanceScheduleStart: Int = 18 * 60,
    val appearanceScheduleEnd: Int = 5 * 60 + 30,
    val appearancePalette: String = "TERAKOTA",
    val appearanceCustomHue: Float = 19f,
    val appearanceCustomSaturation: Float = 0.76f,
    val appearanceDynamicColor: Boolean = false,
    val appearanceGlassOpacity: Float = 0.75f,
    val appearanceEffects: String? = null,
    val appearanceContrast: String = "MATI",
    val appearanceMotion: String = "IKUTI_SISTEM",
    val appearanceHapticsEnabled: Boolean = true
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 9
    }
}

@JsonClass(generateAdapter = true)
data class BackupCategory(val id: Long, val name: String, val sortOrder: Int, val isVisible: Boolean)

@JsonClass(generateAdapter = true)
data class BackupMenuItem(
    val id: Long,
    val categoryId: Long,
    val name: String,
    val price: Long,
    val sortOrder: Int,
    val isHidden: Boolean,
    val hppMode: String = HppMode.NONE,
    val hppManual: Long? = null,
    val otherCostPerCup: Long = 0L,
    val useDefaultCupIngredients: Boolean = true
)

@JsonClass(generateAdapter = true)
data class BackupVariantGroup(
    val id: Long,
    val name: String,
    val selectionType: String,
    val isRequired: Boolean,
    val sortOrder: Int
)

@JsonClass(generateAdapter = true)
data class BackupVariantOption(
    val id: Long,
    val groupId: Long,
    val name: String,
    val priceDelta: Long,
    val isDefault: Boolean,
    val sortOrder: Int,
    val extraCost: Long = 0L
)

@JsonClass(generateAdapter = true)
data class BackupMenuItemVariantGroup(
    val menuItemId: Long,
    val variantGroupId: Long,
    val sortOrder: Int
)

@JsonClass(generateAdapter = true)
data class BackupOrder(
    val id: Long,
    val orderNumber: Int,
    val businessDayKey: String,
    val createdAtMillis: Long,
    val paymentMethod: String,
    val totalAmount: Long,
    val cashReceived: Long,
    val changeAmount: Long,
    val isCompleted: Boolean,
    val completedAtMillis: Long?,
    val isVoided: Boolean,
    val voidedAtMillis: Long?,
    val voidReason: String?,
    val editedAt: Long? = null,
    val editCount: Int = 0
)

@JsonClass(generateAdapter = true)
data class BackupOrderLine(
    val id: Long,
    val orderId: Long,
    val menuItemId: Long,
    val itemNameSnapshot: String,
    val unitPriceSnapshot: Long,
    val quantity: Int,
    val lineTotalSnapshot: Long,
    val unitCogs: Long? = null,
    val discountAmount: Long = 0L,
    val freeUnits: Int = 0,
    val promoId: Long? = null,
    val promoNameSnapshot: String? = null
)

@JsonClass(generateAdapter = true)
data class BackupOrderLineVariant(
    val id: Long,
    val orderLineId: Long,
    val variantGroupId: Long,
    val variantOptionId: Long,
    val groupNameSnapshot: String,
    val optionNameSnapshot: String,
    val priceDeltaSnapshot: Long
)

@JsonClass(generateAdapter = true)
data class BackupExpense(
    val id: Long,
    val businessDayKey: String,
    val createdAtMillis: Long,
    val amount: Long,
    val note: String,
    val paidFrom: String = KasAccount.CASH
)

@JsonClass(generateAdapter = true)
data class BackupDailyClose(
    val id: Long,
    val businessDayKey: String,
    val closedAtMillis: Long,
    val totalCups: Int,
    val totalOmzet: Long,
    val transactionCount: Int,
    val tunaiTotal: Long,
    val qrisTotal: Long,
    val expenseTotal: Long,
    val estimatedProfit: Long,
    val editedAfterClose: Boolean = false,
    val editedAfterCloseAt: Long? = null
)

@JsonClass(generateAdapter = true)
data class BackupIngredient(
    val id: Long,
    val name: String,
    val unitLabel: String,
    val unitCostX100: Long? = null,
    val minStockMilli: Long? = null,
    val stockQtyMilli: Long = 0L,
    val archived: Boolean = false,
    val packQtyMilli: Long? = null,
    val costUpdatedAt: Long? = null,
    val costSource: String? = null,
    val priceUpdateOverride: String? = null
)

@JsonClass(generateAdapter = true)
data class BackupRecipeLine(
    val menuItemId: Long,
    val ingredientId: Long,
    val qtyMilli: Long
)

@JsonClass(generateAdapter = true)
data class BackupDefaultCupIngredient(
    val ingredientId: Long,
    val qtyMilli: Long
)

@JsonClass(generateAdapter = true)
data class BackupVariantOptionIngredient(
    val variantOptionId: Long,
    val ingredientId: Long,
    val deltaQtyMilli: Long
)

@JsonClass(generateAdapter = true)
data class BackupStockMovement(
    val id: Long,
    val ingredientId: Long,
    val qtyMilli: Long,
    val type: String,
    val orderId: Long? = null,
    val orderLineId: Long? = null,
    val totalPrice: Long? = null,
    val note: String = "",
    val businessDate: String,
    val createdAtMillis: Long,
    val paidFrom: String? = null
)

@JsonClass(generateAdapter = true)
data class BackupOrderPayment(
    val id: Long,
    val orderId: Long,
    val method: String,
    val amount: Long,
    val type: String,
    val tendered: Long? = null,
    val createdAtMillis: Long
)

@JsonClass(generateAdapter = true)
data class BackupOrderEdit(
    val id: Long,
    val orderId: Long,
    val editedAtMillis: Long,
    val beforeJson: String,
    val afterJson: String,
    val totalBefore: Long,
    val totalAfter: Long,
    val note: String? = null
)

@JsonClass(generateAdapter = true)
data class BackupKasEntry(
    val id: Long,
    val account: String,
    val amount: Long,
    val type: String,
    val note: String = "",
    val orderId: Long? = null,
    val expenseId: Long? = null,
    val stockMovementId: Long? = null,
    val payrollPayoutId: Long? = null,
    val transferGroupId: String? = null,
    val deleted: Boolean = false,
    val createdAtMillis: Long,
    val businessDate: String,
    val editedAtMillis: Long? = null
)

@JsonClass(generateAdapter = true)
data class BackupKasEntryEdit(
    val id: Long,
    val entryId: Long,
    val editedAtMillis: Long,
    val beforeJson: String,
    val afterJson: String
)

@JsonClass(generateAdapter = true)
data class BackupEmployee(
    val id: Long,
    val name: String,
    val phone: String? = null,
    val defaultPercentBp: Long,
    val defaultPeriodType: String = PayrollPeriodType.MINGGUAN,
    val startDate: String? = null,
    val note: String? = null,
    val archived: Boolean = false,
    val createdAtMillis: Long
)

@JsonClass(generateAdapter = true)
data class BackupPromoGroup(
    val id: Long,
    val name: String,
    val createdAtMillis: Long = 0L
)

@JsonClass(generateAdapter = true)
data class BackupPromoGroupItem(
    val promoGroupId: Long,
    val menuItemId: Long
)

@JsonClass(generateAdapter = true)
data class BackupPromo(
    val id: Long,
    val name: String,
    val active: Boolean = true,
    val buyGroupId: Long,
    val buyQty: Int,
    val freeGroupId: Long,
    val freeQty: Int,
    val maxFreePerOrder: Int? = null,
    val priority: Int = 0,
    val startDate: String? = null,
    val endDate: String? = null,
    val daysOfWeek: String? = null,
    val startHour: Int? = null,
    val endHour: Int? = null,
    val createdAtMillis: Long = 0L
)

@JsonClass(generateAdapter = true)
data class BackupOrderPromo(
    val id: Long,
    val orderId: Long,
    val promoId: Long? = null,
    val promoNameSnapshot: String,
    val buyQtySnapshot: Int,
    val freeQtySnapshot: Int,
    val applications: Int,
    val freeUnits: Int,
    val discountAmount: Long,
    val createdAtMillis: Long
)

@JsonClass(generateAdapter = true)
data class BackupDayOpen(
    val businessDate: String,
    val openedAtMillis: Long,
    val expectedCash: Long,
    val countedCash: Long,
    val expectedQris: Long? = null,
    val countedQris: Long? = null,
    val diffCash: Long,
    val diffQris: Long? = null,
    val note: String? = null,
    val correctionKasEntryId: Long? = null
)

@JsonClass(generateAdapter = true)
data class BackupPayrollPayout(
    val id: Long,
    val employeeId: Long,
    val periodStart: String,
    val periodEnd: String,
    val periodType: String,
    val workedDatesJson: String? = null,
    val baseProfit: Long,
    val percentBp: Long,
    val computedAmount: Long,
    val adjustmentTotal: Long,
    val finalAmount: Long,
    val paidFrom: String? = null,
    val paidAtMillis: Long,
    val businessDate: String,
    val kasEntryId: Long? = null,
    val status: String = PayrollStatus.PAID,
    val note: String? = null,
    val cupsWithoutHpp: Int? = null,
    val createdAtMillis: Long,
    val voidedAtMillis: Long? = null
)

@JsonClass(generateAdapter = true)
data class BackupPayrollAdjustment(
    val id: Long,
    val payoutId: Long,
    val label: String,
    val amount: Long
)

object BackupCodec {

    private val moshi = Moshi.Builder().build()
    private val adapter = moshi.adapter(BackupPayload::class.java)

    fun serializeToJson(
        snapshot: FullDatabaseSnapshot,
        settings: AppSettings,
        qrisImageBase64: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val payload = BackupPayload(
            schemaVersion = BackupPayload.CURRENT_SCHEMA_VERSION,
            createdAtMillis = nowMillis,
            boothName = settings.boothName,
            cutoffHour = settings.cutoffHour,
            qrisImageBase64 = qrisImageBase64,
            qrisMode = settings.qrisMode,
            qrisPayload = settings.qrisPayload,
            stockEnabled = settings.stockEnabled,
            hppEnabled = settings.hppEnabled,
            lowStockCupThreshold = settings.lowStockCupThreshold,
            stockForecastWindowDays = settings.stockForecastWindowDays,
            stockShoppingDays = settings.stockShoppingDays,
            stockShoppingBufferPct = settings.stockShoppingBufferPct,
            kasEnabled = settings.kasEnabled,
            kasStartAtMillis = settings.kasStartAtMillis,
            payrollEnabled = settings.payrollEnabled,
            payrollRounding = settings.payrollRounding,
            qrisSoundEnabled = settings.qrisSoundEnabled,
            qrisSoundPrefix = settings.qrisSoundPrefix,
            qrisSoundRepeatCount = settings.qrisSoundRepeatCount,
            qrisSoundPackages = settings.qrisSoundPackages.sorted(),
            qrisPaymentKeywords = settings.qrisPaymentKeywords,
            qrisIgnoreKeywords = settings.qrisIgnoreKeywords,
            qrisBalanceMarkers = settings.qrisBalanceMarkers,
            qrisAutoConfirmEnabled = settings.qrisAutoConfirmEnabled,
            qrisActiveHoursEnabled = settings.qrisActiveHoursEnabled,
            qrisActiveStartMinute = settings.qrisActiveStartMinute,
            qrisActiveEndMinute = settings.qrisActiveEndMinute,
            qrisReliableModeEnabled = settings.qrisReliableModeEnabled,
            qrisVoiceSource = settings.qrisVoiceSource,
            qrisSystemVoiceName = settings.qrisSystemVoiceName,
            qrisVoicePitch = settings.qrisVoicePitch,
            qrisVoiceSpeed = settings.qrisVoiceSpeed,
            qrisChimeEnabled = settings.qrisChimeEnabled,
            qrisPrefixEnabled = settings.qrisPrefixEnabled,
            qrisGapMs = settings.qrisGapMs,
            qrisVoiceGain = settings.qrisVoiceGain,
            qrisMinVolumeEnabled = settings.qrisMinVolumeEnabled,
            promoEnabled = settings.promoEnabled,
            remindersEncoded = settings.reminders.encode(),
            priceUpdateMode = settings.priceUpdateMode,
            priceUpdateThresholdPct = settings.priceUpdateThresholdPct,
            costBasis = settings.costBasis,
            appearanceStyle = settings.appearance.style.key,
            appearanceColorMode = settings.appearance.colorMode.key,
            appearanceScheduleStart = settings.appearance.scheduleStartMinute,
            appearanceScheduleEnd = settings.appearance.scheduleEndMinute,
            appearancePalette = settings.appearance.palette.key,
            appearanceCustomHue = settings.appearance.customHue,
            appearanceCustomSaturation = settings.appearance.customSaturation,
            appearanceDynamicColor = settings.appearance.dynamicColor,
            appearanceGlassOpacity = settings.appearance.clampedGlassOpacity(),
            appearanceEffects = settings.appearance.effects?.key,
            appearanceContrast = settings.appearance.contrast.key,
            appearanceMotion = settings.appearance.motion.key,
            appearanceHapticsEnabled = settings.appearance.hapticsEnabled,
            categories = snapshot.categories.map {
                BackupCategory(it.id, it.name, it.sortOrder, it.isVisible)
            },
            menuItems = snapshot.menuItems.map {
                BackupMenuItem(
                    id = it.id,
                    categoryId = it.categoryId,
                    name = it.name,
                    price = it.price,
                    sortOrder = it.sortOrder,
                    isHidden = it.isHidden,
                    hppMode = it.hppMode,
                    hppManual = it.hppManual,
                    otherCostPerCup = it.otherCostPerCup,
                    useDefaultCupIngredients = it.useDefaultCupIngredients
                )
            },
            variantGroups = snapshot.variantGroups.map {
                BackupVariantGroup(it.id, it.name, it.selectionType, it.isRequired, it.sortOrder)
            },
            variantOptions = snapshot.variantOptions.map {
                BackupVariantOption(
                    id = it.id,
                    groupId = it.groupId,
                    name = it.name,
                    priceDelta = it.priceDelta,
                    isDefault = it.isDefault,
                    sortOrder = it.sortOrder,
                    extraCost = it.extraCost
                )
            },
            menuItemVariantGroups = snapshot.menuItemVariantGroups.map {
                BackupMenuItemVariantGroup(it.menuItemId, it.variantGroupId, it.sortOrder)
            },
            orders = snapshot.orders.map {
                BackupOrder(
                    id = it.id,
                    orderNumber = it.orderNumber,
                    businessDayKey = it.businessDayKey,
                    createdAtMillis = it.createdAtMillis,
                    paymentMethod = it.paymentMethod,
                    totalAmount = it.totalAmount,
                    cashReceived = it.cashReceived,
                    changeAmount = it.changeAmount,
                    isCompleted = it.isCompleted,
                    completedAtMillis = it.completedAtMillis,
                    isVoided = it.isVoided,
                    voidedAtMillis = it.voidedAtMillis,
                    voidReason = it.voidReason,
                    editedAt = it.editedAt,
                    editCount = it.editCount
                )
            },
            orderLines = snapshot.orderLines.map {
                BackupOrderLine(
                    id = it.id,
                    orderId = it.orderId,
                    menuItemId = it.menuItemId,
                    itemNameSnapshot = it.itemNameSnapshot,
                    unitPriceSnapshot = it.unitPriceSnapshot,
                    quantity = it.quantity,
                    lineTotalSnapshot = it.lineTotalSnapshot,
                    unitCogs = it.unitCogs,
                    discountAmount = it.discountAmount,
                    freeUnits = it.freeUnits,
                    promoId = it.promoId,
                    promoNameSnapshot = it.promoNameSnapshot
                )
            },
            orderLineVariants = snapshot.orderLineVariants.map {
                BackupOrderLineVariant(
                    id = it.id,
                    orderLineId = it.orderLineId,
                    variantGroupId = it.variantGroupId,
                    variantOptionId = it.variantOptionId,
                    groupNameSnapshot = it.groupNameSnapshot,
                    optionNameSnapshot = it.optionNameSnapshot,
                    priceDeltaSnapshot = it.priceDeltaSnapshot
                )
            },
            expenses = snapshot.expenses.map {
                BackupExpense(it.id, it.businessDayKey, it.createdAtMillis, it.amount, it.note, it.paidFrom)
            },
            dailyCloses = snapshot.dailyCloses.map {
                BackupDailyClose(
                    id = it.id,
                    businessDayKey = it.businessDayKey,
                    closedAtMillis = it.closedAtMillis,
                    totalCups = it.totalCups,
                    totalOmzet = it.totalOmzet,
                    transactionCount = it.transactionCount,
                    tunaiTotal = it.tunaiTotal,
                    qrisTotal = it.qrisTotal,
                    expenseTotal = it.expenseTotal,
                    estimatedProfit = it.estimatedProfit,
                    editedAfterClose = it.editedAfterClose,
                    editedAfterCloseAt = it.editedAfterCloseAt
                )
            },
            ingredients = snapshot.ingredients.map {
                BackupIngredient(
                    id = it.id,
                    name = it.name,
                    unitLabel = it.unitLabel,
                    unitCostX100 = it.unitCostX100,
                    minStockMilli = it.minStockMilli,
                    stockQtyMilli = it.stockQtyMilli,
                    archived = it.archived,
                    packQtyMilli = it.packQtyMilli,
                    costUpdatedAt = it.costUpdatedAt,
                    costSource = it.costSource,
                    priceUpdateOverride = it.priceUpdateOverride
                )
            },
            recipeLines = snapshot.recipeLines.map {
                BackupRecipeLine(it.menuItemId, it.ingredientId, it.qtyMilli)
            },
            defaultCupIngredients = snapshot.defaultCupIngredients.map {
                BackupDefaultCupIngredient(it.ingredientId, it.qtyMilli)
            },
            variantOptionIngredients = snapshot.variantOptionIngredients.map {
                BackupVariantOptionIngredient(it.variantOptionId, it.ingredientId, it.deltaQtyMilli)
            },
            stockMovements = snapshot.stockMovements.map {
                BackupStockMovement(
                    id = it.id,
                    ingredientId = it.ingredientId,
                    qtyMilli = it.qtyMilli,
                    type = it.type,
                    orderId = it.orderId,
                    orderLineId = it.orderLineId,
                    totalPrice = it.totalPrice,
                    note = it.note,
                    businessDate = it.businessDate,
                    createdAtMillis = it.createdAtMillis,
                    paidFrom = it.paidFrom
                )
            },
            orderPayments = snapshot.orderPayments.map {
                BackupOrderPayment(
                    id = it.id,
                    orderId = it.orderId,
                    method = it.method,
                    amount = it.amount,
                    type = it.type,
                    tendered = it.tendered,
                    createdAtMillis = it.createdAtMillis
                )
            },
            orderEdits = snapshot.orderEdits.map {
                BackupOrderEdit(
                    id = it.id,
                    orderId = it.orderId,
                    editedAtMillis = it.editedAtMillis,
                    beforeJson = it.beforeJson,
                    afterJson = it.afterJson,
                    totalBefore = it.totalBefore,
                    totalAfter = it.totalAfter,
                    note = it.note
                )
            },
            kasEntries = snapshot.kasEntries.map {
                BackupKasEntry(
                    id = it.id,
                    account = it.account,
                    amount = it.amount,
                    type = it.type,
                    note = it.note,
                    orderId = it.orderId,
                    expenseId = it.expenseId,
                    stockMovementId = it.stockMovementId,
                    payrollPayoutId = it.payrollPayoutId,
                    transferGroupId = it.transferGroupId,
                    deleted = it.deleted,
                    createdAtMillis = it.createdAtMillis,
                    businessDate = it.businessDate,
                    editedAtMillis = it.editedAtMillis
                )
            },
            kasEntryEdits = snapshot.kasEntryEdits.map {
                BackupKasEntryEdit(
                    id = it.id,
                    entryId = it.entryId,
                    editedAtMillis = it.editedAtMillis,
                    beforeJson = it.beforeJson,
                    afterJson = it.afterJson
                )
            },
            employees = snapshot.employees.map {
                BackupEmployee(
                    id = it.id,
                    name = it.name,
                    phone = it.phone,
                    defaultPercentBp = it.defaultPercentBp,
                    defaultPeriodType = it.defaultPeriodType,
                    startDate = it.startDate,
                    note = it.note,
                    archived = it.archived,
                    createdAtMillis = it.createdAtMillis
                )
            },
            payrollPayouts = snapshot.payrollPayouts.map {
                BackupPayrollPayout(
                    id = it.id,
                    employeeId = it.employeeId,
                    periodStart = it.periodStart,
                    periodEnd = it.periodEnd,
                    periodType = it.periodType,
                    workedDatesJson = it.workedDatesJson,
                    baseProfit = it.baseProfit,
                    percentBp = it.percentBp,
                    computedAmount = it.computedAmount,
                    adjustmentTotal = it.adjustmentTotal,
                    finalAmount = it.finalAmount,
                    paidFrom = it.paidFrom,
                    paidAtMillis = it.paidAtMillis,
                    businessDate = it.businessDate,
                    kasEntryId = it.kasEntryId,
                    status = it.status,
                    note = it.note,
                    cupsWithoutHpp = it.cupsWithoutHpp,
                    createdAtMillis = it.createdAtMillis,
                    voidedAtMillis = it.voidedAtMillis
                )
            },
            payrollAdjustments = snapshot.payrollAdjustments.map {
                BackupPayrollAdjustment(
                    id = it.id,
                    payoutId = it.payoutId,
                    label = it.label,
                    amount = it.amount
                )
            },
            promoGroups = snapshot.promoGroups.map {
                BackupPromoGroup(it.id, it.name, it.createdAtMillis)
            },
            promoGroupItems = snapshot.promoGroupItems.map {
                BackupPromoGroupItem(it.promoGroupId, it.menuItemId)
            },
            promos = snapshot.promos.map {
                BackupPromo(
                    id = it.id,
                    name = it.name,
                    active = it.active,
                    buyGroupId = it.buyGroupId,
                    buyQty = it.buyQty,
                    freeGroupId = it.freeGroupId,
                    freeQty = it.freeQty,
                    maxFreePerOrder = it.maxFreePerOrder,
                    priority = it.priority,
                    startDate = it.startDate,
                    endDate = it.endDate,
                    daysOfWeek = it.daysOfWeek,
                    startHour = it.startHour,
                    endHour = it.endHour,
                    createdAtMillis = it.createdAtMillis
                )
            },
            orderPromos = snapshot.orderPromos.map {
                BackupOrderPromo(
                    id = it.id,
                    orderId = it.orderId,
                    promoId = it.promoId,
                    promoNameSnapshot = it.promoNameSnapshot,
                    buyQtySnapshot = it.buyQtySnapshot,
                    freeQtySnapshot = it.freeQtySnapshot,
                    applications = it.applications,
                    freeUnits = it.freeUnits,
                    discountAmount = it.discountAmount,
                    createdAtMillis = it.createdAtMillis
                )
            },
            dayOpens = snapshot.dayOpens.map {
                BackupDayOpen(
                    businessDate = it.businessDate,
                    openedAtMillis = it.openedAtMillis,
                    expectedCash = it.expectedCash,
                    countedCash = it.countedCash,
                    expectedQris = it.expectedQris,
                    countedQris = it.countedQris,
                    diffCash = it.diffCash,
                    diffQris = it.diffQris,
                    note = it.note,
                    correctionKasEntryId = it.correctionKasEntryId
                )
            }
        )
        return adapter.toJson(payload)
    }

    fun parseAndValidate(json: String, validateBase64: Boolean = true): Result<BackupPayload> {
        return runCatching {
            val payload = adapter.fromJson(json)
                ?: throw IllegalArgumentException("File backup rusak atau kosong")
            if (payload.schemaVersion < 1 || payload.schemaVersion > BackupPayload.CURRENT_SCHEMA_VERSION) {
                throw IllegalArgumentException("Versi backup (${payload.schemaVersion}) tidak didukung")
            }
            if (payload.cutoffHour !in 0..23) {
                throw IllegalArgumentException("Data jam pergantian hari tidak valid")
            }
            val categoryIds = payload.categories.map { it.id }.toSet()
            if (payload.menuItems.any { it.categoryId !in categoryIds }) {
                throw IllegalArgumentException("Referensi kategori menu tidak valid")
            }
            val groupIds = payload.variantGroups.map { it.id }.toSet()
            if (payload.variantOptions.any { it.groupId !in groupIds }) {
                throw IllegalArgumentException("Referensi grup varian tidak valid")
            }
            val orderIds = payload.orders.map { it.id }.toSet()
            if (payload.orderLines.any { it.orderId !in orderIds }) {
                throw IllegalArgumentException("Referensi pesanan tidak valid")
            }
            val lineIds = payload.orderLines.map { it.id }.toSet()
            if (payload.orderLineVariants.any { it.orderLineId !in lineIds }) {
                throw IllegalArgumentException("Referensi varian pesanan tidak valid")
            }
            val menuIds = payload.menuItems.map { it.id }.toSet()
            val optionIds = payload.variantOptions.map { it.id }.toSet()
            val ingredientIds = payload.ingredients.map { it.id }.toSet()
            if (payload.recipeLines.any { it.menuItemId !in menuIds || it.ingredientId !in ingredientIds }) {
                throw IllegalArgumentException("Referensi resep bahan tidak valid")
            }
            if (payload.defaultCupIngredients.any { it.ingredientId !in ingredientIds }) {
                throw IllegalArgumentException("Referensi bahan cup default tidak valid")
            }
            if (payload.variantOptionIngredients.any { it.variantOptionId !in optionIds || it.ingredientId !in ingredientIds }) {
                throw IllegalArgumentException("Referensi bahan varian tidak valid")
            }
            if (payload.stockMovements.any { it.ingredientId !in ingredientIds }) {
                throw IllegalArgumentException("Referensi riwayat stok bahan tidak valid")
            }
            if (payload.orderPayments.any { it.orderId !in orderIds }) {
                throw IllegalArgumentException("Referensi pembayaran pesanan tidak valid")
            }
            if (payload.orderEdits.any { it.orderId !in orderIds }) {
                throw IllegalArgumentException("Referensi riwayat edit pesanan tidak valid")
            }
            val kasEntryIds = payload.kasEntries.map { it.id }.toSet()
            if (payload.kasEntryEdits.any { it.entryId !in kasEntryIds }) {
                throw IllegalArgumentException("Referensi riwayat edit kas tidak valid")
            }
            val employeeIds = payload.employees.map { it.id }.toSet()
            if (payload.payrollPayouts.any { it.employeeId !in employeeIds }) {
                throw IllegalArgumentException("Referensi karyawan pada gaji tidak valid")
            }
            val payoutIds = payload.payrollPayouts.map { it.id }.toSet()
            if (payload.payrollAdjustments.any { it.payoutId !in payoutIds }) {
                throw IllegalArgumentException("Referensi penyesuaian gaji tidak valid")
            }
            if (validateBase64 && !payload.qrisImageBase64.isNullOrBlank()) {
                Base64.decode(payload.qrisImageBase64, Base64.DEFAULT)
            }
            payload
        }
    }

    fun toDatabaseSnapshot(payload: BackupPayload): FullDatabaseSnapshot {
        return FullDatabaseSnapshot(
            categories = payload.categories.map { CategoryEntity(it.id, it.name, it.sortOrder, it.isVisible) },
            menuItems = payload.menuItems.map {
                MenuItemEntity(
                    id = it.id,
                    categoryId = it.categoryId,
                    name = it.name,
                    price = it.price,
                    sortOrder = it.sortOrder,
                    isHidden = it.isHidden,
                    hppMode = it.hppMode,
                    hppManual = it.hppManual,
                    otherCostPerCup = it.otherCostPerCup,
                    useDefaultCupIngredients = it.useDefaultCupIngredients
                )
            },
            variantGroups = payload.variantGroups.map { VariantGroupEntity(it.id, it.name, it.selectionType, it.isRequired, it.sortOrder) },
            variantOptions = payload.variantOptions.map {
                VariantOptionEntity(
                    id = it.id,
                    groupId = it.groupId,
                    name = it.name,
                    priceDelta = it.priceDelta,
                    isDefault = it.isDefault,
                    sortOrder = it.sortOrder,
                    extraCost = it.extraCost
                )
            },
            menuItemVariantGroups = payload.menuItemVariantGroups.map { MenuItemVariantGroupCrossRef(it.menuItemId, it.variantGroupId, it.sortOrder) },
            orders = payload.orders.map {
                OrderEntity(
                    id = it.id,
                    orderNumber = it.orderNumber,
                    businessDayKey = it.businessDayKey,
                    createdAtMillis = it.createdAtMillis,
                    paymentMethod = it.paymentMethod,
                    totalAmount = it.totalAmount,
                    cashReceived = it.cashReceived,
                    changeAmount = it.changeAmount,
                    isCompleted = it.isCompleted,
                    completedAtMillis = it.completedAtMillis,
                    isVoided = it.isVoided,
                    voidedAtMillis = it.voidedAtMillis,
                    voidReason = it.voidReason,
                    editedAt = it.editedAt,
                    editCount = it.editCount
                )
            },
            orderLines = payload.orderLines.map {
                OrderLineEntity(
                    id = it.id,
                    orderId = it.orderId,
                    menuItemId = it.menuItemId,
                    itemNameSnapshot = it.itemNameSnapshot,
                    unitPriceSnapshot = it.unitPriceSnapshot,
                    quantity = it.quantity,
                    lineTotalSnapshot = it.lineTotalSnapshot,
                    unitCogs = it.unitCogs,
                    discountAmount = it.discountAmount,
                    freeUnits = it.freeUnits,
                    promoId = it.promoId,
                    promoNameSnapshot = it.promoNameSnapshot
                )
            },
            orderLineVariants = payload.orderLineVariants.map {
                OrderLineVariantEntity(
                    id = it.id,
                    orderLineId = it.orderLineId,
                    variantGroupId = it.variantGroupId,
                    variantOptionId = it.variantOptionId,
                    groupNameSnapshot = it.groupNameSnapshot,
                    optionNameSnapshot = it.optionNameSnapshot,
                    priceDeltaSnapshot = it.priceDeltaSnapshot
                )
            },
            expenses = payload.expenses.map {
                ExpenseEntity(it.id, it.businessDayKey, it.createdAtMillis, it.amount, it.note, it.paidFrom)
            },
            dailyCloses = payload.dailyCloses.map {
                DailyCloseEntity(
                    id = it.id,
                    businessDayKey = it.businessDayKey,
                    closedAtMillis = it.closedAtMillis,
                    totalCups = it.totalCups,
                    totalOmzet = it.totalOmzet,
                    transactionCount = it.transactionCount,
                    tunaiTotal = it.tunaiTotal,
                    qrisTotal = it.qrisTotal,
                    expenseTotal = it.expenseTotal,
                    estimatedProfit = it.estimatedProfit,
                    editedAfterClose = it.editedAfterClose,
                    editedAfterCloseAt = it.editedAfterCloseAt
                )
            },
            ingredients = payload.ingredients.map {
                IngredientEntity(
                    id = it.id,
                    name = it.name,
                    unitLabel = it.unitLabel,
                    unitCostX100 = it.unitCostX100,
                    minStockMilli = it.minStockMilli,
                    stockQtyMilli = it.stockQtyMilli,
                    archived = it.archived,
                    packQtyMilli = it.packQtyMilli,
                    costUpdatedAt = it.costUpdatedAt,
                    costSource = it.costSource,
                    priceUpdateOverride = it.priceUpdateOverride
                )
            },
            recipeLines = payload.recipeLines.map {
                RecipeLineEntity(it.menuItemId, it.ingredientId, it.qtyMilli)
            },
            defaultCupIngredients = payload.defaultCupIngredients.map {
                DefaultCupIngredientEntity(it.ingredientId, it.qtyMilli)
            },
            variantOptionIngredients = payload.variantOptionIngredients.map {
                VariantOptionIngredientEntity(it.variantOptionId, it.ingredientId, it.deltaQtyMilli)
            },
            stockMovements = payload.stockMovements.map {
                StockMovementEntity(
                    id = it.id,
                    ingredientId = it.ingredientId,
                    qtyMilli = it.qtyMilli,
                    type = it.type,
                    orderId = it.orderId,
                    orderLineId = it.orderLineId,
                    totalPrice = it.totalPrice,
                    note = it.note,
                    businessDate = it.businessDate,
                    createdAtMillis = it.createdAtMillis,
                    paidFrom = it.paidFrom
                )
            },
            orderPayments = payload.orderPayments.map {
                OrderPaymentEntity(
                    id = it.id,
                    orderId = it.orderId,
                    method = it.method,
                    amount = it.amount,
                    type = it.type,
                    tendered = it.tendered,
                    createdAtMillis = it.createdAtMillis
                )
            },
            orderEdits = payload.orderEdits.map {
                OrderEditEntity(
                    id = it.id,
                    orderId = it.orderId,
                    editedAtMillis = it.editedAtMillis,
                    beforeJson = it.beforeJson,
                    afterJson = it.afterJson,
                    totalBefore = it.totalBefore,
                    totalAfter = it.totalAfter,
                    note = it.note
                )
            },
            kasEntries = payload.kasEntries.map {
                KasEntryEntity(
                    id = it.id,
                    account = it.account,
                    amount = it.amount,
                    type = it.type,
                    note = it.note,
                    orderId = it.orderId,
                    expenseId = it.expenseId,
                    stockMovementId = it.stockMovementId,
                    payrollPayoutId = it.payrollPayoutId,
                    transferGroupId = it.transferGroupId,
                    deleted = it.deleted,
                    createdAtMillis = it.createdAtMillis,
                    businessDate = it.businessDate,
                    editedAtMillis = it.editedAtMillis
                )
            },
            kasEntryEdits = payload.kasEntryEdits.map {
                KasEntryEditEntity(
                    id = it.id,
                    entryId = it.entryId,
                    editedAtMillis = it.editedAtMillis,
                    beforeJson = it.beforeJson,
                    afterJson = it.afterJson
                )
            },
            employees = payload.employees.map {
                EmployeeEntity(
                    id = it.id,
                    name = it.name,
                    phone = it.phone,
                    defaultPercentBp = it.defaultPercentBp,
                    defaultPeriodType = it.defaultPeriodType,
                    startDate = it.startDate,
                    note = it.note,
                    archived = it.archived,
                    createdAtMillis = it.createdAtMillis
                )
            },
            payrollPayouts = payload.payrollPayouts.map {
                PayrollPayoutEntity(
                    id = it.id,
                    employeeId = it.employeeId,
                    periodStart = it.periodStart,
                    periodEnd = it.periodEnd,
                    periodType = it.periodType,
                    workedDatesJson = it.workedDatesJson,
                    baseProfit = it.baseProfit,
                    percentBp = it.percentBp,
                    computedAmount = it.computedAmount,
                    adjustmentTotal = it.adjustmentTotal,
                    finalAmount = it.finalAmount,
                    paidFrom = it.paidFrom,
                    paidAtMillis = it.paidAtMillis,
                    businessDate = it.businessDate,
                    kasEntryId = it.kasEntryId,
                    status = it.status,
                    note = it.note,
                    cupsWithoutHpp = it.cupsWithoutHpp,
                    createdAtMillis = it.createdAtMillis,
                    voidedAtMillis = it.voidedAtMillis
                )
            },
            payrollAdjustments = payload.payrollAdjustments.map {
                PayrollAdjustmentEntity(
                    id = it.id,
                    payoutId = it.payoutId,
                    label = it.label,
                    amount = it.amount
                )
            },
            promoGroups = payload.promoGroups.map {
                com.example.data.local.entity.PromoGroupEntity(it.id, it.name, it.createdAtMillis)
            },
            promoGroupItems = payload.promoGroupItems.map {
                com.example.data.local.entity.PromoGroupItemEntity(it.promoGroupId, it.menuItemId)
            },
            promos = payload.promos.map {
                com.example.data.local.entity.PromoEntity(
                    id = it.id,
                    name = it.name,
                    active = it.active,
                    buyGroupId = it.buyGroupId,
                    buyQty = it.buyQty,
                    freeGroupId = it.freeGroupId,
                    freeQty = it.freeQty,
                    maxFreePerOrder = it.maxFreePerOrder,
                    priority = it.priority,
                    startDate = it.startDate,
                    endDate = it.endDate,
                    daysOfWeek = it.daysOfWeek,
                    startHour = it.startHour,
                    endHour = it.endHour,
                    createdAtMillis = it.createdAtMillis
                )
            },
            orderPromos = payload.orderPromos.map {
                com.example.data.local.entity.OrderPromoEntity(
                    id = it.id,
                    orderId = it.orderId,
                    promoId = it.promoId,
                    promoNameSnapshot = it.promoNameSnapshot,
                    buyQtySnapshot = it.buyQtySnapshot,
                    freeQtySnapshot = it.freeQtySnapshot,
                    applications = it.applications,
                    freeUnits = it.freeUnits,
                    discountAmount = it.discountAmount,
                    createdAtMillis = it.createdAtMillis
                )
            },
            dayOpens = payload.dayOpens.map {
                com.example.data.local.entity.DayOpenEntity(
                    businessDate = it.businessDate,
                    openedAtMillis = it.openedAtMillis,
                    expectedCash = it.expectedCash,
                    countedCash = it.countedCash,
                    expectedQris = it.expectedQris,
                    countedQris = it.countedQris,
                    diffCash = it.diffCash,
                    diffQris = it.diffQris,
                    note = it.note,
                    correctionKasEntryId = it.correctionKasEntryId
                )
            }
        )
    }
}

class BackupSerializer(private val context: Context) {

    fun serialize(
        snapshot: FullDatabaseSnapshot,
        settings: AppSettings,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val qrisBase64 = settings.qrisImagePath
            ?.let { File(it) }
            ?.takeIf { it.exists() && it.isFile }
            ?.let { file ->
                Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            }
        return BackupCodec.serializeToJson(snapshot, settings, qrisBase64, nowMillis)
    }

    fun parseAndValidate(json: String): Result<BackupPayload> =
        BackupCodec.parseAndValidate(json, validateBase64 = true)

    fun toDatabaseSnapshot(payload: BackupPayload): FullDatabaseSnapshot =
        BackupCodec.toDatabaseSnapshot(payload)

    fun restoreQrisImageFile(qrisImageBase64: String?): String? {
        val dir = File(context.filesDir, "qris")
        val target = File(dir, "qris_static.jpg")
        if (qrisImageBase64.isNullOrBlank()) {
            if (target.exists()) target.delete()
            return null
        }
        dir.mkdirs()
        val bytes = Base64.decode(qrisImageBase64, Base64.DEFAULT)
        target.writeBytes(bytes)
        return target.absolutePath
    }
}
