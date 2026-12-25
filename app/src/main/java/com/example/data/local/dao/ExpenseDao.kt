package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.local.entity.DailyCloseEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.KasEntryEntity
import com.example.data.local.entity.KasEntryType
import kotlinx.coroutines.flow.Flow

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses WHERE createdAtMillis >= :startMillis AND createdAtMillis < :endMillis ORDER BY createdAtMillis DESC, id DESC")
    fun observeExpensesInPeriod(startMillis: Long, endMillis: Long): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE createdAtMillis >= :startMillis AND createdAtMillis < :endMillis ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getExpensesInPeriodOnce(startMillis: Long, endMillis: Long): List<ExpenseEntity>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM expenses WHERE createdAtMillis >= :startMillis AND createdAtMillis < :endMillis")
    fun observeTotalExpenseInPeriod(startMillis: Long, endMillis: Long): Flow<Long>

    @Query("SELECT * FROM expenses WHERE businessDayKey = :businessDayKey ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getExpensesForBusinessDay(businessDayKey: String): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE id = :id LIMIT 1")
    suspend fun getExpenseById(id: Long): ExpenseEntity?

    @Query("SELECT businessDayKey FROM expenses WHERE id = :id LIMIT 1")
    suspend fun getExpenseBusinessDayKey(id: Long): String?

    @Insert
    suspend fun insertExpenseInternal(expense: ExpenseEntity): Long

    @Update
    suspend fun updateExpenseInternal(expense: ExpenseEntity)

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun deleteExpenseByIdInternal(id: Long)

    @Insert
    suspend fun insertKasEntry(entry: KasEntryEntity): Long

    @Query("SELECT * FROM kas_entries WHERE expenseId = :expenseId AND deleted = 0 ORDER BY id ASC")
    suspend fun getActiveKasEntriesForExpense(expenseId: Long): List<KasEntryEntity>

    @Update
    suspend fun updateKasEntry(entry: KasEntryEntity)

    @Query("INSERT OR IGNORE INTO sync_state (businessDate, dirty, lastAckedAt) VALUES (:businessDate, 1, NULL)")
    suspend fun insertSyncStateIfAbsent(businessDate: String)

    @Query("UPDATE sync_state SET dirty = 1 WHERE businessDate = :businessDate")
    suspend fun markSyncStateDirtyInternal(businessDate: String)

    @Transaction
    suspend fun insertExpense(expense: ExpenseEntity, recordKasEntry: Boolean = false): Long {
        val id = insertExpenseInternal(expense)
        if (recordKasEntry && expense.amount > 0L) {
            insertKasEntry(
                KasEntryEntity(
                    account = expense.paidFrom,
                    amount = -expense.amount,
                    type = KasEntryType.PENGELUARAN,
                    note = expense.note,
                    expenseId = id,
                    createdAtMillis = expense.createdAtMillis,
                    businessDate = expense.businessDayKey
                )
            )
        }
        insertSyncStateIfAbsent(expense.businessDayKey)
        markSyncStateDirtyInternal(expense.businessDayKey)
        return id
    }

    @Transaction
    suspend fun updateExpense(
        expense: ExpenseEntity,
        nowMillis: Long,
        recordKasIfMissing: Boolean = false
    ) {
        updateExpenseInternal(expense)
        val kasRows = getActiveKasEntriesForExpense(expense.id)
        if (kasRows.isNotEmpty()) {
            kasRows.forEachIndexed { idx, row ->
                if (idx == 0) {
                    updateKasEntry(
                        row.copy(
                            account = expense.paidFrom,
                            amount = -expense.amount,
                            note = expense.note,
                            editedAtMillis = nowMillis
                        )
                    )
                } else {
                    updateKasEntry(row.copy(deleted = true, editedAtMillis = nowMillis))
                }
            }
        } else if (recordKasIfMissing && expense.amount > 0L) {
            insertKasEntry(
                KasEntryEntity(
                    account = expense.paidFrom,
                    amount = -expense.amount,
                    type = KasEntryType.PENGELUARAN,
                    note = expense.note,
                    expenseId = expense.id,
                    createdAtMillis = expense.createdAtMillis,
                    businessDate = expense.businessDayKey
                )
            )
        }
        insertSyncStateIfAbsent(expense.businessDayKey)
        markSyncStateDirtyInternal(expense.businessDayKey)
    }

    @Transaction
    suspend fun deleteExpenseById(id: Long, nowMillis: Long = System.currentTimeMillis()) {
        val dayKey = getExpenseBusinessDayKey(id)
        val kasRows = getActiveKasEntriesForExpense(id)
        kasRows.forEach { row ->
            updateKasEntry(row.copy(deleted = true, editedAtMillis = nowMillis))
        }
        deleteExpenseByIdInternal(id)
        if (dayKey != null) {
            insertSyncStateIfAbsent(dayKey)
            markSyncStateDirtyInternal(dayKey)
        }
    }
}

@Dao
interface DailyCloseDao {
    @Query("SELECT * FROM daily_closes WHERE businessDayKey = :businessDayKey LIMIT 1")
    fun observeDailyClose(businessDayKey: String): Flow<DailyCloseEntity?>

    @Query("SELECT * FROM daily_closes WHERE businessDayKey = :businessDayKey LIMIT 1")
    suspend fun getDailyCloseForBusinessDay(businessDayKey: String): DailyCloseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyCloseInternal(dailyClose: DailyCloseEntity): Long

    @Query("INSERT OR IGNORE INTO sync_state (businessDate, dirty, lastAckedAt) VALUES (:businessDate, 1, NULL)")
    suspend fun insertSyncStateIfAbsent(businessDate: String)

    @Query("UPDATE sync_state SET dirty = 1 WHERE businessDate = :businessDate")
    suspend fun markSyncStateDirtyInternal(businessDate: String)

    @Transaction
    suspend fun upsertDailyClose(dailyClose: DailyCloseEntity): Long {
        val id = upsertDailyCloseInternal(dailyClose)
        insertSyncStateIfAbsent(dailyClose.businessDayKey)
        markSyncStateDirtyInternal(dailyClose.businessDayKey)
        return id
    }

    @Query("SELECT * FROM daily_closes ORDER BY closedAtMillis DESC LIMIT 30")
    fun observeRecentDailyCloses(): Flow<List<DailyCloseEntity>>

    @Query("SELECT businessDayKey FROM daily_closes WHERE businessDayKey >= :startDay AND businessDayKey <= :endDay")
    suspend fun getClosedDayKeysInRangeOnce(startDay: String, endDay: String): List<String>
}
