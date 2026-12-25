package com.example.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation

object SelectionType {
    const val SINGLE = "SINGLE"
    const val MULTI = "MULTI"
}

object PaymentMethod {
    const val TUNAI = "TUNAI"
    const val QRIS = "QRIS"
}

object HppMode {
    const val NONE = "NONE"
    const val MANUAL = "MANUAL"
    const val FROM_INGREDIENTS = "FROM_INGREDIENTS"
}

object MovementType {
    const val STOK_AWAL = "STOK_AWAL"
    const val BELI = "BELI"
    const val JUAL = "JUAL"
    const val EDIT = "EDIT"
    const val VOID = "VOID"
    const val KOREKSI = "KOREKSI"
    const val TERBUANG = "TERBUANG"
}

object OrderPaymentType {
    const val BAYAR = "BAYAR"
    const val TAMBAHAN = "TAMBAHAN"
    const val REFUND = "REFUND"
    const val UBAH_METODE = "UBAH_METODE"
}

object KasAccount {
    const val CASH = "CASH"
    const val QRIS = "QRIS"

    fun fromPaymentMethod(paymentMethod: String): String =
        if (paymentMethod.equals(PaymentMethod.QRIS, ignoreCase = true)) QRIS else CASH

    fun toPaymentMethod(account: String): String =
        if (account.equals(QRIS, ignoreCase = true)) PaymentMethod.QRIS else PaymentMethod.TUNAI

    fun displayLabel(account: String): String =
        if (account.equals(QRIS, ignoreCase = true)) "QRIS" else "Tunai"

    fun balanceLabel(account: String): String =
        if (account.equals(QRIS, ignoreCase = true)) "Saldo QRIS" else "Kas tunai"
}

object KasEntryType {
    const val SALDO_AWAL = "SALDO_AWAL"
    const val PENJUALAN = "PENJUALAN"
    const val REFUND = "REFUND"
    const val VOID = "VOID"
    const val PENGELUARAN = "PENGELUARAN"
    const val BELANJA_BAHAN = "BELANJA_BAHAN"
    const val TAMBAH = "TAMBAH"
    const val AMBIL = "AMBIL"
    const val TRANSFER_MASUK = "TRANSFER_MASUK"
    const val TRANSFER_KELUAR = "TRANSFER_KELUAR"
    const val BIAYA = "BIAYA"
    const val KOREKSI = "KOREKSI"
    const val GAJI = "GAJI"

    val SYSTEM_TYPES: Set<String> = setOf(
        PENJUALAN, REFUND, VOID, PENGELUARAN, BELANJA_BAHAN, GAJI
    )

    val MANUAL_TYPES: Set<String> = setOf(
        SALDO_AWAL, TAMBAH, AMBIL, TRANSFER_MASUK, TRANSFER_KELUAR, BIAYA, KOREKSI
    )

    fun isSystem(type: String): Boolean = type in SYSTEM_TYPES
    fun isTransfer(type: String): Boolean = type == TRANSFER_MASUK || type == TRANSFER_KELUAR

    fun displayLabel(type: String): String = when (type) {
        SALDO_AWAL -> "Saldo awal"
        PENJUALAN -> "Penjualan"
        REFUND -> "Refund"
        VOID -> "Void"
        PENGELUARAN -> "Pengeluaran"
        BELANJA_BAHAN -> "Belanja bahan"
        TAMBAH -> "Tambah saldo"
        AMBIL -> "Ambil saldo"
        TRANSFER_MASUK -> "Transfer masuk"
        TRANSFER_KELUAR -> "Transfer keluar"
        BIAYA -> "Biaya admin"
        KOREKSI -> "Koreksi saldo"
        GAJI -> "Gaji"
        else -> type
    }
}

object PayrollPeriodType {
    const val HARIAN = "HARIAN"
    const val MINGGUAN = "MINGGUAN"
    const val BULANAN = "BULANAN"
    const val KUSTOM = "KUSTOM"

    val ALL: List<String> = listOf(HARIAN, MINGGUAN, BULANAN, KUSTOM)

    fun displayLabel(type: String): String = when (type) {
        HARIAN -> "Harian"
        MINGGUAN -> "Mingguan"
        BULANAN -> "Bulanan"
        KUSTOM -> "Kustom"
        else -> type
    }
}

object PayrollStatus {
    const val PAID = "PAID"
    const val VOID = "VOID"

    fun displayLabel(status: String): String = when (status) {
        PAID -> "Dibayar"
        VOID -> "Dibatalkan"
        else -> status
    }
}

object PayrollRounding {
    const val TIDAK = "TIDAK"
    const val R100 = "100"
    const val R500 = "500"
    const val R1000 = "1000"

    val ALL: List<String> = listOf(TIDAK, R100, R500, R1000)

    fun stepRupiah(rounding: String): Long = when (rounding) {
        R100 -> 100L
        R500 -> 500L
        R1000 -> 1000L
        else -> 0L
    }

    fun displayLabel(rounding: String): String = when (rounding) {
        R100 -> "Rp 100"
        R500 -> "Rp 500"
        R1000 -> "Rp 1.000"
        else -> "Tidak dibulatkan"
    }
}

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int = 0,
    val isVisible: Boolean = true
)

@Entity(
    tableName = "menu_items",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("categoryId")]
)
data class MenuItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryId: Long,
    val name: String,
    val price: Long,
    val sortOrder: Int = 0,
    val isHidden: Boolean = false,
    @ColumnInfo(defaultValue = "NONE") val hppMode: String = HppMode.NONE,
    val hppManual: Long? = null,
    @ColumnInfo(defaultValue = "0") val otherCostPerCup: Long = 0L,
    @ColumnInfo(defaultValue = "1") val useDefaultCupIngredients: Boolean = true
)

@Entity(tableName = "variant_groups")
data class VariantGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val selectionType: String = SelectionType.SINGLE,
    val isRequired: Boolean = true,
    val sortOrder: Int = 0
)

@Entity(
    tableName = "variant_options",
    foreignKeys = [
        ForeignKey(
            entity = VariantGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("groupId")]
)
data class VariantOptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val groupId: Long,
    val name: String,
    val priceDelta: Long = 0,
    val isDefault: Boolean = false,
    val sortOrder: Int = 0,
    @ColumnInfo(defaultValue = "0") val extraCost: Long = 0L
)

@Entity(
    tableName = "menu_item_variant_groups",
    primaryKeys = ["menuItemId", "variantGroupId"],
    foreignKeys = [
        ForeignKey(
            entity = MenuItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["menuItemId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = VariantGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["variantGroupId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("variantGroupId")]
)
data class MenuItemVariantGroupCrossRef(
    val menuItemId: Long,
    val variantGroupId: Long,
    val sortOrder: Int = 0
)

@Entity(
    tableName = "orders",
    indices = [
        Index(value = ["createdAtMillis"]),
        Index(value = ["businessDayKey"])
    ]
)
data class OrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderNumber: Int,
    val businessDayKey: String,
    val createdAtMillis: Long,
    val paymentMethod: String,
    val totalAmount: Long,
    val cashReceived: Long,
    val changeAmount: Long,
    val isCompleted: Boolean = false,
    val completedAtMillis: Long? = null,
    val isVoided: Boolean = false,
    val voidedAtMillis: Long? = null,
    val voidReason: String? = null,
    val editedAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val editCount: Int = 0
)

@Entity(
    tableName = "order_lines",
    foreignKeys = [
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["id"],
            childColumns = ["orderId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("orderId"), Index("menuItemId")]
)
data class OrderLineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderId: Long,
    val menuItemId: Long,
    val itemNameSnapshot: String,
    val unitPriceSnapshot: Long,
    val quantity: Int,
    val lineTotalSnapshot: Long,
    val unitCogs: Long? = null,
    @ColumnInfo(defaultValue = "0") val discountAmount: Long = 0L,
    @ColumnInfo(defaultValue = "0") val freeUnits: Int = 0,
    val promoId: Long? = null,
    val promoNameSnapshot: String? = null
)

@Entity(
    tableName = "order_line_variants",
    foreignKeys = [
        ForeignKey(
            entity = OrderLineEntity::class,
            parentColumns = ["id"],
            childColumns = ["orderLineId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("orderLineId")]
)
data class OrderLineVariantEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderLineId: Long,
    val variantGroupId: Long,
    val variantOptionId: Long,
    val groupNameSnapshot: String,
    val optionNameSnapshot: String,
    val priceDeltaSnapshot: Long
)

@Entity(
    tableName = "expenses",
    indices = [Index("createdAtMillis"), Index("businessDayKey")]
)
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val businessDayKey: String,
    val createdAtMillis: Long,
    val amount: Long,
    val note: String,
    @ColumnInfo(defaultValue = "CASH") val paidFrom: String = KasAccount.CASH
)

@Entity(
    tableName = "daily_closes",
    indices = [Index(value = ["businessDayKey"], unique = true)]
)
data class DailyCloseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val businessDayKey: String,
    val closedAtMillis: Long,
    val totalCups: Int,
    val totalOmzet: Long,
    val transactionCount: Int,
    val tunaiTotal: Long,
    val qrisTotal: Long,
    val expenseTotal: Long,
    val estimatedProfit: Long,
    @ColumnInfo(defaultValue = "0") val editedAfterClose: Boolean = false,
    val editedAfterCloseAt: Long? = null
)

@Entity(
    tableName = "cart_lines",
    indices = [Index("menuItemId")]
)
data class CartLineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val menuItemId: Long,
    val itemName: String,
    val basePrice: Long,
    val quantity: Int,
    val variantSignature: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "cart_line_variants",
    foreignKeys = [
        ForeignKey(
            entity = CartLineEntity::class,
            parentColumns = ["id"],
            childColumns = ["cartLineId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("cartLineId")]
)
data class CartLineVariantEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cartLineId: Long,
    val variantGroupId: Long,
    val variantOptionId: Long,
    val groupName: String,
    val optionName: String,
    val priceDelta: Long
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val businessDate: String,
    val dirty: Boolean = true,
    val lastAckedAt: Long? = null
)

object IngredientCostSource {
    const val MANUAL = "MANUAL"
    const val PEMBELIAN = "PEMBELIAN"
    val ALL = setOf(MANUAL, PEMBELIAN)

    fun label(source: String?): String = when (source) {
        MANUAL -> "Manual"
        PEMBELIAN -> "Pembelian"
        else -> "Belum tercatat"
    }
}

object PriceUpdateMode {
    const val TANYA = "TANYA"
    const val OTOMATIS = "OTOMATIS"
    const val MATI = "MATI"
    val ALL = listOf(TANYA, OTOMATIS, MATI)

    fun label(mode: String?): String = when (mode) {
        TANYA -> "Tanya"
        OTOMATIS -> "Otomatis"
        MATI -> "Mati"
        else -> "Ikuti global"
    }
}

object CostBasis {
    const val TERAKHIR = "TERAKHIR"
    const val RATA_RATA_3 = "RATA_RATA_3"
    val ALL = listOf(TERAKHIR, RATA_RATA_3)

    fun label(basis: String): String = when (basis) {
        RATA_RATA_3 -> "Rata-rata 3 beli"
        else -> "Terakhir"
    }
}

@Entity(tableName = "ingredients")
data class IngredientEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val unitLabel: String = "sachet",
    val unitCostX100: Long? = null,
    val minStockMilli: Long? = null,
    val stockQtyMilli: Long = 0L,
    val archived: Boolean = false,
    val packQtyMilli: Long? = null,
    val costUpdatedAt: Long? = null,
    val costSource: String? = null,
    val priceUpdateOverride: String? = null
)

@Entity(
    tableName = "recipe_lines",
    primaryKeys = ["menuItemId", "ingredientId"],
    foreignKeys = [
        ForeignKey(
            entity = MenuItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["menuItemId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = IngredientEntity::class,
            parentColumns = ["id"],
            childColumns = ["ingredientId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("ingredientId")]
)
data class RecipeLineEntity(
    val menuItemId: Long,
    val ingredientId: Long,
    val qtyMilli: Long
)

@Entity(
    tableName = "default_cup_ingredients",
    primaryKeys = ["ingredientId"],
    foreignKeys = [
        ForeignKey(
            entity = IngredientEntity::class,
            parentColumns = ["id"],
            childColumns = ["ingredientId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class DefaultCupIngredientEntity(
    val ingredientId: Long,
    val qtyMilli: Long
)

@Entity(
    tableName = "variant_option_ingredients",
    primaryKeys = ["variantOptionId", "ingredientId"],
    foreignKeys = [
        ForeignKey(
            entity = VariantOptionEntity::class,
            parentColumns = ["id"],
            childColumns = ["variantOptionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = IngredientEntity::class,
            parentColumns = ["id"],
            childColumns = ["ingredientId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("ingredientId")]
)
data class VariantOptionIngredientEntity(
    val variantOptionId: Long,
    val ingredientId: Long,
    val deltaQtyMilli: Long
)

@Entity(
    tableName = "stock_movements",
    foreignKeys = [
        ForeignKey(
            entity = IngredientEntity::class,
            parentColumns = ["id"],
            childColumns = ["ingredientId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index("ingredientId"),
        Index("orderId"),
        Index("businessDate"),
        Index("createdAtMillis")
    ]
)
data class StockMovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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

@Entity(
    tableName = "order_payments",
    foreignKeys = [
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["id"],
            childColumns = ["orderId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("orderId"),
        Index("createdAtMillis")
    ]
)
data class OrderPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderId: Long,
    val method: String,
    val amount: Long,
    val type: String,
    val tendered: Long? = null,
    val createdAtMillis: Long
)

@Entity(
    tableName = "order_edits",
    foreignKeys = [
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["id"],
            childColumns = ["orderId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("orderId")]
)
data class OrderEditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderId: Long,
    val editedAtMillis: Long,
    val beforeJson: String,
    val afterJson: String,
    val totalBefore: Long,
    val totalAfter: Long,
    val note: String? = null
)

@Entity(
    tableName = "kas_entries",
    indices = [
        Index(value = ["account", "createdAtMillis"]),
        Index("orderId"),
        Index("expenseId"),
        Index("stockMovementId"),
        Index("payrollPayoutId"),
        Index("transferGroupId"),
        Index("businessDate")
    ]
)
data class KasEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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

@Entity(
    tableName = "kas_entry_edits",
    foreignKeys = [
        ForeignKey(
            entity = KasEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("entryId")]
)
data class KasEntryEditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entryId: Long,
    val editedAtMillis: Long,
    val beforeJson: String,
    val afterJson: String
)

@Entity(tableName = "employees")
data class EmployeeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String? = null,
    val defaultPercentBp: Long,
    val defaultPeriodType: String = PayrollPeriodType.MINGGUAN,
    val startDate: String? = null,
    val note: String? = null,
    val archived: Boolean = false,
    val createdAtMillis: Long
)

@Entity(
    tableName = "payroll_payouts",
    foreignKeys = [
        ForeignKey(
            entity = EmployeeEntity::class,
            parentColumns = ["id"],
            childColumns = ["employeeId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index("employeeId"),
        Index("businessDate"),
        Index("paidAtMillis"),
        Index("status")
    ]
)
data class PayrollPayoutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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

@Entity(
    tableName = "payroll_adjustments",
    foreignKeys = [
        ForeignKey(
            entity = PayrollPayoutEntity::class,
            parentColumns = ["id"],
            childColumns = ["payoutId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("payoutId")]
)
data class PayrollAdjustmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val payoutId: Long,
    val label: String,
    val amount: Long
)

data class PayrollPayoutWithAdjustments(
    @Embedded val payout: PayrollPayoutEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "payoutId"
    )
    val adjustments: List<PayrollAdjustmentEntity>
)

// --- Room Relational Models ---

data class VariantGroupWithOptions(
    @Embedded val group: VariantGroupEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "groupId"
    )
    val options: List<VariantOptionEntity>
) {
    val sortedOptions: List<VariantOptionEntity>
        get() = options.sortedBy { it.sortOrder }
}

data class MenuItemWithVariantGroups(
    @Embedded val item: MenuItemEntity,
    @Relation(
        parentColumn = "id",
        entity = VariantGroupEntity::class,
        entityColumn = "id",
        associateBy = Junction(
            value = MenuItemVariantGroupCrossRef::class,
            parentColumn = "menuItemId",
            entityColumn = "variantGroupId"
        )
    )
    val variantGroups: List<VariantGroupWithOptions>
)

data class CartLineWithVariants(
    @Embedded val line: CartLineEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "cartLineId"
    )
    val variants: List<CartLineVariantEntity>
) {
    val unitPriceWithVariants: Long
        get() = line.basePrice + variants.sumOf { it.priceDelta }

    val lineTotal: Long
        get() = unitPriceWithVariants * line.quantity
}

data class OrderLineWithVariants(
    @Embedded val line: OrderLineEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "orderLineId"
    )
    val variants: List<OrderLineVariantEntity>
)

data class OrderWithLines(
    @Embedded val order: OrderEntity,
    @Relation(
        entity = OrderLineEntity::class,
        parentColumn = "id",
        entityColumn = "orderId"
    )
    val lines: List<OrderLineWithVariants>
)

object QrisNotificationStatus {
    const val DIUMUMKAN = "DIUMUMKAN"
    const val DIABAIKAN = "DIABAIKAN"
    const val DUPLIKAT = "DUPLIKAT"
}

/**
 * Local-only QRIS notification log. NEVER synced to Firebase or included in JSON export.
 * Entries older than 30 days are auto-deleted.
 */
@Entity(
    tableName = "qris_notification",
    indices = [
        Index("receivedAt"),
        Index("matchedOrderId")
    ]
)
data class QrisNotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val appLabel: String? = null,
    val receivedAt: Long,
    val rawText: String,
    val parsedAmount: Long? = null,
    val status: String,
    val reason: String? = null,
    val matchedOrderId: Long? = null,
    val isSimulation: Boolean = false,
    val lateLinked: Boolean = false,
    val nonSale: Boolean = false,
    val nonSaleNote: String? = null
)

// --- Promo "Beli X Gratis Y" (Schema v7) ---

@Entity(tableName = "promo_groups")
data class PromoGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "promo_group_items",
    primaryKeys = ["promoGroupId", "menuItemId"],
    foreignKeys = [
        ForeignKey(
            entity = PromoGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["promoGroupId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = MenuItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["menuItemId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("menuItemId")]
)
data class PromoGroupItemEntity(
    val promoGroupId: Long,
    val menuItemId: Long
)

@Entity(
    tableName = "promos",
    foreignKeys = [
        ForeignKey(
            entity = PromoGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["buyGroupId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = PromoGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["freeGroupId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("buyGroupId"), Index("freeGroupId"), Index("active")]
)
data class PromoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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
    /** Comma-separated ISO day-of-week ints: 1=Senin .. 7=Minggu. Null/empty = every day. */
    val daysOfWeek: String? = null,
    val startHour: Int? = null,
    val endHour: Int? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "order_promos",
    foreignKeys = [
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["id"],
            childColumns = ["orderId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("orderId"), Index("promoId")]
)
data class OrderPromoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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

data class PromoGroupWithItems(
    @Embedded val group: PromoGroupEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "promoGroupId"
    )
    val items: List<PromoGroupItemEntity>
)

@Entity(tableName = "day_open")
data class DayOpenEntity(
    @PrimaryKey val businessDate: String,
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

object VoiceSourceType {
    const val RECORDED = "RECORDED"
    const val SYSTEM_RENDERED = "SYSTEM_RENDERED"
    const val IMPOR_FILE = "IMPOR_FILE"
    const val IMPOR_PANJANG = "IMPOR_PANJANG"
    const val GEMINI = "GEMINI"
    const val IMPORTED = "IMPORTED" // Legacy ZIP import marker

    fun isImportedCustom(sourceType: String): Boolean =
        sourceType == IMPOR_FILE || sourceType == IMPOR_PANJANG || sourceType == IMPORTED

    fun displayLabel(sourceType: String): String = when (sourceType) {
        RECORDED -> "REKAM"
        SYSTEM_RENDERED -> "SUARA_HP"
        IMPOR_FILE -> "IMPOR_FILE"
        IMPOR_PANJANG -> "IMPOR_PANJANG"
        GEMINI -> "LAMA_GEMINI"
        IMPORTED -> "IMPOR_FILE"
        else -> "REKAM"
    }
}

object VoiceEffectPreset {
    const val NORMAL = "NORMAL"
    const val BERAT = "BERAT"
    const val RINGAN = "RINGAN"
    const val KECIL = "KECIL"
    const val ROBOT = "ROBOT"

    val ALL: List<String> = listOf(NORMAL, BERAT, RINGAN, KECIL, ROBOT)

    fun defaultPitchSemitones(preset: String): Int = when (preset) {
        BERAT -> -4
        RINGAN -> 4
        KECIL -> 7
        else -> 0
    }

    fun label(preset: String): String = when (preset) {
        NORMAL -> "Normal"
        BERAT -> "Berat"
        RINGAN -> "Ringan"
        KECIL -> "Kecil"
        ROBOT -> "Robot"
        else -> "Normal"
    }
}

/**
 * Local-only custom voice pack metadata. NEVER synced to Firebase or JSON export.
 */
@Entity(tableName = "voice_packs")
data class VoicePackEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sourceType: String,
    val voiceName: String? = null,
    val stylePrompt: String? = null,
    val modelId: String? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val rightsConfirmed: Boolean = false,
    val confirmedAt: Long? = null,
    val effectPreset: String = VoiceEffectPreset.NORMAL,
    val effectPitchSemitones: Int = 0
)

/**
 * Local-only 24kHz 16-bit mono PCM clip belonging to a voice pack. NEVER synced to Firebase or JSON export.
 */
@Entity(
    tableName = "voice_clips",
    primaryKeys = ["packId", "clipKey"],
    foreignKeys = [
        ForeignKey(
            entity = VoicePackEntity::class,
            parentColumns = ["id"],
            childColumns = ["packId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("packId")]
)
data class VoiceClipEntity(
    val packId: String,
    val clipKey: String,
    val filePath: String,
    val durationMs: Int,
    val sampleRate: Int = 24_000,
    val rmsDbfs: Double = -20.0,
    val createdAtMillis: Long
)

data class VoicePackWithClips(
    @Embedded val pack: VoicePackEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "packId"
    )
    val clips: List<VoiceClipEntity>
)


