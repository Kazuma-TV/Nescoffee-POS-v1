package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.BackupDao
import com.example.data.local.dao.CartDao
import com.example.data.local.dao.DailyCloseDao
import com.example.data.local.dao.ExpenseDao
import com.example.data.local.dao.InventoryDao
import com.example.data.local.dao.KasDao
import com.example.data.local.dao.MenuDao
import com.example.data.local.dao.OrderDao
import com.example.data.local.dao.PayrollDao
import com.example.data.local.dao.PromoDao
import com.example.data.local.dao.QrisNotificationDao
import com.example.data.local.dao.ReportDao
import com.example.data.local.dao.SyncStateDao
import com.example.data.local.dao.VoicePackDao
import com.example.data.local.entity.CartLineEntity
import com.example.data.local.entity.CartLineVariantEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.DailyCloseEntity
import com.example.data.local.entity.DayOpenEntity
import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.EmployeeEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.KasEntryEditEntity
import com.example.data.local.entity.KasEntryEntity
import com.example.data.local.entity.MenuItemEntity
import com.example.data.local.entity.MenuItemVariantGroupCrossRef
import com.example.data.local.entity.OrderEditEntity
import com.example.data.local.entity.OrderEntity
import com.example.data.local.entity.OrderLineEntity
import com.example.data.local.entity.OrderLineVariantEntity
import com.example.data.local.entity.OrderPaymentEntity
import com.example.data.local.entity.OrderPromoEntity
import com.example.data.local.entity.PayrollAdjustmentEntity
import com.example.data.local.entity.PayrollPayoutEntity
import com.example.data.local.entity.PromoEntity
import com.example.data.local.entity.PromoGroupEntity
import com.example.data.local.entity.PromoGroupItemEntity
import com.example.data.local.entity.QrisNotificationEntity
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.SyncStateEntity
import com.example.data.local.entity.VariantGroupEntity
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.local.entity.VariantOptionIngredientEntity
import com.example.data.local.entity.VoiceClipEntity
import com.example.data.local.entity.VoicePackEntity

@Database(
    entities = [
        CategoryEntity::class,
        MenuItemEntity::class,
        VariantGroupEntity::class,
        VariantOptionEntity::class,
        MenuItemVariantGroupCrossRef::class,
        OrderEntity::class,
        OrderLineEntity::class,
        OrderLineVariantEntity::class,
        ExpenseEntity::class,
        DailyCloseEntity::class,
        CartLineEntity::class,
        CartLineVariantEntity::class,
        SyncStateEntity::class,
        IngredientEntity::class,
        RecipeLineEntity::class,
        DefaultCupIngredientEntity::class,
        VariantOptionIngredientEntity::class,
        StockMovementEntity::class,
        OrderPaymentEntity::class,
        OrderEditEntity::class,
        KasEntryEntity::class,
        KasEntryEditEntity::class,
        EmployeeEntity::class,
        PayrollPayoutEntity::class,
        PayrollAdjustmentEntity::class,
        QrisNotificationEntity::class,
        PromoGroupEntity::class,
        PromoGroupItemEntity::class,
        PromoEntity::class,
        OrderPromoEntity::class,
        DayOpenEntity::class,
        VoicePackEntity::class,
        VoiceClipEntity::class
    ],
    version = 13,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun menuDao(): MenuDao
    abstract fun cartDao(): CartDao
    abstract fun orderDao(): OrderDao
    abstract fun reportDao(): ReportDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun dailyCloseDao(): DailyCloseDao
    abstract fun backupDao(): BackupDao
    abstract fun syncStateDao(): SyncStateDao
    abstract fun inventoryDao(): InventoryDao
    abstract fun kasDao(): KasDao
    abstract fun payrollDao(): PayrollDao
    abstract fun qrisNotificationDao(): QrisNotificationDao
    abstract fun promoDao(): PromoDao
    abstract fun voicePackDao(): VoicePackDao

    companion object {
        const val DB_NAME = "nescaffee_pos.db"
        const val CURRENT_SCHEMA_VERSION = 13

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        fun closeInstance() {
            synchronized(this) {
                try {
                    INSTANCE?.close()
                } catch (_: Exception) {
                } finally {
                    INSTANCE = null
                }
            }
        }

        private fun buildDatabase(appContext: Context): AppDatabase {
            return Room.databaseBuilder(
                appContext,
                AppDatabase::class.java,
                DB_NAME
            )
                .addMigrations(*DatabaseMigrations.ALL)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        seedInitialData(db)
                    }

                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        DatabaseMigrations.enableForeignKeys(db)
                    }
                })
                .build()
        }

        /**
         * Seeds categories, variant groups (Kopi, Gula, Suhu), and default roadside booth menu
         * including [Caffe Latte + 10.000 + Kopi] atomically on first DB creation.
         */
        fun seedInitialData(db: SupportSQLiteDatabase) {
            db.beginTransaction()
            try {
                // Categories
                db.execSQL("INSERT INTO categories (id, name, sortOrder, isVisible) VALUES (1, 'Kopi', 0, 1)")
                db.execSQL("INSERT INTO categories (id, name, sortOrder, isVisible) VALUES (2, 'Non-kopi', 1, 1)")
                db.execSQL("INSERT INTO categories (id, name, sortOrder, isVisible) VALUES (3, 'Tambahan', 2, 1)")

                // Variant groups
                db.execSQL("INSERT INTO variant_groups (id, name, selectionType, isRequired, sortOrder) VALUES (1, 'Kopi', 'SINGLE', 1, 0)")
                db.execSQL("INSERT INTO variant_groups (id, name, selectionType, isRequired, sortOrder) VALUES (2, 'Gula', 'SINGLE', 1, 1)")
                db.execSQL("INSERT INTO variant_groups (id, name, selectionType, isRequired, sortOrder) VALUES (3, 'Suhu', 'SINGLE', 1, 2)")

                // Variant options: Kopi (Normal [default], Strong)
                db.execSQL("INSERT INTO variant_options (id, groupId, name, priceDelta, isDefault, sortOrder) VALUES (1, 1, 'Normal', 0, 1, 0)")
                db.execSQL("INSERT INTO variant_options (id, groupId, name, priceDelta, isDefault, sortOrder) VALUES (2, 1, 'Strong', 0, 0, 1)")

                // Variant options: Gula (Normal [default], Less sugar)
                db.execSQL("INSERT INTO variant_options (id, groupId, name, priceDelta, isDefault, sortOrder) VALUES (3, 2, 'Normal', 0, 1, 0)")
                db.execSQL("INSERT INTO variant_options (id, groupId, name, priceDelta, isDefault, sortOrder) VALUES (4, 2, 'Less sugar', 0, 0, 1)")

                // Variant options: Suhu (Es [default], Panas)
                db.execSQL("INSERT INTO variant_options (id, groupId, name, priceDelta, isDefault, sortOrder) VALUES (5, 3, 'Es', 0, 1, 0)")
                db.execSQL("INSERT INTO variant_options (id, groupId, name, priceDelta, isDefault, sortOrder) VALUES (6, 3, 'Panas', 0, 0, 1)")

                // Seed menu items (explicitly includes Caffe Latte 10.000 in Kopi)
                db.execSQL("INSERT INTO menu_items (id, categoryId, name, price, sortOrder, isHidden) VALUES (1, 1, 'Caffe Latte', 10000, 0, 0)")
                db.execSQL("INSERT INTO menu_items (id, categoryId, name, price, sortOrder, isHidden) VALUES (2, 1, 'Kopi Susu Gula Aren', 12000, 1, 0)")
                db.execSQL("INSERT INTO menu_items (id, categoryId, name, price, sortOrder, isHidden) VALUES (3, 1, 'Americano', 8000, 2, 0)")
                db.execSQL("INSERT INTO menu_items (id, categoryId, name, price, sortOrder, isHidden) VALUES (4, 2, 'Matcha Latte', 13000, 3, 0)")
                db.execSQL("INSERT INTO menu_items (id, categoryId, name, price, sortOrder, isHidden) VALUES (5, 2, 'Cokelat Susu', 12000, 4, 0)")
                db.execSQL("INSERT INTO menu_items (id, categoryId, name, price, sortOrder, isHidden) VALUES (6, 3, 'Extra Espresso', 3000, 5, 0)")

                // Join menu items to variant groups
                // Caffe Latte -> Kopi, Gula, Suhu
                db.execSQL("INSERT INTO menu_item_variant_groups (menuItemId, variantGroupId, sortOrder) VALUES (1, 1, 0)")
                db.execSQL("INSERT INTO menu_item_variant_groups (menuItemId, variantGroupId, sortOrder) VALUES (1, 2, 1)")
                db.execSQL("INSERT INTO menu_item_variant_groups (menuItemId, variantGroupId, sortOrder) VALUES (1, 3, 2)")
                // Kopi Susu Gula Aren -> Kopi, Gula, Suhu
                db.execSQL("INSERT INTO menu_item_variant_groups (menuItemId, variantGroupId, sortOrder) VALUES (2, 1, 0)")
                db.execSQL("INSERT INTO menu_item_variant_groups (menuItemId, variantGroupId, sortOrder) VALUES (2, 2, 1)")
                db.execSQL("INSERT INTO menu_item_variant_groups (menuItemId, variantGroupId, sortOrder) VALUES (2, 3, 2)")
                // Americano -> Kopi, Suhu
                db.execSQL("INSERT INTO menu_item_variant_groups (menuItemId, variantGroupId, sortOrder) VALUES (3, 1, 0)")
                db.execSQL("INSERT INTO menu_item_variant_groups (menuItemId, variantGroupId, sortOrder) VALUES (3, 3, 1)")
                // Matcha Latte -> Gula, Suhu
                db.execSQL("INSERT INTO menu_item_variant_groups (menuItemId, variantGroupId, sortOrder) VALUES (4, 2, 0)")
                db.execSQL("INSERT INTO menu_item_variant_groups (menuItemId, variantGroupId, sortOrder) VALUES (4, 3, 1)")
                // Cokelat Susu -> Gula, Suhu
                db.execSQL("INSERT INTO menu_item_variant_groups (menuItemId, variantGroupId, sortOrder) VALUES (5, 2, 0)")
                db.execSQL("INSERT INTO menu_item_variant_groups (menuItemId, variantGroupId, sortOrder) VALUES (5, 3, 1)")

                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }
}
