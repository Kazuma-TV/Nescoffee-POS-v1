package com.example.data.diagnostics

import androidx.compose.runtime.Immutable
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DataCheckStatus(val label: String) {
    OK("OK"),
    WARNING("Peringatan"),
    ERROR("Masalah")
}

@Immutable
data class DataCheckResult(
    val id: String,
    val title: String,
    val status: DataCheckStatus,
    val summary: String,
    val detail: String = ""
)

@Immutable
data class DataCheckReport(
    val checkedAtMillis: Long,
    val schemaVersion: Int,
    val results: List<DataCheckResult>
) {
    val okCount: Int get() = results.count { it.status == DataCheckStatus.OK }
    val warningCount: Int get() = results.count { it.status == DataCheckStatus.WARNING }
    val errorCount: Int get() = results.count { it.status == DataCheckStatus.ERROR }
}

/**
 * Strictly read-only SQLite integrity checks (10 checks, zero writes).
 * Uses openHelper.readableDatabase with SELECT/PRAGMA read queries only.
 */
object DataIntegrityChecker {

    suspend fun runAll(database: AppDatabase): DataCheckReport = withContext(Dispatchers.IO) {
        val db = database.openHelper.readableDatabase
        val results = runReadOnlyChecks(db)
        DataCheckReport(
            checkedAtMillis = System.currentTimeMillis(),
            schemaVersion = AppDatabase.CURRENT_SCHEMA_VERSION,
            results = results
        )
    }

    fun runReadOnlyChecks(db: SupportSQLiteDatabase): List<DataCheckResult> = listOf(
        checkSqliteIntegrity(db),
        checkForeignKeys(db),
        checkOrderLineTotals(db),
        checkOrdersWithoutPayments(db),
        checkOrphanOrderLines(db),
        checkNegativeIngredientStock(db),
        checkStockMovementLedger(db),
        checkUnpairedKasTransfers(db),
        checkDuplicateDailyCloses(db),
        checkInvalidExpenseAndPayrollAmounts(db)
    )

    private fun checkSqliteIntegrity(db: SupportSQLiteDatabase): DataCheckResult = safeCheck(
        id = "sqlite_integrity",
        title = "Integritas berkas SQLite"
    ) {
        val messages = mutableListOf<String>()
        db.query("PRAGMA integrity_check").use { c ->
            while (c.moveToNext()) {
                val msg = c.getString(0) ?: ""
                if (msg.isNotBlank()) messages.add(msg)
            }
        }
        val healthy = messages.size == 1 && messages.first().equals("ok", ignoreCase = true)
        if (healthy) {
            DataCheckResult("sqlite_integrity", "Integritas berkas SQLite", DataCheckStatus.OK, "Sehat (ok)")
        } else {
            DataCheckResult(
                "sqlite_integrity",
                "Integritas berkas SQLite",
                DataCheckStatus.ERROR,
                "Ditemukan masalah struktur (${messages.size})",
                messages.take(5).joinToString("\n")
            )
        }
    }

    private fun checkForeignKeys(db: SupportSQLiteDatabase): DataCheckResult = safeCheck(
        id = "foreign_keys",
        title = "Relasi antar tabel (Foreign Key)"
    ) {
        val violations = mutableListOf<String>()
        db.query("PRAGMA foreign_key_check").use { c ->
            while (c.moveToNext() && violations.size < 10) {
                val table = c.getString(0) ?: "?"
                val rowId = if (!c.isNull(1)) c.getLong(1) else -1L
                val parent = c.getString(2) ?: "?"
                violations.add("$table#$rowId -> $parent")
            }
        }
        if (violations.isEmpty()) {
            DataCheckResult("foreign_keys", "Relasi antar tabel (Foreign Key)", DataCheckStatus.OK, "Tidak ada pelanggaran")
        } else {
            DataCheckResult(
                "foreign_keys",
                "Relasi antar tabel (Foreign Key)",
                DataCheckStatus.ERROR,
                "Ditemukan ${violations.size}+ pelanggaran relasi",
                violations.joinToString("\n")
            )
        }
    }

    private fun checkOrderLineTotals(db: SupportSQLiteDatabase): DataCheckResult = safeCheck(
        id = "order_totals",
        title = "Kesesuaian total pesanan & item"
    ) {
        val count = querySingleInt(
            db,
            """
            SELECT COUNT(*) FROM (
                SELECT o.id, o.totalAmount, COALESCE(SUM(ol.lineTotalSnapshot), 0) AS linesSum
                FROM orders o
                LEFT JOIN order_lines ol ON ol.orderId = o.id
                WHERE o.isCompleted = 1 AND o.isVoided = 0
                GROUP BY o.id
                HAVING o.totalAmount != linesSum
            )
            """.trimIndent()
        )
        if (count == 0) {
            DataCheckResult("order_totals", "Kesesuaian total pesanan & item", DataCheckStatus.OK, "Semua pesanan cocok")
        } else {
            DataCheckResult(
                "order_totals",
                "Kesesuaian total pesanan & item",
                DataCheckStatus.WARNING,
                "$count pesanan memiliki selisih total vs item",
                "Dapat terjadi bila ada promo tingkat pesanan atau penyesuaian historis."
            )
        }
    }

    private fun checkOrdersWithoutPayments(db: SupportSQLiteDatabase): DataCheckResult = safeCheck(
        id = "order_payments",
        title = "Pesanan selesai dengan catatan bayar"
    ) {
        val count = querySingleInt(
            db,
            """
            SELECT COUNT(*) FROM orders o
            WHERE o.isCompleted = 1 AND o.isVoided = 0 AND o.totalAmount > 0
              AND NOT EXISTS (SELECT 1 FROM order_payments op WHERE op.orderId = o.id)
            """.trimIndent()
        )
        if (count == 0) {
            DataCheckResult("order_payments", "Pesanan selesai dengan catatan bayar", DataCheckStatus.OK, "Lengkap")
        } else {
            DataCheckResult(
                "order_payments",
                "Pesanan selesai dengan catatan bayar",
                DataCheckStatus.WARNING,
                "$count pesanan selesai belum punya baris order_payments",
                "Pesanan lama sebelum tabel pembayaran terpisah tetap aman."
            )
        }
    }

    private fun checkOrphanOrderLines(db: SupportSQLiteDatabase): DataCheckResult = safeCheck(
        id = "orphan_lines",
        title = "Item & varian pesanan yatim"
    ) {
        val orphanLines = querySingleInt(
            db,
            "SELECT COUNT(*) FROM order_lines ol WHERE NOT EXISTS (SELECT 1 FROM orders o WHERE o.id = ol.orderId)"
        )
        val orphanVariants = querySingleInt(
            db,
            "SELECT COUNT(*) FROM order_line_variants olv WHERE NOT EXISTS (SELECT 1 FROM order_lines ol WHERE ol.id = olv.orderLineId)"
        )
        val total = orphanLines + orphanVariants
        if (total == 0) {
            DataCheckResult("orphan_lines", "Item & varian pesanan yatim", DataCheckStatus.OK, "Tidak ada data yatim")
        } else {
            DataCheckResult(
                "orphan_lines",
                "Item & varian pesanan yatim",
                DataCheckStatus.ERROR,
                "$total baris tidak memiliki induk",
                "Baris item yatim: $orphanLines, varian yatim: $orphanVariants"
            )
        }
    }

    private fun checkNegativeIngredientStock(db: SupportSQLiteDatabase): DataCheckResult = safeCheck(
        id = "negative_stock",
        title = "Stok bahan negatif"
    ) {
        val names = mutableListOf<String>()
        db.query("SELECT name FROM ingredients WHERE archived = 0 AND stockQtyMilli < 0 LIMIT 10").use { c ->
            while (c.moveToNext()) names.add(c.getString(0) ?: "?")
        }
        val count = querySingleInt(db, "SELECT COUNT(*) FROM ingredients WHERE archived = 0 AND stockQtyMilli < 0")
        if (count == 0) {
            DataCheckResult("negative_stock", "Stok bahan negatif", DataCheckStatus.OK, "Tidak ada stok minus")
        } else {
            DataCheckResult(
                "negative_stock",
                "Stok bahan negatif",
                DataCheckStatus.WARNING,
                "$count bahan memiliki stok di bawah 0",
                names.joinToString(", ")
            )
        }
    }

    private fun checkStockMovementLedger(db: SupportSQLiteDatabase): DataCheckResult = safeCheck(
        id = "stock_ledger",
        title = "Saldo stok vs riwayat mutasi"
    ) {
        val count = querySingleInt(
            db,
            """
            SELECT COUNT(*) FROM (
                SELECT i.id, i.stockQtyMilli, COALESCE(SUM(m.qtyMilli), 0) AS ledgerSum
                FROM ingredients i
                LEFT JOIN stock_movements m ON m.ingredientId = i.id
                GROUP BY i.id
                HAVING i.stockQtyMilli != ledgerSum
            )
            """.trimIndent()
        )
        if (count == 0) {
            DataCheckResult("stock_ledger", "Saldo stok vs riwayat mutasi", DataCheckStatus.OK, "Semua saldo bahan sinkron")
        } else {
            DataCheckResult(
                "stock_ledger",
                "Saldo stok vs riwayat mutasi",
                DataCheckStatus.WARNING,
                "$count bahan berbeda dengan jumlah mutasi",
                "Periksa halaman Stok bahan bila perlu penyesuaian opname."
            )
        }
    }

    private fun checkUnpairedKasTransfers(db: SupportSQLiteDatabase): DataCheckResult = safeCheck(
        id = "kas_transfers",
        title = "Pasangan transfer kas"
    ) {
        val count = querySingleInt(
            db,
            """
            SELECT COUNT(*) FROM (
                SELECT transferGroupId, COUNT(*) AS cnt
                FROM kas_entries
                WHERE transferGroupId IS NOT NULL AND transferGroupId != '' AND deleted = 0
                GROUP BY transferGroupId
                HAVING cnt != 2
            )
            """.trimIndent()
        )
        if (count == 0) {
            DataCheckResult("kas_transfers", "Pasangan transfer kas", DataCheckStatus.OK, "Semua transfer berpasangan")
        } else {
            DataCheckResult(
                "kas_transfers",
                "Pasangan transfer kas",
                DataCheckStatus.WARNING,
                "$count grup transfer tidak berpasangan (≠ 2 baris)"
            )
        }
    }

    private fun checkDuplicateDailyCloses(db: SupportSQLiteDatabase): DataCheckResult = safeCheck(
        id = "daily_closes_dup",
        title = "Duplikasi tutup hari"
    ) {
        val count = querySingleInt(
            db,
            """
            SELECT COUNT(*) FROM (
                SELECT businessDayKey, COUNT(*) AS cnt
                FROM daily_closes
                GROUP BY businessDayKey
                HAVING cnt > 1
            )
            """.trimIndent()
        )
        if (count == 0) {
            DataCheckResult("daily_closes_dup", "Duplikasi tutup hari", DataCheckStatus.OK, "Tidak ada duplikasi")
        } else {
            DataCheckResult(
                "daily_closes_dup",
                "Duplikasi tutup hari",
                DataCheckStatus.ERROR,
                "$count tanggal memiliki tutup hari ganda"
            )
        }
    }

    private fun checkInvalidExpenseAndPayrollAmounts(db: SupportSQLiteDatabase): DataCheckResult = safeCheck(
        id = "invalid_amounts",
        title = "Nominal pengeluaran & gaji valid"
    ) {
        val badExpenses = querySingleInt(db, "SELECT COUNT(*) FROM expenses WHERE amount <= 0")
        val badPayroll = querySingleInt(db, "SELECT COUNT(*) FROM payroll_payouts WHERE finalAmount < 0")
        val total = badExpenses + badPayroll
        if (total == 0) {
            DataCheckResult("invalid_amounts", "Nominal pengeluaran & gaji valid", DataCheckStatus.OK, "Semua nominal valid")
        } else {
            DataCheckResult(
                "invalid_amounts",
                "Nominal pengeluaran & gaji valid",
                DataCheckStatus.WARNING,
                "$total catatan memiliki nominal tidak biasa",
                "Pengeluaran ≤ 0: $badExpenses, Gaji < 0: $badPayroll"
            )
        }
    }

    private fun querySingleInt(db: SupportSQLiteDatabase, sql: String): Int {
        db.query(sql).use { c ->
            return if (c.moveToFirst() && !c.isNull(0)) c.getInt(0) else 0
        }
    }

    private inline fun safeCheck(
        id: String,
        title: String,
        block: () -> DataCheckResult
    ): DataCheckResult {
        return try {
            block()
        } catch (t: Throwable) {
            DataCheckResult(
                id = id,
                title = title,
                status = DataCheckStatus.ERROR,
                summary = "Gagal membaca tabel",
                detail = t.message ?: t::class.java.simpleName
            )
        }
    }

    fun formatReport(report: DataCheckReport): String {
        val fmt = SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale("id", "ID"))
        return buildString {
            appendLine("Pemeriksaan Data Nescaffee (Baca-saja)")
            appendLine("Waktu: ${fmt.format(Date(report.checkedAtMillis))}")
            appendLine("Skema DB: v${report.schemaVersion}")
            appendLine("Ringkasan: ${report.okCount} OK | ${report.warningCount} Peringatan | ${report.errorCount} Masalah")
            appendLine()
            report.results.forEachIndexed { idx, r ->
                appendLine("${idx + 1}. [${r.status.label}] ${r.title} — ${r.summary}")
                if (r.detail.isNotBlank()) {
                    appendLine("   ${r.detail.replace("\n", " | ")}")
                }
            }
        }
    }
}
