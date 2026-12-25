package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.local.EditSnapshotCodec
import com.example.data.local.entity.DayOpenEntity
import com.example.data.local.entity.KasAccount
import com.example.data.local.entity.KasEntryEditEntity
import com.example.data.local.entity.KasEntryEntity
import com.example.data.local.entity.KasEntryType
import com.example.data.local.entity.OrderEditEntity
import com.example.data.local.entity.OrderPaymentEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID

data class AccountBalanceRow(
    val account: String,
    val balance: Long
)

data class KasConsistencyIssue(
    val sourceType: String,
    val sourceId: Long,
    val label: String,
    val expectedAmount: Long,
    val recordedAmount: Long
)

@Dao
interface KasDao {

    // --- Account Balances (SQL Aggregation) ---
    @Query(
        """
        SELECT account, COALESCE(SUM(amount), 0) AS balance
        FROM kas_entries
        WHERE deleted = 0
        GROUP BY account
        """
    )
    fun observeAccountBalances(): Flow<List<AccountBalanceRow>>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM kas_entries WHERE account = :account AND deleted = 0")
    suspend fun getAccountBalanceOnce(account: String): Long

    @Query("SELECT COALESCE(SUM(amount), 0) FROM kas_entries WHERE deleted = 0 AND createdAtMillis < :beforeMillis")
    suspend fun getTotalBalanceBeforeOnce(beforeMillis: Long): Long

    @Query("SELECT * FROM kas_entries WHERE deleted = 0 AND createdAtMillis >= :startMillis AND createdAtMillis < :endMillis ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getActiveEntriesInPeriodOnce(startMillis: Long, endMillis: Long): List<KasEntryEntity>

    // --- Buka Kasir (DayOpen) ---
    @Query("SELECT * FROM day_open WHERE businessDate = :businessDate LIMIT 1")
    fun observeDayOpen(businessDate: String): Flow<DayOpenEntity?>

    @Query("SELECT * FROM day_open WHERE businessDate = :businessDate LIMIT 1")
    suspend fun getDayOpenOnce(businessDate: String): DayOpenEntity?

    @Query("SELECT * FROM day_open ORDER BY businessDate ASC")
    suspend fun allDayOpens(): List<DayOpenEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDayOpen(dayOpen: DayOpenEntity)

    // --- Kas Entries ---
    @Query("SELECT * FROM kas_entries ORDER BY createdAtMillis DESC, id DESC")
    fun observeAllEntries(): Flow<List<KasEntryEntity>>

    @Query("SELECT * FROM kas_entries WHERE deleted = 0 ORDER BY createdAtMillis DESC, id DESC")
    fun observeActiveEntries(): Flow<List<KasEntryEntity>>

    @Query("SELECT * FROM kas_entries WHERE id = :id LIMIT 1")
    suspend fun getEntryById(id: Long): KasEntryEntity?

    @Query("SELECT * FROM kas_entries WHERE transferGroupId = :groupId AND deleted = 0 ORDER BY id ASC")
    suspend fun getActiveTransferGroup(groupId: String): List<KasEntryEntity>

    @Query("SELECT * FROM kas_entries WHERE orderId = :orderId AND deleted = 0 ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getActiveEntriesForOrder(orderId: Long): List<KasEntryEntity>

    @Query("SELECT * FROM kas_entries WHERE expenseId = :expenseId AND deleted = 0 ORDER BY id ASC")
    suspend fun getActiveEntriesForExpense(expenseId: Long): List<KasEntryEntity>

    @Query("SELECT * FROM kas_entries WHERE stockMovementId = :movementId AND deleted = 0 ORDER BY id ASC")
    suspend fun getActiveEntriesForStockMovement(movementId: Long): List<KasEntryEntity>

    @Query("SELECT * FROM kas_entries WHERE businessDate = :businessDate ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getEntriesForBusinessDay(businessDate: String): List<KasEntryEntity>

    @Query("SELECT * FROM kas_entry_edits WHERE entryId = :entryId ORDER BY editedAtMillis DESC, id DESC")
    fun observeEditsForEntry(entryId: Long): Flow<List<KasEntryEditEntity>>

    @Query("SELECT * FROM kas_entry_edits WHERE entryId = :entryId ORDER BY editedAtMillis DESC, id DESC")
    suspend fun getEditsForEntryOnce(entryId: Long): List<KasEntryEditEntity>

    @Query(
        """
        SELECT ke.* FROM kas_entry_edits ke
        INNER JOIN kas_entries e ON e.id = ke.entryId
        WHERE e.businessDate = :businessDate
        ORDER BY ke.editedAtMillis ASC, ke.id ASC
        """
    )
    suspend fun getEntryEditsForBusinessDay(businessDate: String): List<KasEntryEditEntity>

    @Insert
    suspend fun insertEntry(entry: KasEntryEntity): Long

    @Update
    suspend fun updateEntry(entry: KasEntryEntity)

    @Insert
    suspend fun insertEntryEdit(edit: KasEntryEditEntity): Long

    @Query("INSERT OR IGNORE INTO sync_state (businessDate, dirty, lastAckedAt) VALUES (:businessDate, 1, NULL)")
    suspend fun insertSyncStateIfAbsent(businessDate: String)

    @Query("UPDATE sync_state SET dirty = 1 WHERE businessDate = :businessDate")
    suspend fun markSyncStateDirtyInternal(businessDate: String)

    // --- Order Payments & Order Edits ---
    @Query("SELECT * FROM order_payments WHERE orderId = :orderId ORDER BY createdAtMillis ASC, id ASC")
    fun observePaymentsForOrder(orderId: Long): Flow<List<OrderPaymentEntity>>

    @Query("SELECT * FROM order_payments WHERE orderId = :orderId ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getPaymentsForOrderOnce(orderId: Long): List<OrderPaymentEntity>

    @Query(
        """
        SELECT op.* FROM order_payments op
        INNER JOIN orders o ON o.id = op.orderId
        WHERE o.businessDayKey = :businessDayKey
        ORDER BY op.createdAtMillis ASC, op.id ASC
        """
    )
    suspend fun getOrderPaymentsForBusinessDay(businessDayKey: String): List<OrderPaymentEntity>

    @Query("SELECT * FROM order_edits WHERE orderId = :orderId ORDER BY editedAtMillis DESC, id DESC")
    fun observeEditsForOrder(orderId: Long): Flow<List<OrderEditEntity>>

    @Query(
        """
        SELECT oe.* FROM order_edits oe
        INNER JOIN orders o ON o.id = oe.orderId
        WHERE o.businessDayKey = :businessDayKey
        ORDER BY oe.editedAtMillis ASC, oe.id ASC
        """
    )
    suspend fun getOrderEditsForBusinessDay(businessDayKey: String): List<OrderEditEntity>

    // --- Atomic Manual Kas Actions ---
    @Transaction
    suspend fun recordOpeningBalances(
        cashBalance: Long,
        qrisBalance: Long,
        businessDate: String,
        nowMillis: Long
    ) {
        if (cashBalance != 0L) {
            insertEntry(
                KasEntryEntity(
                    account = KasAccount.CASH,
                    amount = cashBalance,
                    type = KasEntryType.SALDO_AWAL,
                    note = "Saldo awal Kas tunai",
                    createdAtMillis = nowMillis,
                    businessDate = businessDate
                )
            )
        }
        if (qrisBalance != 0L) {
            insertEntry(
                KasEntryEntity(
                    account = KasAccount.QRIS,
                    amount = qrisBalance,
                    type = KasEntryType.SALDO_AWAL,
                    note = "Saldo awal Saldo QRIS",
                    createdAtMillis = nowMillis,
                    businessDate = businessDate
                )
            )
        }
        insertSyncStateIfAbsent(businessDate)
        markSyncStateDirtyInternal(businessDate)
    }

    @Transaction
    suspend fun recordManualEntry(
        account: String,
        amount: Long,
        type: String,
        note: String,
        businessDate: String,
        nowMillis: Long
    ): Long {
        val id = insertEntry(
            KasEntryEntity(
                account = account,
                amount = amount,
                type = type,
                note = note.trim(),
                createdAtMillis = nowMillis,
                businessDate = businessDate
            )
        )
        insertSyncStateIfAbsent(businessDate)
        markSyncStateDirtyInternal(businessDate)
        return id
    }

    @Transaction
    suspend fun recordTransfer(
        fromAccount: String,
        toAccount: String,
        amount: Long,
        adminFee: Long,
        note: String,
        businessDate: String,
        nowMillis: Long
    ): String {
        val groupId = "trf_${UUID.randomUUID().toString().take(12)}"
        val cleanNote = note.trim().ifEmpty {
            if (fromAccount == KasAccount.CASH) "Setor tunai ke QRIS" else "Tarik QRIS ke tunai"
        }
        insertEntry(
            KasEntryEntity(
                account = fromAccount,
                amount = -amount,
                type = KasEntryType.TRANSFER_KELUAR,
                note = cleanNote,
                transferGroupId = groupId,
                createdAtMillis = nowMillis,
                businessDate = businessDate
            )
        )
        insertEntry(
            KasEntryEntity(
                account = toAccount,
                amount = amount,
                type = KasEntryType.TRANSFER_MASUK,
                note = cleanNote,
                transferGroupId = groupId,
                createdAtMillis = nowMillis,
                businessDate = businessDate
            )
        )
        if (adminFee > 0L) {
            insertEntry(
                KasEntryEntity(
                    account = fromAccount,
                    amount = -adminFee,
                    type = KasEntryType.BIAYA,
                    note = "Biaya admin: $cleanNote",
                    transferGroupId = groupId,
                    createdAtMillis = nowMillis,
                    businessDate = businessDate
                )
            )
        }
        insertSyncStateIfAbsent(businessDate)
        markSyncStateDirtyInternal(businessDate)
        return groupId
    }

    @Transaction
    suspend fun recordBalanceCorrection(
        account: String,
        countedActual: Long,
        note: String,
        businessDate: String,
        nowMillis: Long
    ): Long? {
        val current = getAccountBalanceOnce(account)
        val diff = countedActual - current
        if (diff == 0L) return null
        val id = insertEntry(
            KasEntryEntity(
                account = account,
                amount = diff,
                type = KasEntryType.KOREKSI,
                note = note.trim().ifEmpty { "Koreksi saldo ${KasAccount.balanceLabel(account)}" },
                createdAtMillis = nowMillis,
                businessDate = businessDate
            )
        )
        insertSyncStateIfAbsent(businessDate)
        markSyncStateDirtyInternal(businessDate)
        return id
    }

    @Transaction
    suspend fun editManualEntry(
        entryId: Long,
        newAccount: String,
        newAmountAbs: Long,
        newNote: String,
        nowMillis: Long
    ): Boolean {
        val entry = getEntryById(entryId) ?: return false
        if (entry.deleted || KasEntryType.isSystem(entry.type)) return false

        val signedAmount = when (entry.type) {
            KasEntryType.AMBIL, KasEntryType.BIAYA, KasEntryType.TRANSFER_KELUAR -> -kotlin.math.abs(newAmountAbs)
            KasEntryType.TAMBAH, KasEntryType.TRANSFER_MASUK -> kotlin.math.abs(newAmountAbs)
            else -> newAmountAbs // SALDO_AWAL or KOREKSI allow signed values
        }

        if (KasEntryType.isTransfer(entry.type) && !entry.transferGroupId.isNullOrBlank()) {
            val groupEntries = getActiveTransferGroup(entry.transferGroupId)
            val dirtyDates = linkedSetOf<String>()
            val transferAmount = kotlin.math.abs(newAmountAbs)
            for (g in groupEntries) {
                if (!KasEntryType.isTransfer(g.type)) continue
                val beforeJson = EditSnapshotCodec.encodeKasSnapshot(g)
                val targetAccount = when {
                    g.id == entry.id -> newAccount
                    else -> if (newAccount == KasAccount.CASH) KasAccount.QRIS else KasAccount.CASH
                }
                val targetAmount = if (g.type == KasEntryType.TRANSFER_KELUAR) -transferAmount else transferAmount
                val updated = g.copy(
                    account = targetAccount,
                    amount = targetAmount,
                    note = newNote.trim(),
                    editedAtMillis = nowMillis
                )
                updateEntry(updated)
                insertEntryEdit(
                    KasEntryEditEntity(
                        entryId = g.id,
                        editedAtMillis = nowMillis,
                        beforeJson = beforeJson,
                        afterJson = EditSnapshotCodec.encodeKasSnapshot(updated)
                    )
                )
                dirtyDates += g.businessDate
            }
            dirtyDates.forEach { d ->
                insertSyncStateIfAbsent(d)
                markSyncStateDirtyInternal(d)
            }
            return true
        }

        val beforeJson = EditSnapshotCodec.encodeKasSnapshot(entry)
        val updated = entry.copy(
            account = newAccount,
            amount = signedAmount,
            note = newNote.trim(),
            editedAtMillis = nowMillis
        )
        updateEntry(updated)
        insertEntryEdit(
            KasEntryEditEntity(
                entryId = entry.id,
                editedAtMillis = nowMillis,
                beforeJson = beforeJson,
                afterJson = EditSnapshotCodec.encodeKasSnapshot(updated)
            )
        )
        insertSyncStateIfAbsent(entry.businessDate)
        markSyncStateDirtyInternal(entry.businessDate)
        return true
    }

    @Transaction
    suspend fun softDeleteManualEntry(
        entryId: Long,
        nowMillis: Long
    ): Boolean {
        val entry = getEntryById(entryId) ?: return false
        if (entry.deleted || KasEntryType.isSystem(entry.type)) return false

        val targets = if (KasEntryType.isTransfer(entry.type) && !entry.transferGroupId.isNullOrBlank()) {
            getActiveTransferGroup(entry.transferGroupId)
        } else {
            listOf(entry)
        }

        val dirtyDates = linkedSetOf<String>()
        for (target in targets) {
            if (target.deleted) continue
            val beforeJson = EditSnapshotCodec.encodeKasSnapshot(target)
            val updated = target.copy(deleted = true, editedAtMillis = nowMillis)
            updateEntry(updated)
            insertEntryEdit(
                KasEntryEditEntity(
                    entryId = target.id,
                    editedAtMillis = nowMillis,
                    beforeJson = beforeJson,
                    afterJson = EditSnapshotCodec.encodeKasSnapshot(updated)
                )
            )
            dirtyDates += target.businessDate
        }
        dirtyDates.forEach { d ->
            insertSyncStateIfAbsent(d)
            markSyncStateDirtyInternal(d)
        }
        return true
    }

    // --- Consistency Check Queries ---
    @Query(
        """
        SELECT o.id AS sourceId, o.orderNumber AS orderNumber, o.isVoided AS isVoided,
               o.totalAmount AS totalAmount,
               COALESCE((SELECT SUM(ke.amount) FROM kas_entries ke WHERE ke.orderId = o.id AND ke.deleted = 0), 0) AS kasNet
        FROM orders o
        WHERE o.createdAtMillis >= :kasStartAtMillis
        """
    )
    suspend fun checkOrdersKasConsistency(kasStartAtMillis: Long): List<OrderKasCheckRow>

    @Query(
        """
        SELECT e.id AS sourceId, e.note AS note, e.amount AS amount,
               COALESCE((SELECT SUM(ke.amount) FROM kas_entries ke WHERE ke.expenseId = e.id AND ke.deleted = 0), 0) AS kasNet
        FROM expenses e
        WHERE e.createdAtMillis >= :kasStartAtMillis
        """
    )
    suspend fun checkExpensesKasConsistency(kasStartAtMillis: Long): List<ExpenseKasCheckRow>

    @Query(
        """
        SELECT sm.id AS sourceId, sm.note AS note, sm.totalPrice AS totalPrice,
               COALESCE((SELECT SUM(ke.amount) FROM kas_entries ke WHERE ke.stockMovementId = sm.id AND ke.deleted = 0), 0) AS kasNet
        FROM stock_movements sm
        WHERE sm.type = 'BELI' AND sm.totalPrice IS NOT NULL AND sm.totalPrice > 0 AND sm.createdAtMillis >= :kasStartAtMillis
        """
    )
    suspend fun checkStockPurchasesKasConsistency(kasStartAtMillis: Long): List<StockKasCheckRow>

    @Query(
        """
        SELECT pp.id AS sourceId, pp.status AS status, pp.finalAmount AS finalAmount, pp.paidFrom AS paidFrom,
               COALESCE((SELECT SUM(ke.amount) FROM kas_entries ke WHERE ke.payrollPayoutId = pp.id AND ke.deleted = 0), 0) AS kasNet
        FROM payroll_payouts pp
        WHERE pp.paidFrom IS NOT NULL AND pp.paidAtMillis >= :kasStartAtMillis
        """
    )
    suspend fun checkPayrollKasConsistency(kasStartAtMillis: Long): List<PayrollKasCheckRow>
}

data class OrderKasCheckRow(
    val sourceId: Long,
    val orderNumber: Int,
    val isVoided: Boolean,
    val totalAmount: Long,
    val kasNet: Long
)

data class ExpenseKasCheckRow(
    val sourceId: Long,
    val note: String,
    val amount: Long,
    val kasNet: Long
)

data class StockKasCheckRow(
    val sourceId: Long,
    val note: String,
    val totalPrice: Long,
    val kasNet: Long
)

data class PayrollKasCheckRow(
    val sourceId: Long,
    val status: String,
    val finalAmount: Long,
    val paidFrom: String?,
    val kasNet: Long
)
