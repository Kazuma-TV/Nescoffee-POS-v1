package com.example.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Explicit Room schema migrations registry.
 * Never use fallbackToDestructiveMigration(). Any schema version increment must add a
 * verified Migration(n, n+1) here to preserve all recorded sales and booth history.
 */
object DatabaseMigrations {

    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `sync_state` (
                    `businessDate` TEXT NOT NULL,
                    `dirty` INTEGER NOT NULL,
                    `lastAckedAt` INTEGER,
                    PRIMARY KEY(`businessDate`)
                )
                """.trimIndent()
            )
            // On first run after migration, mark ALL existing business days dirty
            // so the full history gets uploaded to Firebase Firestore.
            db.execSQL(
                """
                INSERT OR IGNORE INTO `sync_state` (`businessDate`, `dirty`, `lastAckedAt`)
                SELECT DISTINCT `businessDayKey`, 1, NULL FROM `orders`
                UNION
                SELECT DISTINCT `businessDayKey`, 1, NULL FROM `expenses`
                UNION
                SELECT DISTINCT `businessDayKey`, 1, NULL FROM `daily_closes`
                """.trimIndent()
            )
        }
    }

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `menu_items` ADD COLUMN `hppMode` TEXT NOT NULL DEFAULT 'NONE'")
            db.execSQL("ALTER TABLE `menu_items` ADD COLUMN `hppManual` INTEGER")
            db.execSQL("ALTER TABLE `menu_items` ADD COLUMN `otherCostPerCup` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `menu_items` ADD COLUMN `useDefaultCupIngredients` INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE `variant_options` ADD COLUMN `extraCost` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `order_lines` ADD COLUMN `unitCogs` INTEGER")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `ingredients` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `unitLabel` TEXT NOT NULL,
                    `unitCostX100` INTEGER,
                    `minStockMilli` INTEGER,
                    `stockQtyMilli` INTEGER NOT NULL,
                    `archived` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `recipe_lines` (
                    `menuItemId` INTEGER NOT NULL,
                    `ingredientId` INTEGER NOT NULL,
                    `qtyMilli` INTEGER NOT NULL,
                    PRIMARY KEY(`menuItemId`, `ingredientId`),
                    FOREIGN KEY(`menuItemId`) REFERENCES `menu_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE ,
                    FOREIGN KEY(`ingredientId`) REFERENCES `ingredients`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT 
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_recipe_lines_ingredientId` ON `recipe_lines` (`ingredientId`)"
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `default_cup_ingredients` (
                    `ingredientId` INTEGER NOT NULL,
                    `qtyMilli` INTEGER NOT NULL,
                    PRIMARY KEY(`ingredientId`),
                    FOREIGN KEY(`ingredientId`) REFERENCES `ingredients`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE 
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `variant_option_ingredients` (
                    `variantOptionId` INTEGER NOT NULL,
                    `ingredientId` INTEGER NOT NULL,
                    `deltaQtyMilli` INTEGER NOT NULL,
                    PRIMARY KEY(`variantOptionId`, `ingredientId`),
                    FOREIGN KEY(`variantOptionId`) REFERENCES `variant_options`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE ,
                    FOREIGN KEY(`ingredientId`) REFERENCES `ingredients`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT 
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_variant_option_ingredients_ingredientId` ON `variant_option_ingredients` (`ingredientId`)"
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `stock_movements` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `ingredientId` INTEGER NOT NULL,
                    `qtyMilli` INTEGER NOT NULL,
                    `type` TEXT NOT NULL,
                    `orderId` INTEGER,
                    `orderLineId` INTEGER,
                    `totalPrice` INTEGER,
                    `note` TEXT NOT NULL,
                    `businessDate` TEXT NOT NULL,
                    `createdAtMillis` INTEGER NOT NULL,
                    FOREIGN KEY(`ingredientId`) REFERENCES `ingredients`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT 
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_stock_movements_ingredientId` ON `stock_movements` (`ingredientId`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_stock_movements_orderId` ON `stock_movements` (`orderId`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_stock_movements_businessDate` ON `stock_movements` (`businessDate`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_stock_movements_createdAtMillis` ON `stock_movements` (`createdAtMillis`)"
            )
        }
    }

    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `editedAt` INTEGER")
            db.execSQL("ALTER TABLE `orders` ADD COLUMN `editCount` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `expenses` ADD COLUMN `paidFrom` TEXT NOT NULL DEFAULT 'CASH'")
            db.execSQL("ALTER TABLE `stock_movements` ADD COLUMN `paidFrom` TEXT")
            db.execSQL("ALTER TABLE `daily_closes` ADD COLUMN `editedAfterClose` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `daily_closes` ADD COLUMN `editedAfterCloseAt` INTEGER")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `order_payments` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `orderId` INTEGER NOT NULL,
                    `method` TEXT NOT NULL,
                    `amount` INTEGER NOT NULL,
                    `type` TEXT NOT NULL,
                    `tendered` INTEGER,
                    `createdAtMillis` INTEGER NOT NULL,
                    FOREIGN KEY(`orderId`) REFERENCES `orders`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_order_payments_orderId` ON `order_payments` (`orderId`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_order_payments_createdAtMillis` ON `order_payments` (`createdAtMillis`)"
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `order_edits` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `orderId` INTEGER NOT NULL,
                    `editedAtMillis` INTEGER NOT NULL,
                    `beforeJson` TEXT NOT NULL,
                    `afterJson` TEXT NOT NULL,
                    `totalBefore` INTEGER NOT NULL,
                    `totalAfter` INTEGER NOT NULL,
                    `note` TEXT,
                    FOREIGN KEY(`orderId`) REFERENCES `orders`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_order_edits_orderId` ON `order_edits` (`orderId`)"
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `kas_entries` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `account` TEXT NOT NULL,
                    `amount` INTEGER NOT NULL,
                    `type` TEXT NOT NULL,
                    `note` TEXT NOT NULL,
                    `orderId` INTEGER,
                    `expenseId` INTEGER,
                    `stockMovementId` INTEGER,
                    `transferGroupId` TEXT,
                    `deleted` INTEGER NOT NULL,
                    `createdAtMillis` INTEGER NOT NULL,
                    `businessDate` TEXT NOT NULL,
                    `editedAtMillis` INTEGER
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_kas_entries_account_createdAtMillis` ON `kas_entries` (`account`, `createdAtMillis`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_kas_entries_orderId` ON `kas_entries` (`orderId`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_kas_entries_expenseId` ON `kas_entries` (`expenseId`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_kas_entries_stockMovementId` ON `kas_entries` (`stockMovementId`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_kas_entries_transferGroupId` ON `kas_entries` (`transferGroupId`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_kas_entries_businessDate` ON `kas_entries` (`businessDate`)"
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `kas_entry_edits` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `entryId` INTEGER NOT NULL,
                    `editedAtMillis` INTEGER NOT NULL,
                    `beforeJson` TEXT NOT NULL,
                    `afterJson` TEXT NOT NULL,
                    FOREIGN KEY(`entryId`) REFERENCES `kas_entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_kas_entry_edits_entryId` ON `kas_entry_edits` (`entryId`)"
            )

            // Backfill exactly one BAYAR row for every existing order using its payment method and total
            db.execSQL(
                """
                INSERT INTO `order_payments` (`orderId`, `method`, `amount`, `type`, `tendered`, `createdAtMillis`)
                SELECT `id`,
                       CASE WHEN `paymentMethod` = 'QRIS' THEN 'QRIS' ELSE 'CASH' END,
                       `totalAmount`,
                       'BAYAR',
                       CASE WHEN `paymentMethod` = 'QRIS' THEN NULL ELSE `cashReceived` END,
                       `createdAtMillis`
                FROM `orders`
                """.trimIndent()
            )

            // Mark days with orders dirty so cloud backup uploads the new order_payments rows
            db.execSQL(
                """
                INSERT OR IGNORE INTO `sync_state` (`businessDate`, `dirty`, `lastAckedAt`)
                SELECT DISTINCT `businessDayKey`, 1, NULL FROM `orders`
                """.trimIndent()
            )
            db.execSQL(
                """
                UPDATE `sync_state` SET `dirty` = 1
                WHERE `businessDate` IN (SELECT DISTINCT `businessDayKey` FROM `orders`)
                """.trimIndent()
            )
        }
    }

    val MIGRATION_4_5: Migration = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `kas_entries` ADD COLUMN `payrollPayoutId` INTEGER")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_kas_entries_payrollPayoutId` ON `kas_entries` (`payrollPayoutId`)"
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `employees` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `phone` TEXT,
                    `defaultPercentBp` INTEGER NOT NULL,
                    `defaultPeriodType` TEXT NOT NULL,
                    `startDate` TEXT,
                    `note` TEXT,
                    `archived` INTEGER NOT NULL,
                    `createdAtMillis` INTEGER NOT NULL
                )
                """.trimIndent()
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `payroll_payouts` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `employeeId` INTEGER NOT NULL,
                    `periodStart` TEXT NOT NULL,
                    `periodEnd` TEXT NOT NULL,
                    `periodType` TEXT NOT NULL,
                    `workedDatesJson` TEXT,
                    `baseProfit` INTEGER NOT NULL,
                    `percentBp` INTEGER NOT NULL,
                    `computedAmount` INTEGER NOT NULL,
                    `adjustmentTotal` INTEGER NOT NULL,
                    `finalAmount` INTEGER NOT NULL,
                    `paidFrom` TEXT,
                    `paidAtMillis` INTEGER NOT NULL,
                    `businessDate` TEXT NOT NULL,
                    `kasEntryId` INTEGER,
                    `status` TEXT NOT NULL,
                    `note` TEXT,
                    `cupsWithoutHpp` INTEGER,
                    `createdAtMillis` INTEGER NOT NULL,
                    `voidedAtMillis` INTEGER,
                    FOREIGN KEY(`employeeId`) REFERENCES `employees`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_payroll_payouts_employeeId` ON `payroll_payouts` (`employeeId`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_payroll_payouts_businessDate` ON `payroll_payouts` (`businessDate`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_payroll_payouts_paidAtMillis` ON `payroll_payouts` (`paidAtMillis`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_payroll_payouts_status` ON `payroll_payouts` (`status`)"
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `payroll_adjustments` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `payoutId` INTEGER NOT NULL,
                    `label` TEXT NOT NULL,
                    `amount` INTEGER NOT NULL,
                    FOREIGN KEY(`payoutId`) REFERENCES `payroll_payouts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_payroll_adjustments_payoutId` ON `payroll_adjustments` (`payoutId`)"
            )
        }
    }

    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `qris_notification` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `packageName` TEXT NOT NULL,
                    `appLabel` TEXT,
                    `receivedAt` INTEGER NOT NULL,
                    `rawText` TEXT NOT NULL,
                    `parsedAmount` INTEGER,
                    `status` TEXT NOT NULL,
                    `reason` TEXT,
                    `matchedOrderId` INTEGER,
                    `isSimulation` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_qris_notification_receivedAt` ON `qris_notification` (`receivedAt`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_qris_notification_matchedOrderId` ON `qris_notification` (`matchedOrderId`)"
            )
        }
    }

    val MIGRATION_6_7: Migration = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `order_lines` ADD COLUMN `discountAmount` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `order_lines` ADD COLUMN `freeUnits` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `order_lines` ADD COLUMN `promoId` INTEGER")
            db.execSQL("ALTER TABLE `order_lines` ADD COLUMN `promoNameSnapshot` TEXT")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `promo_groups` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `createdAtMillis` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `promo_group_items` (
                    `promoGroupId` INTEGER NOT NULL,
                    `menuItemId` INTEGER NOT NULL,
                    PRIMARY KEY(`promoGroupId`, `menuItemId`),
                    FOREIGN KEY(`promoGroupId`) REFERENCES `promo_groups`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`menuItemId`) REFERENCES `menu_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_promo_group_items_menuItemId` ON `promo_group_items` (`menuItemId`)"
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `promos` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `active` INTEGER NOT NULL,
                    `buyGroupId` INTEGER NOT NULL,
                    `buyQty` INTEGER NOT NULL,
                    `freeGroupId` INTEGER NOT NULL,
                    `freeQty` INTEGER NOT NULL,
                    `maxFreePerOrder` INTEGER,
                    `priority` INTEGER NOT NULL,
                    `startDate` TEXT,
                    `endDate` TEXT,
                    `daysOfWeek` TEXT,
                    `startHour` INTEGER,
                    `endHour` INTEGER,
                    `createdAtMillis` INTEGER NOT NULL,
                    FOREIGN KEY(`buyGroupId`) REFERENCES `promo_groups`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(`freeGroupId`) REFERENCES `promo_groups`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_promos_buyGroupId` ON `promos` (`buyGroupId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_promos_freeGroupId` ON `promos` (`freeGroupId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_promos_active` ON `promos` (`active`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `order_promos` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `orderId` INTEGER NOT NULL,
                    `promoId` INTEGER,
                    `promoNameSnapshot` TEXT NOT NULL,
                    `buyQtySnapshot` INTEGER NOT NULL,
                    `freeQtySnapshot` INTEGER NOT NULL,
                    `applications` INTEGER NOT NULL,
                    `freeUnits` INTEGER NOT NULL,
                    `discountAmount` INTEGER NOT NULL,
                    `createdAtMillis` INTEGER NOT NULL,
                    FOREIGN KEY(`orderId`) REFERENCES `orders`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_order_promos_orderId` ON `order_promos` (`orderId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_order_promos_promoId` ON `order_promos` (`promoId`)")
        }
    }

    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `day_open` (
                    `businessDate` TEXT NOT NULL,
                    `openedAtMillis` INTEGER NOT NULL,
                    `expectedCash` INTEGER NOT NULL,
                    `countedCash` INTEGER NOT NULL,
                    `expectedQris` INTEGER,
                    `countedQris` INTEGER,
                    `diffCash` INTEGER NOT NULL,
                    `diffQris` INTEGER,
                    `note` TEXT,
                    `correctionKasEntryId` INTEGER,
                    PRIMARY KEY(`businessDate`)
                )
                """.trimIndent()
            )
        }
    }

    val MIGRATION_8_9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `ingredients` ADD COLUMN `packQtyMilli` INTEGER")
        }
    }

    val MIGRATION_9_10 = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `qris_notification` ADD COLUMN `lateLinked` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `qris_notification` ADD COLUMN `nonSale` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `qris_notification` ADD COLUMN `nonSaleNote` TEXT")
        }
    }

    val MIGRATION_10_11 = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `voice_packs` (
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `sourceType` TEXT NOT NULL,
                    `voiceName` TEXT,
                    `stylePrompt` TEXT,
                    `modelId` TEXT,
                    `createdAtMillis` INTEGER NOT NULL,
                    `updatedAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `voice_clips` (
                    `packId` TEXT NOT NULL,
                    `clipKey` TEXT NOT NULL,
                    `filePath` TEXT NOT NULL,
                    `durationMs` INTEGER NOT NULL,
                    `sampleRate` INTEGER NOT NULL,
                    `rmsDbfs` REAL NOT NULL,
                    `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`packId`, `clipKey`),
                    FOREIGN KEY(`packId`) REFERENCES `voice_packs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_voice_clips_packId` ON `voice_clips` (`packId`)"
            )
        }
    }

    val MIGRATION_11_12 = object : Migration(11, 12) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `voice_packs` ADD COLUMN `rightsConfirmed` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `voice_packs` ADD COLUMN `confirmedAt` INTEGER")
            db.execSQL("ALTER TABLE `voice_packs` ADD COLUMN `effectPreset` TEXT NOT NULL DEFAULT 'NORMAL'")
            db.execSQL("ALTER TABLE `voice_packs` ADD COLUMN `effectPitchSemitones` INTEGER NOT NULL DEFAULT 0")
            // Backfill existing own-voice, system-rendered, and legacy Gemini packs as rights-confirmed.
            // Imported packs stay 0 until explicitly confirmed by the user.
            db.execSQL(
                """
                UPDATE `voice_packs`
                SET `rightsConfirmed` = 1, `confirmedAt` = `createdAtMillis`
                WHERE `sourceType` IN ('RECORDED', 'SYSTEM_RENDERED', 'GEMINI')
                """.trimIndent()
            )
        }
    }

    val MIGRATION_12_13 = object : Migration(12, 13) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `ingredients` ADD COLUMN `costUpdatedAt` INTEGER")
            db.execSQL("ALTER TABLE `ingredients` ADD COLUMN `costSource` TEXT")
            db.execSQL("ALTER TABLE `ingredients` ADD COLUMN `priceUpdateOverride` TEXT")
        }
    }

    val ALL: Array<Migration> = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
        MIGRATION_7_8,
        MIGRATION_8_9,
        MIGRATION_9_10,
        MIGRATION_10_11,
        MIGRATION_11_12,
        MIGRATION_12_13
    )

    /**
     * Helper to ensure foreign keys are always enforced on SQLite connections.
     */
    fun enableForeignKeys(db: SupportSQLiteDatabase) {
        db.execSQL("PRAGMA foreign_keys=ON;")
    }
}
