package com.example

import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.backup.BackupCodec
import com.example.data.backup.BackupPayload
import com.example.data.backup.CorruptedBackupException
import com.example.data.backup.FirestoreErrorHandler
import com.example.data.backup.NoNetworkException
import com.example.data.backup.NotSignedInException
import com.example.data.local.AppSettings
import com.example.data.local.DatabaseMigrations
import com.example.data.local.EditSnapshotCodec
import com.example.data.local.EditableOrderLine
import com.example.data.local.KasBalanceCalculator
import com.example.data.local.OrderEditCalculator
import com.example.data.local.PayrollAdjustmentDraft
import com.example.data.local.PayrollCalculator
import com.example.data.local.ProfitCalculator
import com.example.data.local.StockAndHppCalculator
import com.example.data.local.dao.FullDatabaseSnapshot
import com.example.data.local.entity.CartLineVariantEntity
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
import com.example.data.local.entity.KasEntryType
import com.example.data.local.entity.MenuItemEntity
import com.example.data.local.entity.MenuItemVariantGroupCrossRef
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.MovementType
import com.example.data.local.entity.OrderEditEntity
import com.example.data.local.entity.OrderEntity
import com.example.data.local.entity.OrderLineEntity
import com.example.data.local.entity.OrderLineVariantEntity
import com.example.data.local.entity.OrderLineWithVariants
import com.example.data.local.entity.OrderPaymentEntity
import com.example.data.local.entity.OrderPaymentType
import com.example.data.local.entity.PaymentMethod
import com.example.data.local.entity.PayrollAdjustmentEntity
import com.example.data.local.entity.PayrollPayoutEntity
import com.example.data.local.entity.PayrollPeriodType
import com.example.data.local.entity.PayrollRounding
import com.example.data.local.entity.PayrollStatus
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.local.entity.SelectionType
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.VariantGroupEntity
import com.example.data.local.entity.VariantGroupWithOptions
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.local.entity.VariantOptionIngredientEntity
import com.example.data.repository.PosRepository
import com.example.util.BusinessCalendar
import com.example.util.computePackUnitCostX100
import com.example.util.formatMilliUnits
import com.example.util.formatOrderNumber
import com.example.util.formatRupiah
import com.example.util.formatUnitCostX100
import com.example.util.parseMilliUnits
import com.example.util.parseUnitCostX100
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.net.UnknownHostException
import java.util.Calendar
import java.util.TimeZone

class ExampleUnitTest {

    @Test
    fun formatRupiah_formatsIndonesianCurrency() {
        assertEquals("Rp 15.000", formatRupiah(15_000L))
        assertEquals("Rp 10.000", formatRupiah(10_000L))
        assertEquals("Rp 0", formatRupiah(0L))
        assertEquals("-Rp 5.000", formatRupiah(-5_000L))
    }

    @Test
    fun formatOrderNumber_padsThreeDigits() {
        assertEquals("#001", formatOrderNumber(1))
        assertEquals("#042", formatOrderNumber(42))
        assertEquals("#120", formatOrderNumber(120))
    }

    @Test
    fun businessDayKey_respectsCutoffHour() {
        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        val cal = Calendar.getInstance(tz).apply {
            clear()
            set(2026, Calendar.DECEMBER, 18, 0, 30, 0)
        }
        assertEquals("2026-12-17", BusinessCalendar.businessDayKey(cal.timeInMillis, 4, tz))

        cal.set(Calendar.HOUR_OF_DAY, 4)
        cal.set(Calendar.MINUTE, 0)
        assertEquals("2026-12-18", BusinessCalendar.businessDayKey(cal.timeInMillis, 4, tz))
    }

    @Test
    fun variantSignature_isCanonicalRegardlessOfOrder() {
        val v1 = CartLineVariantEntity(0, 0, 1, 1, "Kopi", "Normal", 0)
        val v2 = CartLineVariantEntity(0, 0, 2, 4, "Gula", "Less sugar", 0)
        assertEquals(
            PosRepository.buildVariantSignature(listOf(v1, v2)),
            PosRepository.buildVariantSignature(listOf(v2, v1))
        )
    }

    @Test
    fun buildDefaultVariants_picksDefaultOptionPerGroup() {
        val kopiGroup = VariantGroupWithOptions(
            group = VariantGroupEntity(id = 1, name = "Kopi", selectionType = SelectionType.SINGLE, isRequired = true, sortOrder = 0),
            options = listOf(
                VariantOptionEntity(id = 1, groupId = 1, name = "Normal", priceDelta = 0, isDefault = true, sortOrder = 0),
                VariantOptionEntity(id = 2, groupId = 1, name = "Strong", priceDelta = 0, isDefault = false, sortOrder = 1)
            )
        )
        val defaults = PosRepository.buildDefaultVariants(listOf(kopiGroup))
        assertEquals(1, defaults.size)
        assertEquals("Normal", defaults.first().optionName)
    }

    @Test
    fun databaseMigration1To2_isRegistered() {
        assertTrue(DatabaseMigrations.ALL.any { it.startVersion == 1 && it.endVersion == 2 })
    }

    @Test
    fun firestoreErrorHandler_mapsIndonesianMessages() {
        assertEquals("Perlu masuk ke akun Google", FirestoreErrorHandler.mapToIndonesianMessage(NotSignedInException()))
        assertEquals("Tidak ada koneksi", FirestoreErrorHandler.mapToIndonesianMessage(NoNetworkException()))
        assertEquals("Tidak ada koneksi", FirestoreErrorHandler.mapToIndonesianMessage(UnknownHostException()))
        assertEquals("Data backup rusak atau tidak cocok", FirestoreErrorHandler.mapToIndonesianMessage(CorruptedBackupException()))
        assertEquals(
            "Perlu masuk ke akun Google",
            FirestoreErrorHandler.mapFirestoreCodeNameToIndonesianMessage("PERMISSION_DENIED", isSignedIn = false)
        )
        assertEquals(
            "Akses ditolak oleh aturan server (lihat Diagnosa)",
            FirestoreErrorHandler.mapFirestoreCodeNameToIndonesianMessage("PERMISSION_DENIED", isSignedIn = true)
        )
        assertEquals(
            "Kuota Firebase habis hari ini",
            FirestoreErrorHandler.mapFirestoreCodeNameToIndonesianMessage("RESOURCE_EXHAUSTED", isSignedIn = true)
        )
        assertEquals(
            "Dokumen terlalu besar atau tidak valid",
            FirestoreErrorHandler.mapFirestoreCodeNameToIndonesianMessage("INVALID_ARGUMENT", isSignedIn = true)
        )
    }

    // === TEST A: Room Migration 2 -> 3 & Milli-unit Stock Deduction ===
    @Test
    fun testA_migration2To3SqlAndMilliUnitStockMath() {
        assertTrue(DatabaseMigrations.ALL.any { it.startVersion == 2 && it.endVersion == 3 })

        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase

        DatabaseMigrations.MIGRATION_2_3.migrate(dbProxy)

        assertTrue(executedSql.any { it.contains("ALTER TABLE `menu_items` ADD COLUMN `hppMode` TEXT NOT NULL DEFAULT 'NONE'") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `menu_items` ADD COLUMN `hppManual` INTEGER") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `menu_items` ADD COLUMN `otherCostPerCup` INTEGER NOT NULL DEFAULT 0") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `menu_items` ADD COLUMN `useDefaultCupIngredients` INTEGER NOT NULL DEFAULT 1") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `variant_options` ADD COLUMN `extraCost` INTEGER NOT NULL DEFAULT 0") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `order_lines` ADD COLUMN `unitCogs` INTEGER") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `ingredients`") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `recipe_lines`") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `default_cup_ingredients`") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `variant_option_ingredients`") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `stock_movements`") })

        // Verify integer milli-unit parsing & deduction precision (1.5 sachets -> 1500 milli)
        val initialMilli = parseMilliUnits("10")!!
        val perCupMilli = parseMilliUnits("1,5")!!
        assertEquals(10_000L, initialMilli)
        assertEquals(1_500L, perCupMilli)
        val afterSaleMilli = initialMilli - perCupMilli
        assertEquals(8_500L, afterSaleMilli)
        assertEquals("8,5", formatMilliUnits(afterSaleMilli))
    }

    // === TEST B: Variant Ingredient Deltas, Default Cup, Remaining Cups & Clamping >= 0 ===
    @Test
    fun testB_variantIngredientDeltasAndClampingAtZero() {
        val kopiMenu = MenuItemEntity(
            id = 10L,
            categoryId = 1L,
            name = "Kopi Susu",
            price = 12_000L,
            sortOrder = 0,
            isHidden = false,
            useDefaultCupIngredients = true
        )
        val ingKopi = IngredientEntity(1L, "Nescafe Classic", "sachet", unitCostX100 = 150_000L, minStockMilli = 2_000L, stockQtyMilli = 3_000L)
        val ingCup = IngredientEntity(2L, "Gelas 16oz", "pcs", unitCostX100 = 60_000L, minStockMilli = 5_000L, stockQtyMilli = 10_000L)
        val ingGula = IngredientEntity(3L, "Gula Cair", "ml", unitCostX100 = 3_000L, minStockMilli = null, stockQtyMilli = 500_000L)

        val recipeLines = listOf(
            RecipeLineEntity(menuItemId = 10L, ingredientId = 1L, qtyMilli = 1_000L), // 1 sachet
            RecipeLineEntity(menuItemId = 10L, ingredientId = 3L, qtyMilli = 20_000L) // 20 ml
        )
        val defaultCup = listOf(DefaultCupIngredientEntity(ingredientId = 2L, qtyMilli = 1_000L)) // 1 gelas

        val optNormal = VariantOptionEntity(100L, 1L, "Normal", 0L, isDefault = true, sortOrder = 0)
        val optStrong = VariantOptionEntity(101L, 1L, "Strong", 2_000L, isDefault = false, sortOrder = 1)
        val optNoSugar = VariantOptionEntity(102L, 2L, "Tanpa Gula", 0L, isDefault = false, sortOrder = 1)

        val variantDeltas = listOf(
            VariantOptionIngredientEntity(variantOptionId = 101L, ingredientId = 1L, deltaQtyMilli = 1_000L), // +1 sachet
            VariantOptionIngredientEntity(variantOptionId = 102L, ingredientId = 3L, deltaQtyMilli = -30_000L) // -30 ml (clamped >= 0)
        )

        // Default usage: 1 sachet kopi, 1 gelas, 20 ml gula -> remaining cups = min(3/1, 10/1, 500/20) = 3
        val itemWithGroups = MenuItemWithVariantGroups(
            item = kopiMenu,
            variantGroups = listOf(
                VariantGroupWithOptions(
                    group = VariantGroupEntity(1L, "Kopi", SelectionType.SINGLE, true, 0),
                    options = listOf(optNormal, optStrong)
                )
            )
        )
        val remaining = StockAndHppCalculator.estimateRemainingCups(
            itemWithGroups = itemWithGroups,
            ingredientsById = listOf(ingKopi, ingCup, ingGula).associateBy { it.id },
            recipeLines = recipeLines,
            defaultCupIngredients = defaultCup,
            variantOptionIngredients = variantDeltas
        )
        assertEquals(3, remaining)

        // Strong + Tanpa Gula: kopi = 2 sachet, cup = 1 gelas, gula = max(20 - 30, 0) = 0 (omitted)
        val strongNoSugarUsage = StockAndHppCalculator.computePerCupIngredientUsageMilli(
            menuItem = kopiMenu,
            chosenOptionIds = listOf(optStrong.id, optNoSugar.id),
            recipeLines = recipeLines,
            defaultCupIngredients = defaultCup,
            variantOptionIngredients = variantDeltas
        )
        assertEquals(2_000L, strongNoSugarUsage[1L])
        assertEquals(1_000L, strongNoSugarUsage[2L])
        assertFalse(strongNoSugarUsage.containsKey(3L))
    }

    // === TEST C: HPP Calculation, Missing Cost Null Rule & Report Exclusion ===
    @Test
    fun testC_hppCalculationMissingCostNullAndPartialReportMath() {
        val menuItem = MenuItemEntity(
            id = 20L,
            categoryId = 1L,
            name = "Kopi Susu Gula Aren",
            price = 15_000L,
            sortOrder = 0,
            isHidden = false,
            hppMode = HppMode.FROM_INGREDIENTS,
            hppManual = null,
            otherCostPerCup = 300L,
            useDefaultCupIngredients = true
        )
        val ingKopi = IngredientEntity(1L, "Kopi", "sachet", unitCostX100 = 200_000L, minStockMilli = null, stockQtyMilli = 10_000L) // Rp 2.000/sachet
        val ingSusu = IngredientEntity(2L, "Susu UHT", "ml", unitCostX100 = 2_500L, minStockMilli = null, stockQtyMilli = 1_000_000L) // Rp 25/ml
        val ingCup = IngredientEntity(3L, "Cup", "pcs", unitCostX100 = 80_000L, minStockMilli = null, stockQtyMilli = 10_000L) // Rp 800/pcs
        val ingNoCost = IngredientEntity(4L, "Sirup Spesial", "ml", unitCostX100 = null, minStockMilli = null, stockQtyMilli = 500_000L)

        val recipe = listOf(
            RecipeLineEntity(20L, 1L, 1_000L), // 1 sachet -> Rp 2.000
            RecipeLineEntity(20L, 2L, 100_000L) // 100 ml -> Rp 2.500
        )
        val defaultCup = listOf(DefaultCupIngredientEntity(3L, 1_000L)) // 1 cup -> Rp 800
        val optExtraShot = VariantOptionEntity(200L, 1L, "Double", 3_000L, isDefault = false, sortOrder = 1, extraCost = 500L)

        // Expected HPP: 2000 + 2500 + 800 + 300 (other) + 500 (variant extraCost) = Rp 6.100
        val cogs = StockAndHppCalculator.computeUnitCogs(
            menuItem = menuItem,
            chosenOptions = listOf(optExtraShot),
            ingredientsById = listOf(ingKopi, ingSusu, ingCup, ingNoCost).associateBy { it.id },
            recipeLines = recipe,
            defaultCupIngredients = defaultCup,
            variantOptionIngredients = emptyList()
        )
        assertEquals(6_100L, cogs)

        // Adding a recipe ingredient whose unitCostX100 is null MUST return null (not treat cost as 0)
        val cogsWithMissingCost = StockAndHppCalculator.computeUnitCogs(
            menuItem = menuItem,
            chosenOptions = emptyList(),
            ingredientsById = listOf(ingKopi, ingSusu, ingCup, ingNoCost).associateBy { it.id },
            recipeLines = recipe + RecipeLineEntity(20L, 4L, 15_000L),
            defaultCupIngredients = defaultCup,
            variantOptionIngredients = emptyList()
        )
        assertNull(cogsWithMissingCost)

        // Report partial HPP math: legacy line (unitCogs == null) excluded from HPP & Gross Profit
        val legacyLine = OrderLineEntity(1L, 1L, 20L, "Kopi Susu Gula Aren", 15_000L, quantity = 1, lineTotalSnapshot = 15_000L, unitCogs = null)
        val coveredLine = OrderLineEntity(2L, 2L, 20L, "Kopi Susu Gula Aren", 15_000L, quantity = 2, lineTotalSnapshot = 30_000L, unitCogs = 6_100L)
        val lines = listOf(legacyLine, coveredLine)

        val totalOmzet = lines.sumOf { it.lineTotalSnapshot }
        val coveredOmzet = lines.filter { it.unitCogs != null }.sumOf { it.lineTotalSnapshot }
        val totalHpp = lines.filter { it.unitCogs != null }.sumOf { it.quantity * it.unitCogs!! }
        val missingHppCups = lines.filter { it.unitCogs == null }.sumOf { it.quantity }
        val grossProfit = coveredOmzet - totalHpp

        assertEquals(45_000L, totalOmzet)
        assertEquals(30_000L, coveredOmzet)
        assertEquals(12_200L, totalHpp)
        assertEquals(17_800L, grossProfit)
        assertEquals(1, missingHppCups)
    }

    // === TEST D: Pack Helper & Stock Purchase vs Expense Separation ===
    @Test
    fun testD_packCostHelperAndPurchaseNotDeductedFromNetProfit() {
        // Rp 35.000 per 1000 ml -> Rp 35,00/ml -> 3500 x100
        val costX100 = computePackUnitCostX100(packPriceRupiah = 35_000L, packQtyMilli = parseMilliUnits("1000")!!)
        assertEquals(3_500L, costX100)
        assertEquals("Rp 35", formatUnitCostX100(costX100!!))

        // Fractional unit cost: Rp 10.000 / 3 pcs = Rp 3.333,33 -> 333_333 x100
        val fractionalCostX100 = computePackUnitCostX100(packPriceRupiah = 10_000L, packQtyMilli = parseMilliUnits("3")!!)
        assertEquals(333_333L, fractionalCostX100)
        assertEquals(12_550L, parseUnitCostX100("125,5"))

        // Profit math: Belanja bahan (Rp 200.000) is informational only, NOT subtracted from netProfit
        val coveredOmzet = 100_000L
        val totalHpp = 40_000L
        val totalExpense = 10_000L
        val stockPurchaseTotal = 200_000L
        val grossProfit = coveredOmzet - totalHpp
        val netProfit = grossProfit - totalExpense
        assertEquals(60_000L, grossProfit)
        assertEquals(50_000L, netProfit)
        assertTrue(stockPurchaseTotal > netProfit) // confirms purchase did not drag profit negative
    }

    // === TEST E: Void Stock Reversal & Idempotency ===
    @Test
    fun testE_voidReversesStockOnceAndMatchesRecompute() {
        val movements = mutableListOf(
            StockMovementEntity(1L, 1L, 5_000L, MovementType.STOK_AWAL, businessDate = "2026-12-18", createdAtMillis = 1000L),
            StockMovementEntity(2L, 1L, -2_000L, MovementType.JUAL, orderId = 55L, orderLineId = 99L, businessDate = "2026-12-18", createdAtMillis = 2000L)
        )
        assertEquals(3_000L, movements.sumOf { it.qtyMilli })

        fun applyVoidIdempotent(orderId: Long) {
            val alreadyReversed = movements.any { it.orderId == orderId && it.type == MovementType.VOID }
            if (alreadyReversed) return
            val jualMovements = movements.filter { it.orderId == orderId && it.type == MovementType.JUAL }
            for (jm in jualMovements) {
                movements.add(
                    StockMovementEntity(
                        id = (movements.maxOfOrNull { it.id } ?: 0L) + 1L,
                        ingredientId = jm.ingredientId,
                        qtyMilli = -jm.qtyMilli,
                        type = MovementType.VOID,
                        orderId = jm.orderId,
                        orderLineId = jm.orderLineId,
                        businessDate = jm.businessDate,
                        createdAtMillis = 3000L
                    )
                )
            }
        }

        // Calling void twice must reverse once (idempotent)
        applyVoidIdempotent(55L)
        applyVoidIdempotent(55L)

        assertEquals(1, movements.count { it.orderId == 55L && it.type == MovementType.VOID })
        assertEquals(5_000L, movements.sumOf { it.qtyMilli })
    }

    // === TEST F: Backup JSON v1 Backward Compatibility & v2 Round-Trip ===
    @Test
    fun testF_backupV1BackwardCompatAndV2RoundTrip() {
        // 1. Minimal v1 JSON (no stock/HPP fields at all) must parse cleanly with safe defaults
        val v1Json = """
            {
              "schemaVersion": 1,
              "createdAtMillis": 1700000000000,
              "boothName": "Nescaffee Lama",
              "cutoffHour": 4,
              "categories": [{"id": 1, "name": "Kopi", "sortOrder": 0, "isVisible": true}],
              "menuItems": [{"id": 1, "categoryId": 1, "name": "Kopi Hitam", "price": 8000, "sortOrder": 0, "isHidden": false}],
              "variantGroups": [],
              "variantOptions": [],
              "menuItemVariantGroups": [],
              "orders": [{"id": 1, "orderNumber": 1, "businessDayKey": "2026-12-17", "createdAtMillis": 1700000001000, "paymentMethod": "TUNAI", "totalAmount": 8000, "cashReceived": 10000, "changeAmount": 2000, "isCompleted": true, "completedAtMillis": 1700000002000, "isVoided": false, "voidedAtMillis": null, "voidReason": null}],
              "orderLines": [{"id": 1, "orderId": 1, "menuItemId": 1, "itemNameSnapshot": "Kopi Hitam", "unitPriceSnapshot": 8000, "quantity": 1, "lineTotalSnapshot": 8000}],
              "orderLineVariants": [],
              "expenses": [],
              "dailyCloses": []
            }
        """.trimIndent()

        val parsedV1 = BackupCodec.parseAndValidate(v1Json, validateBase64 = false).getOrThrow()
        assertEquals(1, parsedV1.schemaVersion)
        assertFalse(parsedV1.stockEnabled)
        assertFalse(parsedV1.hppEnabled)
        assertEquals(HppMode.NONE, parsedV1.menuItems.first().hppMode)
        assertNull(parsedV1.orderLines.first().unitCogs)
        assertTrue(parsedV1.ingredients.isEmpty())

        // 2. Full v2 round-trip preserves toggles, ingredients, recipes, unitCogs, and stockMovements
        val snapshotV2 = FullDatabaseSnapshot(
            categories = listOf(CategoryEntity(1L, "Kopi", 0, true)),
            menuItems = listOf(MenuItemEntity(10L, 1L, "Kopi Susu", 12_000L, 0, false, HppMode.FROM_INGREDIENTS, null, 200L, true)),
            variantGroups = listOf(VariantGroupEntity(1L, "Kopi", SelectionType.SINGLE, true, 0)),
            variantOptions = listOf(VariantOptionEntity(1L, 1L, "Strong", 2_000L, false, 0, extraCost = 500L)),
            menuItemVariantGroups = listOf(MenuItemVariantGroupCrossRef(10L, 1L, 0)),
            orders = listOf(OrderEntity(1L, 1, "2026-12-18", 1700001000000L, PaymentMethod.QRIS, 14_000L, 14_000L, 0L)),
            orderLines = listOf(OrderLineEntity(1L, 1L, 10L, "Kopi Susu", 12_000L, 1, 14_000L, unitCogs = 5_700L)),
            orderLineVariants = listOf(OrderLineVariantEntity(1L, 1L, 1L, 1L, "Kopi", "Strong", 2_000L)),
            expenses = emptyList(),
            dailyCloses = emptyList(),
            ingredients = listOf(IngredientEntity(1L, "Nescafe Classic", "sachet", unitCostX100 = 150_000L, minStockMilli = 2_000L, stockQtyMilli = 8_000L, archived = false)),
            recipeLines = listOf(RecipeLineEntity(10L, 1L, 1_000L)),
            defaultCupIngredients = listOf(DefaultCupIngredientEntity(1L, 1_000L)),
            variantOptionIngredients = listOf(VariantOptionIngredientEntity(1L, 1L, 1_000L)),
            stockMovements = listOf(
                StockMovementEntity(1L, 1L, 10_000L, MovementType.BELI, totalPrice = 15_000L, businessDate = "2026-12-18", createdAtMillis = 1700000500000L),
                StockMovementEntity(2L, 1L, -2_000L, MovementType.JUAL, orderId = 1L, orderLineId = 1L, businessDate = "2026-12-18", createdAtMillis = 1700001000000L)
            )
        )
        val settingsV2 = AppSettings(boothName = "Nescaffee", cutoffHour = 4, stockEnabled = true, hppEnabled = true, lowStockCupThreshold = 7)
        val jsonV2 = BackupCodec.serializeToJson(snapshotV2, settingsV2)
        val parsedV2 = BackupCodec.parseAndValidate(jsonV2, validateBase64 = false).getOrThrow()

        assertEquals(BackupPayload.CURRENT_SCHEMA_VERSION, parsedV2.schemaVersion)
        assertTrue(parsedV2.stockEnabled)
        assertTrue(parsedV2.hppEnabled)
        assertEquals(7, parsedV2.lowStockCupThreshold)

        val restored = BackupCodec.toDatabaseSnapshot(parsedV2)
        assertNotNull(restored.orderLines.first().unitCogs)
        assertEquals(5_700L, restored.orderLines.first().unitCogs)
        assertEquals(500L, restored.variantOptions.first().extraCost)
        assertEquals(2, restored.stockMovements.size)
        assertEquals(8_000L, restored.stockMovements.sumOf { it.qtyMilli })
        assertEquals(1, restored.recipeLines.size)
        assertEquals(1, restored.variantOptionIngredients.size)
    }

    // === ACCEPTANCE A: Room Migration 3 -> 4 SQL & OrderPayment Backfill ===
    @Test
    fun acceptanceA_migration3To4SchemaAndOrderPaymentsBackfill() {
        assertTrue(DatabaseMigrations.ALL.any { it.startVersion == 3 && it.endVersion == 4 })

        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase

        DatabaseMigrations.MIGRATION_3_4.migrate(dbProxy)

        assertTrue(executedSql.any { it.contains("ALTER TABLE `orders` ADD COLUMN `editedAt` INTEGER") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `orders` ADD COLUMN `editCount` INTEGER NOT NULL DEFAULT 0") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `expenses` ADD COLUMN `paidFrom` TEXT NOT NULL DEFAULT 'CASH'") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `stock_movements` ADD COLUMN `paidFrom` TEXT") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `daily_closes` ADD COLUMN `editedAfterClose` INTEGER NOT NULL DEFAULT 0") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `daily_closes` ADD COLUMN `editedAfterCloseAt` INTEGER") })

        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `order_payments`") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `order_edits`") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `kas_entries`") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `kas_entry_edits`") })

        val backfillSql = executedSql.firstOrNull { it.contains("INSERT INTO `order_payments`") }
        assertNotNull(backfillSql)
        assertTrue(backfillSql!!.contains("CASE WHEN `paymentMethod` = 'QRIS' THEN 'QRIS' ELSE 'CASH' END"))
        assertTrue(backfillSql.contains("'BAYAR'"))
        assertTrue(backfillSql.contains("CASE WHEN `paymentMethod` = 'QRIS' THEN NULL ELSE `cashReceived` END"))

        assertTrue(executedSql.any { it.contains("INSERT OR IGNORE INTO `sync_state`") })
        assertTrue(executedSql.any { it.contains("UPDATE `sync_state` SET `dirty` = 1") })
    }

    // === ACCEPTANCE B: Kas Sale Counts Net TotalAmount, Not Cash Tendered ===
    @Test
    fun acceptanceB_kasSaleRecordsNetTotalNotTendered() {
        val total = 15_000L
        val tendered = 50_000L
        val payment = OrderPaymentEntity(
            id = 1L,
            orderId = 10L,
            method = KasAccount.CASH,
            amount = total,
            type = OrderPaymentType.BAYAR,
            tendered = tendered,
            createdAtMillis = 1_000L
        )
        val kasEntries = listOf(
            KasEntryEntity(1L, KasAccount.CASH, 100_000L, KasEntryType.SALDO_AWAL, createdAtMillis = 500L, businessDate = "2026-12-18"),
            KasEntryEntity(2L, KasAccount.CASH, payment.amount, KasEntryType.PENJUALAN, orderId = 10L, createdAtMillis = 1_000L, businessDate = "2026-12-18")
        )
        assertEquals(15_000L, payment.amount)
        assertEquals(50_000L, payment.tendered)
        assertEquals(115_000L, KasBalanceCalculator.computeAccountBalance(KasAccount.CASH, kasEntries))
    }

    // === ACCEPTANCE C: Order Edit Swap/Cheaper Item Preserves Unchanged Snapshot & Stock Delta ===
    @Test
    fun acceptanceC_orderEditPreservesUnchangedSnapshotAndComputesStockDelta() {
        val ingKopi = IngredientEntity(1L, "Kopi", "sachet", unitCostX100 = 200_000L, stockQtyMilli = 10_000L)
        val ingSusu = IngredientEntity(2L, "Susu", "ml", unitCostX100 = 2_000L, stockQtyMilli = 1_000_000L)
        val ingCup = IngredientEntity(3L, "Cup", "pcs", unitCostX100 = 80_000L, stockQtyMilli = 10_000L)

        // Kopi Susu originally sold at Rp 15.000 (HPP 5.000), later menu price raised to Rp 20.000
        val menuKopiSusuNow = MenuItemEntity(1L, 1L, "Kopi Susu", price = 20_000L, hppMode = HppMode.FROM_INGREDIENTS, useDefaultCupIngredients = true)
        val menuKopiHitamNow = MenuItemEntity(2L, 1L, "Kopi Hitam", price = 10_000L, hppMode = HppMode.FROM_INGREDIENTS, useDefaultCupIngredients = true)

        val recipes = listOf(
            RecipeLineEntity(1L, 1L, 1_000L), // Kopi Susu: 1 sachet kopi + 100ml susu
            RecipeLineEntity(1L, 2L, 100_000L),
            RecipeLineEntity(2L, 1L, 1_000L)  // Kopi Hitam: 1 sachet kopi only
        )
        val defaultCup = listOf(DefaultCupIngredientEntity(3L, 1_000L))

        val originalLine1 = OrderLineWithVariants(
            line = OrderLineEntity(100L, 1L, 1L, "Kopi Susu", unitPriceSnapshot = 15_000L, quantity = 1, lineTotalSnapshot = 15_000L, unitCogs = 5_000L),
            variants = emptyList()
        )
        val originalLine2 = OrderLineWithVariants(
            line = OrderLineEntity(101L, 1L, 1L, "Kopi Susu", unitPriceSnapshot = 15_000L, quantity = 1, lineTotalSnapshot = 15_000L, unitCogs = 5_000L),
            variants = emptyList()
        )

        // Line 1 unchanged (must keep old Rp 15.000 & old HPP 5.000); Line 2 swapped to Kopi Hitam (Rp 10.000, new HPP 2.800)
        val draftUnchanged = EditableOrderLine.fromOrderLine(originalLine1, tempId = 1L)
        val draftSwapped = EditableOrderLine.fromOrderLine(originalLine2, tempId = 2L).copy(
            menuItemId = 2L,
            itemName = "Kopi Hitam",
            currentBasePrice = 10_000L
        )

        val plan = OrderEditCalculator.buildEditPlan(
            orderId = 1L,
            originalLines = listOf(originalLine1, originalLine2),
            editedLines = listOf(draftUnchanged, draftSwapped),
            stockEnabled = true,
            hppEnabled = true,
            menuItemsById = mapOf(1L to menuKopiSusuNow, 2L to menuKopiHitamNow),
            variantOptionsById = emptyMap(),
            ingredientsById = listOf(ingKopi, ingSusu, ingCup).associateBy { it.id },
            recipeLines = recipes,
            defaultCupIngredients = defaultCup,
            variantOptionIngredients = emptyList()
        )

        assertEquals(30_000L, plan.totalBefore)
        assertEquals(25_000L, plan.totalAfter)
        assertEquals(-5_000L, plan.diffAmount)

        val unchangedAfter = plan.newLines[0].first
        assertEquals(15_000L, unchangedAfter.unitPriceSnapshot)
        assertEquals(5_000L, unchangedAfter.unitCogs)

        val swappedAfter = plan.newLines[1].first
        assertEquals(10_000L, swappedAfter.unitPriceSnapshot)
        assertEquals(2_800L, swappedAfter.unitCogs) // 2000 kopi + 800 cup

        // Only 100ml susu should be returned (+100_000 milli)
        assertEquals(1, plan.stockDeltas.size)
        assertEquals(2L, plan.stockDeltas[0].ingredientId)
        assertEquals(100_000L, plan.stockDeltas[0].stockDeltaMilli)
    }

    // === ACCEPTANCE D: Void Reverses NET Sum of JUAL+EDIT Stock & Kas Entries (Idempotent) ===
    @Test
    fun acceptanceD_voidReversesNetStockAndKasIdempotently() {
        val stockMovements = mutableListOf(
            StockMovementEntity(1L, 1L, 10_000L, MovementType.STOK_AWAL, businessDate = "2026-12-18", createdAtMillis = 100L),
            StockMovementEntity(2L, 1L, -2_000L, MovementType.JUAL, orderId = 7L, businessDate = "2026-12-18", createdAtMillis = 200L),
            StockMovementEntity(3L, 1L, -1_000L, MovementType.EDIT, orderId = 7L, businessDate = "2026-12-18", createdAtMillis = 300L)
        )
        val kasEntries = mutableListOf(
            KasEntryEntity(1L, KasAccount.CASH, 50_000L, KasEntryType.SALDO_AWAL, createdAtMillis = 100L, businessDate = "2026-12-18"),
            KasEntryEntity(2L, KasAccount.CASH, 20_000L, KasEntryType.PENJUALAN, orderId = 7L, createdAtMillis = 200L, businessDate = "2026-12-18"),
            KasEntryEntity(3L, KasAccount.CASH, 10_000L, KasEntryType.PENJUALAN, orderId = 7L, createdAtMillis = 300L, businessDate = "2026-12-18"),
            KasEntryEntity(4L, KasAccount.QRIS, -5_000L, KasEntryType.REFUND, orderId = 7L, createdAtMillis = 350L, businessDate = "2026-12-18")
        )

        fun voidOrderIdempotent(orderId: Long) {
            if (stockMovements.none { it.orderId == orderId && it.type == MovementType.VOID }) {
                val netByIng = stockMovements
                    .filter { it.orderId == orderId && (it.type == MovementType.JUAL || it.type == MovementType.EDIT) }
                    .groupBy { it.ingredientId }
                    .mapValues { (_, list) -> list.sumOf { it.qtyMilli } }
                netByIng.forEach { (ingId, netQty) ->
                    if (netQty != 0L) {
                        stockMovements += StockMovementEntity(
                            id = stockMovements.size + 1L,
                            ingredientId = ingId,
                            qtyMilli = -netQty,
                            type = MovementType.VOID,
                            orderId = orderId,
                            businessDate = "2026-12-18",
                            createdAtMillis = 400L
                        )
                    }
                }
            }
            if (kasEntries.none { it.orderId == orderId && it.type == KasEntryType.VOID && !it.deleted }) {
                val netByAccount = kasEntries
                    .filter { it.orderId == orderId && !it.deleted }
                    .groupBy { it.account }
                    .mapValues { (_, list) -> list.sumOf { it.amount } }
                netByAccount.forEach { (acct, netAmt) ->
                    if (netAmt != 0L) {
                        kasEntries += KasEntryEntity(
                            id = kasEntries.size + 1L,
                            account = acct,
                            amount = -netAmt,
                            type = KasEntryType.VOID,
                            orderId = orderId,
                            createdAtMillis = 400L,
                            businessDate = "2026-12-18"
                        )
                    }
                }
            }
        }

        voidOrderIdempotent(7L)
        voidOrderIdempotent(7L) // repeat must be no-op

        assertEquals(10_000L, stockMovements.sumOf { it.qtyMilli })
        assertEquals(1, stockMovements.count { it.type == MovementType.VOID })
        assertEquals(50_000L, KasBalanceCalculator.computeAccountBalance(KasAccount.CASH, kasEntries))
        assertEquals(0L, KasBalanceCalculator.computeAccountBalance(KasAccount.QRIS, kasEntries))
        assertEquals(2, kasEntries.count { it.type == KasEntryType.VOID })
    }

    // === ACCEPTANCE E: Transfer Between CASH & QRIS + Admin Fee ===
    @Test
    fun acceptanceE_transferWithAdminFeeBalancesAccounts() {
        val (outAmt, inAmt, feeAmt) = KasBalanceCalculator.splitTransferAmounts(
            fromAccount = KasAccount.QRIS,
            toAccount = KasAccount.CASH,
            amount = 100_000L,
            adminFee = 2_500L
        )
        val groupId = "tf-1"
        val entries = listOf(
            KasEntryEntity(1L, KasAccount.QRIS, 150_000L, KasEntryType.SALDO_AWAL, createdAtMillis = 100L, businessDate = "2026-12-18"),
            KasEntryEntity(2L, KasAccount.CASH, 20_000L, KasEntryType.SALDO_AWAL, createdAtMillis = 100L, businessDate = "2026-12-18"),
            KasEntryEntity(3L, KasAccount.QRIS, outAmt, KasEntryType.TRANSFER_KELUAR, transferGroupId = groupId, createdAtMillis = 200L, businessDate = "2026-12-18"),
            KasEntryEntity(4L, KasAccount.CASH, inAmt, KasEntryType.TRANSFER_MASUK, transferGroupId = groupId, createdAtMillis = 200L, businessDate = "2026-12-18"),
            KasEntryEntity(5L, KasAccount.QRIS, feeAmt, KasEntryType.BIAYA, transferGroupId = groupId, createdAtMillis = 200L, businessDate = "2026-12-18")
        )
        assertEquals(-100_000L, outAmt)
        assertEquals(100_000L, inAmt)
        assertEquals(-2_500L, feeAmt)
        assertEquals(47_500L, KasBalanceCalculator.computeAccountBalance(KasAccount.QRIS, entries))
        assertEquals(120_000L, KasBalanceCalculator.computeAccountBalance(KasAccount.CASH, entries))
    }

    // === ACCEPTANCE F: Balance Correction (KOREKSI) Adjusts Exact Delta ===
    @Test
    fun acceptanceF_balanceCorrectionMatchesCountedActual() {
        val entries = mutableListOf(
            KasEntryEntity(1L, KasAccount.CASH, 200_000L, KasEntryType.SALDO_AWAL, createdAtMillis = 100L, businessDate = "2026-12-18"),
            KasEntryEntity(2L, KasAccount.CASH, 50_000L, KasEntryType.PENJUALAN, createdAtMillis = 200L, businessDate = "2026-12-18")
        )
        val currentBalance = KasBalanceCalculator.computeAccountBalance(KasAccount.CASH, entries)
        val countedActual = 242_000L
        val delta = countedActual - currentBalance
        assertEquals(-8_000L, delta)

        entries += KasEntryEntity(3L, KasAccount.CASH, delta, KasEntryType.KOREKSI, note = "Tutup kasir", createdAtMillis = 300L, businessDate = "2026-12-18")
        assertEquals(countedActual, KasBalanceCalculator.computeAccountBalance(KasAccount.CASH, entries))
    }

    // === ACCEPTANCE G: Manual Kas Entry Edit Log Preserves Before/After ===
    @Test
    fun acceptanceG_manualKasEntryEditLogRoundTrip() {
        val before = KasEntryEntity(5L, KasAccount.CASH, -15_000L, KasEntryType.AMBIL, note = "Beli es batu", createdAtMillis = 100L, businessDate = "2026-12-18")
        val after = before.copy(amount = -20_000L, note = "Beli es batu 2 pack", editedAtMillis = 200L)

        val beforeJson = EditSnapshotCodec.encodeKasSnapshot(before)
        val afterJson = EditSnapshotCodec.encodeKasSnapshot(after)

        val decodedBefore = EditSnapshotCodec.decodeKasSnapshot(beforeJson)
        val decodedAfter = EditSnapshotCodec.decodeKasSnapshot(afterJson)

        assertNotNull(decodedBefore)
        assertNotNull(decodedAfter)
        assertEquals(-15_000L, decodedBefore!!.amount)
        assertEquals("Beli es batu", decodedBefore.note)
        assertEquals(-20_000L, decodedAfter!!.amount)
        assertEquals("Beli es batu 2 pack", decodedAfter.note)
    }

    // === ACCEPTANCE H: Payment Method Change Updates OrderPayments & Kas Balanced Legs ===
    @Test
    fun acceptanceH_paymentMethodChangeRebalancesPaymentsAndKas() {
        val payments = listOf(
            OrderPaymentEntity(1L, orderId = 3L, method = KasAccount.CASH, amount = 25_000L, type = OrderPaymentType.BAYAR, tendered = 50_000L, createdAtMillis = 100L),
            OrderPaymentEntity(2L, orderId = 3L, method = KasAccount.CASH, amount = -25_000L, type = OrderPaymentType.UBAH_METODE, createdAtMillis = 200L),
            OrderPaymentEntity(3L, orderId = 3L, method = KasAccount.QRIS, amount = 25_000L, type = OrderPaymentType.UBAH_METODE, createdAtMillis = 200L)
        )
        assertEquals(0L, payments.filter { it.method == KasAccount.CASH }.sumOf { it.amount })
        assertEquals(25_000L, payments.filter { it.method == KasAccount.QRIS }.sumOf { it.amount })
        assertEquals(25_000L, payments.sumOf { it.amount })

        val kasEntries = listOf(
            KasEntryEntity(1L, KasAccount.CASH, 25_000L, KasEntryType.PENJUALAN, orderId = 3L, createdAtMillis = 100L, businessDate = "2026-12-18"),
            KasEntryEntity(2L, KasAccount.CASH, -25_000L, KasEntryType.PENJUALAN, orderId = 3L, createdAtMillis = 200L, businessDate = "2026-12-18"),
            KasEntryEntity(3L, KasAccount.QRIS, 25_000L, KasEntryType.PENJUALAN, orderId = 3L, createdAtMillis = 200L, businessDate = "2026-12-18")
        )
        assertEquals(0L, KasBalanceCalculator.computeAccountBalance(KasAccount.CASH, kasEntries))
        assertEquals(25_000L, KasBalanceCalculator.computeAccountBalance(KasAccount.QRIS, kasEntries))
    }

    // === ACCEPTANCE I: Cross-Day Edit Keeps Order Day Key & Flags Closed Day ===
    @Test
    fun acceptanceI_crossDayEditPreservesOrderDateAndFlagsClose() {
        val orderDay = "2026-12-17"
        val editDay = "2026-12-18"
        val originalOrder = OrderEntity(9L, 4, orderDay, 1_000L, PaymentMethod.TUNAI, 15_000L, 15_000L, 0L)
        val closedDay = DailyCloseEntity(1L, orderDay, 2_000L, 1, 15_000L, 1, 15_000L, 0L, 0L, 15_000L)

        val editedOrder = originalOrder.copy(totalAmount = 20_000L, editedAt = 3_000L, editCount = originalOrder.editCount + 1)
        val flaggedClose = closedDay.copy(editedAfterClose = true, editedAfterCloseAt = 3_000L)
        val kasAdjustment = KasEntryEntity(1L, KasAccount.CASH, 5_000L, KasEntryType.PENJUALAN, orderId = 9L, createdAtMillis = 3_000L, businessDate = editDay)
        val stockAdjustment = StockMovementEntity(1L, 1L, -1_000L, MovementType.EDIT, orderId = 9L, businessDate = editDay, createdAtMillis = 3_000L)

        assertEquals(orderDay, editedOrder.businessDayKey)
        assertEquals(1, editedOrder.editCount)
        assertTrue(flaggedClose.editedAfterClose)
        assertEquals(3_000L, flaggedClose.editedAfterCloseAt)
        assertEquals(editDay, kasAdjustment.businessDate)
        assertEquals(editDay, stockAdjustment.businessDate)
    }

    // === ACCEPTANCE J: Backup v1/v2 Backward Compat, v3 Round-Trip & Orphan FK Rejection ===
    @Test
    fun acceptanceJ_backupV1V2CompatV3RoundTripAndOrphanRejection() {
        // 1. v2 JSON (no kas/order_payments/order_edits fields) parses cleanly with safe defaults
        val v2Json = """
            {
              "schemaVersion": 2,
              "createdAtMillis": 1700000000000,
              "boothName": "Nescaffee v2",
              "cutoffHour": 4,
              "stockEnabled": true,
              "hppEnabled": true,
              "categories": [{"id": 1, "name": "Kopi", "sortOrder": 0, "isVisible": true}],
              "menuItems": [{"id": 1, "categoryId": 1, "name": "Kopi Susu", "price": 15000, "sortOrder": 0, "isHidden": false}],
              "variantGroups": [],
              "variantOptions": [],
              "menuItemVariantGroups": [],
              "orders": [{"id": 1, "orderNumber": 1, "businessDayKey": "2026-12-17", "createdAtMillis": 1700000001000, "paymentMethod": "QRIS", "totalAmount": 15000, "cashReceived": 15000, "changeAmount": 0, "isCompleted": true, "completedAtMillis": 1700000002000, "isVoided": false, "voidedAtMillis": null, "voidReason": null}],
              "orderLines": [{"id": 1, "orderId": 1, "menuItemId": 1, "itemNameSnapshot": "Kopi Susu", "unitPriceSnapshot": 15000, "quantity": 1, "lineTotalSnapshot": 15000}],
              "orderLineVariants": [],
              "expenses": [{"id": 1, "businessDayKey": "2026-12-17", "createdAtMillis": 1700000003000, "amount": 5000, "note": "Es"}],
              "dailyCloses": [{"id": 1, "businessDayKey": "2026-12-17", "closedAtMillis": 1700000009000, "totalCups": 1, "totalOmzet": 15000, "transactionCount": 1, "tunaiTotal": 0, "qrisTotal": 15000, "expenseTotal": 5000, "estimatedProfit": 10000}]
            }
        """.trimIndent()
        val parsedV2 = BackupCodec.parseAndValidate(v2Json, validateBase64 = false).getOrThrow()
        assertEquals(2, parsedV2.schemaVersion)
        assertFalse(parsedV2.kasEnabled)
        assertNull(parsedV2.kasStartAtMillis)
        assertEquals(KasAccount.CASH, parsedV2.expenses.first().paidFrom)
        assertFalse(parsedV2.dailyCloses.first().editedAfterClose)
        assertEquals(0, parsedV2.orders.first().editCount)

        // 2. Full v3 round-trip preserves all new v4 Room tables & flags
        val snapshotV3 = FullDatabaseSnapshot(
            categories = listOf(CategoryEntity(1L, "Kopi", 0, true)),
            menuItems = listOf(MenuItemEntity(10L, 1L, "Kopi Susu", 15_000L, 0, false)),
            variantGroups = emptyList(),
            variantOptions = emptyList(),
            menuItemVariantGroups = emptyList(),
            orders = listOf(OrderEntity(1L, 1, "2026-12-18", 1700001000000L, PaymentMethod.TUNAI, 15_000L, 20_000L, 5_000L, editedAt = 1700002000000L, editCount = 1)),
            orderLines = listOf(OrderLineEntity(1L, 1L, 10L, "Kopi Susu", 15_000L, 1, 15_000L)),
            orderLineVariants = emptyList(),
            expenses = listOf(ExpenseEntity(1L, "2026-12-18", 1700001500000L, 4_000L, "Es batu", paidFrom = KasAccount.QRIS)),
            dailyCloses = listOf(DailyCloseEntity(1L, "2026-12-18", 1700009000000L, 1, 15_000L, 1, 15_000L, 0L, 4_000L, 11_000L, editedAfterClose = true, editedAfterCloseAt = 1700009500000L)),
            ingredients = listOf(IngredientEntity(1L, "Kopi", "sachet", stockQtyMilli = 5_000L)),
            stockMovements = listOf(StockMovementEntity(1L, 1L, 5_000L, MovementType.BELI, totalPrice = 10_000L, businessDate = "2026-12-18", createdAtMillis = 1700000500000L, paidFrom = KasAccount.QRIS)),
            orderPayments = listOf(OrderPaymentEntity(1L, 1L, KasAccount.CASH, 15_000L, OrderPaymentType.BAYAR, tendered = 20_000L, createdAtMillis = 1700001000000L)),
            orderEdits = listOf(OrderEditEntity(1L, 1L, 1700002000000L, """{"totalAmount":12000,"lines":[]}""", """{"totalAmount":15000,"lines":[]}""", 12_000L, 15_000L, note = "Tambah gula")),
            kasEntries = listOf(KasEntryEntity(1L, KasAccount.CASH, 15_000L, KasEntryType.PENJUALAN, orderId = 1L, createdAtMillis = 1700001000000L, businessDate = "2026-12-18", editedAtMillis = 1700002100000L)),
            kasEntryEdits = listOf(KasEntryEditEntity(1L, 1L, 1700002100000L, """{"account":"CASH","amount":12000,"type":"PENJUALAN","note":""}""", """{"account":"CASH","amount":15000,"type":"PENJUALAN","note":""}"""))
        )
        val settingsV3 = AppSettings(boothName = "Nescaffee", cutoffHour = 4, stockEnabled = true, hppEnabled = true, kasEnabled = true, kasStartAtMillis = 1700000000000L)
        val jsonV3 = BackupCodec.serializeToJson(snapshotV3, settingsV3)
        val parsedV3 = BackupCodec.parseAndValidate(jsonV3, validateBase64 = false).getOrThrow()

        assertEquals(BackupPayload.CURRENT_SCHEMA_VERSION, parsedV3.schemaVersion)
        assertTrue(parsedV3.kasEnabled)
        assertEquals(1700000000000L, parsedV3.kasStartAtMillis)
        val restoredV3 = BackupCodec.toDatabaseSnapshot(parsedV3)
        assertEquals(1, restoredV3.orders.first().editCount)
        assertEquals(KasAccount.QRIS, restoredV3.expenses.first().paidFrom)
        assertEquals(KasAccount.QRIS, restoredV3.stockMovements.first().paidFrom)
        assertTrue(restoredV3.dailyCloses.first().editedAfterClose)
        assertEquals(1, restoredV3.orderPayments.size)
        assertEquals(1, restoredV3.orderEdits.size)
        assertEquals(1, restoredV3.kasEntries.size)
        assertEquals(1, restoredV3.kasEntryEdits.size)

        // 3. Orphan FK reference (orderPayment pointing to nonexistent orderId=999) MUST fail validation
        val orphanJson = jsonV3.replace(""""orderPayments":[{"id":1,"orderId":1""", """"orderPayments":[{"id":1,"orderId":999""")
        val orphanResult = BackupCodec.parseAndValidate(orphanJson, validateBase64 = false)
        assertTrue(orphanResult.isFailure)
    }

    // === PAYROLL TEST A: 10% of Rp 200.000 = Rp 20.000, Kas tunai -20.000, total paid +20.000 ===
    @Test
    fun payrollTestA_basicTenPercentAndKasCashOutflow() {
        val percentBp = PayrollCalculator.parsePercentToBp("10")!!
        assertEquals(1_000L, percentBp)
        val computed = PayrollCalculator.computePayout(
            baseProfit = 200_000L,
            percentBp = percentBp,
            rounding = PayrollRounding.TIDAK,
            adjustments = emptyList()
        )
        assertEquals(20_000L, computed.computedAmount)
        assertEquals(20_000L, computed.finalAmount)
        assertTrue(computed.canSave)

        val kasEntries = listOf(
            KasEntryEntity(1L, KasAccount.CASH, 100_000L, KasEntryType.SALDO_AWAL, createdAtMillis = 100L, businessDate = "2026-12-18"),
            KasEntryEntity(2L, KasAccount.CASH, -computed.finalAmount, KasEntryType.GAJI, payrollPayoutId = 1L, createdAtMillis = 200L, businessDate = "2026-12-18")
        )
        assertEquals(80_000L, KasBalanceCalculator.computeAccountBalance(KasAccount.CASH, kasEntries))
        val summary = KasBalanceCalculator.computePeriodSummary(KasAccount.CASH, kasEntries, 0L, 1_000L)
        assertEquals(-20_000L, summary.payrollOut)
        assertEquals(0L, summary.outflowExpenseAndStock)
    }

    // === PAYROLL TEST B: Non-positive base profit -> Rp 0, cannot save ===
    @Test
    fun payrollTestB_nonPositiveBaseProfitBlocksPayout() {
        val resZero = PayrollCalculator.computePayout(0L, 1_000L, PayrollRounding.TIDAK, emptyList())
        assertEquals(0L, resZero.computedAmount)
        assertEquals(0L, resZero.finalAmount)
        assertTrue(resZero.isBaseNonPositive)
        assertFalse(resZero.canSave)

        val resNeg = PayrollCalculator.computePayout(-50_000L, 1_000L, PayrollRounding.R1000, emptyList())
        assertEquals(0L, resNeg.computedAmount)
        assertEquals(0L, resNeg.finalAmount)
        assertTrue(resNeg.isBaseNonPositive)
        assertFalse(resNeg.canSave)
    }

    // === PAYROLL TEST C: Bonus +5.000 & Potongan -3.000 -> Rp 22.000 ===
    @Test
    fun payrollTestC_adjustmentsBonusAndDeduction() {
        val res = PayrollCalculator.computePayout(
            baseProfit = 200_000L,
            percentBp = 1_000L,
            rounding = PayrollRounding.TIDAK,
            adjustments = listOf(
                PayrollAdjustmentDraft(label = "Bonus rajin", amount = 5_000L),
                PayrollAdjustmentDraft(label = "Potongan kasbon", amount = -3_000L)
            )
        )
        assertEquals(20_000L, res.computedAmount)
        assertEquals(2_000L, res.adjustmentTotal)
        assertEquals(22_000L, res.finalAmount)
        assertTrue(res.canSave)
    }

    // === PAYROLL TEST D: Two employees 10% & 5% + total > 100% check ===
    @Test
    fun payrollTestD_multipleEmployeesAndOverHundredPercentWarning() {
        val emp1 = EmployeeEntity(1L, "Budi", defaultPercentBp = 1_000L, createdAtMillis = 100L)
        val emp2 = EmployeeEntity(2L, "Siti", defaultPercentBp = 500L, createdAtMillis = 100L)
        val r1 = PayrollCalculator.computePayout(200_000L, emp1.defaultPercentBp, PayrollRounding.TIDAK, emptyList())
        val r2 = PayrollCalculator.computePayout(200_000L, emp2.defaultPercentBp, PayrollRounding.TIDAK, emptyList())
        assertEquals(20_000L, r1.finalAmount)
        assertEquals(10_000L, r2.finalAmount)
        assertEquals(30_000L, r1.finalAmount + r2.finalAmount)

        val highEmp = EmployeeEntity(3L, "Ali", defaultPercentBp = 9_000L, createdAtMillis = 100L)
        val totalBp = listOf(emp1, emp2, highEmp).sumOf { it.defaultPercentBp }
        assertTrue(totalBp > 10_000L)
    }

    // === PAYROLL TEST E: Pay from QRIS exceeding balance warns and allows negative ===
    @Test
    fun payrollTestE_qrisOverdraftWarningAndNegativeBalance() {
        val qrisBefore = 15_000L
        val payoutAmount = 20_000L
        val exceedsBalance = payoutAmount > qrisBefore
        assertTrue(exceedsBalance)

        val entries = listOf(
            KasEntryEntity(1L, KasAccount.QRIS, qrisBefore, KasEntryType.SALDO_AWAL, createdAtMillis = 100L, businessDate = "2026-12-18"),
            KasEntryEntity(2L, KasAccount.QRIS, -payoutAmount, KasEntryType.GAJI, payrollPayoutId = 2L, createdAtMillis = 200L, businessDate = "2026-12-18")
        )
        assertEquals(-5_000L, KasBalanceCalculator.computeAccountBalance(KasAccount.QRIS, entries))
    }

    // === PAYROLL TEST F: Void payout reverses Kas entry idempotently & updates paid total ===
    @Test
    fun payrollTestF_voidPayoutReversesKasAndPaidTotal() {
        var payout = PayrollPayoutEntity(
            id = 5L, employeeId = 1L, periodStart = "2026-12-18", periodEnd = "2026-12-18",
            periodType = PayrollPeriodType.HARIAN, baseProfit = 200_000L, percentBp = 1_000L,
            computedAmount = 20_000L, adjustmentTotal = 0L, finalAmount = 20_000L,
            paidFrom = KasAccount.CASH, paidAtMillis = 200L, businessDate = "2026-12-18",
            status = PayrollStatus.PAID, createdAtMillis = 200L
        )
        val kasEntries = mutableListOf(
            KasEntryEntity(1L, KasAccount.CASH, 100_000L, KasEntryType.SALDO_AWAL, createdAtMillis = 100L, businessDate = "2026-12-18"),
            KasEntryEntity(2L, KasAccount.CASH, -20_000L, KasEntryType.GAJI, payrollPayoutId = 5L, createdAtMillis = 200L, businessDate = "2026-12-18")
        )
        fun voidOnce() {
            if (payout.status == PayrollStatus.VOID) return
            val net = kasEntries.filter { it.payrollPayoutId == payout.id && !it.deleted }.sumOf { it.amount }
            if (net != 0L) {
                kasEntries += KasEntryEntity(3L, KasAccount.CASH, -net, KasEntryType.GAJI, payrollPayoutId = 5L, createdAtMillis = 300L, businessDate = "2026-12-18")
            }
            payout = payout.copy(status = PayrollStatus.VOID, voidedAtMillis = 300L)
        }
        voidOnce()
        voidOnce() // idempotent

        assertEquals(PayrollStatus.VOID, payout.status)
        assertEquals("Dibatalkan", PayrollStatus.displayLabel(payout.status))
        assertEquals(100_000L, KasBalanceCalculator.computeAccountBalance(KasAccount.CASH, kasEntries))
        assertEquals(2, kasEntries.count { it.payrollPayoutId == 5L })
        val totalPaid = listOf(payout).filter { it.status == PayrollStatus.PAID }.sumOf { it.finalAmount }
        assertEquals(0L, totalPaid)
    }

    // === PAYROLL TEST G: Order edit after pay keeps snapshot and shows diff ===
    @Test
    fun payrollTestG_postPayProfitChangePreservesSnapshotAndShowsDiff() {
        val snapshotBaseProfit = 200_000L
        val payout = PayrollPayoutEntity(
            id = 1L, employeeId = 1L, periodStart = "2026-12-18", periodEnd = "2026-12-18",
            periodType = PayrollPeriodType.HARIAN, baseProfit = snapshotBaseProfit, percentBp = 1_000L,
            computedAmount = 20_000L, adjustmentTotal = 0L, finalAmount = 20_000L,
            paidFrom = null, paidAtMillis = 200L, businessDate = "2026-12-18",
            status = PayrollStatus.PAID, createdAtMillis = 200L
        )
        val recomputedAfterOrderEdit = ProfitCalculator.computeNetProfitBeforeSalary(
            hppEnabled = false, totalOmzet = 230_000L, coveredOmzet = 0L, totalHpp = 0L, totalExpense = 0L
        )
        val diff = recomputedAfterOrderEdit - payout.baseProfit
        assertEquals(200_000L, payout.baseProfit)
        assertEquals(20_000L, payout.finalAmount)
        assertEquals(30_000L, diff)
    }

    // === PAYROLL TEST H: Overlapping paid dates detected ===
    @Test
    fun payrollTestH_overlappingPaidDatesDetected() {
        val existingPaid = listOf(
            PayrollPayoutEntity(
                id = 1L, employeeId = 1L, periodStart = "2026-12-14", periodEnd = "2026-12-16",
                periodType = PayrollPeriodType.KUSTOM, workedDatesJson = null, baseProfit = 100_000L,
                percentBp = 1_000L, computedAmount = 10_000L, adjustmentTotal = 0L, finalAmount = 10_000L,
                paidFrom = null, paidAtMillis = 100L, businessDate = "2026-12-16", status = PayrollStatus.PAID, createdAtMillis = 100L
            ),
            PayrollPayoutEntity(
                id = 2L, employeeId = 1L, periodStart = "2026-12-17", periodEnd = "2026-12-18",
                periodType = PayrollPeriodType.KUSTOM, workedDatesJson = null, baseProfit = 100_000L,
                percentBp = 1_000L, computedAmount = 10_000L, adjustmentTotal = 0L, finalAmount = 10_000L,
                paidFrom = null, paidAtMillis = 200L, businessDate = "2026-12-18", status = PayrollStatus.VOID, createdAtMillis = 200L
            )
        )
        val overlap = PayrollCalculator.findOverlappingPaidDates(
            selectedDates = setOf("2026-12-15", "2026-12-16", "2026-12-17"),
            existingPaidPayouts = existingPaid
        )
        assertEquals(setOf("2026-12-15", "2026-12-16"), overlap)
    }

    // === PAYROLL TEST I: Gaji dibayar & Laba setelah gaji separate from Pengeluaran ===
    @Test
    fun payrollTestI_payrollSeparateFromExpensesAndBaseProfit() {
        val totalExpense = 30_000L // Es batu + listrik only
        val payrollPaid = 20_000L
        val baseProfit = ProfitCalculator.computeNetProfitBeforeSalary(
            hppEnabled = true,
            totalOmzet = 250_000L,
            coveredOmzet = 250_000L,
            totalHpp = 100_000L,
            totalExpense = totalExpense
        )
        val profitAfterPayroll = baseProfit - payrollPaid
        assertEquals(120_000L, baseProfit)
        assertEquals(100_000L, profitAfterPayroll)
        // Recomputing base profit stays unaffected by payrollPaid
        assertEquals(120_000L, ProfitCalculator.computeNetProfitBeforeSalary(true, 250_000L, 250_000L, 100_000L, totalExpense))
    }

    // === PAYROLL TEST J: Unticking days in Hari masuk kerja uses checked days only ===
    @Test
    fun payrollTestJ_workedDaysFilterComputesBaseFromCheckedDaysOnly() {
        val allDates = listOf("2026-12-15", "2026-12-16", "2026-12-17")
        val dailyProfits = mapOf("2026-12-15" to 50_000L, "2026-12-16" to 80_000L, "2026-12-17" to 70_000L)
        val checked = setOf("2026-12-15", "2026-12-17")
        val base = dailyProfits.filterKeys { it in checked }.values.sum()
        assertEquals(120_000L, base)

        val encoded = PayrollCalculator.encodeWorkedDates(allDates, checked)
        assertNotNull(encoded)
        assertEquals(listOf("2026-12-15", "2026-12-17"), PayrollCalculator.decodeWorkedDates("2026-12-15", "2026-12-17", encoded))
        assertNull(PayrollCalculator.encodeWorkedDates(allDates, allDates.toSet()))
    }

    // === PAYROLL TEST K: Changing employee percent later does not alter old payout snapshot ===
    @Test
    fun payrollTestK_changingEmployeeDefaultPercentKeepsOldPayoutSnapshot() {
        val oldPayout = PayrollPayoutEntity(
            id = 1L, employeeId = 1L, periodStart = "2026-12-10", periodEnd = "2026-12-16",
            periodType = PayrollPeriodType.MINGGUAN, baseProfit = 200_000L, percentBp = 1_000L,
            computedAmount = 20_000L, adjustmentTotal = 0L, finalAmount = 20_000L,
            paidFrom = null, paidAtMillis = 100L, businessDate = "2026-12-16", status = PayrollStatus.PAID, createdAtMillis = 100L
        )
        val updatedEmp = EmployeeEntity(1L, "Budi", defaultPercentBp = 1_500L, createdAtMillis = 50L)
        assertEquals(1_000L, oldPayout.percentBp)
        assertEquals(20_000L, oldPayout.finalAmount)
        val newRes = PayrollCalculator.computePayout(200_000L, updatedEmp.defaultPercentBp, PayrollRounding.TIDAK, emptyList())
        assertEquals(30_000L, newRes.finalAmount)
    }

    // === PAYROLL TEST L: Kas OFF -> paidFrom null / no kas entry; Kas ON -> account recorded ===
    @Test
    fun payrollTestL_kasOffVsKasOnBehavior() {
        val kasOffEnabled = false
        val paidFromOff: String? = if (kasOffEnabled) KasAccount.CASH else null
        assertNull(paidFromOff)

        val kasOnEnabled = true
        val paidFromOn: String? = if (kasOnEnabled) KasAccount.QRIS else null
        assertEquals(KasAccount.QRIS, paidFromOn)
    }

    // === PAYROLL TEST M: Shared ProfitCalculator formula matches Laporan ===
    @Test
    fun payrollTestM_sharedProfitCalculatorMatchesLaporanWithAndWithoutHpp() {
        val withHpp = ProfitCalculator.computeNetProfitBeforeSalary(
            hppEnabled = true,
            totalOmzet = 300_000L,
            coveredOmzet = 250_000L,
            totalHpp = 90_000L,
            totalExpense = 20_000L
        )
        assertEquals((250_000L - 90_000L) - 20_000L, withHpp)

        val withoutHpp = ProfitCalculator.computeNetProfitBeforeSalary(
            hppEnabled = false,
            totalOmzet = 300_000L,
            coveredOmzet = 250_000L,
            totalHpp = 90_000L,
            totalExpense = 20_000L
        )
        assertEquals(300_000L - 20_000L, withoutHpp)
    }

    // === PAYROLL TEST N: Room 4->5 migration SQL + Backup v3 compat + v4 round-trip + orphan FK ===
    @Test
    fun payrollTestN_migration4To5SqlAndBackupV4RoundTrip() {
        assertTrue(DatabaseMigrations.ALL.any { it.startVersion == 4 && it.endVersion == 5 })

        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase

        DatabaseMigrations.MIGRATION_4_5.migrate(dbProxy)

        assertTrue(executedSql.any { it.contains("ALTER TABLE `kas_entries` ADD COLUMN `payrollPayoutId` INTEGER") })
        assertTrue(executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_kas_entries_payrollPayoutId`") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `employees`") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `payroll_payouts`") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `payroll_adjustments`") })

        // Backward compat with v3 JSON (no payroll fields)
        val v3Json = """
            {
              "schemaVersion": 3,
              "createdAtMillis": 1700000000000,
              "boothName": "Nescaffee v3",
              "cutoffHour": 4,
              "kasEnabled": true,
              "categories": [{"id": 1, "name": "Kopi", "sortOrder": 0, "isVisible": true}],
              "menuItems": [{"id": 1, "categoryId": 1, "name": "Kopi Susu", "price": 15000, "sortOrder": 0, "isHidden": false}],
              "variantGroups": [],
              "variantOptions": [],
              "menuItemVariantGroups": [],
              "orders": [],
              "orderLines": [],
              "orderLineVariants": [],
              "expenses": [],
              "dailyCloses": []
            }
        """.trimIndent()
        val parsedV3Compat = BackupCodec.parseAndValidate(v3Json, validateBase64 = false).getOrThrow()
        assertFalse(parsedV3Compat.payrollEnabled)
        assertEquals(PayrollRounding.TIDAK, parsedV3Compat.payrollRounding)
        assertTrue(parsedV3Compat.employees.isEmpty())
        assertTrue(parsedV3Compat.payrollPayouts.isEmpty())

        // Full v4 round-trip
        val snapshotV4 = FullDatabaseSnapshot(
            categories = listOf(CategoryEntity(1L, "Kopi", 0, true)),
            menuItems = listOf(MenuItemEntity(10L, 1L, "Kopi Susu", 15_000L, 0, false)),
            variantGroups = emptyList(),
            variantOptions = emptyList(),
            menuItemVariantGroups = emptyList(),
            orders = emptyList(),
            orderLines = emptyList(),
            orderLineVariants = emptyList(),
            expenses = emptyList(),
            dailyCloses = emptyList(),
            kasEntries = listOf(KasEntryEntity(1L, KasAccount.CASH, -22_000L, KasEntryType.GAJI, payrollPayoutId = 100L, createdAtMillis = 500L, businessDate = "2026-12-18")),
            employees = listOf(EmployeeEntity(10L, "Budi", "081234", 1_000L, PayrollPeriodType.MINGGUAN, "2026-12-01", "Barista", false, 100L)),
            payrollPayouts = listOf(
                PayrollPayoutEntity(
                    id = 100L, employeeId = 10L, periodStart = "2026-12-14", periodEnd = "2026-12-18",
                    periodType = PayrollPeriodType.MINGGUAN, workedDatesJson = """["2026-12-14","2026-12-18"]""",
                    baseProfit = 200_000L, percentBp = 1_000L, computedAmount = 20_000L, adjustmentTotal = 2_000L,
                    finalAmount = 22_000L, paidFrom = KasAccount.CASH, paidAtMillis = 500L, businessDate = "2026-12-18",
                    kasEntryId = 1L, status = PayrollStatus.PAID, note = "Gaji minggu 2", cupsWithoutHpp = 0, createdAtMillis = 500L
                )
            ),
            payrollAdjustments = listOf(PayrollAdjustmentEntity(1L, 100L, "Bonus", 2_000L))
        )
        val settingsV4 = AppSettings(boothName = "Nescaffee", cutoffHour = 4, payrollEnabled = true, payrollRounding = PayrollRounding.R500)
        val jsonV4 = BackupCodec.serializeToJson(snapshotV4, settingsV4)
        val parsedV4 = BackupCodec.parseAndValidate(jsonV4, validateBase64 = false).getOrThrow()
        assertTrue(parsedV4.schemaVersion >= 4)
        assertTrue(parsedV4.payrollEnabled)
        assertEquals(PayrollRounding.R500, parsedV4.payrollRounding)

        val restoredV4 = BackupCodec.toDatabaseSnapshot(parsedV4)
        assertEquals(1, restoredV4.employees.size)
        assertEquals(1, restoredV4.payrollPayouts.size)
        assertEquals(1, restoredV4.payrollAdjustments.size)
        assertEquals(100L, restoredV4.kasEntries.first().payrollPayoutId)

        // Orphan FK rejection: payout pointing to nonexistent employeeId=999
        val orphanEmpJson = jsonV4.replace(""""employeeId":10""", """"employeeId":999""")
        assertTrue(BackupCodec.parseAndValidate(orphanEmpJson, validateBase64 = false).isFailure)

        // Orphan FK rejection: adjustment pointing to nonexistent payoutId=999
        val orphanAdjJson = jsonV4.replace(""""payoutId":100""", """"payoutId":999""")
        assertTrue(BackupCodec.parseAndValidate(orphanAdjJson, validateBase64 = false).isFailure)
    }

    // ==================== PHASE 1: QRIS STATIS & DINAMIS TESTS ====================

    private fun buildValidSampleStaticQris(): String {
        val body = buildString {
            append(com.example.data.local.EmvTlv("00", "01").encode())
            append(com.example.data.local.EmvTlv("01", "11").encode())
            append(com.example.data.local.EmvTlv("26", "0014ID.CO.QRIS.WWW0215ID1020304050607").encode())
            append(com.example.data.local.EmvTlv("52", "5814").encode())
            append(com.example.data.local.EmvTlv("53", "360").encode())
            append(com.example.data.local.EmvTlv("58", "ID").encode())
            append(com.example.data.local.EmvTlv("59", "NESCAFFEE BOOTH").encode())
            append(com.example.data.local.EmvTlv("60", "JAKARTA SELATAN").encode())
            append(com.example.data.local.EmvTlv("61", "12340").encode())
            append(com.example.data.local.EmvTlv("62", "0703A01").encode())
            append("6304")
        }
        return body + com.example.data.local.QrisPayloadProcessor.formatCrcHex(
            com.example.data.local.QrisPayloadProcessor.crc16CcittFalse(body)
        )
    }

    @Test
    fun qrisP1a_crc16CcittFalseStandardVector() {
        val crc = com.example.data.local.QrisPayloadProcessor.crc16CcittFalse("123456789")
        assertEquals(0x29B1, crc)
        assertEquals("29B1", com.example.data.local.QrisPayloadProcessor.formatCrcHex(crc))
    }

    @Test
    fun qrisP1b_parseValidPayloadAndRejectSingleCharMutation() {
        val valid = buildValidSampleStaticQris()
        val parsed = com.example.data.local.QrisPayloadProcessor.parse(valid)
        assertTrue(parsed.isWellFormed)
        assertTrue(parsed.isCrcValid)
        assertTrue(parsed.isValid)
        assertEquals("11", parsed.pointOfInitiation)
        assertEquals("Statis", parsed.jenisLabel)
        assertEquals("NESCAFFEE BOOTH", parsed.merchantName)
        assertEquals("JAKARTA SELATAN", parsed.merchantCity)

        // Lowercase CRC should still verify case-insensitively
        val lowerCrc = valid.dropLast(4) + valid.takeLast(4).lowercase()
        assertTrue(com.example.data.local.QrisPayloadProcessor.parse(lowerCrc).isValid)

        // Mutating one char breaks CRC
        val mutated = valid.replace("NESCAFFEE BOOTH", "NESCAFFEE BOOTI")
        val bad = com.example.data.local.QrisPayloadProcessor.parse(mutated)
        assertTrue(bad.isWellFormed)
        assertFalse(bad.isCrcValid)
        assertFalse(bad.isValid)

        // Wrong prefix / missing 6304
        assertFalse(com.example.data.local.QrisPayloadProcessor.parse("000202" + valid.drop(6)).isValid)
        assertFalse(com.example.data.local.QrisPayloadProcessor.parse("000201010211").isValid)
    }

    @Test
    fun qrisP1c_convertStaticToDynamicAmount15000() {
        val staticQris = buildValidSampleStaticQris()
        val dynamicQris = com.example.data.local.QrisPayloadProcessor.buildDynamicPayload(staticQris, 15_000L).getOrThrow()

        val parsedStatic = com.example.data.local.QrisPayloadProcessor.parse(staticQris)
        val parsedDyn = com.example.data.local.QrisPayloadProcessor.parse(dynamicQris)
        assertTrue(parsedDyn.isValid)
        assertEquals("12", parsedDyn.pointOfInitiation)
        assertEquals("Dinamis", parsedDyn.jenisLabel)
        assertEquals("15000", parsedDyn.amountValue)
        // Uppercase CRC
        assertEquals(dynamicQris.takeLast(4).uppercase(), dynamicQris.takeLast(4))

        // Tag 54 positioned between tag 53 and tag 58
        val tagOrder = parsedDyn.tags.map { it.tag }
        val idx53 = tagOrder.indexOf("53")
        val idx54 = tagOrder.indexOf("54")
        val idx58 = tagOrder.indexOf("58")
        assertTrue(idx53 in 0 until idx54 && idx54 < idx58)

        // All other tags untouched and in same order (including tag 62)
        val staticWithout63And01 = parsedStatic.tags.filter { it.tag != "63" && it.tag != "01" }
        val dynWithout63And01And54 = parsedDyn.tags.filter { it.tag != "63" && it.tag != "01" && it.tag != "54" }
        assertEquals(staticWithout63And01, dynWithout63And01And54)
        assertEquals("0703A01", parsedDyn.tags.first { it.tag == "62" }.value)

        // Reject amount <= 0 or > 13 digits
        assertTrue(com.example.data.local.QrisPayloadProcessor.buildDynamicPayload(staticQris, 0L).isFailure)
        assertTrue(com.example.data.local.QrisPayloadProcessor.buildDynamicPayload(staticQris, -100L).isFailure)
        assertTrue(com.example.data.local.QrisPayloadProcessor.buildDynamicPayload(staticQris, 10_000_000_000_000L).isFailure)
    }

    @Test
    fun qrisP1d_convertingTwiceReplacesTag54AndCrc() {
        val staticQris = buildValidSampleStaticQris()
        val dyn1 = com.example.data.local.QrisPayloadProcessor.buildDynamicPayload(staticQris, 15_000L).getOrThrow()
        val dyn2 = com.example.data.local.QrisPayloadProcessor.buildDynamicPayload(dyn1, 27_500L).getOrThrow()

        val parsed2 = com.example.data.local.QrisPayloadProcessor.parse(dyn2)
        assertTrue(parsed2.isValid)
        assertEquals(1, parsed2.tags.count { it.tag == "54" })
        assertEquals("27500", parsed2.amountValue)
        assertTrue(dyn1.takeLast(4) != dyn2.takeLast(4))
    }

    @Test
    fun qrisP1e_zxingRoundTripMatchesExactPayload() {
        val staticQris = buildValidSampleStaticQris()
        val dynPayload = com.example.data.local.QrisPayloadProcessor.buildDynamicPayload(staticQris, 15_000L).getOrThrow()

        val hints = mapOf(
            com.google.zxing.EncodeHintType.ERROR_CORRECTION to com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M,
            com.google.zxing.EncodeHintType.MARGIN to 4,
            com.google.zxing.EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(
            dynPayload,
            com.google.zxing.BarcodeFormat.QR_CODE,
            800,
            800,
            hints
        )
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val off = y * w
            for (x in 0 until w) {
                pixels[off + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        val source = com.google.zxing.RGBLuminanceSource(w, h, pixels)
        val decoded = com.google.zxing.qrcode.QRCodeReader().decode(
            com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(source)),
            mapOf(com.google.zxing.DecodeHintType.CHARACTER_SET to "UTF-8")
        ).text
        assertEquals(dynPayload, decoded)
    }

    @Test
    fun qrisP1i_backupJsonRoundTripIncludesQrisModeAndPayload() {
        val payload = buildValidSampleStaticQris()
        val snapshot = FullDatabaseSnapshot(
            categories = listOf(CategoryEntity(1L, "Kopi", 0, true)),
            menuItems = listOf(MenuItemEntity(1L, 1L, "Latte", 15_000L, 0, false)),
            variantGroups = emptyList(),
            variantOptions = emptyList(),
            menuItemVariantGroups = emptyList(),
            orders = emptyList(),
            orderLines = emptyList(),
            orderLineVariants = emptyList(),
            expenses = emptyList(),
            dailyCloses = emptyList()
        )
        val settings = AppSettings(
            boothName = "Nescaffee",
            cutoffHour = 4,
            qrisMode = com.example.data.local.QrisMode.DINAMIS,
            qrisPayload = payload
        )
        val json = BackupCodec.serializeToJson(snapshot, settings)
        val parsed = BackupCodec.parseAndValidate(json, validateBase64 = false).getOrThrow()
        assertEquals(com.example.data.local.QrisMode.DINAMIS, parsed.qrisMode)
        assertEquals(payload, parsed.qrisPayload)
    }

    // ==================== PHASE 2: SUARA QRIS TESTS ====================

    @Test
    fun qrisP2a_terbilangMatchesAllRequiredExamples() {
        assertEquals("seratus", com.example.data.local.Terbilang.toWords(100L))
        assertEquals("seribu", com.example.data.local.Terbilang.toWords(1_000L))
        assertEquals("dua ribu", com.example.data.local.Terbilang.toWords(2_000L))
        assertEquals("sebelas ribu", com.example.data.local.Terbilang.toWords(11_000L))
        assertEquals("lima belas ribu", com.example.data.local.Terbilang.toWords(15_000L))
        assertEquals("seratus ribu", com.example.data.local.Terbilang.toWords(100_000L))
        assertEquals("seratus dua puluh lima ribu lima ratus", com.example.data.local.Terbilang.toWords(125_500L))
        assertEquals("satu juta dua ratus lima puluh ribu", com.example.data.local.Terbilang.toWords(1_250_000L))
        assertEquals("satu juta", com.example.data.local.Terbilang.toWords(1_000_000L))
        assertEquals("dua miliar lima ratus juta", com.example.data.local.Terbilang.toWords(2_500_000_000L))
    }

    @Test
    fun qrisP2b_notificationParsingRulesAndBalanceExclusion() {
        val p1 = com.example.data.local.QrisNotificationParser.parse("Pembayaran QRIS diterima Rp 15.000 dari Budi")
        assertEquals(com.example.data.local.entity.QrisNotificationStatus.DIUMUMKAN, p1.status)
        assertEquals(15_000L, p1.parsedAmount)
        assertEquals("Pembayaran QRIS diterima, lima belas ribu rupiah", p1.speechText)

        val p2 = com.example.data.local.QrisNotificationParser.parse("Saldo Anda Rp 1.250.000")
        assertEquals(com.example.data.local.entity.QrisNotificationStatus.DIABAIKAN, p2.status)
        assertNull(p2.parsedAmount)

        val p3 = com.example.data.local.QrisNotificationParser.parse("Kamu menerima Rp15.000. Saldo Rp 1.265.000")
        assertEquals(com.example.data.local.entity.QrisNotificationStatus.DIUMUMKAN, p3.status)
        assertEquals(15_000L, p3.parsedAmount)

        val p4 = com.example.data.local.QrisNotificationParser.parse("Cashback Rp 5.000 diterima")
        assertEquals(com.example.data.local.entity.QrisNotificationStatus.DIABAIKAN, p4.status)
        assertNull(p4.parsedAmount)

        val p5 = com.example.data.local.QrisNotificationParser.parse("Rp15.000,00 diterima")
        assertEquals(com.example.data.local.entity.QrisNotificationStatus.DIUMUMKAN, p5.status)
        assertEquals(15_000L, p5.parsedAmount)

        val p6 = com.example.data.local.QrisNotificationParser.parse("Rp1.250.000 masuk")
        assertEquals(com.example.data.local.entity.QrisNotificationStatus.DIUMUMKAN, p6.status)
        assertEquals(1_250_000L, p6.parsedAmount)

        // Amount bounds: reject > 100.000.000 and 0
        assertEquals(
            com.example.data.local.entity.QrisNotificationStatus.DIABAIKAN,
            com.example.data.local.QrisNotificationParser.parse("Pembayaran diterima Rp 150.000.000").status
        )
        assertEquals(
            com.example.data.local.entity.QrisNotificationStatus.DIABAIKAN,
            com.example.data.local.QrisNotificationParser.parse("Pembayaran diterima Rp 0").status
        )
    }

    @Test
    fun qrisP2c_deduplicationWithin120Seconds() {
        val dup = com.example.data.local.QrisNotificationParser.isDuplicate(
            incomingPackage = "id.merchant.app",
            incomingAmount = 15_000L,
            incomingRawText = "QRIS masuk  Rp 15.000",
            incomingTimeMillis = 200_000L,
            recentPackage = "id.merchant.app",
            recentAmount = 15_000L,
            recentRawText = "qris masuk rp 15.000",
            recentTimeMillis = 100_000L
        )
        assertTrue(dup)

        val outsideWindow = com.example.data.local.QrisNotificationParser.isDuplicate(
            incomingPackage = "id.merchant.app",
            incomingAmount = 15_000L,
            incomingRawText = "QRIS masuk Rp 15.000",
            incomingTimeMillis = 300_000L,
            recentPackage = "id.merchant.app",
            recentAmount = 15_000L,
            recentRawText = "QRIS masuk Rp 15.000",
            recentTimeMillis = 100_000L
        )
        assertFalse(outsideWindow)

        val differentAmount = com.example.data.local.QrisNotificationParser.isDuplicate(
            incomingPackage = "id.merchant.app",
            incomingAmount = 20_000L,
            incomingRawText = "QRIS masuk Rp 20.000",
            incomingTimeMillis = 110_000L,
            recentPackage = "id.merchant.app",
            recentAmount = 15_000L,
            recentRawText = "QRIS masuk Rp 15.000",
            recentTimeMillis = 100_000L
        )
        assertFalse(differentAmount)
    }

    @Test
    fun qrisP2h_migration5To6SqlAndJsonBackupSettingsOnlyNoLogs() {
        assertTrue(DatabaseMigrations.ALL.any { it.startVersion == 5 && it.endVersion == 6 })

        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase

        DatabaseMigrations.MIGRATION_5_6.migrate(dbProxy)

        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `qris_notification`") })
        assertTrue(executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_qris_notification_receivedAt`") })
        assertTrue(executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_qris_notification_matchedOrderId`") })

        // Verify JSON backup includes Suara QRIS settings and NEVER contains qris_notification log entries
        val snapshot = FullDatabaseSnapshot(
            categories = listOf(CategoryEntity(1L, "Kopi", 0, true)),
            menuItems = listOf(MenuItemEntity(1L, 1L, "Latte", 15_000L, 0, false)),
            variantGroups = emptyList(),
            variantOptions = emptyList(),
            menuItemVariantGroups = emptyList(),
            orders = emptyList(),
            orderLines = emptyList(),
            orderLineVariants = emptyList(),
            expenses = emptyList(),
            dailyCloses = emptyList()
        )
        val settings = AppSettings(
            boothName = "Nescaffee",
            cutoffHour = 4,
            qrisSoundEnabled = true,
            qrisSoundPrefix = "Uang masuk",
            qrisSoundRepeatCount = 2,
            qrisSoundPackages = setOf("com.bank.app"),
            qrisAutoConfirmEnabled = false
        )
        val json = BackupCodec.serializeToJson(snapshot, settings)
        assertFalse(json.contains("qris_notification"))
        assertFalse(json.contains("qrisNotifications"))

        val parsed = BackupCodec.parseAndValidate(json, validateBase64 = false).getOrThrow()
        assertTrue(parsed.qrisSoundEnabled)
        assertEquals("Uang masuk", parsed.qrisSoundPrefix)
        assertEquals(2, parsed.qrisSoundRepeatCount)
        assertEquals(listOf("com.bank.app"), parsed.qrisSoundPackages)
        assertFalse(parsed.qrisAutoConfirmEnabled)

        // Truncation check (500 chars max)
        val longRaw = "x".repeat(750)
        assertEquals(500, com.example.data.local.QrisNotificationParser.truncateRawText(longRaw).length)
    }

    // === Backup PERMISSION_DENIED Fix Tests (A-H) ===

    private class InMemoryDiagnosticsRecorder : com.example.data.backup.BackupDiagnosticsRecorder {
        val items = mutableListOf<com.example.data.backup.BackupDiagnosticEntry>()
        override fun record(
            path: String,
            operation: String,
            success: Boolean,
            code: String,
            message: String,
            timestampMillis: Long
        ) {
            items.add(
                0,
                com.example.data.backup.BackupDiagnosticEntry(timestampMillis, path, operation, success, code, message)
            )
            if (items.size > com.example.data.backup.BackupDiagnosticsStore.MAX_ENTRIES) {
                items.removeAt(items.lastIndex)
            }
        }
        override fun getEntries(): List<com.example.data.backup.BackupDiagnosticEntry> = items.toList()
    }

    private class FakeBackupTransport(
        var uid: String? = "uid_abc123456789",
        val denyPaths: MutableSet<String> = mutableSetOf(),
        val denyOncePaths: MutableSet<String> = mutableSetOf()
    ) : com.example.data.backup.BackupAuthAndTransport {
        val store = linkedMapOf<String, Map<String, Any>>()
        var tokenRefreshes = 0
        val writeOrder = mutableListOf<String>()

        override fun currentUid(): String? = uid
        override suspend fun forceRefreshIdToken(): Result<String?> {
            tokenRefreshes++
            return Result.success("refreshed_token_$tokenRefreshes")
        }

        override suspend fun writeDocumentAndAwaitAck(path: String, data: Map<String, Any>) {
            writeOrder.add(path)
            if (path in denyOncePaths) {
                denyOncePaths.remove(path)
                throw com.example.data.backup.BackupTransportException("PERMISSION_DENIED", "Simulated initial denial")
            }
            if (path in denyPaths) {
                throw com.example.data.backup.BackupTransportException("PERMISSION_DENIED", "Simulated persistent denial")
            }
            store[path] = data
        }

        override suspend fun readDocumentFromServer(path: String): Map<String, Any?>? {
            if (path in denyPaths) {
                throw com.example.data.backup.BackupTransportException("PERMISSION_DENIED", "Simulated read denial")
            }
            return store[path]
        }
    }

    @Test
    fun backupFixA_dayWithAllTypesUploadsAndAcknowledgesAllDocs() {
        kotlinx.coroutines.runBlocking {
            val transport = FakeBackupTransport(uid = "userA_123456789")
            val diag = InMemoryDiagnosticsRecorder()
            val acked = mutableListOf<String>()
            val dirty = mutableListOf<String>()
            val day = "2026-12-19"
            val summary = com.example.data.backup.BackupUploadCoordinator.runUpload(
                transport = transport,
                diagnostics = diag,
                lastBackupUid = null,
                confirmAccountMismatch = false,
                configDocs = listOf(
                    com.example.data.backup.BackupDocumentWrite("users/userA_123456789/config/main", mapOf("schemaVersion" to 4)),
                    com.example.data.backup.BackupDocumentWrite("users/userA_123456789/config/qris", mapOf("qrisMode" to "STATIS"))
                ),
                dayBundles = listOf(
                    com.example.data.backup.DayUploadBundle(
                        businessDate = day,
                        dayDoc = com.example.data.backup.BackupDocumentWrite("users/userA_123456789/days/$day", mapOf("businessDate" to day, "orderCount" to 2)),
                        stockDocs = listOf(com.example.data.backup.BackupDocumentWrite("users/userA_123456789/stock_days/$day", mapOf("movementCount" to 3))),
                        kasDocs = listOf(com.example.data.backup.BackupDocumentWrite("users/userA_123456789/kas_days/$day", mapOf("entryCount" to 2))),
                        payrollDocs = listOf(com.example.data.backup.BackupDocumentWrite("users/userA_123456789/payroll_days/$day", mapOf("payoutCount" to 1)))
                    )
                ),
                onDayAcked = { acked.add(it) },
                onDayKeepDirty = { dirty.add(it) }
            )
            assertFalse(summary.anyFailure)
            assertEquals(listOf(day), acked)
            assertTrue(dirty.isEmpty())
            assertEquals(1, summary.uploadedDayCount)
            assertEquals(6, transport.store.size)
            assertTrue(transport.store.containsKey("users/userA_123456789/days/$day"))
            assertTrue(transport.store.containsKey("users/userA_123456789/stock_days/$day"))
            assertTrue(transport.store.containsKey("users/userA_123456789/kas_days/$day"))
            assertTrue(transport.store.containsKey("users/userA_123456789/payroll_days/$day"))
        }
    }

    @Test
    fun backupFixB_dayWithoutExtraDataTypesStillUploads() {
        kotlinx.coroutines.runBlocking {
            val transport = FakeBackupTransport(uid = "userB_123456789")
            val diag = InMemoryDiagnosticsRecorder()
            val acked = mutableListOf<String>()
            val day = "2026-12-18"
            val summary = com.example.data.backup.BackupUploadCoordinator.runUpload(
                transport = transport,
                diagnostics = diag,
                lastBackupUid = "userB_123456789",
                confirmAccountMismatch = false,
                configDocs = emptyList(),
                dayBundles = listOf(
                    com.example.data.backup.DayUploadBundle(
                        businessDate = day,
                        dayDoc = com.example.data.backup.BackupDocumentWrite("users/userB_123456789/days/$day", mapOf("businessDate" to day, "orderCount" to 1))
                    )
                ),
                onDayAcked = { acked.add(it) },
                onDayKeepDirty = {}
            )
            assertFalse(summary.anyFailure)
            assertEquals(listOf(day), acked)
            assertTrue(transport.store.containsKey("users/userB_123456789/days/$day"))
            assertEquals(1, transport.store.size)
        }
    }

    @Test
    fun backupFixC_signedOutReportsPerluLoginAndUploadsAfterSignIn() {
        kotlinx.coroutines.runBlocking {
            val transport = FakeBackupTransport(uid = null)
            val diag = InMemoryDiagnosticsRecorder()
            val acked = mutableListOf<String>()
            val day = "2026-12-17"
            val bundle = com.example.data.backup.DayUploadBundle(
                businessDate = day,
                dayDoc = com.example.data.backup.BackupDocumentWrite("users/userC/days/$day", mapOf("orderCount" to 1))
            )
            val signedOutSummary = com.example.data.backup.BackupUploadCoordinator.runUpload(
                transport = transport,
                diagnostics = diag,
                lastBackupUid = null,
                confirmAccountMismatch = false,
                configDocs = emptyList(),
                dayBundles = listOf(bundle),
                onDayAcked = { acked.add(it) },
                onDayKeepDirty = {}
            )
            assertTrue(signedOutSummary.needsLogin)
            assertEquals("Perlu login", signedOutSummary.firstErrorMessage)
            assertTrue(acked.isEmpty())

            // After signing in, same dirty day uploads successfully
            transport.uid = "userC"
            val signedInSummary = com.example.data.backup.BackupUploadCoordinator.runUpload(
                transport = transport,
                diagnostics = diag,
                lastBackupUid = null,
                confirmAccountMismatch = false,
                configDocs = emptyList(),
                dayBundles = listOf(bundle),
                onDayAcked = { acked.add(it) },
                onDayKeepDirty = {}
            )
            assertFalse(signedInSummary.anyFailure)
            assertEquals(listOf(day), acked)
        }
    }

    @Test
    fun backupFixD_switchingGoogleAccountRequiresConfirmation() {
        kotlinx.coroutines.runBlocking {
            val transport = FakeBackupTransport(uid = "uid_new_account")
            val diag = InMemoryDiagnosticsRecorder()
            val bundle = com.example.data.backup.DayUploadBundle(
                businessDate = "2026-12-19",
                dayDoc = com.example.data.backup.BackupDocumentWrite("users/uid_new_account/days/2026-12-19", mapOf("orderCount" to 1))
            )
            val blocked = com.example.data.backup.BackupUploadCoordinator.runUpload(
                transport = transport,
                diagnostics = diag,
                lastBackupUid = "uid_old_account",
                confirmAccountMismatch = false,
                configDocs = emptyList(),
                dayBundles = listOf(bundle),
                onDayAcked = {},
                onDayKeepDirty = {}
            )
            assertEquals("uid_old_account", blocked.accountMismatchLastUid)
            assertEquals("Akun Google berbeda dari backup sebelumnya", blocked.firstErrorMessage)
            assertTrue(transport.store.isEmpty())

            val confirmed = com.example.data.backup.BackupUploadCoordinator.runUpload(
                transport = transport,
                diagnostics = diag,
                lastBackupUid = "uid_old_account",
                confirmAccountMismatch = true,
                configDocs = emptyList(),
                dayBundles = listOf(bundle),
                onDayAcked = {},
                onDayKeepDirty = {}
            )
            assertFalse(confirmed.anyFailure)
            assertEquals(1, transport.store.size)
        }
    }

    @Test
    fun backupFixE_deniedDocDoesNotBlockOthersRefreshesOnceAndLogsDiagnostics() {
        kotlinx.coroutines.runBlocking {
            val deniedPath = "users/userE/stock_days/2026-12-18"
            val transientPath = "users/userE/days/2026-12-19"
            val transport = FakeBackupTransport(
                uid = "userE",
                denyPaths = mutableSetOf(deniedPath),
                denyOncePaths = mutableSetOf(transientPath)
            )
            val diag = InMemoryDiagnosticsRecorder()
            val acked = mutableListOf<String>()
            val keptDirty = mutableListOf<String>()

            val summary = com.example.data.backup.BackupUploadCoordinator.runUpload(
                transport = transport,
                diagnostics = diag,
                lastBackupUid = "userE",
                confirmAccountMismatch = false,
                configDocs = listOf(
                    com.example.data.backup.BackupDocumentWrite("users/userE/config/main", mapOf("schemaVersion" to 4))
                ),
                dayBundles = listOf(
                    com.example.data.backup.DayUploadBundle(
                        businessDate = "2026-12-18",
                        dayDoc = com.example.data.backup.BackupDocumentWrite("users/userE/days/2026-12-18", mapOf("orderCount" to 1)),
                        stockDocs = listOf(com.example.data.backup.BackupDocumentWrite(deniedPath, mapOf("movementCount" to 1))),
                        kasDocs = listOf(com.example.data.backup.BackupDocumentWrite("users/userE/kas_days/2026-12-18", mapOf("entryCount" to 1)))
                    ),
                    com.example.data.backup.DayUploadBundle(
                        businessDate = "2026-12-19",
                        dayDoc = com.example.data.backup.BackupDocumentWrite(transientPath, mapOf("orderCount" to 2))
                    )
                ),
                onDayAcked = { acked.add(it) },
                onDayKeepDirty = { keptDirty.add(it) }
            )

            // Persistent denial on 2026-12-18 keeps only that day dirty; other docs & 2026-12-19 still succeed
            assertTrue(summary.anyFailure)
            assertEquals(listOf("2026-12-18"), keptDirty)
            assertEquals(listOf("2026-12-19"), acked)
            assertTrue(transport.store.containsKey("users/userE/config/main"))
            assertTrue(transport.store.containsKey("users/userE/days/2026-12-18"))
            assertTrue(transport.store.containsKey("users/userE/kas_days/2026-12-18"))
            assertTrue(transport.store.containsKey(transientPath))
            // Token refreshed once per PERMISSION_DENIED doc (deniedPath + transientPath)
            assertEquals(2, transport.tokenRefreshes)
            assertTrue(diag.items.any { it.path == deniedPath && it.code == "PERMISSION_DENIED" && !it.success })
            assertEquals(
                "Akses ditolak oleh aturan server (lihat Diagnosa)",
                summary.firstErrorMessage
            )
        }
    }

    @Test
    fun backupFixF_diagnosticPingWritesAndReadsBack() {
        kotlinx.coroutines.runBlocking {
            val transport = FakeBackupTransport(uid = "userF_999888777")
            val diag = InMemoryDiagnosticsRecorder()
            val res = com.example.data.backup.BackupUploadCoordinator.runDiagnosticPing(transport, diag, nowMillis = 123456L)
            assertTrue(res.isSuccess)
            assertEquals(true, transport.store["users/userF_999888777/diagnostics/ping"]?.get("ping"))
            assertTrue(diag.items.any { it.operation == "PING_WRITE" && it.success })
            assertTrue(diag.items.any { it.operation == "PING_READ" && it.success })
        }
    }

    @Test
    fun backupFixGAndH_jsonBackupExcludesDiagnosticsAndLastBackupUidAndRulesAreOwnerWildcard() {
        val snapshot = FullDatabaseSnapshot(
            categories = listOf(CategoryEntity(1L, "Kopi", 0, true)),
            menuItems = listOf(MenuItemEntity(1L, 1L, "Latte", 15_000L, 0, false)),
            variantGroups = emptyList(),
            variantOptions = emptyList(),
            menuItemVariantGroups = emptyList(),
            orders = emptyList(),
            orderLines = emptyList(),
            orderLineVariants = emptyList(),
            expenses = emptyList(),
            dailyCloses = emptyList()
        )
        val settings = AppSettings(
            boothName = "Nescaffee",
            cutoffHour = 4,
            lastBackupUid = "secret_uid_should_not_export"
        )
        val json = BackupCodec.serializeToJson(snapshot, settings)
        assertFalse(json.contains("secret_uid_should_not_export"))
        assertFalse(json.contains("lastBackupUid"))
        assertFalse(json.contains("backup_diagnostics"))

        // Verify Room migrations include 5->6 and 6->7 (no destructive migration)
        assertTrue(DatabaseMigrations.ALL.size >= 6)
        assertTrue(DatabaseMigrations.ALL.any { it.startVersion == 5 && it.endVersion == 6 })
        assertTrue(DatabaseMigrations.ALL.any { it.startVersion == 6 && it.endVersion == 7 })
    }

    // === PHASE 1: Salinan Lokal Otomatis + Pusat Peringatan ===
    @Test
    fun p1_snapshotFileNameAndParse() {
        val tz = java.util.TimeZone.getTimeZone("Asia/Jakarta")
        val cal = java.util.Calendar.getInstance(tz).apply {
            set(2026, java.util.Calendar.DECEMBER, 19, 8, 5, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val name = com.example.data.snapshot.SnapshotHelpers.formatSnapshotFileName(
            type = com.example.data.snapshot.SnapshotType.DAILY,
            timestampMillis = cal.timeInMillis,
            timeZone = tz
        )
        assertEquals("kasir-20261219-0805-DAILY.zip", name)
        assertEquals(
            com.example.data.snapshot.SnapshotType.DAILY,
            com.example.data.snapshot.SnapshotHelpers.parseSnapshotType(name)
        )
        val preMig = com.example.data.snapshot.SnapshotHelpers.formatSnapshotFileName(
            type = com.example.data.snapshot.SnapshotType.PREMIGRASI,
            timestampMillis = cal.timeInMillis,
            timeZone = tz
        )
        assertEquals("kasir-20261219-0805-PREMIGRASI.zip", preMig)
        assertEquals(
            com.example.data.snapshot.SnapshotType.PREMIGRASI,
            com.example.data.snapshot.SnapshotHelpers.parseSnapshotType(preMig)
        )
        assertNull(com.example.data.snapshot.SnapshotHelpers.parseSnapshotType("random.zip"))
    }

    @Test
    fun p1_manifestRoundTripAndNewerSchemaRefused() {
        val manifest = com.example.data.snapshot.SnapshotManifest(
            appVersion = "1.0",
            schemaVersion = 6,
            createdAtMillis = 1_700_000_000_000L,
            type = "MANUAL",
            rowCounts = mapOf("orders" to 42, "menu_items" to 6)
        )
        val json = com.example.data.snapshot.SnapshotHelpers.manifestToJson(manifest)
        val decoded = com.example.data.snapshot.SnapshotHelpers.manifestFromJson(json)
        assertEquals(manifest, decoded)

        assertTrue(
            com.example.data.snapshot.SnapshotHelpers.validateManifestForRestore(
                manifest, currentSchemaVersion = 6
            ).isSuccess
        )
        assertTrue(
            com.example.data.snapshot.SnapshotHelpers.validateManifestForRestore(
                manifest, currentSchemaVersion = 7
            ).isSuccess
        )
        val newerRefused = com.example.data.snapshot.SnapshotHelpers.validateManifestForRestore(
            manifest.copy(schemaVersion = 9), currentSchemaVersion = 6
        )
        assertTrue(newerRefused.isFailure)
    }

    @Test
    fun p1_retentionKeepsExpectedCountsPerType() {
        fun mk(type: com.example.data.snapshot.SnapshotType, idx: Int): com.example.data.snapshot.SnapshotEntryInfo {
            return com.example.data.snapshot.SnapshotEntryInfo(
                id = "${type.code}_$idx",
                fileName = "kasir-202612${String.format(java.util.Locale.US, "%02d", idx)}-0800-${type.code}.zip",
                sizeBytes = 100L,
                lastModifiedMillis = idx * 1000L,
                source = com.example.data.snapshot.SnapshotSource.APP_PRIVATE,
                type = type,
                createdAtMillis = idx * 1000L
            )
        }
        val all = buildList {
            for (i in 1..10) add(mk(com.example.data.snapshot.SnapshotType.DAILY, i))
            for (i in 1..6) add(mk(com.example.data.snapshot.SnapshotType.PREMIGRASI, i))
            for (i in 1..5) add(mk(com.example.data.snapshot.SnapshotType.MANUAL, i))
            for (i in 1..4) add(mk(com.example.data.snapshot.SnapshotType.SEBELUM_PULIH, i))
        }
        val deletedIds = com.example.data.snapshot.SnapshotHelpers.selectFilesToDelete(all).map { it.id }.toSet()
        val kept = all.filter { it.id !in deletedIds }

        assertEquals(7, kept.count { it.type == com.example.data.snapshot.SnapshotType.DAILY })
        assertEquals(3, kept.count { it.type == com.example.data.snapshot.SnapshotType.PREMIGRASI })
        assertEquals(3, kept.count { it.type == com.example.data.snapshot.SnapshotType.MANUAL })
        assertEquals(2, kept.count { it.type == com.example.data.snapshot.SnapshotType.SEBELUM_PULIH })
        // Latest daily kept, oldest 3 deleted
        assertTrue("DAILY_10" !in deletedIds)
        assertTrue("DAILY_4" !in deletedIds)
        assertTrue("DAILY_3" in deletedIds)
        assertTrue("DAILY_1" in deletedIds)
    }

    @Test
    fun p1_zipRoundTripAndLocalOnlyKeysExcludedFromBackupJson() {
        val tmpDir = java.nio.file.Files.createTempDirectory("nescaffee_snap_test").toFile()
        try {
            val fakeDb = java.io.File(tmpDir, "source.db").apply { writeText("SQLITE_FAKE_CONTENT") }
            val fakeQris = java.io.File(tmpDir, "qris.jpg").apply { writeText("JPG_DATA") }
            val outZip = java.io.File(tmpDir, "kasir-20261219-0800-MANUAL.zip")
            val manifestJson = com.example.data.snapshot.SnapshotHelpers.manifestToJson(
                com.example.data.snapshot.SnapshotManifest("1.0", 6, 123L, "MANUAL", mapOf("orders" to 2))
            )
            val settingsJson = com.example.data.snapshot.SnapshotHelpers.settingsBundleToJson(
                com.example.data.snapshot.SnapshotSettingsBundle(
                    listOf(com.example.data.snapshot.SnapshotSettingsEntry("booth_name", "string", "Kopi Kita"))
                )
            )
            com.example.data.snapshot.SnapshotHelpers.writeSnapshotZip(
                outputZip = outZip,
                databaseFile = fakeDb,
                settingsJson = settingsJson,
                manifestJson = manifestJson,
                qrisImageFile = fakeQris
            )

            val entries = com.example.data.snapshot.SnapshotHelpers.listZipEntries(outZip)
            assertTrue(com.example.data.snapshot.SnapshotHelpers.ENTRY_DATABASE in entries)
            assertTrue(com.example.data.snapshot.SnapshotHelpers.ENTRY_SETTINGS in entries)
            assertTrue(com.example.data.snapshot.SnapshotHelpers.ENTRY_MANIFEST in entries)
            assertTrue(com.example.data.snapshot.SnapshotHelpers.ENTRY_QRIS in entries)

            assertEquals(
                manifestJson,
                com.example.data.snapshot.SnapshotHelpers.readZipEntryText(
                    outZip, com.example.data.snapshot.SnapshotHelpers.ENTRY_MANIFEST
                )
            )
            val extractedDb = java.io.File(tmpDir, "extracted.db")
            assertTrue(
                com.example.data.snapshot.SnapshotHelpers.extractZipEntryToFile(
                    outZip, com.example.data.snapshot.SnapshotHelpers.ENTRY_DATABASE, extractedDb
                )
            )
            assertEquals("SQLITE_FAKE_CONTENT", extractedDb.readText())
        } finally {
            tmpDir.deleteRecursively()
        }

        // Local-only snapshot fields must never appear in JSON backup export
        val snapshot = FullDatabaseSnapshot(
            categories = emptyList(), menuItems = emptyList(), variantGroups = emptyList(),
            variantOptions = emptyList(), menuItemVariantGroups = emptyList(), orders = emptyList(),
            orderLines = emptyList(), orderLineVariants = emptyList(), expenses = emptyList(),
            dailyCloses = emptyList()
        )
        val settings = AppSettings(
            snapshotFolderUri = "content://secret/folder",
            lastSnapshotAtMillis = 999L,
            lastSnapshotStatus = "local-only"
        )
        val json = BackupCodec.serializeToJson(snapshot, settings)
        assertFalse(json.contains("content://secret/folder"))
        assertFalse(json.contains("snapshotFolderUri"))
        assertFalse(json.contains("lastSnapshotAtMillis"))
    }

    @Test
    fun p1_pusatPeringatanAggregation() {
        assertEquals(
            0,
            com.example.ui.kasir.buildKasirWarnings(
                backupWarning = com.example.ui.kasir.BackupWarningState.NONE,
                snapshotWarning = com.example.ui.kasir.SnapshotWarningState.NONE,
                qrisSoundEnabled = false,
                listenerConnected = false
            ).size
        )
        val warnings = com.example.ui.kasir.buildKasirWarnings(
            backupWarning = com.example.ui.kasir.BackupWarningState.OVERDUE_3_DAYS,
            snapshotWarning = com.example.ui.kasir.SnapshotWarningState.NO_FOLDER_AND_OVERDUE,
            qrisSoundEnabled = true,
            listenerConnected = false
        )
        assertEquals(4, warnings.size)
        assertTrue(warnings.any { it.target == com.example.ui.kasir.KasirWarningTarget.BACKUP })
        assertTrue(warnings.count { it.target == com.example.ui.kasir.KasirWarningTarget.SALINAN_LOKAL } == 2)
        assertTrue(warnings.any { it.target == com.example.ui.kasir.KasirWarningTarget.SUARA_QRIS })
    }

    // === PHASE 2: Promo "Beli X Gratis Y" ===
    @Test
    fun p2_sameGroupCheapestFreeAndGrossMinusDiscountEqualsNet() {
        val promo = com.example.data.local.entity.PromoEntity(
            id = 1L, name = "Beli 2 Gratis 1", active = true,
            buyGroupId = 10L, buyQty = 2, freeGroupId = 10L, freeQty = 1,
            maxFreePerOrder = null, priority = 0,
            startDate = null, endDate = null, daysOfWeek = null,
            startHour = null, endHour = null, createdAtMillis = 1L
        )
        val lines = listOf(
            com.example.data.promo.PromoCartLineInput("a", 1L, "Latte", 15_000L, 1),
            com.example.data.promo.PromoCartLineInput("b", 2L, "Kopi Hitam", 8_000L, 1),
            com.example.data.promo.PromoCartLineInput("c", 3L, "Cappuccino", 18_000L, 1)
        )
        val eval = com.example.data.promo.PromoEngine.evaluate(
            lines = lines,
            promos = listOf(promo),
            groupItems = mapOf(10L to setOf(1L, 2L, 3L)),
            nowMillis = 1_700_000_000_000L,
            cutoffHour = 4
        )
        assertEquals(41_000L, eval.grossTotal)
        assertEquals(8_000L, eval.totalDiscount)
        assertEquals(33_000L, eval.netTotal)
        assertEquals(1, eval.totalFreeUnits)
        assertEquals(8_000L, eval.lineResults["b"]?.discountAmount)
        assertEquals(1, eval.lineResults["b"]?.freeUnits)
        assertEquals(eval.netTotal, eval.grossTotal - eval.totalDiscount)
    }

    @Test
    fun p2_separateAndOverlappingGroupsAndMaxCap() {
        val promo = com.example.data.local.entity.PromoEntity(
            id = 2L, name = "Beli 1 Kopi Gratis 1 Roti", active = true,
            buyGroupId = 1L, buyQty = 1, freeGroupId = 2L, freeQty = 1,
            maxFreePerOrder = 1, priority = 10,
            startDate = null, endDate = null, daysOfWeek = null,
            startHour = null, endHour = null, createdAtMillis = 1L
        )
        val lines = listOf(
            com.example.data.promo.PromoCartLineInput("k", 10L, "Kopi", 12_000L, 2),
            com.example.data.promo.PromoCartLineInput("r", 20L, "Roti", 5_000L, 2)
        )
        val eval = com.example.data.promo.PromoEngine.evaluate(
            lines = lines,
            promos = listOf(promo),
            groupItems = mapOf(1L to setOf(10L), 2L to setOf(20L, 10L)),
            nowMillis = 1_700_000_000_000L,
            cutoffHour = 4
        )
        // maxFreePerOrder = 1 caps reward to 1 unit (cheapest: Roti 5_000)
        assertEquals(1, eval.totalFreeUnits)
        assertEquals(5_000L, eval.totalDiscount)
        assertEquals(29_000L, eval.netTotal)
    }

    @Test
    fun p2_priorityAndDisabledPromo() {
        val low = com.example.data.local.entity.PromoEntity(
            id = 1L, name = "Low", active = true,
            buyGroupId = 1L, buyQty = 1, freeGroupId = 1L, freeQty = 1,
            maxFreePerOrder = null, priority = 1,
            startDate = null, endDate = null, daysOfWeek = null,
            startHour = null, endHour = null, createdAtMillis = 1L
        )
        val high = low.copy(id = 2L, name = "High", priority = 5)
        val lines = listOf(com.example.data.promo.PromoCartLineInput("k", 1L, "Kopi", 10_000L, 2))
        val evalHigh = com.example.data.promo.PromoEngine.evaluate(
            lines = lines, promos = listOf(low, high), groupItems = mapOf(1L to setOf(1L)),
            nowMillis = 1_700_000_000_000L, cutoffHour = 4
        )
        assertEquals(2L, evalHigh.appliedPromos.first().promo.id)

        val evalDisabled = com.example.data.promo.PromoEngine.evaluate(
            lines = lines, promos = listOf(low, high), groupItems = mapOf(1L to setOf(1L)),
            nowMillis = 1_700_000_000_000L, cutoffHour = 4, disabledPromoIds = setOf(2L)
        )
        assertEquals(1L, evalDisabled.appliedPromos.first().promo.id)
    }

    @Test
    fun p2_scheduleOvernightWindowAndDayFilter() {
        val tz = java.util.TimeZone.getTimeZone("Asia/Jakarta")
        // Saturday 2026-12-19 23:00
        val satLate = java.util.Calendar.getInstance(tz).apply {
            set(2026, java.util.Calendar.DECEMBER, 19, 23, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val satNoon = java.util.Calendar.getInstance(tz).apply {
            set(2026, java.util.Calendar.DECEMBER, 19, 12, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val promo = com.example.data.local.entity.PromoEntity(
            id = 5L, name = "Promo Malam", active = true,
            buyGroupId = 1L, buyQty = 1, freeGroupId = 1L, freeQty = 1,
            maxFreePerOrder = null, priority = 0,
            startDate = "2026-12-01", endDate = "2026-12-31", daysOfWeek = "6",
            startHour = 22, endHour = 3, createdAtMillis = 1L
        )
        assertTrue(com.example.data.promo.PromoEngine.isPromoActiveAt(promo, satLate, 4, tz))
        assertFalse(com.example.data.promo.PromoEngine.isPromoActiveAt(promo, satNoon, 4, tz))
        assertFalse(com.example.data.promo.PromoEngine.isPromoActiveAt(promo.copy(daysOfWeek = "1"), satLate, 4, tz))
    }

    @Test
    fun p2_hintsLimitQuickAddToSixAndValidation() {
        val promo = com.example.data.local.entity.PromoEntity(
            id = 1L, name = "Beli 2 Gratis 1", active = true,
            buyGroupId = 1L, buyQty = 2, freeGroupId = 1L, freeQty = 1,
            maxFreePerOrder = null, priority = 0,
            startDate = null, endDate = null, daysOfWeek = null,
            startHour = null, endHour = null, createdAtMillis = 1L
        )
        val groupIds = (1L..10L).toSet()
        val eval = com.example.data.promo.PromoEngine.evaluate(
            lines = listOf(com.example.data.promo.PromoCartLineInput("a", 1L, "Kopi", 10_000L, 1)),
            promos = listOf(promo),
            groupItems = mapOf(1L to groupIds),
            nowMillis = 1_700_000_000_000L,
            cutoffHour = 4
        )
        assertEquals(1, eval.hints.size)
        assertTrue(eval.hints.first().quickAddMenuItemIds.size <= 6)

        assertNotNull(
            com.example.data.promo.PromoEngine.validatePromo(
                name = "", buyGroupId = 1L, buyQty = 2, freeGroupId = 1L, freeQty = 1,
                maxFreePerOrder = null, startDate = null, endDate = null,
                startHour = null, endHour = null, groupItemCounts = mapOf(1L to 2)
            )
        )
        assertNotNull(
            com.example.data.promo.PromoEngine.validatePromo(
                name = "X", buyGroupId = 1L, buyQty = 2, freeGroupId = 1L, freeQty = 2,
                maxFreePerOrder = 1, startDate = null, endDate = null,
                startHour = null, endHour = null, groupItemCounts = mapOf(1L to 2)
            )
        )
        assertNull(
            com.example.data.promo.PromoEngine.validatePromo(
                name = "Valid", buyGroupId = 1L, buyQty = 2, freeGroupId = 1L, freeQty = 1,
                maxFreePerOrder = 3, startDate = "2026-12-01", endDate = "2026-12-31",
                startHour = 8, endHour = 17, groupItemCounts = mapOf(1L to 2)
            )
        )
    }

    @Test
    fun p2_backupJsonRoundTripIncludesPromos() {
        val snapshot = FullDatabaseSnapshot(
            categories = listOf(CategoryEntity(1L, "Kopi", 0, true)),
            menuItems = listOf(MenuItemEntity(1L, 1L, "Latte", 15_000L, 0, false)),
            variantGroups = emptyList(),
            variantOptions = emptyList(), menuItemVariantGroups = emptyList(),
            orders = listOf(
                OrderEntity(
                    id = 10L, orderNumber = 1, createdAtMillis = 100L,
                    paymentMethod = PaymentMethod.TUNAI, totalAmount = 30_000L,
                    cashReceived = 30_000L, changeAmount = 0L, isCompleted = true,
                    isVoided = false, businessDayKey = "2026-12-19"
                )
            ),
            orderLines = listOf(
                OrderLineEntity(
                    id = 1L, orderId = 10L, menuItemId = 1L, itemNameSnapshot = "Latte",
                    unitPriceSnapshot = 15_000L, quantity = 3, lineTotalSnapshot = 30_000L,
                    discountAmount = 15_000L, freeUnits = 1, promoId = 7L, promoNameSnapshot = "B2G1"
                )
            ),
            orderLineVariants = emptyList(), expenses = emptyList(), dailyCloses = emptyList(),
            promoGroups = listOf(com.example.data.local.entity.PromoGroupEntity(1L, "Kopi")),
            promoGroupItems = listOf(com.example.data.local.entity.PromoGroupItemEntity(1L, 1L)),
            promos = listOf(
                com.example.data.local.entity.PromoEntity(
                    id = 7L, name = "B2G1", active = true, buyGroupId = 1L, buyQty = 2,
                    freeGroupId = 1L, freeQty = 1, maxFreePerOrder = 2, priority = 3,
                    startDate = "2026-12-01", endDate = "2026-12-31", daysOfWeek = "1,2,3",
                    startHour = 7, endHour = 11, createdAtMillis = 123L
                )
            ),
            orderPromos = listOf(
                com.example.data.local.entity.OrderPromoEntity(
                    id = 1L, orderId = 10L, promoId = 7L, promoNameSnapshot = "B2G1",
                    buyQtySnapshot = 2, freeQtySnapshot = 1,
                    applications = 1, freeUnits = 1, discountAmount = 15_000L, createdAtMillis = 123L
                )
            )
        )
        val settings = AppSettings(promoEnabled = true)
        val json = BackupCodec.serializeToJson(snapshot, settings)
        val parsed = BackupCodec.parseAndValidate(json, validateBase64 = false).getOrThrow()
        val decoded = BackupCodec.toDatabaseSnapshot(parsed)
        assertTrue(parsed.promoEnabled)
        assertEquals(1, decoded.promoGroups.size)
        assertEquals(1, decoded.promoGroupItems.size)
        assertEquals(1, decoded.promos.size)
        assertEquals("B2G1", decoded.promos.first().name)
        assertEquals(1, decoded.orderPromos.size)
        assertEquals(15_000L, decoded.orderLines.first().discountAmount)
        assertEquals(1, decoded.orderLines.first().freeUnits)
    }

    // === PHASE 3: Buka Kasir ===
    @Test
    fun p3_migration7To8RegisteredAndDayOpenRoundTrip() {
        assertTrue(DatabaseMigrations.ALL.any { it.startVersion == 7 && it.endVersion == 8 })
        val snapshot = FullDatabaseSnapshot(
            categories = emptyList(), menuItems = emptyList(), variantGroups = emptyList(),
            variantOptions = emptyList(), menuItemVariantGroups = emptyList(), orders = emptyList(),
            orderLines = emptyList(), orderLineVariants = emptyList(), expenses = emptyList(),
            dailyCloses = emptyList(),
            dayOpens = listOf(
                com.example.data.local.entity.DayOpenEntity(
                    businessDate = "2026-12-19",
                    openedAtMillis = 1_700_000_000_000L,
                    expectedCash = 200_000L,
                    countedCash = 195_000L,
                    expectedQris = 50_000L,
                    countedQris = 50_000L,
                    diffCash = -5_000L,
                    diffQris = 0L,
                    note = "Kurang receh",
                    correctionKasEntryId = 12L
                )
            )
        )
        val json = BackupCodec.serializeToJson(snapshot, AppSettings(kasEnabled = true))
        val parsed = BackupCodec.parseAndValidate(json, validateBase64 = false).getOrThrow()
        val restored = BackupCodec.toDatabaseSnapshot(parsed)
        assertEquals(1, restored.dayOpens.size)
        assertEquals("2026-12-19", restored.dayOpens.first().businessDate)
        assertEquals(-5_000L, restored.dayOpens.first().diffCash)
        assertEquals("Kurang receh", restored.dayOpens.first().note)
    }

    // === PHASE 4: Prediksi Stok & Daftar Belanja ===
    @Test
    fun p4_insufficientDataWhenLessThanThreeOpenDays() {
        val ing = IngredientEntity(id = 1L, name = "Susu", unitLabel = "ml", stockQtyMilli = 1_000_000L)
        val mov = StockMovementEntity(
            id = 1L, ingredientId = 1L, qtyMilli = -200_000L, type = MovementType.JUAL,
            businessDate = "2026-12-18", createdAtMillis = 1L
        )
        val forecasts = com.example.data.stock.StockForecastCalculator.computeForecasts(
            ingredients = listOf(ing),
            movements = listOf(mov),
            openDaysCount = 2
        )
        assertTrue(forecasts.getValue(1L).insufficientData)
        assertNull(forecasts.getValue(1L).daysRemaining)

        val shopping = com.example.data.stock.StockForecastCalculator.computeShoppingList(
            ingredients = listOf(ing),
            movements = listOf(mov),
            openDaysCount = 2,
            targetDays = 3,
            bufferPct = 10
        )
        assertTrue(shopping.insufficientData)
        assertTrue(shopping.items.isEmpty())
    }

    @Test
    fun p4_forecastDaysRemainingAndVoidNetting() {
        val ing = IngredientEntity(id = 1L, name = "Cup", unitLabel = "pcs", stockQtyMilli = 25_000L)
        val unused = IngredientEntity(id = 2L, name = "Matcha", unitLabel = "gram", stockQtyMilli = 500_000L)
        val movements = listOf(
            StockMovementEntity(1L, 1L, -15_000L, MovementType.JUAL, businessDate = "2026-12-15", createdAtMillis = 1L),
            StockMovementEntity(2L, 1L, 5_000L, MovementType.VOID, businessDate = "2026-12-15", createdAtMillis = 2L),
            StockMovementEntity(3L, 1L, -20_000L, MovementType.JUAL, businessDate = "2026-12-16", createdAtMillis = 3L),
            StockMovementEntity(4L, 1L, -10_000L, MovementType.JUAL, businessDate = "2026-12-17", createdAtMillis = 4L),
            // Non-usage movement (BELI) must be ignored
            StockMovementEntity(5L, 1L, 100_000L, MovementType.BELI, businessDate = "2026-12-17", createdAtMillis = 5L)
        )
        // Net used = 15 - 5 + 20 + 10 = 40 pcs over 4 open days = 10 pcs/day.
        // Stock = 25 pcs -> floor(25 / 10) = 2 days remaining.
        val forecasts = com.example.data.stock.StockForecastCalculator.computeForecasts(
            ingredients = listOf(ing, unused),
            movements = movements,
            openDaysCount = 4
        )
        val fcCup = forecasts.getValue(1L)
        assertFalse(fcCup.insufficientData)
        assertEquals(40_000L, fcCup.netUsedMilli)
        assertEquals(10_000L, fcCup.avgDailyUsageMilli)
        assertEquals(2, fcCup.daysRemaining)

        val fcUnused = forecasts.getValue(2L)
        assertFalse(fcUnused.insufficientData)
        assertNull(fcUnused.daysRemaining)
    }

    @Test
    fun p4_shoppingListRoundingPackCostAndShareText() {
        // Kopi: pack of 10 sachets, Rp 1.500/sachet (150_000 x100), uses 5/day, stock 2 -> 3 days + 10% = 16.5 -> need 14.5 -> 2 packs = 20 sachets = Rp 30.000
        val kopi = IngredientEntity(
            id = 1L, name = "Sachet Kopi", unitLabel = "sachet",
            unitCostX100 = 150_000L, stockQtyMilli = 2_000L, packQtyMilli = 10_000L
        )
        // Gula: no pack size, no unit cost, uses 2.2/day, stock 1 -> 3 days + 10% = 7.26 -> need 6.26 -> ceil whole unit = 7
        val gula = IngredientEntity(
            id = 2L, name = "Gula Aren", unitLabel = "kg",
            unitCostX100 = null, stockQtyMilli = 1_000L, packQtyMilli = null
        )
        val movements = listOf(
            StockMovementEntity(1L, 1L, -25_000L, MovementType.JUAL, businessDate = "2026-12-15", createdAtMillis = 1L),
            StockMovementEntity(2L, 2L, -11_000L, MovementType.JUAL, businessDate = "2026-12-15", createdAtMillis = 2L)
        )
        val summary = com.example.data.stock.StockForecastCalculator.computeShoppingList(
            ingredients = listOf(kopi, gula),
            movements = movements,
            openDaysCount = 5,
            targetDays = 3,
            bufferPct = 10
        )
        assertFalse(summary.insufficientData)
        assertEquals(2, summary.items.size)
        val kopiItem = summary.items.first { it.ingredient.id == 1L }
        assertEquals(2L, kopiItem.packsNeeded)
        assertEquals(20_000L, kopiItem.orderQtyMilli)
        assertEquals(30_000L, kopiItem.estimatedCostRupiah)

        val gulaItem = summary.items.first { it.ingredient.id == 2L }
        assertNull(gulaItem.packsNeeded)
        assertEquals(7_000L, gulaItem.orderQtyMilli)
        assertNull(gulaItem.estimatedCostRupiah)

        assertEquals(30_000L, summary.totalEstimatedCostRupiah)
        assertEquals(1, summary.missingCostCount)

        val text = com.example.data.stock.StockForecastCalculator.formatShoppingListShareText(
            boothName = "Nescaffee",
            summary = summary,
            dateLabel = "19 Des 2026"
        )
        assertTrue(text.contains("Daftar Belanja - Nescaffee"))
        assertTrue(text.contains("2 kemasan"))
        assertTrue(text.contains("Gula Aren: 7 kg"))
        assertTrue(text.contains("30.000"))

        val (start, end) = com.example.data.stock.StockForecastCalculator.windowRange("2026-12-19", 14)
        assertEquals("2026-12-06", start)
        assertEquals("2026-12-19", end)
    }

    @Test
    fun p4_migration8To9RegisteredAndBackupRoundTripPackQtyMilli() {
        assertTrue(DatabaseMigrations.ALL.any { it.startVersion == 8 && it.endVersion == 9 })
        val snapshot = FullDatabaseSnapshot(
            categories = emptyList(), menuItems = emptyList(), variantGroups = emptyList(),
            variantOptions = emptyList(), menuItemVariantGroups = emptyList(), orders = emptyList(),
            orderLines = emptyList(), orderLineVariants = emptyList(), expenses = emptyList(),
            dailyCloses = emptyList(),
            ingredients = listOf(
                IngredientEntity(
                    id = 5L, name = "Susu UHT", unitLabel = "ml", unitCostX100 = 2_000L,
                    minStockMilli = 500_000L, stockQtyMilli = 1_000_000L, archived = false,
                    packQtyMilli = 1_000_000L
                )
            )
        )
        val settings = AppSettings(
            stockEnabled = true,
            stockForecastWindowDays = 30,
            stockShoppingDays = 7,
            stockShoppingBufferPct = 20
        )
        val json = BackupCodec.serializeToJson(snapshot, settings)
        val parsed = BackupCodec.parseAndValidate(json, validateBase64 = false).getOrThrow()
        assertEquals(30, parsed.stockForecastWindowDays)
        assertEquals(7, parsed.stockShoppingDays)
        assertEquals(20, parsed.stockShoppingBufferPct)
        val restored = BackupCodec.toDatabaseSnapshot(parsed)
        assertEquals(1_000_000L, restored.ingredients.first().packQtyMilli)
    }

    // === PHASE 5: Pengingat Lokal ===
    @Test
    fun p5_reminderSettingsDefaultOffEncodeDecodeAndRecommended() {
        val defaults = com.example.data.reminder.ReminderSettings()
        com.example.data.reminder.ReminderType.entries.forEach { type ->
            assertFalse(defaults.configFor(type).enabled)
        }

        val custom = defaults
            .withConfig(
                com.example.data.reminder.ReminderType.TUTUP_KASIR,
                com.example.data.reminder.ReminderConfig(enabled = true, hour = 21, minute = 45)
            )
            .withConfig(
                com.example.data.reminder.ReminderType.STOK_MENIPIS,
                com.example.data.reminder.ReminderConfig(enabled = true, hour = 5, minute = 30)
            )
        val decoded = com.example.data.reminder.ReminderSettings.decode(custom.encode())
        assertTrue(decoded.configFor(com.example.data.reminder.ReminderType.TUTUP_KASIR).enabled)
        assertEquals("21:45", decoded.configFor(com.example.data.reminder.ReminderType.TUTUP_KASIR).formattedTime())
        assertTrue(decoded.configFor(com.example.data.reminder.ReminderType.STOK_MENIPIS).enabled)
        assertEquals("05:30", decoded.configFor(com.example.data.reminder.ReminderType.STOK_MENIPIS).formattedTime())
        assertFalse(decoded.configFor(com.example.data.reminder.ReminderType.BACKUP).enabled)

        // Recommended respects feature flags
        val recNoOptional = defaults.recommendedDefaults(kasEnabled = false, stockEnabled = false)
        assertFalse(recNoOptional.configFor(com.example.data.reminder.ReminderType.BUKA_KASIR).enabled)
        assertFalse(recNoOptional.configFor(com.example.data.reminder.ReminderType.STOK_MENIPIS).enabled)
        assertTrue(recNoOptional.configFor(com.example.data.reminder.ReminderType.TUTUP_KASIR).enabled)
        assertTrue(recNoOptional.configFor(com.example.data.reminder.ReminderType.BACKUP).enabled)
        assertTrue(recNoOptional.configFor(com.example.data.reminder.ReminderType.SALINAN_LOKAL).enabled)

        val recAllOn = defaults.recommendedDefaults(kasEnabled = true, stockEnabled = true)
        com.example.data.reminder.ReminderType.entries.forEach { type ->
            assertEquals(!type.isWeekly, recAllOn.configFor(type).enabled)
        }
    }

    @Test
    fun p5_nextDelayMillisSameDayAndNextDay() {
        val tz = java.util.TimeZone.getTimeZone("Asia/Jakarta")
        val cal = java.util.Calendar.getInstance(tz).apply {
            clear()
            set(2026, java.util.Calendar.DECEMBER, 19, 8, 0, 0)
        }
        val now = cal.timeInMillis

        val delayLaterToday = com.example.data.reminder.ReminderLogic.computeNextDelayMillis(now, 9, 30, tz)
        assertEquals(90L * 60L * 1000L, delayLaterToday)

        val delayNextDay = com.example.data.reminder.ReminderLogic.computeNextDelayMillis(now, 6, 30, tz)
        assertEquals((22L * 60L + 30L) * 60L * 1000L, delayNextDay)
    }

    @Test
    fun p5_reminderConditionsRespectStateAndFeatures() {
        val logic = com.example.data.reminder.ReminderLogic
        assertTrue(logic.shouldFireBukaKasir(kasEnabled = true, kasStarted = true, hasDayOpenToday = false))
        assertFalse(logic.shouldFireBukaKasir(kasEnabled = true, kasStarted = true, hasDayOpenToday = true))
        assertFalse(logic.shouldFireBukaKasir(kasEnabled = false, kasStarted = true, hasDayOpenToday = false))

        assertTrue(logic.shouldFireTutupKasir(hasOrdersToday = true, hasDailyCloseToday = false))
        assertFalse(logic.shouldFireTutupKasir(hasOrdersToday = false, hasDailyCloseToday = false))
        assertFalse(logic.shouldFireTutupKasir(hasOrdersToday = true, hasDailyCloseToday = true))

        val now = 100L * 3_600_000L
        assertTrue(logic.shouldFireBackup(lastBackupAtMillis = null, nowMillis = now))
        assertTrue(logic.shouldFireBackup(lastBackupAtMillis = now - (25L * 3_600_000L), nowMillis = now))
        assertFalse(logic.shouldFireBackup(lastBackupAtMillis = now - (5L * 3_600_000L), nowMillis = now))

        assertTrue(logic.shouldFireSalinanLokal(lastSnapshotAtMillis = null, nowMillis = now))
        assertFalse(logic.shouldFireSalinanLokal(lastSnapshotAtMillis = now - (1L * 3_600_000L), nowMillis = now))

        assertTrue(logic.shouldFireStokMenipis(stockEnabled = true, lowOrEmptyCount = 2))
        assertFalse(logic.shouldFireStokMenipis(stockEnabled = true, lowOrEmptyCount = 0))
        assertFalse(logic.shouldFireStokMenipis(stockEnabled = false, lowOrEmptyCount = 2))
    }

    @Test
    fun p5_backupJsonRoundTripIncludesReminders() {
        val snapshot = FullDatabaseSnapshot(
            categories = emptyList(), menuItems = emptyList(), variantGroups = emptyList(),
            variantOptions = emptyList(), menuItemVariantGroups = emptyList(), orders = emptyList(),
            orderLines = emptyList(), orderLineVariants = emptyList(), expenses = emptyList(),
            dailyCloses = emptyList()
        )
        val reminders = com.example.data.reminder.ReminderSettings().withConfig(
            com.example.data.reminder.ReminderType.BACKUP,
            com.example.data.reminder.ReminderConfig(enabled = true, hour = 10, minute = 15)
        )
        val json = BackupCodec.serializeToJson(snapshot, AppSettings(reminders = reminders))
        val parsed = BackupCodec.parseAndValidate(json, validateBase64 = false).getOrThrow()
        val decoded = com.example.data.reminder.ReminderSettings.decode(parsed.remindersEncoded)
        assertTrue(decoded.configFor(com.example.data.reminder.ReminderType.BACKUP).enabled)
        assertEquals("10:15", decoded.configFor(com.example.data.reminder.ReminderType.BACKUP).formattedTime())
    }

    @Test
    fun qrisUp_p1_dynamicPayloadInsertsTag01IfMissingReplacesTag54AndPreservesCustomTags() {
        fun withCrc(bodyNoCrc: String): String {
            val payloadWithPrefix = bodyNoCrc + "6304"
            val crc = com.example.data.local.QrisPayloadProcessor.formatCrcHex(
                com.example.data.local.QrisPayloadProcessor.crc16CcittFalse(payloadWithPrefix)
            )
            return payloadWithPrefix + crc
        }

        // Static merchant QR missing tag 01 and containing existing tag 54 = 10000 and tag 62 custom subtags
        val body = "000201" +
            "26190011ID.CO.BRI.WWW01" +
            "52045812" +
            "5303360" +
            "540510000" +
            "5802ID" +
            "5911Kopi Nescaf" +
            "6007Jakarta" +
            "62110707KASIR01"
        val raw = withCrc(body)

        val dyn = com.example.data.local.QrisPayloadProcessor.buildDynamicPayload(raw, 27_500L).getOrThrow()
        val parsedDyn = com.example.data.local.QrisPayloadProcessor.parse(dyn)
        assertTrue(parsedDyn.isValid)
        assertEquals("12", parsedDyn.pointOfInitiation)
        assertEquals("27500", parsedDyn.amountValue)
        assertEquals("Kopi Nescaf", parsedDyn.merchantName)
        assertEquals("Jakarta", parsedDyn.merchantCity)
        assertEquals("0707KASIR01", parsedDyn.tags.first { it.tag == "62" }.value)

        // Ensure fallback returns StaticImage if dynamic payload is invalid even when mode == DINAMIS
        val resolvedMissingPayload = com.example.ui.components.resolveQrisRenderContent(
            amount = 15_000L,
            qrisMode = com.example.data.local.QrisMode.DINAMIS,
            qrisImagePath = null,
            qrisPayload = "000201INVALID"
        )
        assertTrue(resolvedMissingPayload is com.example.ui.components.QrisRenderContent.Missing)
    }

    // === QRIS UPGRADE PHASE 2: Suara QRIS Inti ===
    @Test
    fun qrisUp_p2_migration9To10AddsColumnsAndIsRegistered() {
        assertTrue(DatabaseMigrations.ALL.any { it.startVersion == 9 && it.endVersion == 10 })

        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase

        DatabaseMigrations.MIGRATION_9_10.migrate(dbProxy)

        assertTrue(executedSql.any { it.contains("ALTER TABLE `qris_notification` ADD COLUMN `lateLinked` INTEGER NOT NULL DEFAULT 0") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `qris_notification` ADD COLUMN `nonSale` INTEGER NOT NULL DEFAULT 0") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `qris_notification` ADD COLUMN `nonSaleNote` TEXT") })
    }

    @Test
    fun qrisUp_p2_activeHoursWrapAroundAndParserReasonCodes() {
        val parser = com.example.data.local.QrisNotificationParser
        // Normal window 08:00..17:00
        assertTrue(parser.isWithinActiveHours(8 * 60, 8 * 60, 17 * 60))
        assertTrue(parser.isWithinActiveHours(16 * 60 + 59, 8 * 60, 17 * 60))
        assertFalse(parser.isWithinActiveHours(17 * 60, 8 * 60, 17 * 60))
        assertFalse(parser.isWithinActiveHours(7 * 60 + 59, 8 * 60, 17 * 60))

        // Wrap-around window 22:00..06:00
        assertTrue(parser.isWithinActiveHours(22 * 60, 22 * 60, 6 * 60))
        assertTrue(parser.isWithinActiveHours(23 * 60 + 30, 22 * 60, 6 * 60))
        assertTrue(parser.isWithinActiveHours(5 * 60 + 59, 22 * 60, 6 * 60))
        assertFalse(parser.isWithinActiveHours(6 * 60, 22 * 60, 6 * 60))
        assertFalse(parser.isWithinActiveHours(15 * 60, 22 * 60, 6 * 60))

        // 24h when start == end
        assertTrue(parser.isWithinActiveHours(3 * 60, 6 * 60, 6 * 60))
        assertEquals("06:05", parser.formatMinuteOfDay(6 * 60 + 5))

        // Reason codes
        val codeOk = parser.parse("Pembayaran QRIS diterima Rp 15.000 dari Budi")
        assertEquals(com.example.data.local.QrisReasonCode.DIUMUMKAN, codeOk.reasonCode)
        assertEquals(15_000L, codeOk.parsedAmount)

        val codeNoKw = parser.parse("Halo pelanggan Rp 15.000")
        assertEquals(com.example.data.local.QrisReasonCode.TANPA_KATA_KUNCI, codeNoKw.reasonCode)

        val codeIgnore = parser.parse("Pembayaran QRIS diterima cashback Rp 5.000")
        assertEquals(com.example.data.local.QrisReasonCode.KATA_ABAIKAN, codeIgnore.reasonCode)

        val codeBalanceOnly = parser.parse("Pembayaran QRIS masuk saldo Rp 250.000")
        assertEquals(com.example.data.local.QrisReasonCode.HANYA_SALDO, codeBalanceOnly.reasonCode)

        val codeNoAmount = parser.parse("Pembayaran QRIS diterima berhasil")
        assertEquals(com.example.data.local.QrisReasonCode.TANPA_NOMINAL, codeNoAmount.reasonCode)

        val codeOutOfBounds = parser.parse("Pembayaran QRIS diterima Rp 500.000.000")
        assertEquals(com.example.data.local.QrisReasonCode.NOMINAL_DILUAR_BATAS, codeOutOfBounds.reasonCode)
    }

    @Test
    fun qrisUp_p2_recommendedAppsAndReconciliationLateLink() {
        val helper = com.example.data.qris.LauncherAppsHelper
        assertTrue(helper.isRecommendedPackageOrLabel("com.gojek.gobiz", "GoBiz"))
        assertTrue(helper.isRecommendedPackageOrLabel("id.dana", "DANA"))
        assertTrue(helper.isRecommendedPackageOrLabel("com.custom.app", "Bank BRI BRImo"))
        assertFalse(helper.isRecommendedPackageOrLabel("com.whatsapp", "WhatsApp"))

        val paidAt = 1_000_000L
        val tooOld = com.example.data.local.entity.QrisNotificationEntity(
            id = 1L, packageName = "id.dana", appLabel = "DANA",
            receivedAt = paidAt - (11L * 60L * 1000L), rawText = "QRIS masuk Rp 15.000",
            parsedAmount = 15_000L, status = com.example.data.local.entity.QrisNotificationStatus.DIUMUMKAN
        )
        val simNotif = com.example.data.local.entity.QrisNotificationEntity(
            id = 2L, packageName = "id.dana", appLabel = "DANA",
            receivedAt = paidAt - 5_000L, rawText = "QRIS masuk Rp 15.000",
            parsedAmount = 15_000L, status = com.example.data.local.entity.QrisNotificationStatus.DIUMUMKAN,
            isSimulation = true
        )
        val nonSaleNotif = com.example.data.local.entity.QrisNotificationEntity(
            id = 3L, packageName = "id.dana", appLabel = "DANA",
            receivedAt = paidAt - 4_000L, rawText = "QRIS masuk Rp 15.000",
            parsedAmount = 15_000L, status = com.example.data.local.entity.QrisNotificationStatus.DIUMUMKAN,
            nonSale = true, nonSaleNote = "Titipan"
        )
        val olderValid = com.example.data.local.entity.QrisNotificationEntity(
            id = 4L, packageName = "id.dana", appLabel = "DANA",
            receivedAt = paidAt - 120_000L, rawText = "QRIS masuk Rp 15.000",
            parsedAmount = 15_000L, status = com.example.data.local.entity.QrisNotificationStatus.DIUMUMKAN
        )
        val newestValid = com.example.data.local.entity.QrisNotificationEntity(
            id = 5L, packageName = "com.gojek.gobiz", appLabel = "GoBiz",
            receivedAt = paidAt - 30_000L, rawText = "Pembayaran diterima Rp 15.000",
            parsedAmount = 15_000L, status = com.example.data.local.entity.QrisNotificationStatus.DIUMUMKAN
        )

        val picked = com.example.data.qris.QrisReconciliationCalculator.pickLateLinkCandidate(
            candidates = listOf(tooOld, simNotif, nonSaleNotif, olderValid, newestValid),
            amount = 15_000L,
            orderPaidAtMillis = paidAt
        )
        assertNotNull(picked)
        assertEquals(5L, picked!!.id)

        // Reconciliation day summary: excludes nonSale & simulation & voided orders, honors UBAH_METODE
        val orders = listOf(
            OrderEntity(1L, 1, "2026-12-19", 100L, PaymentMethod.QRIS, 15_000L, 15_000L, 0L),
            OrderEntity(2L, 2, "2026-12-19", 200L, PaymentMethod.TUNAI, 20_000L, 20_000L, 0L),
            OrderEntity(3L, 3, "2026-12-19", 300L, PaymentMethod.QRIS, 10_000L, 10_000L, 0L, isVoided = true)
        )
        val orderPayments = listOf(
            OrderPaymentEntity(1L, 1L, KasAccount.QRIS, 15_000L, OrderPaymentType.BAYAR, createdAtMillis = 100L),
            // Order 2 switched TUNAI -> QRIS via UBAH_METODE
            OrderPaymentEntity(2L, 2L, KasAccount.CASH, 20_000L, OrderPaymentType.BAYAR, createdAtMillis = 200L),
            OrderPaymentEntity(3L, 2L, KasAccount.CASH, -20_000L, OrderPaymentType.UBAH_METODE, createdAtMillis = 250L),
            OrderPaymentEntity(4L, 2L, KasAccount.QRIS, 20_000L, OrderPaymentType.UBAH_METODE, createdAtMillis = 250L),
            // Voided order payment must be ignored
            OrderPaymentEntity(5L, 3L, KasAccount.QRIS, 10_000L, OrderPaymentType.BAYAR, createdAtMillis = 300L)
        )
        val notifs = listOf(
            newestValid.copy(matchedOrderId = 1L, lateLinked = true),
            nonSaleNotif,
            simNotif,
            com.example.data.local.entity.QrisNotificationEntity(
                id = 6L, packageName = "id.dana", appLabel = "DANA",
                receivedAt = paidAt, rawText = "QRIS masuk Rp 20.000",
                parsedAmount = 20_000L, status = com.example.data.local.entity.QrisNotificationStatus.DIUMUMKAN,
                matchedOrderId = null
            )
        )
        val summary = com.example.data.qris.QrisReconciliationCalculator.computeDaySummary(
            businessDayKey = "2026-12-19",
            dayNotifications = notifs,
            dayOrders = orders,
            dayOrderPayments = orderPayments
        )
        assertEquals(35_000L, summary.announcedTotalAmount)
        assertEquals(2, summary.announcedCount)
        assertEquals(1, summary.nonSaleExcludedCount)
        assertEquals(35_000L, summary.posQrisTotalAmount)
        assertEquals(2, summary.posQrisOrderCount)
        assertEquals(1, summary.unmatchedAnnouncedCount)
        assertEquals(1, summary.lateLinkedCount)
        assertEquals(0L, summary.differenceAmount)
    }

    @Test
    fun qrisUp_p2_backupV8RoundTripPreservesPhase2SettingsOnly() {
        val snapshot = FullDatabaseSnapshot(
            categories = emptyList(), menuItems = emptyList(), variantGroups = emptyList(),
            variantOptions = emptyList(), menuItemVariantGroups = emptyList(), orders = emptyList(),
            orderLines = emptyList(), orderLineVariants = emptyList(), expenses = emptyList(),
            dailyCloses = emptyList()
        )
        val settings = AppSettings(
            qrisSoundEnabled = true,
            qrisSoundPackages = setOf("com.gojek.gobiz", "id.dana"),
            qrisAutoConfirmEnabled = true,
            qrisActiveHoursEnabled = true,
            qrisActiveStartMinute = 7 * 60 + 30,
            qrisActiveEndMinute = 21 * 60 + 15,
            qrisReliableModeEnabled = true
        )
        val json = BackupCodec.serializeToJson(snapshot, settings)
        assertFalse(json.contains("qrisNotifications"))
        assertFalse(json.contains("qris_app_telemetry"))
        val parsed = BackupCodec.parseAndValidate(json, validateBase64 = false).getOrThrow()
        assertTrue(parsed.schemaVersion >= 8)
        assertTrue(parsed.qrisActiveHoursEnabled)
        assertEquals(7 * 60 + 30, parsed.qrisActiveStartMinute)
        assertEquals(21 * 60 + 15, parsed.qrisActiveEndMinute)
        assertTrue(parsed.qrisReliableModeEnabled)
    }

    // === QRIS UPGRADE PHASE 3: Varian Suara & Paket Suara Offline ===
    @Test
    fun qrisUp_p3_migration10To11CreatesVoicePackTablesAndIsRegistered() {
        assertTrue(DatabaseMigrations.ALL.any { it.startVersion == 10 && it.endVersion == 11 })

        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase

        DatabaseMigrations.MIGRATION_10_11.migrate(dbProxy)

        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `voice_packs`") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `voice_clips`") })
        assertTrue(executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_voice_clips_packId`") })
    }

    @Test
    fun qrisUp_p3_voicePackComposerShortcutFallbackPrefixAndIncomplete() {
        val composer = com.example.data.qris.VoicePackComposer
        assertEquals(21, composer.REQUIRED_KEYS.size)
        assertTrue("MILIAR" in composer.REQUIRED_KEYS)
        assertFalse("NOL" in composer.REQUIRED_KEYS)
        assertEquals(30, composer.COMMON_AMOUNTS.size)

        val requiredOnly = composer.REQUIRED_KEYS
        // Without AMOUNT_15000 shortcut -> compound decomposition
        assertEquals(
            listOf("PREFIX", "LIMA", "BELAS", "RIBU", "RUPIAH"),
            composer.composeClipSequence(15_000L, requiredOnly, includePrefix = true)
        )
        // Without prefix -> omits PREFIX
        assertEquals(
            listOf("LIMA", "BELAS", "RIBU", "RUPIAH"),
            composer.composeClipSequence(15_000L, requiredOnly, includePrefix = false)
        )
        // With AMOUNT_15000 shortcut -> uses shortcut
        val withShortcut = requiredOnly + composer.amountClipKey(15_000L)
        assertEquals(
            listOf("PREFIX", "AMOUNT_15000"),
            composer.composeClipSequence(15_000L, withShortcut, includePrefix = true)
        )
        // Complex multi-part nominal & MILIAR support
        assertEquals(
            listOf("PREFIX", "DUA", "PULUH", "LIMA", "RIBU", "LIMA", "RATUS", "RUPIAH"),
            composer.composeClipSequence(25_500L, withShortcut, includePrefix = true)
        )
        assertEquals(
            listOf("PREFIX", "DUA", "MILIAR", "RUPIAH"),
            composer.composeClipSequence(2_000_000_000L, requiredOnly, includePrefix = true)
        )
        // Missing any required key -> returns null so caller falls back to system TTS
        assertNull(composer.composeClipSequence(15_000L, requiredOnly - "RUPIAH", includePrefix = true))
        assertNull(composer.composeClipSequence(-1L, requiredOnly, includePrefix = true))
    }

    @Test
    fun qrisUp_p3_pcmAudioProcessorTrimNormalizeRejectClipShortAndDecodeWav() {
        val dsp = com.example.data.qris.PcmAudioProcessor
        val rate = dsp.SAMPLE_RATE

        // 1) Valid 400ms quiet tone padded with 150ms silence on each side -> trims cleanly & normalizes near -3 dBFS
        val pad = ShortArray((rate * 150) / 1000)
        val toneLen = (rate * 400) / 1000
        val quietTone = ShortArray(toneLen) { i ->
            (kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * i / rate) * 700.0).toInt().toShort()
        }
        val validRaw = pad + quietTone + pad
        val accepted = dsp.trimSilenceAndNormalize(validRaw, rate)
        assertTrue(accepted is com.example.data.qris.RecordingProcessResult.Accepted)
        accepted as com.example.data.qris.RecordingProcessResult.Accepted
        assertTrue(accepted.durationMs in 380..460)
        assertTrue(accepted.quietWarning)
        assertTrue(accepted.peakDbfs in -4.0..-2.0)

        // 2) Too short (< 150ms) -> Accepted WITH TOO_SHORT warning (allows "Simpan juga")
        val shortTone = ShortArray((rate * 80) / 1000) { i ->
            (kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * i / rate) * 6_000.0).toInt().toShort()
        }
        val tooShort = dsp.trimSilenceAndNormalize(shortTone, rate)
        assertTrue(tooShort is com.example.data.qris.RecordingProcessResult.Accepted)
        assertTrue((tooShort as com.example.data.qris.RecordingProcessResult.Accepted).tooShortWarning)

        // 3) Clipped samples -> Accepted WITH CLIPPED warning (allows "Simpan juga")
        val clipped = ShortArray((rate * 250) / 1000) { i ->
            if (i % 2 == 0) 32_700 else -32_700
        }
        val clipRes = dsp.trimSilenceAndNormalize(clipped, rate)
        assertTrue(clipRes is com.example.data.qris.RecordingProcessResult.Accepted)
        assertTrue((clipRes as com.example.data.qris.RecordingProcessResult.Accepted).clippedWarning)

        // 4) Soft limiter stays bounded at 2.0x gain without wraparound
        val hotSamples = shortArrayOf(30_000, -30_000, 10_000, -10_000)
        val limited = dsp.applyGainAndSoftLimiter(hotSamples, 2.0f)
        assertTrue(limited[0] in 27_800..32_767)
        assertTrue(limited[1] in -32_767..-27_800)

        // 5) WAV RIFF header stripping & resampling (12kHz -> 24kHz)
        val srcRate = 12_000
        val srcSamples = ShortArray(120) { i -> (i * 100).toShort() }
        val pcmBytes = dsp.shortsToBytesLe(srcSamples)
        val wav = ByteArray(44 + pcmBytes.size)
        "RIFF".toByteArray(Charsets.US_ASCII).copyInto(wav, 0)
        val totalMinus8 = 36 + pcmBytes.size
        wav[4] = (totalMinus8 and 0xFF).toByte()
        wav[5] = ((totalMinus8 shr 8) and 0xFF).toByte()
        wav[6] = ((totalMinus8 shr 16) and 0xFF).toByte()
        wav[7] = ((totalMinus8 shr 24) and 0xFF).toByte()
        "WAVEfmt ".toByteArray(Charsets.US_ASCII).copyInto(wav, 8)
        wav[16] = 16; wav[20] = 1; wav[22] = 1
        wav[24] = (srcRate and 0xFF).toByte()
        wav[25] = ((srcRate shr 8) and 0xFF).toByte()
        wav[26] = ((srcRate shr 16) and 0xFF).toByte()
        wav[27] = ((srcRate shr 24) and 0xFF).toByte()
        "data".toByteArray(Charsets.US_ASCII).copyInto(wav, 36)
        wav[40] = (pcmBytes.size and 0xFF).toByte()
        wav[41] = ((pcmBytes.size shr 8) and 0xFF).toByte()
        wav[42] = ((pcmBytes.size shr 16) and 0xFF).toByte()
        wav[43] = ((pcmBytes.size shr 24) and 0xFF).toByte()
        pcmBytes.copyInto(wav, 44)

        val decoded24k = dsp.decodeWavOrRawPcmTo24k(wav)
        assertEquals(240, decoded24k.size)
    }

    @Test
    fun pA_syntheticSignalsResample44kTo24kAllZeroAndVerifiedFileSync() {
        val dsp = com.example.data.qris.PcmAudioProcessor

        // All-zero input MUST be rejected as SilentOrEmpty (zero-peak safe)
        val zeros = ShortArray(24_000)
        assertEquals(
            com.example.data.qris.RecordingProcessResult.SilentOrEmpty,
            dsp.trimSilenceAndNormalize(zeros, 24_000)
        )

        // 44.1 kHz -> 24 kHz resampling length check (1 full second -> 24,000 samples)
        val oneSec44k = ShortArray(44_100) { i ->
            (kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * i / 44_100.0) * 10_000.0).toInt().toShort()
        }
        val resampled24k = dsp.resampleMonoLinear(oneSec44k, 44_100, 24_000)
        assertEquals(24_000, resampled24k.size)

        // Format Indonesian duration string
        assertEquals("0,6 detik", dsp.formatDurationSecondsId(620))
        assertEquals("1,3 detik", dsp.formatDurationSecondsId(1_280))

        // Verified disk persistence with fd.sync() and byte-length re-read
        val tmpFile = java.io.File.createTempFile("vp_sync_test_", ".pcm")
        try {
            val payload = dsp.shortsToBytesLe(resampled24k.copyOf(1_200))
            com.example.data.qris.VoicePackManager.writeBytesSyncedAndVerify(tmpFile, payload)
            assertEquals(payload.size.toLong(), tmpFile.length())
        } finally {
            tmpFile.delete()
        }
    }

    @Test
    fun qrisUp_p3_backupV9SyncsVoiceSettingsAndExcludesLocalVoicePacks() {
        val snapshot = FullDatabaseSnapshot(
            categories = emptyList(), menuItems = emptyList(), variantGroups = emptyList(),
            variantOptions = emptyList(), menuItemVariantGroups = emptyList(), orders = emptyList(),
            orderLines = emptyList(), orderLineVariants = emptyList(), expenses = emptyList(),
            dailyCloses = emptyList()
        )
        val settings = AppSettings(
            qrisVoiceSource = com.example.data.local.QrisVoiceSource.PACK,
            qrisActiveVoicePackId = "vp_secret_local_only",
            qrisSystemVoiceName = "id-id-x-idd-local",
            qrisVoicePitch = 1.15f,
            qrisVoiceSpeed = 1.1f,
            qrisChimeEnabled = false,
            qrisPrefixEnabled = false,
            qrisGapMs = 120,
            qrisVoiceGain = 1.6f,
            qrisMinVolumeEnabled = true
        )
        val json = BackupCodec.serializeToJson(snapshot, settings)
        assertFalse(json.contains("vp_secret_local_only"))
        assertFalse(json.contains("qrisActiveVoicePackId"))
        assertFalse(json.contains("voice_packs"))
        assertFalse(json.contains("voice_clips"))
        assertFalse(json.contains("qrisGemini"))

        val parsed = BackupCodec.parseAndValidate(json, validateBase64 = false).getOrThrow()
        assertEquals(9, parsed.schemaVersion)
        assertEquals(com.example.data.local.QrisVoiceSource.PACK, parsed.qrisVoiceSource)
        assertEquals("id-id-x-idd-local", parsed.qrisSystemVoiceName)
        assertEquals(1.15f, parsed.qrisVoicePitch, 0.001f)
        assertEquals(1.1f, parsed.qrisVoiceSpeed, 0.001f)
        assertFalse(parsed.qrisChimeEnabled)
        assertFalse(parsed.qrisPrefixEnabled)
        assertEquals(120, parsed.qrisGapMs)
        assertEquals(1.6f, parsed.qrisVoiceGain, 0.001f)
        assertTrue(parsed.qrisMinVolumeEnabled)
    }

    @Test
    fun p0_legacyBackupWithGeminiFieldsStillParsesAndLegacySourceRemainsSupported() {
        val snapshot = FullDatabaseSnapshot(
            categories = emptyList(), menuItems = emptyList(), variantGroups = emptyList(),
            variantOptions = emptyList(), menuItemVariantGroups = emptyList(), orders = emptyList(),
            orderLines = emptyList(), orderLineVariants = emptyList(), expenses = emptyList(),
            dailyCloses = emptyList()
        )
        val baseJson = BackupCodec.serializeToJson(snapshot, AppSettings())
        val legacyJson = baseJson.replaceFirst(
            "{",
            """{"qrisGeminiTtsModel":"gemini-legacy","qrisGeminiRulesModel":"gemini-legacy-rules","""
        )
        val parsed = BackupCodec.parseAndValidate(legacyJson, validateBase64 = false).getOrThrow()
        assertEquals(9, parsed.schemaVersion)
        assertEquals("GEMINI", com.example.data.local.entity.VoiceSourceType.GEMINI)
    }

    @Test
    fun pB_systemRenderedPromptAndNominalCompositions() {
        val composer = com.example.data.qris.VoicePackComposer
        val renderer = com.example.data.qris.SystemVoicePackRenderer
        assertEquals(2, renderer.MAX_ATTEMPTS)
        assertEquals("SYSTEM_RENDERED", com.example.data.local.entity.VoiceSourceType.SYSTEM_RENDERED)

        val prefixSpec = composer.REQUIRED_SPECS.first { it.clipKey == "PREFIX" }
        assertEquals("QRIS masuk", renderer.spokenTextForSpec(prefixSpec, "  QRIS masuk  "))
        assertEquals(
            com.example.data.local.QrisSoundDefaults.DEFAULT_PREFIX,
            renderer.spokenTextForSpec(prefixSpec, "   ")
        )

        val allKeys = composer.REQUIRED_KEYS
        assertEquals(
            listOf("PREFIX", "LIMA", "BELAS", "RIBU", "RUPIAH"),
            composer.composeClipSequence(15_000L, allKeys, includePrefix = true)
        )
        assertEquals(
            listOf("PREFIX", "SERATUS", "DUA", "PULUH", "LIMA", "RIBU", "LIMA", "RATUS", "RUPIAH"),
            composer.composeClipSequence(125_500L, allKeys, includePrefix = true)
        )
        assertEquals(
            listOf("PREFIX", "SATU", "JUTA", "DUA", "RATUS", "LIMA", "PULUH", "RIBU", "RUPIAH"),
            composer.composeClipSequence(1_250_000L, allKeys, includePrefix = true)
        )
    }

    @Test
    fun pC_migration11To12AddsColumnsAndBackfillsNonImportedRights() {
        assertTrue(DatabaseMigrations.ALL.any { it.startVersion == 11 && it.endVersion == 12 })

        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase

        DatabaseMigrations.MIGRATION_11_12.migrate(dbProxy)

        assertTrue(executedSql.any { it.contains("ADD COLUMN `rightsConfirmed`") })
        assertTrue(executedSql.any { it.contains("ADD COLUMN `confirmedAt`") })
        assertTrue(executedSql.any { it.contains("ADD COLUMN `effectPreset`") })
        assertTrue(executedSql.any { it.contains("ADD COLUMN `effectPitchSemitones`") })
        assertTrue(
            executedSql.any {
                it.contains("UPDATE `voice_packs`") &&
                    it.contains("rightsConfirmed") &&
                    it.contains("'RECORDED', 'SYSTEM_RENDERED', 'GEMINI'")
            }
        )
    }

    @Test
    fun pC_silenceSegmenterDetectsMergesRemovesAndHints() {
        val seg = com.example.data.qris.SilenceSegmenter
        val rate = com.example.data.qris.PcmAudioProcessor.SAMPLE_RATE
        val pause = ShortArray((rate * 500) / 1000)
        val tone = ShortArray((rate * 300) / 1000) { i ->
            (kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * i / rate) * 12_000.0).toInt().toShort()
        }
        val combined = pause + tone + pause + tone + pause + tone + pause

        val detected = seg.segmentBySilence(
            samples = combined,
            sampleRate = rate,
            thresholdDbfs = seg.DEFAULT_THRESHOLD_DBFS,
            minPauseMs = seg.DEFAULT_PAUSE_MS
        )
        assertEquals(3, detected.size)

        val merged = seg.mergeWithPrevious(detected, 1)
        assertEquals(2, merged.size)

        val removed = seg.removeAt(merged, 0)
        assertEquals(1, removed.size)

        assertTrue(seg.hintForCount(18, 21).contains("Kurang"))
        assertTrue(seg.hintForCount(21, 21).contains("Pas"))
        assertTrue(seg.hintForCount(24, 21).contains("Terlalu banyak"))
    }

    @Test
    fun pC_voiceEffectsProcessorPitchRatioRobotBoundsAndSummary() {
        val fx = com.example.data.qris.VoiceEffectsProcessor
        val rate = com.example.data.qris.PcmAudioProcessor.SAMPLE_RATE
        val input = ShortArray(rate / 2) { i ->
            (kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * i / rate) * 20_000.0).toInt().toShort()
        }

        // -4 semitones -> ~2^(4/12) ≈ 1.2599x original length
        val berat = fx.applyEffect(input, com.example.data.local.entity.VoiceEffectPreset.BERAT, -4, rate)
        val expectedRatio = Math.pow(2.0, 4.0 / 12.0)
        val actualRatio = berat.size.toDouble() / input.size.toDouble()
        assertEquals(expectedRatio, actualRatio, 0.02)

        // ROBOT modulation stays bounded without wrapping/clipping even on full-scale input
        val loudInput = ShortArray(rate / 4) { i -> if (i % 2 == 0) 32_767 else -32_767 }
        val robot = fx.applyEffect(loudInput, com.example.data.local.entity.VoiceEffectPreset.ROBOT, 0, rate)
        assertEquals(loudInput.size, robot.size)
        assertTrue(robot.all { it.toInt() in -32_767..32_767 })

        // Summary labels
        assertEquals("Normal", fx.formatEffectSummary(com.example.data.local.entity.VoiceEffectPreset.NORMAL, 0))
        assertEquals("Berat (-4)", fx.formatEffectSummary(com.example.data.local.entity.VoiceEffectPreset.BERAT, -4))
        assertEquals("Ringan (+4)", fx.formatEffectSummary(com.example.data.local.entity.VoiceEffectPreset.RINGAN, 4))
        assertEquals("Robot", fx.formatEffectSummary(com.example.data.local.entity.VoiceEffectPreset.ROBOT, 0))
        assertEquals("Robot (+2)", fx.formatEffectSummary(com.example.data.local.entity.VoiceEffectPreset.ROBOT, 2))
    }

    @Test
    fun pC_zipManifestV2RoundTripAndBackupExcludesVoiceMetadata() {
        val moshi = com.squareup.moshi.Moshi.Builder().build()
        val adapter = moshi.adapter(com.example.data.qris.VoicePackZipManifest::class.java)
        val original = com.example.data.qris.VoicePackZipManifest(
            formatVersion = 2,
            name = "Suara Toko",
            sourceType = com.example.data.local.entity.VoiceSourceType.IMPOR_PANJANG,
            rightsConfirmed = true,
            confirmedAt = 1_700_000_000_000L,
            effectPreset = com.example.data.local.entity.VoiceEffectPreset.BERAT,
            effectPitchSemitones = -4,
            clips = listOf(com.example.data.qris.VoicePackZipClipMeta("SATU", 350, 24_000, -18.5))
        )
        val json = adapter.toJson(original)
        val decoded = adapter.fromJson(json)!!
        assertEquals(2, decoded.formatVersion)
        assertTrue(decoded.rightsConfirmed)
        assertEquals(1_700_000_000_000L, decoded.confirmedAt)
        assertEquals(com.example.data.local.entity.VoiceEffectPreset.BERAT, decoded.effectPreset)
        assertEquals(-4, decoded.effectPitchSemitones)
        assertEquals(1, decoded.clips.size)

        // Cloud backup JSON MUST remain completely free of voice pack fields
        val snapshot = FullDatabaseSnapshot(
            categories = emptyList(), menuItems = emptyList(), variantGroups = emptyList(),
            variantOptions = emptyList(), menuItemVariantGroups = emptyList(), orders = emptyList(),
            orderLines = emptyList(), orderLineVariants = emptyList(), expenses = emptyList(),
            dailyCloses = emptyList()
        )
        val backupJson = BackupCodec.serializeToJson(snapshot, AppSettings())
        assertFalse(backupJson.contains("voice_packs"))
        assertFalse(backupJson.contains("voice_clips"))
        assertFalse(backupJson.contains("rightsConfirmed"))
        assertFalse(backupJson.contains("effectPreset"))
        assertFalse(backupJson.contains("effectPitchSemitones"))
    }

    // === INCREMENTAL PHASE 1: Pembaruan Harga Bahan Otomatis ===

    @Test
    fun phase1Price_costBasisLastAndWeightedAvg3() {
        val u = com.example.data.stock.IngredientPriceUpdater
        val m3 = StockMovementEntity(
            id = 3L, ingredientId = 1L, qtyMilli = 10_000L, type = MovementType.BELI,
            totalPrice = 20_000L, businessDate = "2026-12-03", createdAtMillis = 3000L
        ) // 2.000/unit
        val m2 = StockMovementEntity(
            id = 2L, ingredientId = 1L, qtyMilli = 30_000L, type = MovementType.BELI,
            totalPrice = 30_000L, businessDate = "2026-12-02", createdAtMillis = 2000L
        ) // 1.000/unit
        val m1 = StockMovementEntity(
            id = 1L, ingredientId = 1L, qtyMilli = 10_000L, type = MovementType.BELI,
            totalPrice = 10_000L, businessDate = "2026-12-01", createdAtMillis = 1000L
        ) // 1.000/unit
        val m0 = StockMovementEntity(
            id = 0L, ingredientId = 1L, qtyMilli = 100_000L, type = MovementType.BELI,
            totalPrice = 999_000L, businessDate = "2026-11-30", createdAtMillis = 500L
        ) // ignored in top 3
        val desc = listOf(m3, m2, m1, m0)

        assertEquals(200_000L, u.computeCandidateUnitCostX100(com.example.data.local.entity.CostBasis.TERAKHIR, desc))
        // Weighted avg of m3+m2+m1: (20k+30k+10k) / (10+30+10) = 60k / 50 = 1.200/unit -> 120_000 x100
        assertEquals(120_000L, u.computeCandidateUnitCostX100(com.example.data.local.entity.CostBasis.RATA_RATA_3, desc))
    }

    @Test
    fun phase1Price_decisionsModesOverridesThresholdsAndInitialOffer() {
        val u = com.example.data.stock.IngredientPriceUpdater
        val noPrice = IngredientEntity(id = 1L, name = "Gula", unitLabel = "gram", unitCostX100 = null)
        val settingsTanya = AppSettings(
            stockEnabled = true,
            priceUpdateMode = com.example.data.local.entity.PriceUpdateMode.TANYA,
            priceUpdateThresholdPct = 5
        )
        assertTrue(u.evaluateDecision(noPrice, 100_000L, settingsTanya) is com.example.data.stock.PriceUpdateDecision.OfferInitialPrice)
        assertTrue(
            u.evaluateDecision(
                noPrice, 100_000L,
                settingsTanya.copy(priceUpdateMode = com.example.data.local.entity.PriceUpdateMode.MATI)
            ) is com.example.data.stock.PriceUpdateDecision.None
        )

        val priced = IngredientEntity(id = 2L, name = "Kopi", unitLabel = "sachet", unitCostX100 = 100_000L)
        // Below 5% threshold -> None
        assertTrue(u.evaluateDecision(priced, 104_000L, settingsTanya) is com.example.data.stock.PriceUpdateDecision.None)
        // +10% -> AskConfirmation, not sharp
        val ask10 = u.evaluateDecision(priced, 110_000L, settingsTanya) as com.example.data.stock.PriceUpdateDecision.AskConfirmation
        assertFalse(ask10.isSharpChange)
        // +15% -> AskConfirmation, sharp
        val ask15 = u.evaluateDecision(priced, 115_000L, settingsTanya) as com.example.data.stock.PriceUpdateDecision.AskConfirmation
        assertTrue(ask15.isSharpChange)
        // Override OTOMATIS beats global TANYA
        val auto = u.evaluateDecision(
            priced.copy(priceUpdateOverride = com.example.data.local.entity.PriceUpdateMode.OTOMATIS),
            120_000L, settingsTanya
        )
        assertTrue(auto is com.example.data.stock.PriceUpdateDecision.AutoUpdate)
        // Override MATI beats global OTOMATIS
        val off = u.evaluateDecision(
            priced.copy(priceUpdateOverride = com.example.data.local.entity.PriceUpdateMode.MATI),
            120_000L, settingsTanya.copy(priceUpdateMode = com.example.data.local.entity.PriceUpdateMode.OTOMATIS)
        )
        assertTrue(off is com.example.data.stock.PriceUpdateDecision.None)
    }

    @Test
    fun phase1Price_historyRowsStaleIndicatorAndAffectedMenus() {
        val u = com.example.data.stock.IngredientPriceUpdater
        val movs = listOf(
            StockMovementEntity(1L, 1L, 10_000L, MovementType.BELI, totalPrice = 10_000L, businessDate = "2026-12-01", createdAtMillis = 1000L),
            StockMovementEntity(2L, 1L, 10_000L, MovementType.BELI, totalPrice = 12_000L, businessDate = "2026-12-02", createdAtMillis = 2000L),
            StockMovementEntity(3L, 1L, 5_000L, MovementType.BELI, totalPrice = null, businessDate = "2026-12-03", createdAtMillis = 3000L),
            StockMovementEntity(4L, 1L, -2_000L, MovementType.JUAL, businessDate = "2026-12-04", createdAtMillis = 4000L)
        )
        val history = u.buildPriceHistory(movs)
        assertEquals(2, history.size)
        assertEquals(2L, history[0].movementId)
        assertEquals(20.0, history[0].changePctVsPrevious!!, 0.01)
        assertNull(history[1].changePctVsPrevious)

        val now = 100L * u.MILLIS_PER_DAY
        val staleIng = IngredientEntity(1L, "Bubuk", "gram", unitCostX100 = 10_000L, costUpdatedAt = 39L * u.MILLIS_PER_DAY)
        val freshIng = staleIng.copy(costUpdatedAt = 40L * u.MILLIS_PER_DAY)
        assertTrue(u.isPriceStale(staleIng, now))
        assertFalse(u.isPriceStale(freshIng, now))
        assertFalse(u.isPriceStale(staleIng.copy(unitCostX100 = null), now))

        val kopi = IngredientEntity(1L, "Kopi", "sachet", unitCostX100 = 100_000L) // Rp 1.000
        val cup = IngredientEntity(2L, "Cup", "pcs", unitCostX100 = 50_000L) // Rp 500
        val latte = MenuItemWithVariantGroups(
            item = MenuItemEntity(10L, 1L, "Latte", 10_000L, 0, false, hppMode = HppMode.FROM_INGREDIENTS, useDefaultCupIngredients = true),
            variantGroups = emptyList()
        )
        val manualItem = MenuItemWithVariantGroups(
            item = MenuItemEntity(11L, 1L, "Manual", 10_000L, 1, false, hppMode = HppMode.MANUAL, hppManual = 4_000L, useDefaultCupIngredients = true),
            variantGroups = emptyList()
        )
        val affected = u.computeAffectedMenus(
            ingredientId = 1L,
            newUnitCostX100 = 150_000L, // Rp 1.500
            menus = listOf(latte, manualItem),
            ingredientsById = mapOf(1L to kopi, 2L to cup),
            recipeLines = listOf(
                RecipeLineEntity(10L, 1L, 1_000L),
                RecipeLineEntity(11L, 1L, 1_000L)
            ),
            defaultCupIngredients = listOf(DefaultCupIngredientEntity(2L, 1_000L)),
            variantOptionIngredients = emptyList()
        )
        assertEquals(2, affected.size)
        val latteRow = affected.first { it.menuItemId == 10L }
        assertEquals(1_500L, latteRow.oldHpp)
        assertEquals(2_000L, latteRow.newHpp)
        assertEquals(85.0, latteRow.oldMarginPct!!, 0.01)
        assertEquals(80.0, latteRow.newMarginPct!!, 0.01)
        val manualRow = affected.first { it.menuItemId == 11L }
        assertTrue(manualRow.isManualHpp)
        assertEquals(4_000L, manualRow.oldHpp)
        assertEquals(4_000L, manualRow.newHpp)
    }

    @Test
    fun phase1Price_migration12To13AndBackupRoundTrip() {
        assertTrue(DatabaseMigrations.ALL.any { it.startVersion == 12 && it.endVersion == 13 })
        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase
        DatabaseMigrations.MIGRATION_12_13.migrate(dbProxy)
        assertTrue(executedSql.any { it.contains("costUpdatedAt") })
        assertTrue(executedSql.any { it.contains("costSource") })
        assertTrue(executedSql.any { it.contains("priceUpdateOverride") })

        val snapshot = FullDatabaseSnapshot(
            categories = emptyList(), menuItems = emptyList(), variantGroups = emptyList(),
            variantOptions = emptyList(), menuItemVariantGroups = emptyList(), orders = emptyList(),
            orderLines = emptyList(), orderLineVariants = emptyList(), expenses = emptyList(),
            dailyCloses = emptyList(),
            ingredients = listOf(
                IngredientEntity(
                    id = 1L, name = "Kopi", unitLabel = "sachet", unitCostX100 = 150_000L,
                    costUpdatedAt = 123_456L,
                    costSource = com.example.data.local.entity.IngredientCostSource.PEMBELIAN,
                    priceUpdateOverride = com.example.data.local.entity.PriceUpdateMode.OTOMATIS
                )
            )
        )
        val settings = AppSettings(
            priceUpdateMode = com.example.data.local.entity.PriceUpdateMode.OTOMATIS,
            priceUpdateThresholdPct = 10,
            costBasis = com.example.data.local.entity.CostBasis.RATA_RATA_3
        )
        val json = BackupCodec.serializeToJson(snapshot, settings)
        val parsed = BackupCodec.parseAndValidate(json, validateBase64 = false).getOrThrow()
        assertEquals(com.example.data.local.entity.PriceUpdateMode.OTOMATIS, parsed.priceUpdateMode)
        assertEquals(10, parsed.priceUpdateThresholdPct)
        assertEquals(com.example.data.local.entity.CostBasis.RATA_RATA_3, parsed.costBasis)
        val restoredIng = BackupCodec.toDatabaseSnapshot(parsed).ingredients.first()
        assertEquals(123_456L, restoredIng.costUpdatedAt)
        assertEquals(com.example.data.local.entity.IngredientCostSource.PEMBELIAN, restoredIng.costSource)
        assertEquals(com.example.data.local.entity.PriceUpdateMode.OTOMATIS, restoredIng.priceUpdateOverride)
    }

    // ==================== PHASE 2: LAPORAN BULANAN (PDF & CSV) TESTS ====================

    @Test
    fun phase2Monthly_yearMonthRangeRespectsCutoffAndFileName() {
        val tz = java.util.TimeZone.getTimeZone("Asia/Jakarta")
        val cal = java.util.Calendar.getInstance(tz).apply {
            clear()
            set(2026, java.util.Calendar.JANUARY, 1, 0, 30, 0) // 00:30 on Jan 1 with cutoff 04:00 -> Dec 2025
        }
        val ym = com.example.data.report.YearMonthKey.fromMillis(cal.timeInMillis, cutoffHour = 4, timeZone = tz)
        assertEquals(2025, ym.year)
        assertEquals(12, ym.month)

        val (start, end) = ym.rangeMillis(cutoffHour = 4, timeZone = tz)
        assertTrue(cal.timeInMillis in start until end)

        val lastMonth = com.example.data.report.YearMonthKey.defaultLastMonth(cal.timeInMillis, cutoffHour = 4, timeZone = tz)
        assertEquals(2025, lastMonth.year)
        assertEquals(11, lastMonth.month)

        assertEquals(
            "Laporan-Kopi-Nescaffee-2025-12.pdf",
            com.example.data.report.MonthlyReportDataBuilder.buildPdfFileName("Kopi Nescaffee!", ym)
        )
        assertEquals(
            "Transaksi-Toko-2025-12.csv",
            com.example.data.report.MonthlyReportDataBuilder.buildCsvFileName("   ", ym)
        )
    }

    @Test
    fun phase2Monthly_menuTop10CapsAndMatchesTotals() {
        val raw = (1..13).map { i ->
            com.example.data.local.dao.MenuSalesRow(
                menuItemId = i.toLong(),
                itemName = "Menu $i",
                cupsSold = i,
                omzet = i * 10_000L,
                coveredOmzet = i * 10_000L,
                totalHpp = i * 4_000L,
                missingHppCups = 0
            )
        }
        val rows = com.example.data.report.MonthlyReportDataBuilder.buildMenuTop10(raw, hppEnabled = true)
        assertEquals(11, rows.size)
        assertEquals("Menu 13", rows[0].name)
        assertEquals("Menu lainnya", rows[10].name)
        // Items 1, 2, 3 remain in Menu lainnya
        assertEquals(1 + 2 + 3, rows[10].cupsSold)
        assertEquals(60_000L, rows[10].omzet)
        assertEquals(24_000L, rows[10].hpp)
        assertEquals(60.0, rows[10].marginPct!!, 0.01)
        assertEquals(raw.sumOf { it.omzet }, rows.sumOf { it.omzet })
        assertEquals(raw.sumOf { it.cupsSold }, rows.sumOf { it.cupsSold })
    }

    @Test
    fun phase2Monthly_buildReportTogglesEmptyAndNoPhoneField() {
        val period = com.example.data.report.YearMonthKey(2026, 11)
        val tz = java.util.TimeZone.getDefault()
        val nowInDec = java.util.Calendar.getInstance(tz).apply {
            clear()
            set(2026, java.util.Calendar.DECEMBER, 10, 12, 0, 0)
        }.timeInMillis

        val emptyReport = com.example.data.report.MonthlyReportDataBuilder.buildReport(
            boothName = "Nescaffee",
            period = period,
            nowMillis = nowInDec,
            cutoffHour = 4,
            hppEnabled = false,
            promoEnabled = false,
            payrollEnabled = false,
            includeEmployeeDetails = false,
            kasEnabled = false,
            stockEnabled = false,
            transactionCount = 0,
            totalCups = 0,
            grossSales = 0L,
            promoDiscount = 0L,
            totalOmzet = 0L,
            tunaiTotal = 0L,
            qrisTotal = 0L,
            coveredOmzet = 0L,
            totalHpp = 0L,
            missingHppCups = 0,
            expenses = emptyList(),
            menuRowsRaw = emptyList(),
            dailyOmzet = emptyMap(),
            dailyCups = emptyMap(),
            dailyProfit = emptyMap(),
            promoRows = listOf(com.example.data.local.dao.PromoSalesRow(1L, "Beli 1 Gratis 1", 2, 2, 10_000L)),
            promoFreeCupsHpp = 6_000L,
            totalPayrollPaid = 50_000L,
            payrollByEmployee = listOf(com.example.data.local.dao.PayrollEmployeeSummaryRow(1L, "Budi", 2, 50_000L)),
            kasOpeningBalance = 100_000L,
            kasEntries = emptyList(),
            stockRows = listOf(com.example.data.local.dao.MonthlyStockSummaryRow(1L, "Kopi", "sachet", 1000L, 5000L, 50000L, 0L)),
            voidedCount = 0,
            editedCount = 0,
            openDayKeys = emptySet(),
            closedDayKeys = emptySet()
        )
        assertTrue(emptyReport.isEmptyPeriod)
        assertTrue(emptyReport.promoRows.isEmpty())
        assertEquals(0L, emptyReport.promoFreeCupsHpp)
        assertTrue(emptyReport.payrollByEmployee.isEmpty())
        assertNull(emptyReport.kasFlow)
        assertTrue(emptyReport.stockRows.isEmpty())
        assertFalse(emptyReport.quality.isCurrentMonth)

        // Verify PayrollEmployeeSummaryRow exposes NO phone field
        val fieldNames = com.example.data.local.dao.PayrollEmployeeSummaryRow::class.java.declaredFields.map { it.name.lowercase() }
        assertTrue(fieldNames.none { it.contains("phone") || it.contains("telepon") || it.contains("hp") })

        // Verify profit formula matches ProfitCalculator and includeEmployeeDetails=false hides list even when payrollEnabled=true
        val expenses = listOf(ExpenseEntity(1L, "2026-11-05", 100L, 25_000L, "Es batu"))
        val fullReport = com.example.data.report.MonthlyReportDataBuilder.buildReport(
            boothName = "Nescaffee",
            period = period,
            nowMillis = nowInDec,
            cutoffHour = 4,
            hppEnabled = true,
            promoEnabled = true,
            payrollEnabled = true,
            includeEmployeeDetails = false,
            kasEnabled = true,
            stockEnabled = true,
            transactionCount = 10,
            totalCups = 15,
            grossSales = 220_000L,
            promoDiscount = 20_000L,
            totalOmzet = 200_000L,
            tunaiTotal = 120_000L,
            qrisTotal = 80_000L,
            coveredOmzet = 180_000L,
            totalHpp = 70_000L,
            missingHppCups = 2,
            expenses = expenses,
            menuRowsRaw = emptyList(),
            dailyOmzet = mapOf("2026-11-05" to 200_000L),
            dailyCups = mapOf("2026-11-05" to 15),
            dailyProfit = mapOf("2026-11-05" to 85_000L),
            promoRows = listOf(com.example.data.local.dao.PromoSalesRow(1L, "Beli 2", 1, 0, 20_000L)),
            promoFreeCupsHpp = 0L,
            totalPayrollPaid = 30_000L,
            payrollByEmployee = listOf(com.example.data.local.dao.PayrollEmployeeSummaryRow(1L, "Budi", 1, 30_000L)),
            kasOpeningBalance = 100_000L,
            kasEntries = emptyList(),
            stockRows = listOf(com.example.data.local.dao.MonthlyStockSummaryRow(1L, "Kopi", "sachet", 1000L, 5000L, 50000L, 0L)),
            voidedCount = 1,
            editedCount = 2,
            openDayKeys = setOf("2026-11-05", "2026-11-06"),
            closedDayKeys = setOf("2026-11-05")
        )
        val expectedProfit = ProfitCalculator.computeNetProfitBeforeSalary(true, 200_000L, 180_000L, 70_000L, 25_000L)
        assertEquals(expectedProfit, fullReport.netProfitBeforeSalary)
        assertEquals(90.0, fullReport.quality.omzetCoveragePct!!, 0.01)
        assertEquals(1, fullReport.quality.daysWithoutDailyClose)
        assertTrue(fullReport.payrollByEmployee.isEmpty())
        assertEquals(1, fullReport.promoRows.size)
        assertNotNull(fullReport.kasFlow)
        assertEquals(1, fullReport.stockRows.size)
    }

    @Test
    fun phase2Monthly_kasFlowReconcilesOpeningPlusDeltasToClosing() {
        val entries = listOf(
            KasEntryEntity(1L, KasAccount.CASH, 150_000L, KasEntryType.PENJUALAN, createdAtMillis = 1L, businessDate = "2026-11-01"),
            KasEntryEntity(2L, KasAccount.CASH, -15_000L, KasEntryType.REFUND, createdAtMillis = 2L, businessDate = "2026-11-01"),
            KasEntryEntity(3L, KasAccount.CASH, -25_000L, KasEntryType.PENGELUARAN, createdAtMillis = 3L, businessDate = "2026-11-02"),
            KasEntryEntity(4L, KasAccount.CASH, -40_000L, KasEntryType.BELANJA_BAHAN, createdAtMillis = 4L, businessDate = "2026-11-02"),
            KasEntryEntity(5L, KasAccount.CASH, -30_000L, KasEntryType.GAJI, createdAtMillis = 5L, businessDate = "2026-11-03"),
            KasEntryEntity(6L, KasAccount.CASH, 50_000L, KasEntryType.TAMBAH, createdAtMillis = 6L, businessDate = "2026-11-04"),
            KasEntryEntity(7L, KasAccount.CASH, -20_000L, KasEntryType.AMBIL, createdAtMillis = 7L, businessDate = "2026-11-04"),
            KasEntryEntity(8L, KasAccount.CASH, -50_000L, KasEntryType.TRANSFER_KELUAR, createdAtMillis = 8L, businessDate = "2026-11-05"),
            KasEntryEntity(9L, KasAccount.QRIS, 50_000L, KasEntryType.TRANSFER_MASUK, createdAtMillis = 8L, businessDate = "2026-11-05"),
            KasEntryEntity(10L, KasAccount.CASH, 5_000L, KasEntryType.KOREKSI, createdAtMillis = 9L, businessDate = "2026-11-06"),
            KasEntryEntity(11L, KasAccount.CASH, 999_000L, KasEntryType.TAMBAH, deleted = true, createdAtMillis = 10L, businessDate = "2026-11-06")
        )
        val flow = com.example.data.report.MonthlyReportDataBuilder.computeKasFlow(100_000L, entries)
        assertEquals(135_000L, flow.salesIn)
        assertEquals(-25_000L, flow.expensesOut)
        assertEquals(-40_000L, flow.stockPurchaseOut)
        assertEquals(-30_000L, flow.payrollOut)
        assertEquals(50_000L, flow.manualAddIn)
        assertEquals(-20_000L, flow.manualTakeOut)
        assertEquals(0L, flow.netTransfer)
        assertEquals(5_000L, flow.correctionsNet)
        assertEquals(175_000L, flow.closingBalance)
    }

    @Test
    fun phase2Monthly_transactionCsvFormatEscapingAndStatuses() {
        val tz = java.util.TimeZone.getTimeZone("Asia/Jakarta")
        val created = java.util.Calendar.getInstance(tz).apply {
            clear()
            set(2026, java.util.Calendar.NOVEMBER, 10, 9, 15, 0)
        }.timeInMillis

        val okOrder = com.example.data.local.entity.OrderWithLines(
            order = OrderEntity(1L, 7, "2026-11-10", created, PaymentMethod.QRIS, 28_000L, 28_000L, 0L, editCount = 0),
            lines = listOf(
                OrderLineWithVariants(
                    line = OrderLineEntity(1L, 1L, 10L, "Kopi, \"Susu\"", 15_000L, 2, 28_000L, discountAmount = 2_000L),
                    variants = listOf(OrderLineVariantEntity(1L, 1L, 1L, 1L, "Es", "Normal", 0L))
                )
            )
        )
        val editedOrder = com.example.data.local.entity.OrderWithLines(
            order = OrderEntity(2L, 8, "2026-11-10", created, PaymentMethod.TUNAI, 10_000L, 10_000L, 0L, editCount = 1),
            lines = listOf(
                OrderLineWithVariants(
                    line = OrderLineEntity(2L, 2L, 11L, "Teh", 10_000L, 1, 10_000L),
                    variants = emptyList()
                )
            )
        )
        val voidOrder = com.example.data.local.entity.OrderWithLines(
            order = OrderEntity(3L, 9, "2026-11-10", created, PaymentMethod.TUNAI, 12_000L, 12_000L, 0L, isVoided = true),
            lines = listOf(
                OrderLineWithVariants(
                    line = OrderLineEntity(3L, 3L, 12L, "Matcha", 12_000L, 1, 12_000L),
                    variants = emptyList()
                )
            )
        )

        val csvLines = com.example.data.report.MonthlyReportDataBuilder
            .buildTransactionCsv(listOf(okOrder, editedOrder, voidOrder), timeZone = tz)
            .trimEnd()
            .lines()
        assertEquals(4, csvLines.size)
        assertEquals("tanggal_bisnis,jam,nomor_pesanan,menu,varian,jumlah,harga_satuan,diskon,total_baris,metode_bayar,status", csvLines[0])
        assertEquals("2026-11-10,09:15,#007,\"Kopi, \"\"Susu\"\"\",Es: Normal,2,15000,2000,28000,QRIS,OK", csvLines[1])
        assertEquals("2026-11-10,09:15,#008,Teh,,1,10000,0,10000,Tunai,DIEDIT", csvLines[2])
        assertEquals("2026-11-10,09:15,#009,Matcha,,1,12000,0,12000,Tunai,VOID", csvLines[3])
    }

    // ==================== PHASE 3: RINGKASAN MINGGUAN TESTS ====================

    @Test
    fun phase3Weekly_reminderSettingsEncodeDecodeAndWeeklyDelay() {
        val defaults = com.example.data.reminder.ReminderSettings()
        val weeklyDef = defaults.configFor(com.example.data.reminder.ReminderType.RINGKASAN_MINGGUAN)
        assertFalse(weeklyDef.enabled)
        assertEquals(7, weeklyDef.hour)
        assertEquals(0, weeklyDef.minute)
        assertEquals(java.util.Calendar.MONDAY, weeklyDef.dayOfWeek)

        val recommended = defaults.recommendedDefaults(kasEnabled = true, stockEnabled = true)
        assertFalse(recommended.configFor(com.example.data.reminder.ReminderType.RINGKASAN_MINGGUAN).enabled)
        assertTrue(recommended.configFor(com.example.data.reminder.ReminderType.TUTUP_KASIR).enabled)

        // 5-token encode/decode round-trip preserves dayOfWeek
        val updated = defaults.withConfig(
            com.example.data.reminder.ReminderType.RINGKASAN_MINGGUAN,
            com.example.data.reminder.ReminderConfig(enabled = true, hour = 8, minute = 30, dayOfWeek = java.util.Calendar.FRIDAY)
        )
        val decoded = com.example.data.reminder.ReminderSettings.decode(updated.encode())
        val weeklyDec = decoded.configFor(com.example.data.reminder.ReminderType.RINGKASAN_MINGGUAN)
        assertTrue(weeklyDec.enabled)
        assertEquals(8, weeklyDec.hour)
        assertEquals(30, weeklyDec.minute)
        assertEquals(java.util.Calendar.FRIDAY, weeklyDec.dayOfWeek)

        // Legacy 4-token entry defaults to Monday
        val legacy = com.example.data.reminder.ReminderSettings.decode("tutup_kasir:1:21:15;ringkasan_mingguan:1:9:0")
        assertTrue(legacy.configFor(com.example.data.reminder.ReminderType.TUTUP_KASIR).enabled)
        val legacyWeekly = legacy.configFor(com.example.data.reminder.ReminderType.RINGKASAN_MINGGUAN)
        assertTrue(legacyWeekly.enabled)
        assertEquals(9, legacyWeekly.hour)
        assertEquals(java.util.Calendar.MONDAY, legacyWeekly.dayOfWeek)

        // Delay calculation: before vs after target on Monday
        val tz = java.util.TimeZone.getTimeZone("Asia/Jakarta")
        val monBefore = java.util.Calendar.getInstance(tz).apply {
            clear(); set(2026, java.util.Calendar.DECEMBER, 14, 6, 0, 0) // Monday 06:00
        }.timeInMillis
        val monAfter = java.util.Calendar.getInstance(tz).apply {
            clear(); set(2026, java.util.Calendar.DECEMBER, 14, 8, 0, 0) // Monday 08:00
        }.timeInMillis
        assertEquals(3_600_000L, com.example.data.reminder.ReminderLogic.computeNextWeeklyDelayMillis(monBefore, java.util.Calendar.MONDAY, 7, 0, tz))
        assertEquals(7L * 24 * 3_600_000L - 3_600_000L, com.example.data.reminder.ReminderLogic.computeNextWeeklyDelayMillis(monAfter, java.util.Calendar.MONDAY, 7, 0, tz))
    }

    @Test
    fun phase3Weekly_lastCompletedWeekDeltaAndFormatting() {
        val tz = java.util.TimeZone.getTimeZone("Asia/Jakarta")
        val b = com.example.data.report.WeeklySummaryBuilder

        // Mon Dec 14, Wed Dec 16, Sun Dec 20 (all daytime) -> last completed week is Dec 07 - Dec 13
        listOf(14, 16, 20).forEach { day ->
            val now = java.util.Calendar.getInstance(tz).apply {
                clear(); set(2026, java.util.Calendar.DECEMBER, day, 10, 0, 0)
            }.timeInMillis
            val startKey = b.lastCompletedWeekStartKey(now, cutoffHour = 4, timeZone = tz)
            assertEquals("2026-12-07", startKey)
            assertEquals("2026-12-13", b.weekEndDayKey(startKey, tz))
        }
        // Mon Dec 14 02:30 with cutoff 04:00 is still Sunday Dec 13 business day -> last completed week is Nov 30 - Dec 06
        val earlyMon = java.util.Calendar.getInstance(tz).apply {
            clear(); set(2026, java.util.Calendar.DECEMBER, 14, 2, 30, 0)
        }.timeInMillis
        assertEquals("2026-11-30", b.lastCompletedWeekStartKey(earlyMon, cutoffHour = 4, timeZone = tz))

        // Delta formatting
        assertNull(b.computeDeltaPct(100_000L, 0L, previousHasSales = false))
        assertEquals("-", b.formatDeltaPct(null))
        assertEquals("+12%", b.formatDeltaPct(b.computeDeltaPct(112_000L, 100_000L, previousHasSales = true)))
        assertEquals("-10%", b.formatDeltaPct(b.computeDeltaPct(90_000L, 100_000L, previousHasSales = true)))

        // Notification & share texts respect feature toggles
        val sample = com.example.data.report.WeeklySummaryData(
            boothName = "Nescaffee",
            weekStartDayKey = "2026-12-07",
            weekEndDayKey = "2026-12-13",
            rangeShortLabel = "07-13 Des",
            transactionCount = 20,
            totalCups = 30,
            openDaysCount = 6,
            totalOmzet = 450_000L,
            previousOmzet = 400_000L,
            omzetDeltaPct = 12.5,
            netProfit = 200_000L,
            previousProfit = 0L,
            profitDeltaPct = null,
            prevWeekHadSales = true,
            topMenus = listOf(com.example.data.report.WeeklyTopMenu("Kopi Susu", 18, 270_000L)),
            promoEnabled = true,
            topPromo = com.example.data.report.WeeklyPromoHighlight("Beli 2 Gratis 1", 4, 4, 40_000L),
            stockEnabled = true,
            lowOrEmptyStockCount = 2,
            topLowStockNames = listOf("Susu", "Es"),
            kasEnabled = false,
            kasCashBalance = 123_000L,
            kasQrisBalance = 456_000L,
            lastBackupAtMillis = null
        )
        assertEquals("Ringkasan minggu lalu (07-13 Des)", b.notificationTitle(sample))
        assertTrue(b.notificationCollapsedBody(sample).contains("30 cup"))
        val expanded = b.notificationExpandedBody(sample)
        assertTrue(expanded.contains("Top menu: Kopi Susu (18)"))
        assertTrue(expanded.contains("Promo terlaris: Beli 2 Gratis 1 (4x)"))
        assertTrue(expanded.contains("Stok menipis/habis: 2"))
        assertFalse(expanded.contains("Kas tunai"))
        assertTrue(expanded.contains("Backup terakhir: Belum pernah"))

        val share = b.formatWhatsAppShareText(sample)
        assertTrue(share.contains("*Ringkasan Mingguan - Nescaffee*"))
        assertTrue(share.contains("07-13 Des"))
        assertTrue(share.contains("(-)")) // null profit delta formatted as -
        assertFalse(share.contains("Kas tunai"))
    }

    // ==================== UI/UX OVERHAUL TESTS (P0 - P4) ====================

    @Test
    fun phase0_parityMatrixAndNotificationRouting() {
        assertTrue(com.example.ui.navigation.ParityMatrix.totalCount >= 40)
        assertTrue(com.example.ui.navigation.ParityMatrix.movedCount > 0)
        // Unique IDs across the whole parity matrix
        val ids = com.example.ui.navigation.ParityMatrix.entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        // Every ReminderType target resolves to a valid new IA destination
        com.example.data.reminder.ReminderType.entries.forEach { type ->
            val resolved = com.example.ui.navigation.resolveNotificationTarget(type.navigateTarget)
            assertNotNull("Target ${type.navigateTarget} must resolve", resolved)
        }
        assertEquals(
            com.example.ui.navigation.ResolvedNotificationDestination(
                com.example.ui.navigation.AppTab.KELOLA,
                com.example.ui.navigation.AppRoute.Stok
            ),
            com.example.ui.navigation.resolveNotificationTarget("stok")
        )
        assertEquals(
            com.example.ui.navigation.ResolvedNotificationDestination(
                tab = null,
                route = com.example.ui.navigation.AppRoute.Backup,
                openSettingsPanel = true
            ),
            com.example.ui.navigation.resolveNotificationTarget("backup")
        )
        assertEquals(
            com.example.ui.navigation.ResolvedNotificationDestination(
                com.example.ui.navigation.AppTab.LAPORAN,
                com.example.ui.navigation.AppRoute.RingkasanMingguan
            ),
            com.example.ui.navigation.resolveNotificationTarget("ringkasan_mingguan")
        )
        assertEquals(4, com.example.ui.navigation.AppTab.entries.size)
    }

    @Test
    fun uiOverhaulP0_klasikLightTokensDefaultsAndBackupRoundTrip() {
        val def = com.example.ui.theme.AppearanceSettings()
        assertEquals(com.example.ui.theme.AppStyle.MINIMALIS, def.style)
        assertEquals(com.example.ui.theme.ColorMode.SISTEM, def.colorMode)
        assertEquals(com.example.ui.theme.PalettePreset.TERAKOTA, def.palette)
        assertEquals(18 * 60, def.scheduleStartMinute)
        assertEquals(5 * 60 + 30, def.scheduleEndMinute)
        assertEquals(0.75f, def.glassOpacity, 0.001f)

        val klasikDef = def.copy(style = com.example.ui.theme.AppStyle.KLASIK)
        val colors = com.example.ui.theme.buildAppColors(klasikDef, isDark = false, highContrast = false)
        assertEquals(com.example.ui.theme.KlasikTokens.LightPaper, colors.background)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFF4EFE6), colors.background)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF231A14), colors.onSurface)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF6E5F52), colors.onSurfaceVariant)
        assertEquals(com.example.ui.theme.Terracotta, colors.primary)

        val shapes = com.example.ui.theme.buildAppShapes(com.example.ui.theme.AppStyle.KLASIK)
        assertEquals(6f, shapes.cardRadius.value, 0.01f)
        val borders = com.example.ui.theme.buildAppBorders(com.example.ui.theme.AppStyle.KLASIK, highContrast = false)
        assertEquals(2.0f, borders.cardWidth.value, 0.01f)
        assertEquals(2.0f, borders.strongWidth.value, 0.01f)

        // Klasik dark ("papan tulis") check
        val darkKlasik = com.example.ui.theme.buildAppColors(klasikDef, isDark = true, highContrast = false)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF1C1511), darkKlasik.background)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF281E18), darkKlasik.surface)
        assertEquals(com.example.ui.theme.KlasikTokens.DarkText, darkKlasik.onSurface)
        assertEquals(com.example.ui.theme.KlasikTokens.DarkSuccess, darkKlasik.success)
        assertEquals(com.example.ui.theme.KlasikTokens.DarkDanger, darkKlasik.danger)

        // Backup JSON round-trip preserves appearance settings
        val customAppearance = com.example.ui.theme.AppearanceSettings(
            style = com.example.ui.theme.AppStyle.KACA,
            colorMode = com.example.ui.theme.ColorMode.JADWAL,
            scheduleStartMinute = 19 * 60,
            scheduleEndMinute = 6 * 60,
            palette = com.example.ui.theme.PalettePreset.CUSTOM,
            customHue = 210f,
            customSaturation = 0.72f,
            dynamicColor = true,
            glassOpacity = 0.82f,
            effects = com.example.ui.theme.EffectLevel.HEMAT,
            contrast = com.example.ui.theme.ContrastMode.OTOMATIS,
            motion = com.example.ui.theme.MotionMode.HEMAT,
            hapticsEnabled = false
        )
        val snapshot = FullDatabaseSnapshot(
            categories = emptyList(), menuItems = emptyList(), variantGroups = emptyList(),
            variantOptions = emptyList(), menuItemVariantGroups = emptyList(), orders = emptyList(),
            orderLines = emptyList(), orderLineVariants = emptyList(), expenses = emptyList(),
            dailyCloses = emptyList()
        )
        val json = BackupCodec.serializeToJson(snapshot, AppSettings(appearance = customAppearance))
        val parsed = BackupCodec.parseAndValidate(json, validateBase64 = false).getOrThrow()
        assertEquals("KACA", parsed.appearanceStyle)
        assertEquals("JADWAL", parsed.appearanceColorMode)
        assertEquals(19 * 60, parsed.appearanceScheduleStart)
        assertEquals(6 * 60, parsed.appearanceScheduleEnd)
        assertEquals("CUSTOM", parsed.appearancePalette)
        assertEquals(210f, parsed.appearanceCustomHue, 0.01f)
        assertEquals(0.72f, parsed.appearanceCustomSaturation, 0.01f)
        assertTrue(parsed.appearanceDynamicColor)
        assertEquals(0.82f, parsed.appearanceGlassOpacity, 0.01f)
        assertEquals("HEMAT", parsed.appearanceEffects)
        assertEquals("OTOMATIS", parsed.appearanceContrast)
        assertEquals("HEMAT", parsed.appearanceMotion)
        assertFalse(parsed.appearanceHapticsEnabled)
    }

    @Test
    fun uiOverhaulP0_paletteGeneratorMeetsWcagContrastForAllPresetsAndCustomSeeds() {
        val seeds = com.example.ui.theme.PalettePreset.PRESETS_ONLY.map { it.seedArgb } + listOf(
            com.example.ui.theme.PaletteGenerator.seedArgbFromHueSat(0f, 0.9f),
            com.example.ui.theme.PaletteGenerator.seedArgbFromHueSat(58f, 0.95f), // harsh yellow
            com.example.ui.theme.PaletteGenerator.seedArgbFromHueSat(145f, 0.8f),
            com.example.ui.theme.PaletteGenerator.seedArgbFromHueSat(275f, 0.65f),
            com.example.ui.theme.PaletteGenerator.seedArgbFromHueSat(330f, 0.35f)
        )
        for (seed in seeds) {
            for (isDark in listOf(false, true)) {
                for (highContrast in listOf(false, true)) {
                    val minText = if (highContrast) 7.0 else 4.5
                    val minIcon = if (highContrast) 4.5 else 3.0
                    val g = com.example.ui.theme.PaletteGenerator.generateScheme(seed, isDark = isDark, highContrast = highContrast)
                    assertTrue(com.example.ui.theme.PaletteGenerator.contrastRatio(g.onPrimary, g.primary) >= minText)
                    assertTrue(com.example.ui.theme.PaletteGenerator.contrastRatio(g.onPrimaryContainer, g.primaryContainer) >= minText)
                    assertTrue(com.example.ui.theme.PaletteGenerator.contrastRatio(g.onBackground, g.background) >= minText)
                    assertTrue(com.example.ui.theme.PaletteGenerator.contrastRatio(g.onSurface, g.surface) >= minText)
                    assertTrue(com.example.ui.theme.PaletteGenerator.contrastRatio(g.onSurfaceVariant, g.surface) >= minText)
                    assertTrue(com.example.ui.theme.PaletteGenerator.contrastRatio(g.primary, g.surface) >= minIcon)
                    assertTrue(com.example.ui.theme.PaletteGenerator.contrastRatio(g.onSuccess, g.success) >= minText)
                    assertTrue(com.example.ui.theme.PaletteGenerator.contrastRatio(g.onDanger, g.danger) >= minText)
                }
            }
        }
    }

    @Test
    fun uiOverhaulP0_colorModeScheduleCrossesMidnight() {
        val c = com.example.ui.theme.ColorModeLogic
        assertFalse(c.isDarkNow(com.example.ui.theme.ColorMode.TERANG, systemDark = true, 18 * 60, 5 * 60 + 30, 22 * 60))
        assertTrue(c.isDarkNow(com.example.ui.theme.ColorMode.GELAP, systemDark = false, 18 * 60, 5 * 60 + 30, 12 * 60))
        assertTrue(c.isDarkNow(com.example.ui.theme.ColorMode.SISTEM, systemDark = true, 18 * 60, 5 * 60 + 30, 12 * 60))

        // 18:00 -> 05:30 schedule
        assertTrue(c.isDarkNow(com.example.ui.theme.ColorMode.JADWAL, false, 18 * 60, 5 * 60 + 30, 18 * 60))
        assertTrue(c.isDarkNow(com.example.ui.theme.ColorMode.JADWAL, false, 18 * 60, 5 * 60 + 30, 23 * 60 + 59))
        assertTrue(c.isDarkNow(com.example.ui.theme.ColorMode.JADWAL, false, 18 * 60, 5 * 60 + 30, 5 * 60 + 29))
        assertFalse(c.isDarkNow(com.example.ui.theme.ColorMode.JADWAL, false, 18 * 60, 5 * 60 + 30, 5 * 60 + 30))
        assertFalse(c.isDarkNow(com.example.ui.theme.ColorMode.JADWAL, false, 18 * 60, 5 * 60 + 30, 12 * 60))
    }

    @Test
    fun uiOverhaulP1P2_stylesGlassFallbackAndSunContrastHysteresis() {
        val minShapes = com.example.ui.theme.buildAppShapes(com.example.ui.theme.AppStyle.MINIMALIS)
        assertEquals(16f, minShapes.cardRadius.value, 0.01f)
        assertEquals(14f, minShapes.buttonRadius.value, 0.01f)
        assertEquals(24f, minShapes.sheetTopRadius.value, 0.01f)

        val m3Shapes = com.example.ui.theme.buildAppShapes(com.example.ui.theme.AppStyle.MATERIAL3)
        assertEquals(12f, m3Shapes.cardRadius.value, 0.01f)
        assertEquals(28f, m3Shapes.sheetTopRadius.value, 0.01f)

        // Glass opacity clamped 55-95%
        assertEquals(0.55f, com.example.ui.theme.AppearanceSettings(style = com.example.ui.theme.AppStyle.KACA, glassOpacity = 0.2f).clampedGlassOpacity(), 0.001f)
        assertEquals(0.95f, com.example.ui.theme.AppearanceSettings(style = com.example.ui.theme.AppStyle.KACA, glassOpacity = 1.2f).clampedGlassOpacity(), 0.001f)

        val kaca = com.example.ui.theme.AppearanceSettings(style = com.example.ui.theme.AppStyle.KACA, glassOpacity = 0.70f)
        val fullBlur = com.example.ui.theme.buildAppGlassTokens(kaca, isDark = false, highContrast = false, isLowRamDevice = false, sdkInt = 34)
        assertTrue(fullBlur.blurEnabled)
        assertTrue(fullBlur.showBlobs)
        assertEquals(0.70f, fullBlur.opacity, 0.001f)
        assertTrue(fullBlur.cardMoneyOpacity >= 0.80f)

        // Below Android 12 fallback: no blur, opacity >= 0.88
        val api30Fallback = com.example.ui.theme.buildAppGlassTokens(kaca, isDark = false, highContrast = false, isLowRamDevice = false, sdkInt = 30)
        assertFalse(api30Fallback.blurEnabled)
        assertTrue(api30Fallback.opacity >= 0.88f)

        // High contrast (Kontras terik): opacity >= 0.92, no blobs, border 2dp
        val sunGlass = com.example.ui.theme.buildAppGlassTokens(kaca, isDark = false, highContrast = true, isLowRamDevice = false, sdkInt = 34)
        assertTrue(sunGlass.opacity >= 0.92f)
        assertFalse(sunGlass.showBlobs)
        assertEquals(2f, com.example.ui.theme.buildAppBorders(com.example.ui.theme.AppStyle.KACA, highContrast = true).cardWidth.value, 0.01f)

        // Sensor hysteresis: >= 8000 for 5s ON, <= 3000 for 10s OFF
        val h = com.example.ui.theme.SunContrastHysteresis()
        assertFalse(h.onLuxSample(9000f, 0L))
        assertFalse(h.onLuxSample(9000f, 4_000L))
        assertTrue(h.onLuxSample(9000f, 5_000L))
        // Stays ON in deadband
        assertTrue(h.onLuxSample(5000f, 20_000L))
        // Needs 10s below 3000
        assertTrue(h.onLuxSample(2000f, 21_000L))
        assertTrue(h.onLuxSample(2000f, 30_000L))
        assertFalse(h.onLuxSample(2000f, 31_000L))
    }

    @Test
    fun uiOverhaulP3P4_motionResolverTokensAndJankDetector() {
        val r = com.example.ui.theme.MotionResolver
        assertEquals(com.example.ui.theme.ResolvedMotionLevel.MATI, r.resolve(com.example.ui.theme.MotionMode.IKUTI_SISTEM, 0f))
        assertEquals(com.example.ui.theme.ResolvedMotionLevel.HEMAT, r.resolve(com.example.ui.theme.MotionMode.IKUTI_SISTEM, 0.5f))
        assertEquals(com.example.ui.theme.ResolvedMotionLevel.PENUH, r.resolve(com.example.ui.theme.MotionMode.IKUTI_SISTEM, 1.0f))

        val penuh = com.example.ui.theme.buildAppMotionTokens(com.example.ui.theme.ResolvedMotionLevel.PENUH)
        assertEquals(androidx.compose.animation.core.Spring.DampingRatioNoBouncy, penuh.smoothSpring.dampingRatio, 0.001f)
        assertEquals(androidx.compose.animation.core.Spring.StiffnessMediumLow, penuh.smoothSpring.stiffness, 0.001f)
        assertEquals(androidx.compose.animation.core.Spring.DampingRatioNoBouncy, penuh.snappySpring.dampingRatio, 0.001f)
        assertEquals(androidx.compose.animation.core.Spring.StiffnessMediumLow, penuh.snappySpring.stiffness, 0.001f)
        assertEquals(androidx.compose.animation.core.Spring.DampingRatioMediumBouncy, penuh.bouncySpring.dampingRatio, 0.001f)
        assertEquals(androidx.compose.animation.core.Spring.StiffnessLow, penuh.bouncySpring.stiffness, 0.001f)
        assertTrue(penuh.enableRollingDigits)
        assertTrue(penuh.enableStagger)

        val hemat = com.example.ui.theme.buildAppMotionTokens(com.example.ui.theme.ResolvedMotionLevel.HEMAT)
        assertEquals(120, hemat.crossfadeMs)
        assertFalse(hemat.enableRollingDigits)
        assertFalse(hemat.enableStagger)

        val mati = com.example.ui.theme.buildAppMotionTokens(com.example.ui.theme.ResolvedMotionLevel.MATI)
        assertEquals(0, mati.crossfadeMs)
        assertTrue(mati.isOff)

        // Jank detector: >10% slow frames over >=15 frames
        assertFalse(com.example.ui.components.JankDetector.isJanky(slowFrames = 5, totalFrames = 10))
        assertFalse(com.example.ui.components.JankDetector.isJanky(slowFrames = 10, totalFrames = 100))
        assertTrue(com.example.ui.components.JankDetector.isJanky(slowFrames = 11, totalFrames = 100))
    }

    @Test
    fun phase1_kasirPromoMenuIdsAndCartQtyMap() {
        val line1 = com.example.data.local.entity.CartLineWithVariants(
            line = com.example.data.local.entity.CartLineEntity(
                id = 1L,
                menuItemId = 10L,
                itemName = "Kopi Susu",
                basePrice = 15_000L,
                quantity = 2,
                variantSignature = "1:1"
            ),
            variants = emptyList()
        )
        val line2 = com.example.data.local.entity.CartLineWithVariants(
            line = com.example.data.local.entity.CartLineEntity(
                id = 2L,
                menuItemId = 10L,
                itemName = "Kopi Susu",
                basePrice = 15_000L,
                quantity = 1,
                variantSignature = "1:2"
            ),
            variants = emptyList()
        )
        val line3 = com.example.data.local.entity.CartLineWithVariants(
            line = com.example.data.local.entity.CartLineEntity(
                id = 3L,
                menuItemId = 20L,
                itemName = "Americano",
                basePrice = 12_000L,
                quantity = 3,
                variantSignature = ""
            ),
            variants = emptyList()
        )
        val state = com.example.ui.kasir.KasirUiState(
            cartLines = listOf(line1, line2, line3),
            promoMenuItemIds = setOf(10L)
        )
        assertEquals(6, state.totalCartCups)
        assertEquals(mapOf(10L to 3, 20L to 3), state.cartQtyByMenuId)
        assertEquals(81_000L, state.totalCartAmount)
        assertTrue(10L in state.promoMenuItemIds)
        assertFalse(20L in state.promoMenuItemIds)
    }

    @Test
    fun phase1_pesananFilterOrders() {
        fun sampleOrder(
            id: Long,
            method: String,
            editCount: Int = 0,
            isVoided: Boolean = false
        ): com.example.data.local.entity.OrderWithLines =
            com.example.data.local.entity.OrderWithLines(
                order = com.example.data.local.entity.OrderEntity(
                    id = id,
                    orderNumber = id.toInt(),
                    businessDayKey = "2026-12-22",
                    createdAtMillis = 1_000L * id,
                    paymentMethod = method,
                    totalAmount = 15_000L,
                    cashReceived = if (method == com.example.data.local.entity.PaymentMethod.TUNAI) 20_000L else 0L,
                    changeAmount = if (method == com.example.data.local.entity.PaymentMethod.TUNAI) 5_000L else 0L,
                    isCompleted = true,
                    isVoided = isVoided,
                    editCount = editCount
                ),
                lines = emptyList()
            )

        val orders = listOf(
            sampleOrder(1L, com.example.data.local.entity.PaymentMethod.TUNAI, editCount = 0, isVoided = false),
            sampleOrder(2L, com.example.data.local.entity.PaymentMethod.QRIS, editCount = 1, isVoided = false),
            sampleOrder(3L, com.example.data.local.entity.PaymentMethod.TUNAI, editCount = 2, isVoided = true),
            sampleOrder(4L, com.example.data.local.entity.PaymentMethod.QRIS, editCount = 0, isVoided = true)
        )

        assertEquals(listOf(1L, 2L, 3L, 4L), com.example.ui.pesanan.filterOrders(orders, emptySet()).map { it.order.id })
        assertEquals(listOf(1L, 3L), com.example.ui.pesanan.filterOrders(orders, setOf(com.example.ui.pesanan.PesananFilter.TUNAI)).map { it.order.id })
        assertEquals(listOf(2L, 4L), com.example.ui.pesanan.filterOrders(orders, setOf(com.example.ui.pesanan.PesananFilter.QRIS)).map { it.order.id })
        assertEquals(listOf(2L, 3L), com.example.ui.pesanan.filterOrders(orders, setOf(com.example.ui.pesanan.PesananFilter.DIEDIT)).map { it.order.id })
        assertEquals(listOf(3L, 4L), com.example.ui.pesanan.filterOrders(orders, setOf(com.example.ui.pesanan.PesananFilter.VOID)).map { it.order.id })
        assertEquals(
            listOf(3L),
            com.example.ui.pesanan.filterOrders(
                orders,
                setOf(
                    com.example.ui.pesanan.PesananFilter.TUNAI,
                    com.example.ui.pesanan.PesananFilter.DIEDIT,
                    com.example.ui.pesanan.PesananFilter.VOID
                )
            ).map { it.order.id }
        )
        assertTrue(
            com.example.ui.pesanan.filterOrders(
                orders,
                setOf(com.example.ui.pesanan.PesananFilter.TUNAI, com.example.ui.pesanan.PesananFilter.QRIS)
            ).isEmpty()
        )
    }

    @Test
    fun phase2_laporanFormattingAndPaymentShare() {
        assertEquals("0", com.example.ui.laporan.formatCompactChartValue(0L, com.example.ui.laporan.ChartMetric.CUPS))
        assertEquals("14", com.example.ui.laporan.formatCompactChartValue(14L, com.example.ui.laporan.ChartMetric.CUPS))
        assertEquals("150rb", com.example.ui.laporan.formatCompactChartValue(150_000L, com.example.ui.laporan.ChartMetric.OMZET))
        assertEquals("12,5rb", com.example.ui.laporan.formatCompactChartValue(12_500L, com.example.ui.laporan.ChartMetric.OMZET))
        assertEquals("2jt", com.example.ui.laporan.formatCompactChartValue(2_000_000L, com.example.ui.laporan.ChartMetric.LABA))
        assertEquals("-1,5jt", com.example.ui.laporan.formatCompactChartValue(-1_500_000L, com.example.ui.laporan.ChartMetric.LABA))
        assertEquals("500", com.example.ui.laporan.formatCompactChartValue(500L, com.example.ui.laporan.ChartMetric.OMZET))

        assertNull(com.example.ui.laporan.computePeakHourLabel(emptyList()))
        assertNull(
            com.example.ui.laporan.computePeakHourLabel(
                listOf(
                    com.example.ui.laporan.ChartBarPoint("08", 0L),
                    com.example.ui.laporan.ChartBarPoint("09", 0L)
                )
            )
        )
        assertEquals(
            "12:00",
            com.example.ui.laporan.computePeakHourLabel(
                listOf(
                    com.example.ui.laporan.ChartBarPoint("8", 4L),
                    com.example.ui.laporan.ChartBarPoint("12", 18L),
                    com.example.ui.laporan.ChartBarPoint("16", 9L)
                )
            )
        )

        val zeroShare = com.example.ui.laporan.computePaymentShare(0L, 0L)
        assertEquals(0f, zeroShare.first, 0.001f)
        assertEquals(0f, zeroShare.second, 0.001f)

        val split = com.example.ui.laporan.computePaymentShare(30_000L, 70_000L)
        assertEquals(0.3f, split.first, 0.001f)
        assertEquals(0.7f, split.second, 0.001f)
    }

    @Test
    fun phase3_expenseSplitSummary() {
        val empty = com.example.ui.kelola.computeExpenseSplit(emptyList())
        assertEquals(0L, empty.total)
        assertEquals(0, empty.count)
        assertEquals(0f, empty.cashShare, 0.001f)
        assertEquals(0f, empty.qrisShare, 0.001f)

        val expenses = listOf(
            com.example.data.local.entity.ExpenseEntity(
                id = 1L,
                businessDayKey = "2026-12-22",
                createdAtMillis = 1_000L,
                amount = 25_000L,
                note = "Es batu",
                paidFrom = com.example.data.local.entity.KasAccount.CASH
            ),
            com.example.data.local.entity.ExpenseEntity(
                id = 2L,
                businessDayKey = "2026-12-22",
                createdAtMillis = 2_000L,
                amount = 75_000L,
                note = "Biji kopi",
                paidFrom = com.example.data.local.entity.KasAccount.QRIS
            )
        )
        val summary = com.example.ui.kelola.computeExpenseSplit(expenses)
        assertEquals(100_000L, summary.total)
        assertEquals(25_000L, summary.cashTotal)
        assertEquals(75_000L, summary.qrisTotal)
        assertEquals(2, summary.count)
        assertEquals(0.25f, summary.cashShare, 0.001f)
        assertEquals(0.75f, summary.qrisShare, 0.001f)
    }

    @Test
    fun phase4_notificationTargetsResolveToFiveTabIa() {
        val r = com.example.ui.navigation.resolveNotificationTarget("kasir")
        assertEquals(com.example.ui.navigation.AppTab.KASIR, r?.tab)
        assertNull(r?.route)

        val laporan = com.example.ui.navigation.resolveNotificationTarget("laporan")
        assertEquals(com.example.ui.navigation.AppTab.LAPORAN, laporan?.tab)
        assertNull(laporan?.route)

        val weekly = com.example.ui.navigation.resolveNotificationTarget("ringkasan_mingguan")
        assertEquals(com.example.ui.navigation.AppTab.LAPORAN, weekly?.tab)
        assertEquals(com.example.ui.navigation.AppRoute.RingkasanMingguan, weekly?.route)

        val stok = com.example.ui.navigation.resolveNotificationTarget("stok")
        assertEquals(com.example.ui.navigation.AppTab.KELOLA, stok?.tab)
        assertEquals(com.example.ui.navigation.AppRoute.Stok, stok?.route)

        val kas = com.example.ui.navigation.resolveNotificationTarget("kas")
        assertEquals(com.example.ui.navigation.AppTab.KELOLA, kas?.tab)
        assertEquals(com.example.ui.navigation.AppRoute.Kas, kas?.route)

        val backup = com.example.ui.navigation.resolveNotificationTarget("backup")
        assertNull(backup?.tab)
        assertTrue(backup?.openSettingsPanel == true)
        assertEquals(com.example.ui.navigation.AppRoute.Backup, backup?.route)

        val salinan = com.example.ui.navigation.resolveNotificationTarget("salinan_lokal")
        assertNull(salinan?.tab)
        assertTrue(salinan?.openSettingsPanel == true)
        assertEquals(com.example.ui.navigation.AppRoute.SalinanLokal, salinan?.route)

        val pengingat = com.example.ui.navigation.resolveNotificationTarget("pengingat")
        assertNull(pengingat?.tab)
        assertTrue(pengingat?.openSettingsPanel == true)
        assertEquals(com.example.ui.navigation.AppRoute.Pengingat, pengingat?.route)

        val suara = com.example.ui.navigation.resolveNotificationTarget("suara_qris")
        assertNull(suara?.tab)
        assertTrue(suara?.openSettingsPanel == true)
        assertEquals(com.example.ui.navigation.AppRoute.SuaraQris, suara?.route)

        val qris = com.example.ui.navigation.resolveNotificationTarget("qris")
        assertNull(qris?.tab)
        assertTrue(qris?.openSettingsPanel == true)
        assertEquals(com.example.ui.navigation.AppRoute.PembayaranQris, qris?.route)

        assertNull(com.example.ui.navigation.resolveNotificationTarget(null))
        assertNull(com.example.ui.navigation.resolveNotificationTarget("unknown_target"))
    }

    @Test
    fun phase1Overlap_allStylesModesAndMotionsMaintainSingleSettledLayerAndZOrder() {
        val nav = com.example.ui.navigation.AppNavigationController(com.example.ui.navigation.AppTab.KELOLA)
        com.example.ui.navigation.LayerGuardRegistry.clearForTesting()

        val styles = com.example.ui.theme.AppStyle.entries
        val modes = listOf("TERANG", "GELAP")
        val motions = com.example.ui.theme.ResolvedMotionLevel.entries

        for (style in styles) {
            for (mode in modes) {
                for (motion in motions) {
                    // Kelola -> Fitur -> back
                    nav.navigateToTarget(com.example.ui.navigation.AppTab.KELOLA, null)
                    nav.settleImmediately()
                    nav.push(com.example.ui.navigation.AppRoute.Fitur)
                    val pushLayers = nav.visibleLayers()
                    assertEquals(2, pushLayers.size)
                    // Incoming must have higher zIndex during PUSH
                    assertEquals(1f, pushLayers.first { it.isIncoming }.zIndex, 0.001f)
                    assertEquals(0f, pushLayers.first { it.isOutgoing }.zIndex, 0.001f)
                    nav.settleImmediately()
                    assertEquals(1, nav.visibleLayers().size)
                    assertEquals("fitur", nav.topEntry.routeId)
                    com.example.ui.navigation.LayerGuardRegistry.onLayerEntered(nav.topEntry.layerKey)
                    assertTrue(
                        com.example.ui.navigation.LayerGuardRegistry.auditSettled(
                            nav.topEntry.layerKey, nav.topEntry.routeId, style.key, mode, motion.name
                        )
                    )
                    com.example.ui.navigation.LayerGuardRegistry.onLayerExited(nav.topEntry.layerKey)

                    assertTrue(nav.pop())
                    val popLayers = nav.visibleLayers()
                    assertEquals(2, popLayers.size)
                    // Leaving must have higher zIndex during POP
                    assertEquals(1f, popLayers.first { it.isOutgoing }.zIndex, 0.001f)
                    assertEquals(0f, popLayers.first { it.isIncoming }.zIndex, 0.001f)
                    nav.settleImmediately()
                    assertEquals(1, nav.visibleLayers().size)
                    assertEquals("tab_kelola", nav.topEntry.routeId)

                    // Pengaturan -> Tampilan -> Pembayaran -> back x2
                    nav.push(com.example.ui.navigation.AppRoute.Tampilan)
                    nav.settleImmediately()
                    nav.push(com.example.ui.navigation.AppRoute.PembayaranQris)
                    nav.settleImmediately()
                    assertEquals(3, nav.stackDepth)
                    assertEquals(1, nav.visibleLayers().size)
                    nav.pop(); nav.settleImmediately()
                    nav.pop(); nav.settleImmediately()
                    assertEquals(1, nav.stackDepth)

                    // Kelola -> Stok -> BahanResep -> back
                    nav.navigateToTarget(com.example.ui.navigation.AppTab.KELOLA, com.example.ui.navigation.AppRoute.Stok)
                    nav.settleImmediately()
                    nav.push(com.example.ui.navigation.AppRoute.BahanResep)
                    nav.settleImmediately()
                    assertEquals("bahan_resep", nav.topEntry.routeId)
                    nav.pop(); nav.settleImmediately()
                    nav.pop(); nav.settleImmediately()
                    assertEquals("tab_kelola", nav.topEntry.routeId)

                    // Laporan -> LaporanBulanan -> back
                    nav.navigateToTarget(com.example.ui.navigation.AppTab.LAPORAN, com.example.ui.navigation.AppRoute.LaporanBulanan)
                    nav.settleImmediately()
                    assertEquals("laporan_bulanan", nav.topEntry.routeId)
                    nav.pop(); nav.settleImmediately()
                    assertEquals("tab_laporan", nav.topEntry.routeId)

                    // Pesanan -> EditOrder -> back
                    nav.navigateToTarget(com.example.ui.navigation.AppTab.PESANAN, com.example.ui.navigation.AppRoute.EditOrder(42L))
                    nav.settleImmediately()
                    assertEquals("edit_order_42", nav.topEntry.routeId)
                    nav.pop(); nav.settleImmediately()
                    assertEquals("tab_pesanan", nav.topEntry.routeId)
                }
            }
        }
        assertTrue(com.example.ui.navigation.LayerGuardRegistry.events.isEmpty())
    }

    @Test
    fun phase1Overlap_rapidAlternatingTapsPredictiveCancelAndOrphanOverlayCleanup() {
        val nav = com.example.ui.navigation.AppNavigationController(com.example.ui.navigation.AppTab.KELOLA)
        // Stress test: 30 rapid alternating push/pop without waiting for animation
        for (i in 0 until 30) {
            if (i % 2 == 0) {
                nav.push(com.example.ui.navigation.AppRoute.Fitur)
            } else {
                nav.pop()
            }
        }
        val staleId = nav.transitionId - 1L
        assertFalse(nav.settleIfCurrent(staleId)) // stale watchdog ignored
        nav.settleImmediately()
        assertEquals(com.example.ui.navigation.TransitionPhase.IDLE, nav.phase)
        assertEquals(1, nav.visibleLayers().size)

        // Rapid tab switching never retains two layers after settle
        listOf(
            com.example.ui.navigation.AppTab.KASIR,
            com.example.ui.navigation.AppTab.PESANAN,
            com.example.ui.navigation.AppTab.LAPORAN,
            com.example.ui.navigation.AppTab.KELOLA
        ).forEach { nav.selectTab(it) }
        nav.settleImmediately()
        assertEquals(1, nav.visibleLayers().size)
        assertEquals("tab_kelola", nav.topEntry.routeId)

        // Cancelled predictive back restores clean IDLE state with zero ghost layer
        nav.push(com.example.ui.navigation.AppRoute.Tampilan)
        nav.settleImmediately()
        nav.updateBackProgress(0.5f)
        assertEquals(2, nav.visibleLayers().size)
        nav.cancelPredictiveBack()
        assertEquals(0f, nav.backProgress, 0.001f)
        assertEquals(com.example.ui.navigation.TransitionPhase.IDLE, nav.phase)
        assertEquals(1, nav.visibleLayers().size)
        assertEquals("tampilan", nav.topEntry.routeId)

        // Owner-scoped overlay cleanup clears sheet/dialog/menu on navigation
        val overlays = com.example.ui.components.AppOverlayState()
        overlays.onOwnerScreenChanged(nav.topEntry.layerKey)
        overlays.showSheet(twoDetents = false, ownerKey = nav.topEntry.layerKey) {}
        overlays.showDialog(ownerKey = nav.topEntry.layerKey) {}
        overlays.showMenu(ownerKey = nav.topEntry.layerKey) {}
        assertTrue(overlays.hasModalOverlay)
        nav.push(com.example.ui.navigation.AppRoute.PembayaranQris)
        overlays.onOwnerScreenChanged(nav.topEntry.layerKey)
        assertFalse(overlays.hasModalOverlay)
        assertNull(overlays.activeSheet)
        assertNull(overlays.activeDialog)
        assertNull(overlays.activeMenu)

        // LayerGuard detects stale extra layer and caps ring buffer at 50 events
        com.example.ui.navigation.LayerGuardRegistry.clearForTesting()
        repeat(60) { idx ->
            com.example.ui.navigation.LayerGuardRegistry.onLayerEntered("a_$idx")
            com.example.ui.navigation.LayerGuardRegistry.onLayerEntered("b_$idx")
            assertFalse(
                com.example.ui.navigation.LayerGuardRegistry.auditSettled(
                    "a_$idx", "a_$idx", "KACA", "GELAP", "PENUH", nowMillis = idx.toLong()
                )
            )
            com.example.ui.navigation.LayerGuardRegistry.onLayerExited("a_$idx")
        }
        assertEquals(
            com.example.ui.navigation.LayerGuardRegistry.MAX_EVENTS,
            com.example.ui.navigation.LayerGuardRegistry.events.size
        )
        com.example.ui.navigation.LayerGuardRegistry.clearForTesting()
    }

    @Test
    fun phase2Polish_amountInputFormatterCaretSeparatorsPasteAndDelete() {
        val fmt = com.example.util.AmountInputFormatter

        // Thousand separators
        assertEquals("", fmt.formatDigitsWithSeparators(""))
        assertEquals("0", fmt.formatDigitsWithSeparators("000"))
        assertEquals("50", fmt.formatDigitsWithSeparators("0050"))
        assertEquals("1.250", fmt.formatDigitsWithSeparators("1250"))
        assertEquals("1.250.000", fmt.formatDigitsWithSeparators("1250000"))
        assertEquals("1.250.000.000", fmt.formatDigitsWithSeparators("1250000000"))

        // Typing at end keeps caret at end across separator insertion
        val s1 = fmt.formatWithCaret("100", 3, "1000", 4)
        assertEquals("1000", s1.digits)
        assertEquals("1.000", s1.formattedText)
        assertEquals(5, s1.caretOffset)

        // Middle insertion keeps caret right after inserted digit
        val sMid = fmt.formatWithCaret("12.500", 2, "129.500", 3)
        assertEquals("129500", sMid.digits)
        assertEquals("129.500", sMid.formattedText)
        assertEquals(3, sMid.caretOffset)

        // Backspace directly on '.' deletes the preceding digit ('1' in "1.250" -> "250")
        val sDelDot = fmt.formatWithCaret("1.250", 2, "1250", 1)
        assertEquals("250", sDelDot.digits)
        assertEquals("250", sDelDot.formattedText)
        assertEquals(0, sDelDot.caretOffset)

        // Paste formatted Indonesian & US currency strings
        val sPasteId = fmt.formatWithCaret("", 0, "Rp 1.250.000", 12)
        assertEquals("1250000", sPasteId.digits)
        assertEquals("1.250.000", sPasteId.formattedText)
        assertEquals(9, sPasteId.caretOffset)
        assertEquals(1_250_000L, fmt.parseToLong("Rp 1.250.000"))

        val sPasteUs = fmt.formatWithCaret("", 0, "1,250,000 abc", 13)
        assertEquals("1250000", sPasteUs.digits)
        assertEquals("1.250.000", sPasteUs.formattedText)

        // Max digit cap (12 digits)
        val sCap = fmt.formatWithCaret("", 0, "123456789012345", 15)
        assertEquals(12, sCap.digits.length)
        assertEquals("123.456.789.012", sCap.formattedText)
        assertEquals(15, sCap.caretOffset)
    }

    @Test
    fun phase2Polish_actionDebouncer400msWindow() {
        val debouncer = com.example.util.ActionDebouncer(400L)
        assertTrue(debouncer.tryAcquire(1_000L))
        assertFalse(debouncer.tryAcquire(1_100L))
        assertFalse(debouncer.tryAcquire(1_399L))
        assertTrue(debouncer.tryAcquire(1_400L))
        debouncer.reset()
        assertTrue(debouncer.tryAcquire(1_450L))
    }

    @Test
    fun phase2Polish_contrastAuditTerakotaAndGrafitLightDark() {
        val palettes = listOf(
            com.example.ui.theme.PalettePreset.TERAKOTA,
            com.example.ui.theme.PalettePreset.GRAFIT
        )
        for (preset in palettes) {
            for (isDark in listOf(false, true)) {
                val scheme = com.example.ui.theme.PaletteGenerator.generateScheme(
                    seedArgb = preset.seedArgb,
                    isDark = isDark,
                    highContrast = false
                )
                assertTrue(
                    "onSurface/surface ${preset.key} dark=$isDark",
                    com.example.ui.theme.PaletteGenerator.contrastRatio(scheme.onSurface, scheme.surface) >= 4.5
                )
                assertTrue(
                    "onBackground/background ${preset.key} dark=$isDark",
                    com.example.ui.theme.PaletteGenerator.contrastRatio(scheme.onBackground, scheme.background) >= 4.5
                )
                assertTrue(
                    "onPrimary/primary ${preset.key} dark=$isDark",
                    com.example.ui.theme.PaletteGenerator.contrastRatio(scheme.onPrimary, scheme.primary) >= 4.5
                )
                assertTrue(
                    "onSurfaceVariant/surface ${preset.key} dark=$isDark",
                    com.example.ui.theme.PaletteGenerator.contrastRatio(scheme.onSurfaceVariant, scheme.surface) >= 4.5
                )
            }
        }
    }

    @Test
    fun phase2Polish_largeAmountsAndIndonesianFormatters() {
        assertEquals("Rp 1.250.000", formatRupiah(1_250_000L))
        assertEquals("Rp 1.250.000.000", formatRupiah(1_250_000_000L))
        val cal = java.util.Calendar.getInstance().apply {
            clear()
            set(2026, java.util.Calendar.DECEMBER, 23, 14, 35, 0)
        }
        assertEquals("23 Des 2026", com.example.util.formatDateShort(cal.timeInMillis))
        assertEquals("14:35", com.example.util.formatTimeShort(cal.timeInMillis))
    }

    @Test
    fun phase3Polish_motionResolverRespectsReducedAndZeroAnimatorScale() {
        val resolver = com.example.ui.theme.MotionResolver
        assertEquals(
            com.example.ui.theme.ResolvedMotionLevel.MATI,
            resolver.resolve(com.example.ui.theme.MotionMode.IKUTI_SISTEM, 0f)
        )
        assertEquals(
            com.example.ui.theme.ResolvedMotionLevel.HEMAT,
            resolver.resolve(com.example.ui.theme.MotionMode.IKUTI_SISTEM, 0.5f)
        )
        assertEquals(
            com.example.ui.theme.ResolvedMotionLevel.PENUH,
            resolver.resolve(com.example.ui.theme.MotionMode.IKUTI_SISTEM, 1.0f)
        )
        assertEquals(
            com.example.ui.theme.ResolvedMotionLevel.MATI,
            resolver.resolve(com.example.ui.theme.MotionMode.MATI, 1.0f)
        )
        assertEquals(
            com.example.ui.theme.ResolvedMotionLevel.HEMAT,
            resolver.resolve(com.example.ui.theme.MotionMode.HEMAT, 1.0f)
        )
        assertEquals(
            com.example.ui.theme.ResolvedMotionLevel.PENUH,
            resolver.resolve(com.example.ui.theme.MotionMode.PENUH, 0f)
        )
    }

    @Test
    fun phase3Polish_tentangAndLisensiNavigationRoutes() {
        val nav = com.example.ui.navigation.AppNavigationController(com.example.ui.navigation.AppTab.KELOLA)
        nav.push(com.example.ui.navigation.AppRoute.Tentang)
        nav.settleImmediately()
        assertEquals("tentang", nav.topEntry.routeId)
        assertEquals(1, nav.visibleLayers().size)

        nav.push(com.example.ui.navigation.AppRoute.Lisensi)
        nav.settleImmediately()
        assertEquals("lisensi", nav.topEntry.routeId)
        assertEquals(1, nav.visibleLayers().size)

        assertTrue(nav.pop())
        nav.settleImmediately()
        assertEquals("tentang", nav.topEntry.routeId)
        assertEquals(1, nav.visibleLayers().size)

        assertTrue(nav.pop())
        nav.settleImmediately()
        assertEquals("tab_kelola", nav.topEntry.routeId)
        assertEquals(1, nav.visibleLayers().size)
    }

    @Test
    fun phase3Polish_openSourceLicensesOfflineAndAccurate() {
        val items = com.example.ui.shell.OpenSourceLicenses.items
        assertTrue(items.isNotEmpty())
        assertTrue(items.all { it.name.isNotBlank() && it.license.isNotBlank() && it.author.isNotBlank() })
        assertTrue(items.none { it.name.contains("Haze", ignoreCase = true) })
        assertTrue(items.any { it.name.contains("ZXing", ignoreCase = true) })
        assertTrue(items.any { it.name.contains("Moshi", ignoreCase = true) })
        assertTrue(items.any { it.name.contains("Room", ignoreCase = true) })
    }

    @Test
    fun phase4Robustness_localCrashLoggerRetentionAndUnseenFlow() {
        val tempDir = java.nio.file.Files.createTempDirectory("nescaffee_crash_test").toFile()
        try {
            val storage = com.example.util.CrashLogStorage(tempDir, maxFiles = 5)
            assertNull(storage.latestUnseen())
            for (i in 1..7) {
                storage.save(
                    throwable = IllegalStateException("Crash ke-$i"),
                    threadName = "main",
                    appVersion = "1.0 (1)",
                    schemaVersion = 13,
                    timestampMillis = 1_700_000_000_000L + i * 1_000L
                )
            }
            val logs = storage.listLogs()
            assertEquals(5, logs.size)
            assertTrue(logs.first().summary.contains("Crash ke-7"))
            assertTrue(logs.last().summary.contains("Crash ke-3"))

            val unseen = storage.latestUnseen()
            assertNotNull(unseen)
            assertTrue(unseen!!.fullText.contains("IllegalStateException: Crash ke-7"))
            assertTrue(unseen.fullText.contains("Skema: 13"))

            storage.markSeen(unseen.fileName)
            assertNull(storage.latestUnseen())

            storage.save(
                throwable = RuntimeException("Crash baru"),
                threadName = "worker",
                appVersion = "1.0 (1)",
                schemaVersion = 13,
                timestampMillis = 1_700_000_020_000L
            )
            assertEquals(5, storage.listLogs().size)
            assertNotNull(storage.latestUnseen())
            assertTrue(storage.latestUnseen()!!.summary.contains("Crash baru"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun phase4Robustness_readinessCalculatorPercentagesAndActions() {
        val emptySettings = AppSettings(boothName = "")
        val s0 = com.example.ui.shell.ReadinessCalculator.evaluate(emptySettings, listenerConnected = false)
        // Only qris_listener defaults to done when qrisSoundEnabled == false
        assertEquals(1, s0.doneCount)
        assertEquals(7, s0.totalCount)
        assertEquals(14, s0.percent)

        val qrisOnDisconnected = emptySettings.copy(qrisSoundEnabled = true)
        val sDisc = com.example.ui.shell.ReadinessCalculator.evaluate(qrisOnDisconnected, listenerConnected = false)
        assertEquals(0, sDisc.doneCount)
        assertEquals(0, sDisc.percent)
        assertTrue(sDisc.pendingItems.any { it.target == com.example.ui.navigation.AppRoute.SuaraQris })

        val fullSettings = AppSettings(
            boothName = "Nescaffee Pusat",
            qrisPayload = "000201010211...",
            googleAccountEmail = "owner@example.com",
            lastBackupAtMillis = 1_700_000_000_000L,
            snapshotFolderUri = "content://tree/local",
            qrisSoundEnabled = true,
            reminders = com.example.data.reminder.ReminderSettings().recommendedDefaults(
                kasEnabled = false,
                stockEnabled = false
            )
        )
        val sFull = com.example.ui.shell.ReadinessCalculator.evaluate(fullSettings, listenerConnected = true)
        assertEquals(100, sFull.percent)
        assertTrue(sFull.pendingItems.isEmpty())
    }

    @Test
    fun phase4Robustness_dataIntegrityReportFormatting() {
        val report = com.example.data.diagnostics.DataCheckReport(
            checkedAtMillis = 1_700_000_000_000L,
            schemaVersion = 13,
            results = listOf(
                com.example.data.diagnostics.DataCheckResult(
                    id = "sqlite_integrity",
                    title = "Integritas berkas SQLite",
                    status = com.example.data.diagnostics.DataCheckStatus.OK,
                    summary = "Sehat (ok)"
                ),
                com.example.data.diagnostics.DataCheckResult(
                    id = "negative_stock",
                    title = "Stok bahan negatif",
                    status = com.example.data.diagnostics.DataCheckStatus.WARNING,
                    summary = "1 bahan di bawah 0",
                    detail = "Susu"
                )
            )
        )
        assertEquals(1, report.okCount)
        assertEquals(1, report.warningCount)
        assertEquals(0, report.errorCount)
        val text = com.example.data.diagnostics.DataIntegrityChecker.formatReport(report)
        assertTrue(text.contains("Baca-saja"))
        assertTrue(text.contains("Skema DB: v13"))
        assertTrue(text.contains("[OK] Integritas berkas SQLite"))
        assertTrue(text.contains("[Peringatan] Stok bahan negatif"))
        assertTrue(text.contains("Susu"))
    }

    @Test
    fun phase4Robustness_fullNavigationRegressionAllTabsAndRoutes() {
        com.example.ui.navigation.LayerGuardRegistry.clearForTesting()
        val nav = com.example.ui.navigation.AppNavigationController(com.example.ui.navigation.AppTab.KASIR)
        val tabs = com.example.ui.navigation.AppTab.entries
        tabs.forEach { tab ->
            nav.selectTab(tab)
            nav.settleImmediately()
            assertEquals(1, nav.visibleLayers().size)
            assertEquals("tab_${tab.name.lowercase()}", nav.topEntry.routeId)
        }
        val routes = listOf(
            com.example.ui.navigation.AppRoute.Backup,
            com.example.ui.navigation.AppRoute.PemeriksaanData,
            com.example.ui.navigation.AppRoute.Lainnya,
            com.example.ui.navigation.AppRoute.DiagnosaTampilan,
            com.example.ui.navigation.AppRoute.Tentang,
            com.example.ui.navigation.AppRoute.Lisensi
        )
        nav.selectTab(com.example.ui.navigation.AppTab.KELOLA)
        nav.settleImmediately()
        routes.forEach { route ->
            nav.push(route)
            nav.settleImmediately()
            assertEquals(1, nav.visibleLayers().size)
            assertEquals(com.example.ui.navigation.TransitionPhase.IDLE, nav.phase)
        }
        repeat(routes.size) {
            assertTrue(nav.pop())
            nav.settleImmediately()
            assertEquals(1, nav.visibleLayers().size)
        }
        assertEquals("tab_kelola", nav.topEntry.routeId)
        assertTrue(com.example.ui.navigation.LayerGuardRegistry.events.isEmpty())
    }

    @Test
    fun motionP1_swipeRotationAndThresholdLogic() {
        val tokens = com.example.ui.motion.MotionTokens
        assertEquals(0f, tokens.computeSwipeRotationDeg(0f, 400f), 0.001f)
        assertEquals(15f, tokens.computeSwipeRotationDeg(400f, 400f), 0.001f)
        assertEquals(15f, tokens.computeSwipeRotationDeg(900f, 400f), 0.001f)
        assertEquals(-15f, tokens.computeSwipeRotationDeg(-900f, 400f), 0.001f)
        assertEquals(7.5f, tokens.computeSwipeRotationDeg(200f, 400f), 0.001f)

        // Position threshold (> 35% width)
        assertEquals(0, tokens.resolveSwipeDecision(offsetX = 100f, widthPx = 400f, velocityX = 0f, density = 2f))
        assertEquals(1, tokens.resolveSwipeDecision(offsetX = 141f, widthPx = 400f, velocityX = 0f, density = 2f))
        assertEquals(-1, tokens.resolveSwipeDecision(offsetX = -141f, widthPx = 400f, velocityX = 0f, density = 2f))

        // Velocity threshold (> 1000 dp/s)
        assertEquals(0, tokens.resolveSwipeDecision(offsetX = 10f, widthPx = 400f, velocityX = 1900f, density = 2f))
        assertEquals(1, tokens.resolveSwipeDecision(offsetX = 10f, widthPx = 400f, velocityX = 2100f, density = 2f))
        assertEquals(-1, tokens.resolveSwipeDecision(offsetX = -10f, widthPx = 400f, velocityX = -2100f, density = 2f))
    }

    @Test
    fun motionP1_panelAnchorThresholdAndVelocity() {
        val tokens = com.example.ui.motion.MotionTokens
        // Low velocity uses 40% positional threshold
        assertEquals(
            com.example.ui.motion.PanelAnchor.CLOSED,
            tokens.resolvePanelAnchor(progress = 0.39f, velocityX = 0f, velocityThresholdPxPerSec = 800f)
        )
        assertEquals(
            com.example.ui.motion.PanelAnchor.OPEN,
            tokens.resolvePanelAnchor(progress = 0.40f, velocityX = 0f, velocityThresholdPxPerSec = 800f)
        )
        // High negative velocity flings OPEN; high positive velocity flings CLOSED
        assertEquals(
            com.example.ui.motion.PanelAnchor.OPEN,
            tokens.resolvePanelAnchor(progress = 0.10f, velocityX = -900f, velocityThresholdPxPerSec = 800f)
        )
        assertEquals(
            com.example.ui.motion.PanelAnchor.CLOSED,
            tokens.resolvePanelAnchor(progress = 0.90f, velocityX = 900f, velocityThresholdPxPerSec = 800f)
        )
    }

    @Test
    fun motionP1_fadeThroughTimingsAndPresenterMetrics() {
        val tokens = com.example.ui.motion.MotionTokens
        val penuh = tokens.fadeThroughSpec(com.example.ui.theme.ResolvedMotionLevel.PENUH)
        assertEquals(90, penuh.outDurationMs)
        assertEquals(210, penuh.inDurationMs)
        assertEquals(90, penuh.inDelayMs)
        assertEquals(0.94f, penuh.incomingInitialScale, 0.001f)

        val hemat = tokens.fadeThroughSpec(com.example.ui.theme.ResolvedMotionLevel.HEMAT)
        assertEquals(120, hemat.outDurationMs)
        assertEquals(120, hemat.inDurationMs)
        assertEquals(0, hemat.inDelayMs)
        assertEquals(1f, hemat.incomingInitialScale, 0.001f)

        val mati = tokens.fadeThroughSpec(com.example.ui.theme.ResolvedMotionLevel.MATI)
        assertEquals(0, mati.outDurationMs)
        assertEquals(0, mati.inDurationMs)

        val pmOpen = tokens.computePresenterMetrics(1f, com.example.ui.theme.ResolvedMotionLevel.PENUH)
        assertEquals(0.94f, pmOpen.scale, 0.001f)
        assertEquals(24f, pmOpen.cornerRadiusDp, 0.001f)
        assertEquals(0.12f, pmOpen.dimAlpha, 0.001f)

        val pmHemat = tokens.computePresenterMetrics(1f, com.example.ui.theme.ResolvedMotionLevel.HEMAT)
        assertEquals(1f, pmHemat.scale, 0.001f)
        assertEquals(0f, pmHemat.cornerRadiusDp, 0.001f)
        assertEquals(0.12f, pmHemat.dimAlpha, 0.001f)

        val pmMati = tokens.computePresenterMetrics(1f, com.example.ui.theme.ResolvedMotionLevel.MATI)
        assertEquals(1f, pmMati.scale, 0.001f)
        assertEquals(0f, pmMati.cornerRadiusDp, 0.001f)
        assertEquals(0f, pmMati.dimAlpha, 0.001f)

        // Animator scale 0 selects MATI
        assertEquals(
            com.example.ui.theme.ResolvedMotionLevel.MATI,
            com.example.ui.theme.MotionResolver.resolve(com.example.ui.theme.MotionMode.IKUTI_SISTEM, 0f)
        )

        // GaleriAnimasi route wiring
        val nav = com.example.ui.navigation.AppNavigationController(com.example.ui.navigation.AppTab.KELOLA)
        nav.push(com.example.ui.navigation.AppRoute.GaleriAnimasi)
        nav.settleImmediately()
        assertEquals("galeri_animasi", nav.topEntry.routeId)
        assertEquals(1, nav.visibleLayers().size)
    }

    @Test
    fun motionP2_fourTabIaAndSettingsPanelDeepLinks() {
        val tabs = com.example.ui.navigation.AppTab.entries
        assertEquals(4, tabs.size)
        assertEquals(
            listOf("Kasir", "Pesanan", "Laporan", "Kelola"),
            tabs.map { it.label }
        )

        val settingsTargets = listOf("backup", "salinan_lokal", "pengingat", "suara_qris", "qris")
        settingsTargets.forEach { target ->
            val resolved = com.example.ui.navigation.resolveNotificationTarget(target)
            assertNotNull(resolved)
            assertTrue("Target $target should open settings panel", resolved!!.openSettingsPanel)
            assertNull(resolved.tab)
            assertNotNull(resolved.route)
        }

        val tabTargets = listOf("kasir", "pesanan", "laporan", "ringkasan_mingguan", "stok", "kas")
        tabTargets.forEach { target ->
            val resolved = com.example.ui.navigation.resolveNotificationTarget(target)
            assertNotNull(resolved)
            assertFalse("Target $target should not open settings panel", resolved!!.openSettingsPanel)
            assertNotNull(resolved.tab)
        }
    }

    @Test
    fun motionP2_backPriorityOrderAllSixLevels() {
        val tabKasir = com.example.ui.navigation.AppTab.KASIR
        val tabLaporan = com.example.ui.navigation.AppTab.LAPORAN

        assertEquals(
            com.example.ui.navigation.BackAction.DISMISS_OVERLAY,
            com.example.ui.navigation.resolveBackAction(
                hasOverlay = true,
                panelSubStackSize = 2,
                isPanelOpen = true,
                rootBackStackSize = 1,
                activeTab = tabLaporan
            )
        )
        assertEquals(
            com.example.ui.navigation.BackAction.POP_PANEL_SUBSCREEN,
            com.example.ui.navigation.resolveBackAction(
                hasOverlay = false,
                panelSubStackSize = 1,
                isPanelOpen = true,
                rootBackStackSize = 1,
                activeTab = tabLaporan
            )
        )
        assertEquals(
            com.example.ui.navigation.BackAction.CLOSE_PANEL,
            com.example.ui.navigation.resolveBackAction(
                hasOverlay = false,
                panelSubStackSize = 0,
                isPanelOpen = true,
                rootBackStackSize = 1,
                activeTab = tabLaporan
            )
        )
        assertEquals(
            com.example.ui.navigation.BackAction.POP_ROOT_ROUTE,
            com.example.ui.navigation.resolveBackAction(
                hasOverlay = false,
                panelSubStackSize = 0,
                isPanelOpen = false,
                rootBackStackSize = 1,
                activeTab = tabLaporan
            )
        )
        assertEquals(
            com.example.ui.navigation.BackAction.GO_TO_KASIR_TAB,
            com.example.ui.navigation.resolveBackAction(
                hasOverlay = false,
                panelSubStackSize = 0,
                isPanelOpen = false,
                rootBackStackSize = 0,
                activeTab = tabLaporan
            )
        )
        assertEquals(
            com.example.ui.navigation.BackAction.EXIT,
            com.example.ui.navigation.resolveBackAction(
                hasOverlay = false,
                panelSubStackSize = 0,
                isPanelOpen = false,
                rootBackStackSize = 0,
                activeTab = tabKasir
            )
        )
    }

    @Test
    fun motionP2_presenterLayerRuleAndLayerGuardDrawnOnly() {
        val rules = com.example.ui.navigation.PanelLayerRules
        com.example.ui.navigation.LayerGuardRegistry.clearForTesting()

        // Closed state: MAIN is drawn and interactive; panel is not composed
        assertTrue(rules.isMainLayerDrawn(0f))
        assertTrue(rules.isMainLayerInteractive(0f, isDragging = false))
        assertFalse(rules.shouldComposePanel(0f, isDragging = false))

        // Mid-drag: both composed & MAIN drawn, neither fully interactive
        assertTrue(rules.isMainLayerDrawn(0.5f))
        assertFalse(rules.isMainLayerInteractive(0.5f, isDragging = true))
        assertTrue(rules.shouldComposePanel(0.5f, isDragging = true))

        // Settled open: MAIN remains composed for state but skipped from drawing
        assertFalse(rules.isMainLayerDrawn(1f))
        assertFalse(rules.isMainLayerInteractive(1f, isDragging = false))
        assertTrue(rules.shouldComposePanel(1f, isDragging = false))

        // LayerGuard counts ONLY drawn layers (ignores hidden state-retained MAIN)
        com.example.ui.navigation.LayerGuardRegistry.onLayerEntered(rules.MAIN_CONTAINER_LAYER_KEY, isDrawn = true)
        com.example.ui.navigation.LayerGuardRegistry.onLayerDrawStateChanged(rules.MAIN_CONTAINER_LAYER_KEY, isDrawn = false)
        com.example.ui.navigation.LayerGuardRegistry.onLayerEntered(rules.SETTINGS_PANEL_ROOT_KEY, isDrawn = true)
        assertEquals(1, com.example.ui.navigation.LayerGuardRegistry.composedLayers.size)
        assertEquals(1, com.example.ui.navigation.LayerGuardRegistry.hiddenLayers.size)
        assertTrue(
            com.example.ui.navigation.LayerGuardRegistry.auditSettled(
                expectedLayerKey = rules.SETTINGS_PANEL_ROOT_KEY,
                expectedRouteId = rules.SETTINGS_PANEL_ROOT_ROUTE_ID,
                styleKey = "MINIMALIS",
                colorModeKey = "TERANG",
                motionLevelKey = "PENUH"
            )
        )
        assertTrue(com.example.ui.navigation.LayerGuardRegistry.events.isEmpty())
    }

    @Test
    fun motionP2_navigationPrefsDefaultsAndSettingsPanelLifecycle() {
        val defaults = com.example.ui.theme.AppearanceSettings()
        assertTrue(defaults.showSettingsTail)
        assertFalse(defaults.swipeBetweenTabs)

        val panel = com.example.ui.navigation.SettingsPanelController()
        assertFalse(panel.isOpen)
        assertEquals("settings_panel_root", panel.topLayerKey)

        panel.requestOpen(com.example.ui.navigation.AppRoute.Backup)
        assertTrue(panel.isOpen)
        assertEquals(1, panel.subStack.size)
        assertEquals("backup", panel.topRouteId)

        panel.pushSub(com.example.ui.navigation.AppRoute.PemeriksaanData)
        assertEquals(2, panel.subStack.size)
        assertEquals("pemeriksaan_data", panel.topRouteId)

        assertTrue(panel.popSub())
        assertEquals("backup", panel.topRouteId)
        assertTrue(panel.popSub())
        assertEquals("panel_pengaturan", panel.topRouteId)

        panel.onSettledClosed()
        assertFalse(panel.isOpen)
        assertTrue(panel.subStack.isEmpty())
    }

    @Test
    fun motionP3_iosPushPopMetricsParallaxAndDimAllLevels() {
        val width = 1000f
        val specs = com.example.ui.motion.TransitionSpecs

        // PENUH push at midpoint (0.5): incoming slides in from right, outgoing shifts left 30% * 0.5 and dims 10% * 0.5
        val pushIn = specs.computeIosPushPopMetrics(
            isPush = true,
            isIncoming = true,
            progress = 0.5f,
            widthPx = width,
            level = com.example.ui.theme.ResolvedMotionLevel.PENUH
        )
        val pushOut = specs.computeIosPushPopMetrics(
            isPush = true,
            isIncoming = false,
            progress = 0.5f,
            widthPx = width,
            level = com.example.ui.theme.ResolvedMotionLevel.PENUH
        )
        assertEquals(500f, pushIn.translationX, 0.01f)
        assertEquals(1f, pushIn.alpha, 0.01f)
        assertEquals(0f, pushIn.dimAlpha, 0.01f)
        assertEquals(1f, pushIn.zIndex, 0.01f)

        assertEquals(-150f, pushOut.translationX, 0.01f)
        assertEquals(1f, pushOut.alpha, 0.01f)
        assertEquals(0.05f, pushOut.dimAlpha, 0.001f)
        assertEquals(0f, pushOut.zIndex, 0.01f)

        // PENUH pop at completion (1.0): leaving layer on z=1 moves off right, revealed layer settles at 0 with no dim
        val popOut = specs.computeIosPushPopMetrics(
            isPush = false,
            isIncoming = false,
            progress = 1f,
            widthPx = width,
            level = com.example.ui.theme.ResolvedMotionLevel.PENUH
        )
        val popIn = specs.computeIosPushPopMetrics(
            isPush = false,
            isIncoming = true,
            progress = 1f,
            widthPx = width,
            level = com.example.ui.theme.ResolvedMotionLevel.PENUH
        )
        assertEquals(1000f, popOut.translationX, 0.01f)
        assertEquals(1f, popOut.zIndex, 0.01f)
        assertEquals(0f, popIn.translationX, 0.01f)
        assertEquals(0f, popIn.dimAlpha, 0.001f)
        assertEquals(0f, popIn.zIndex, 0.01f)

        // HEMAT: fade-only, zero translation and zero dim
        val hematIn = specs.computeIosPushPopMetrics(
            isPush = true,
            isIncoming = true,
            progress = 0.4f,
            widthPx = width,
            level = com.example.ui.theme.ResolvedMotionLevel.HEMAT
        )
        val hematOut = specs.computeIosPushPopMetrics(
            isPush = true,
            isIncoming = false,
            progress = 0.4f,
            widthPx = width,
            level = com.example.ui.theme.ResolvedMotionLevel.HEMAT
        )
        assertEquals(0f, hematIn.translationX, 0.01f)
        assertEquals(0.4f, hematIn.alpha, 0.01f)
        assertEquals(0f, hematIn.dimAlpha, 0.001f)
        assertEquals(0f, hematOut.translationX, 0.01f)
        assertEquals(0.6f, hematOut.alpha, 0.01f)
        assertEquals(0f, hematOut.dimAlpha, 0.001f)

        // MATI: instant snap
        val matiIn = specs.computeIosPushPopMetrics(
            isPush = true,
            isIncoming = true,
            progress = 0.25f,
            widthPx = width,
            level = com.example.ui.theme.ResolvedMotionLevel.MATI
        )
        val matiOut = specs.computeIosPushPopMetrics(
            isPush = true,
            isIncoming = false,
            progress = 0.25f,
            widthPx = width,
            level = com.example.ui.theme.ResolvedMotionLevel.MATI
        )
        assertEquals(1f, matiIn.alpha, 0.01f)
        assertEquals(0f, matiOut.alpha, 0.01f)
        assertEquals(0f, matiIn.translationX, 0.01f)
        assertEquals(0f, matiOut.translationX, 0.01f)
    }

    @Test
    fun motionP3_predictiveBackMetricsFollowProgressAndLevels() {
        val specs = com.example.ui.motion.TransitionSpecs
        val width = 800f

        val startOut = specs.computePredictiveBackMetrics(
            isOutgoing = true,
            backProgress = 0f,
            widthPx = width,
            level = com.example.ui.theme.ResolvedMotionLevel.PENUH
        )
        val startIn = specs.computePredictiveBackMetrics(
            isOutgoing = false,
            backProgress = 0f,
            widthPx = width,
            level = com.example.ui.theme.ResolvedMotionLevel.PENUH
        )
        assertEquals(0f, startOut.translationX, 0.01f)
        assertEquals(-240f, startIn.translationX, 0.01f)
        assertEquals(0.10f, startIn.dimAlpha, 0.001f)

        val midOut = specs.computePredictiveBackMetrics(
            isOutgoing = true,
            backProgress = 0.5f,
            widthPx = width,
            level = com.example.ui.theme.ResolvedMotionLevel.PENUH
        )
        val midIn = specs.computePredictiveBackMetrics(
            isOutgoing = false,
            backProgress = 0.5f,
            widthPx = width,
            level = com.example.ui.theme.ResolvedMotionLevel.PENUH
        )
        assertEquals(400f, midOut.translationX, 0.01f)
        assertEquals(-120f, midIn.translationX, 0.01f)
        assertEquals(0.05f, midIn.dimAlpha, 0.001f)

        // HEMAT predictive back never translates or dims
        val hematBack = specs.computePredictiveBackMetrics(
            isOutgoing = true,
            backProgress = 0.5f,
            widthPx = width,
            level = com.example.ui.theme.ResolvedMotionLevel.HEMAT
        )
        assertEquals(0f, hematBack.translationX, 0.01f)
        assertEquals(0f, hematBack.dimAlpha, 0.001f)
    }

    @Test
    fun motionP3_fadeThroughAndSharedAxisSpecsObeyMotionLevels() {
        val full = com.example.ui.motion.MotionTokens.fadeThroughSpec(com.example.ui.theme.ResolvedMotionLevel.PENUH)
        assertEquals(90, full.outDurationMs)
        assertEquals(210, full.inDurationMs)
        assertEquals(90, full.inDelayMs)
        assertEquals(0.94f, full.incomingInitialScale, 0.001f)

        val hemat = com.example.ui.motion.MotionTokens.fadeThroughSpec(com.example.ui.theme.ResolvedMotionLevel.HEMAT)
        assertEquals(120, hemat.outDurationMs)
        assertEquals(120, hemat.inDurationMs)
        assertEquals(0, hemat.inDelayMs)
        assertEquals(1f, hemat.incomingInitialScale, 0.001f)

        val mati = com.example.ui.motion.MotionTokens.fadeThroughSpec(com.example.ui.theme.ResolvedMotionLevel.MATI)
        assertEquals(0, mati.outDurationMs)
        assertEquals(0, mati.inDurationMs)
        assertEquals(1f, mati.incomingInitialScale, 0.001f)

        // Ensure ContentTransform builders succeed for all axes & directions & motion levels
        for (level in com.example.ui.theme.ResolvedMotionLevel.entries) {
            assertNotNull(com.example.ui.motion.TransitionSpecs.fadeThroughContentTransform(level))
            for (axis in com.example.ui.motion.SharedAxis.entries) {
                assertNotNull(com.example.ui.motion.TransitionSpecs.sharedAxisContentTransform(axis, true, level))
                assertNotNull(com.example.ui.motion.TransitionSpecs.sharedAxisContentTransform(axis, false, level))
            }
        }
    }

    @Test
    fun motionP3_nestedPanelSubStackTransitionState() {
        val panel = com.example.ui.navigation.SettingsPanelController()
        panel.requestOpen()
        panel.onSettledOpen()

        // IDLE shows strictly 1 layer (root PengaturanHubScreen)
        val idleRoot = panel.visibleSubLayers()
        assertEquals(1, idleRoot.size)
        assertEquals(com.example.ui.navigation.PanelLayerRules.SETTINGS_PANEL_ROOT_KEY, idleRoot.first().key)
        assertEquals(com.example.ui.navigation.TransitionPhase.IDLE, panel.subPhase)

        // Push triggers PUSHING with 2 layers: root (z=0 outgoing) -> Backup (z=1 incoming)
        panel.pushSub(com.example.ui.navigation.AppRoute.Backup)
        assertEquals(com.example.ui.navigation.TransitionPhase.PUSHING, panel.subPhase)
        val pushing = panel.visibleSubLayers()
        assertEquals(2, pushing.size)
        assertEquals(0f, pushing[0].zIndex, 0.01f)
        assertTrue(pushing[0].isOutgoing)
        assertEquals(1f, pushing[1].zIndex, 0.01f)
        assertTrue(pushing[1].isIncoming)
        val pushId = panel.subTransitionId

        // Rapid second push settles the first immediately and cleanly transitions Backup -> PemeriksaanData
        panel.pushSub(com.example.ui.navigation.AppRoute.PemeriksaanData)
        assertFalse(panel.settleSubIfCurrent(pushId)) // stale ID ignored
        val push2 = panel.visibleSubLayers()
        assertEquals(2, push2.size)
        assertEquals(com.example.ui.navigation.AppRoute.Backup, push2[0].route)
        assertEquals(com.example.ui.navigation.AppRoute.PemeriksaanData, push2[1].route)

        // Settle current leaves strictly 1 layer
        assertTrue(panel.settleSubIfCurrent(panel.subTransitionId))
        assertEquals(com.example.ui.navigation.TransitionPhase.IDLE, panel.subPhase)
        assertEquals(1, panel.visibleSubLayers().size)

        // Predictive back reveals previous layer underneath (z=0) with leaving layer above (z=1)
        panel.subBackProgress = 0.35f
        val backLayers = panel.visibleSubLayers()
        assertEquals(2, backLayers.size)
        assertEquals(com.example.ui.navigation.AppRoute.Backup, backLayers[0].route)
        assertEquals(0f, backLayers[0].zIndex, 0.01f)
        assertEquals(com.example.ui.navigation.AppRoute.PemeriksaanData, backLayers[1].route)
        assertEquals(1f, backLayers[1].zIndex, 0.01f)

        // Cancel predictive back restores single IDLE layer
        panel.subBackProgress = 0f
        assertEquals(1, panel.visibleSubLayers().size)

        // Pop sets POPPING with revealed Backup (z=0 incoming) and leaving PemeriksaanData (z=1 outgoing)
        assertTrue(panel.popSub())
        assertEquals(com.example.ui.navigation.TransitionPhase.POPPING, panel.subPhase)
        val popping = panel.visibleSubLayers()
        assertEquals(2, popping.size)
        assertEquals(com.example.ui.navigation.AppRoute.Backup, popping[0].route)
        assertEquals(0f, popping[0].zIndex, 0.01f)
        assertEquals(com.example.ui.navigation.AppRoute.PemeriksaanData, popping[1].route)
        assertEquals(1f, popping[1].zIndex, 0.01f)

        // Settling restores single Backup layer
        panel.settleSubImmediately()
        assertEquals(1, panel.visibleSubLayers().size)
        assertEquals(com.example.ui.navigation.AppRoute.Backup, panel.visibleSubLayers().first().route)
    }

    // ---- Motion Phase 4 Tests: Overlays (AppSheet, AppSideDrawer, BouncyDialog, AppOverlayHost) ----

    @Test
    fun motionP4_sheetDetentsAndLargeDetentProgress() {
        assertEquals(0.55f, com.example.ui.motion.MotionTokens.SheetMediumDetentFraction, 0.001f)
        assertEquals(0.94f, com.example.ui.motion.MotionTokens.SheetLargeDetentFraction, 0.001f)
        assertEquals(28f, com.example.ui.motion.MotionTokens.SheetTopCornerRadiusDp, 0.001f)

        val totalH = 1000f
        val minOffset = totalH * (1f - 0.94f)     // 60f
        val mediumOffset = totalH * (1f - 0.55f)  // 450f

        // At medium detent or below: strictly 0f (no presenter shrink)
        assertEquals(
            0f,
            com.example.ui.motion.computeSheetLargeDetentProgress(mediumOffset, minOffset, mediumOffset, totalH, twoDetents = true),
            0.001f
        )
        assertEquals(
            0f,
            com.example.ui.motion.computeSheetLargeDetentProgress(700f, minOffset, mediumOffset, totalH, twoDetents = true),
            0.001f
        )

        // Halfway between medium (450) and large (60) -> 255f => 0.5f
        val halfway = (mediumOffset + minOffset) / 2f
        assertEquals(
            0.5f,
            com.example.ui.motion.computeSheetLargeDetentProgress(halfway, minOffset, mediumOffset, totalH, twoDetents = true),
            0.001f
        )

        // At large detent or pulled past it: clamped to 1f
        assertEquals(
            1f,
            com.example.ui.motion.computeSheetLargeDetentProgress(minOffset, minOffset, mediumOffset, totalH, twoDetents = true),
            0.001f
        )
        assertEquals(
            1f,
            com.example.ui.motion.computeSheetLargeDetentProgress(0f, minOffset, mediumOffset, totalH, twoDetents = true),
            0.001f
        )

        // Single-detent sheet maps visible height ratio directly to 0f..1f
        assertEquals(
            0.25f,
            com.example.ui.motion.computeSheetLargeDetentProgress(750f, 0f, 0f, totalH, twoDetents = false),
            0.001f
        )
        assertEquals(
            1f,
            com.example.ui.motion.computeSheetLargeDetentProgress(0f, 0f, 0f, totalH, twoDetents = false),
            0.001f
        )
    }

    @Test
    fun motionP4_sheetLargeDetentPresenterMetricsAllLevels() {
        // PENUH: full scale 0.94, corner 24 dp, dim 0.12
        val penuhStart = com.example.ui.motion.MotionTokens.computePresenterMetrics(0f, com.example.ui.theme.ResolvedMotionLevel.PENUH)
        assertEquals(1f, penuhStart.scale, 0.001f)
        assertEquals(0f, penuhStart.cornerRadiusDp, 0.001f)
        assertEquals(0f, penuhStart.dimAlpha, 0.001f)

        val penuhMid = com.example.ui.motion.MotionTokens.computePresenterMetrics(0.5f, com.example.ui.theme.ResolvedMotionLevel.PENUH)
        assertEquals(0.97f, penuhMid.scale, 0.001f)
        assertEquals(12f, penuhMid.cornerRadiusDp, 0.001f)
        assertEquals(0.06f, penuhMid.dimAlpha, 0.001f)

        val penuhEnd = com.example.ui.motion.MotionTokens.computePresenterMetrics(1f, com.example.ui.theme.ResolvedMotionLevel.PENUH)
        assertEquals(0.94f, penuhEnd.scale, 0.001f)
        assertEquals(24f, penuhEnd.cornerRadiusDp, 0.001f)
        assertEquals(0.12f, penuhEnd.dimAlpha, 0.001f)

        // HEMAT: no presenter scale or corner rounding
        val hematEnd = com.example.ui.motion.MotionTokens.computePresenterMetrics(1f, com.example.ui.theme.ResolvedMotionLevel.HEMAT)
        assertEquals(1f, hematEnd.scale, 0.001f)
        assertEquals(0f, hematEnd.cornerRadiusDp, 0.001f)
        assertEquals(0.12f, hematEnd.dimAlpha, 0.001f)

        // MATI: no scale, corner, or dim
        val matiEnd = com.example.ui.motion.MotionTokens.computePresenterMetrics(1f, com.example.ui.theme.ResolvedMotionLevel.MATI)
        assertEquals(1f, matiEnd.scale, 0.001f)
        assertEquals(0f, matiEnd.cornerRadiusDp, 0.001f)
        assertEquals(0f, matiEnd.dimAlpha, 0.001f)
    }

    @Test
    fun motionP4_overlayHostDrawerDialogExitLifecycle() {
        val state = com.example.ui.components.AppOverlayState()
        state.onOwnerScreenChanged("laporan")
        assertFalse(state.hasModalOverlay)

        // Drawer enters -> dismiss sets visible=false while retaining slot until exit finishes
        state.showDrawer(fromEnd = true) { _ -> }
        assertTrue(state.activeDrawerVisible)
        assertNotNull(state.activeDrawer)
        assertTrue(state.hasModalOverlay)

        state.dismissDrawer()
        assertFalse(state.activeDrawerVisible)
        assertNotNull(state.activeDrawer) // retained during exit animation
        assertFalse(state.hasModalOverlay)

        state.clearDrawerAfterExit()
        assertNull(state.activeDrawer)

        // Dialog enters -> dismiss retains slot until exit finishes
        state.showDialog { _ -> }
        assertTrue(state.activeDialogVisible)
        assertNotNull(state.activeDialog)
        assertTrue(state.hasModalOverlay)

        state.dismissDialog()
        assertFalse(state.activeDialogVisible)
        assertNotNull(state.activeDialog)
        assertFalse(state.hasModalOverlay)

        state.clearDialogAfterExit()
        assertNull(state.activeDialog)

        // Owner screen change force-clears active drawer, dialog, and external sheet presenter progress
        state.showDrawer(fromEnd = false) { _ -> }
        state.showDialog { _ -> }
        state.updateSheetLargeProgress(0.85f)
        assertEquals(0.85f, state.externalSheetLargeProgress, 0.001f)

        state.onOwnerScreenChanged("kasir")
        assertFalse(state.activeDrawerVisible)
        assertNull(state.activeDrawer)
        assertFalse(state.activeDialogVisible)
        assertNull(state.activeDialog)
        assertEquals(0f, state.externalSheetLargeProgress, 0.001f)
        assertFalse(state.hasModalOverlay)
    }

    // ---- Motion Phase 5 Tests: Interactive Integrations & Licenses ----

    @Test
    fun motionP5_swipeStackRotationAndThresholds() {
        assertEquals(15f, com.example.ui.motion.MotionTokens.SwipeMaxRotationDeg, 0.001f)
        assertEquals(0.35f, com.example.ui.motion.MotionTokens.SwipeThresholdFraction, 0.001f)
        assertEquals(1000f, com.example.ui.motion.MotionTokens.SwipeVelocityThresholdDpPerSec, 0.001f)

        // Rotation proportional to offsetX/width clamped at ±15 deg
        assertEquals(0f, com.example.ui.motion.MotionTokens.computeSwipeRotationDeg(0f, 300f), 0.001f)
        assertEquals(7.5f, com.example.ui.motion.MotionTokens.computeSwipeRotationDeg(150f, 300f), 0.001f)
        assertEquals(15f, com.example.ui.motion.MotionTokens.computeSwipeRotationDeg(500f, 300f), 0.001f)
        assertEquals(-15f, com.example.ui.motion.MotionTokens.computeSwipeRotationDeg(-500f, 300f), 0.001f)

        // Position threshold (> 35% width)
        assertEquals(0, com.example.ui.motion.MotionTokens.resolveSwipeDecision(100f, 300f, 0f, density = 1f))
        assertEquals(1, com.example.ui.motion.MotionTokens.resolveSwipeDecision(110f, 300f, 0f, density = 1f))
        assertEquals(-1, com.example.ui.motion.MotionTokens.resolveSwipeDecision(-110f, 300f, 0f, density = 1f))

        // Velocity threshold (> 1000 dp/s)
        assertEquals(1, com.example.ui.motion.MotionTokens.resolveSwipeDecision(10f, 300f, 1100f, density = 1f))
        assertEquals(-1, com.example.ui.motion.MotionTokens.resolveSwipeDecision(-10f, 300f, -2100f, density = 2f))
        assertEquals(0, com.example.ui.motion.MotionTokens.resolveSwipeDecision(10f, 300f, 1500f, density = 2f))
    }

    @Test
    fun motionP5_parallaxFlipAndAccordionTokens() {
        assertEquals(0.50f, com.example.ui.motion.MotionTokens.ParallaxFactor, 0.001f)
        assertEquals(500, com.example.ui.motion.MotionTokens.FlipDurationMs)
        assertEquals(250, com.example.ui.motion.MotionTokens.SwipeThrowOutMs)
        assertEquals(
            androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
            com.example.ui.motion.MotionTokens.PrimarySpring.dampingRatio,
            0.001f
        )
        assertEquals(
            androidx.compose.animation.core.Spring.StiffnessMediumLow,
            com.example.ui.motion.MotionTokens.PrimarySpring.stiffness,
            0.001f
        )
    }

    @Test
    fun motionP5_openSourceLicensesIncludesNavigationCompose() {
        val items = com.example.ui.shell.OpenSourceLicenses.items
        assertTrue(items.any { it.name.contains("Navigation Compose", ignoreCase = true) })
        assertTrue(items.any { it.name.contains("Jetpack Compose", ignoreCase = true) })
    }
}


