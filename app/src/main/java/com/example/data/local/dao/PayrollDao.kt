package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.local.PayrollAdjustmentDraft
import com.example.data.local.entity.EmployeeEntity
import com.example.data.local.entity.KasEntryEntity
import com.example.data.local.entity.KasEntryType
import com.example.data.local.entity.PayrollAdjustmentEntity
import com.example.data.local.entity.PayrollPayoutEntity
import com.example.data.local.entity.PayrollPayoutWithAdjustments
import com.example.data.local.entity.PayrollStatus
import kotlinx.coroutines.flow.Flow

data class EmployeePaidTotalRow(
    val employeeId: Long,
    val totalPaid: Long
)

data class PayrollEmployeeSummaryRow(
    val employeeId: Long,
    val employeeName: String,
    val payoutCount: Int,
    val totalPaid: Long
)

@Dao
interface PayrollDao {

    // --- Employees ---
    @Query("SELECT * FROM employees ORDER BY archived ASC, name ASC, id ASC")
    fun observeAllEmployees(): Flow<List<EmployeeEntity>>

    @Query("SELECT * FROM employees WHERE archived = 0 ORDER BY name ASC, id ASC")
    fun observeActiveEmployees(): Flow<List<EmployeeEntity>>

    @Query("SELECT * FROM employees WHERE id = :id LIMIT 1")
    suspend fun getEmployeeById(id: Long): EmployeeEntity?

    @Query("SELECT * FROM employees ORDER BY id ASC")
    suspend fun allEmployeesOnce(): List<EmployeeEntity>

    @Insert
    suspend fun insertEmployee(employee: EmployeeEntity): Long

    @Update
    suspend fun updateEmployee(employee: EmployeeEntity)

    @Query("DELETE FROM employees WHERE id = :id")
    suspend fun deleteEmployeeByIdInternal(id: Long)

    @Query("SELECT COUNT(*) FROM payroll_payouts WHERE employeeId = :employeeId")
    suspend fun countPayoutsForEmployee(employeeId: Long): Int

    @Transaction
    suspend fun deleteOrArchiveEmployee(employeeId: Long): Boolean {
        val count = countPayoutsForEmployee(employeeId)
        return if (count == 0) {
            deleteEmployeeByIdInternal(employeeId)
            true
        } else {
            val emp = getEmployeeById(employeeId) ?: return false
            updateEmployee(emp.copy(archived = true))
            false
        }
    }

    // --- Payouts & Adjustments ---
    @Transaction
    @Query("SELECT * FROM payroll_payouts ORDER BY paidAtMillis DESC, id DESC")
    fun observeAllPayoutsWithAdjustments(): Flow<List<PayrollPayoutWithAdjustments>>

    @Transaction
    @Query("SELECT * FROM payroll_payouts WHERE employeeId = :employeeId ORDER BY paidAtMillis DESC, id DESC")
    fun observePayoutsForEmployee(employeeId: Long): Flow<List<PayrollPayoutWithAdjustments>>

    @Query("SELECT * FROM payroll_payouts WHERE employeeId = :employeeId AND status = 'PAID' ORDER BY periodEnd DESC, id DESC")
    suspend fun getPaidPayoutsForEmployeeOnce(employeeId: Long): List<PayrollPayoutEntity>

    @Transaction
    @Query("SELECT * FROM payroll_payouts WHERE id = :payoutId LIMIT 1")
    suspend fun getPayoutWithAdjustmentsById(payoutId: Long): PayrollPayoutWithAdjustments?

    @Query(
        """
        SELECT employeeId, COALESCE(SUM(finalAmount), 0) AS totalPaid
        FROM payroll_payouts
        WHERE status = 'PAID'
        GROUP BY employeeId
        """
    )
    fun observeTotalPaidByEmployee(): Flow<List<EmployeePaidTotalRow>>

    @Query(
        """
        SELECT COALESCE(SUM(finalAmount), 0)
        FROM payroll_payouts
        WHERE status = 'PAID' AND paidAtMillis >= :startMillis AND paidAtMillis < :endMillis
        """
    )
    fun observeTotalPaidPayrollInPeriod(startMillis: Long, endMillis: Long): Flow<Long>

    @Query(
        """
        SELECT COALESCE(SUM(finalAmount), 0)
        FROM payroll_payouts
        WHERE status = 'PAID' AND paidAtMillis >= :startMillis AND paidAtMillis < :endMillis
        """
    )
    suspend fun getTotalPaidPayrollInPeriodOnce(startMillis: Long, endMillis: Long): Long

    @Query(
        """
        SELECT
            pp.employeeId AS employeeId,
            e.name AS employeeName,
            COUNT(*) AS payoutCount,
            COALESCE(SUM(pp.finalAmount), 0) AS totalPaid
        FROM payroll_payouts pp
        INNER JOIN employees e ON e.id = pp.employeeId
        WHERE pp.status = 'PAID' AND pp.paidAtMillis >= :startMillis AND pp.paidAtMillis < :endMillis
        GROUP BY pp.employeeId, e.name
        ORDER BY e.name ASC
        """
    )
    suspend fun getPaidPayrollByEmployeeInPeriodOnce(startMillis: Long, endMillis: Long): List<PayrollEmployeeSummaryRow>

    @Query("SELECT * FROM payroll_payouts WHERE businessDate = :businessDate ORDER BY paidAtMillis ASC, id ASC")
    suspend fun getPayoutsForBusinessDay(businessDate: String): List<PayrollPayoutEntity>

    @Query(
        """
        SELECT pa.* FROM payroll_adjustments pa
        INNER JOIN payroll_payouts pp ON pp.id = pa.payoutId
        WHERE pp.businessDate = :businessDate
        ORDER BY pa.id ASC
        """
    )
    suspend fun getAdjustmentsForBusinessDay(businessDate: String): List<PayrollAdjustmentEntity>

    @Query("SELECT * FROM payroll_payouts ORDER BY id ASC")
    suspend fun allPayoutsOnce(): List<PayrollPayoutEntity>

    @Query("SELECT * FROM payroll_adjustments ORDER BY id ASC")
    suspend fun allAdjustmentsOnce(): List<PayrollAdjustmentEntity>

    @Insert
    suspend fun insertPayoutInternal(payout: PayrollPayoutEntity): Long

    @Update
    suspend fun updatePayoutInternal(payout: PayrollPayoutEntity)

    @Insert
    suspend fun insertAdjustmentsInternal(items: List<PayrollAdjustmentEntity>)

    @Insert
    suspend fun insertKasEntry(entry: KasEntryEntity): Long

    @Query("SELECT * FROM kas_entries WHERE payrollPayoutId = :payoutId AND deleted = 0 ORDER BY id ASC")
    suspend fun getActiveKasEntriesForPayout(payoutId: Long): List<KasEntryEntity>

    @Query("INSERT OR IGNORE INTO sync_state (businessDate, dirty, lastAckedAt) VALUES (:businessDate, 1, NULL)")
    suspend fun insertSyncStateIfAbsent(businessDate: String)

    @Query("UPDATE sync_state SET dirty = 1 WHERE businessDate = :businessDate")
    suspend fun markSyncStateDirtyInternal(businessDate: String)

    @Transaction
    suspend fun payEmployeeAtomic(
        payout: PayrollPayoutEntity,
        adjustments: List<PayrollAdjustmentDraft>,
        employeeName: String,
        recordKasEntry: Boolean
    ): Long {
        require(payout.finalAmount > 0L) { "Gaji Rp0, tidak ada yang dibayar" }
        val payoutId = insertPayoutInternal(payout)
        val adjEntities = adjustments
            .filter { it.label.isNotBlank() && it.amount != 0L }
            .map {
                PayrollAdjustmentEntity(
                    payoutId = payoutId,
                    label = it.label.trim(),
                    amount = it.amount
                )
            }
        if (adjEntities.isNotEmpty()) {
            insertAdjustmentsInternal(adjEntities)
        }
        if (recordKasEntry && !payout.paidFrom.isNullOrBlank()) {
            val kasNote = buildString {
                append("Gaji $employeeName (${payout.periodStart}")
                if (payout.periodEnd != payout.periodStart) append(" s/d ${payout.periodEnd}")
                append(")")
            }
            val kasId = insertKasEntry(
                KasEntryEntity(
                    account = payout.paidFrom,
                    amount = -payout.finalAmount,
                    type = KasEntryType.GAJI,
                    note = kasNote,
                    payrollPayoutId = payoutId,
                    createdAtMillis = payout.paidAtMillis,
                    businessDate = payout.businessDate
                )
            )
            updatePayoutInternal(payout.copy(id = payoutId, kasEntryId = kasId))
        }
        insertSyncStateIfAbsent(payout.businessDate)
        markSyncStateDirtyInternal(payout.businessDate)
        return payoutId
    }

    @Transaction
    suspend fun voidPayoutAtomic(
        payoutId: Long,
        employeeName: String,
        nowMillis: Long,
        voidBusinessDate: String
    ): Boolean {
        val existing = getPayoutWithAdjustmentsById(payoutId)?.payout ?: return false
        if (existing.status == PayrollStatus.VOID) return false

        updatePayoutInternal(
            existing.copy(
                status = PayrollStatus.VOID,
                voidedAtMillis = nowMillis
            )
        )

        val kasRows = getActiveKasEntriesForPayout(payoutId)
        val netByAccount = kasRows.groupBy { it.account }.mapValues { (_, list) -> list.sumOf { it.amount } }
        netByAccount.forEach { (account, netAmount) ->
            if (netAmount != 0L) {
                insertKasEntry(
                    KasEntryEntity(
                        account = account,
                        amount = -netAmount,
                        type = KasEntryType.GAJI,
                        note = "Batal gaji $employeeName (${existing.periodStart}${if (existing.periodEnd != existing.periodStart) " s/d ${existing.periodEnd}" else ""})",
                        payrollPayoutId = payoutId,
                        createdAtMillis = nowMillis,
                        businessDate = voidBusinessDate
                    )
                )
            }
        }

        insertSyncStateIfAbsent(existing.businessDate)
        markSyncStateDirtyInternal(existing.businessDate)
        insertSyncStateIfAbsent(voidBusinessDate)
        markSyncStateDirtyInternal(voidBusinessDate)
        return true
    }

    @Transaction
    suspend fun updatePayoutNote(payoutId: Long, note: String?): Boolean {
        val existing = getPayoutWithAdjustmentsById(payoutId)?.payout ?: return false
        updatePayoutInternal(existing.copy(note = note?.trim()?.takeIf { it.isNotEmpty() }))
        insertSyncStateIfAbsent(existing.businessDate)
        markSyncStateDirtyInternal(existing.businessDate)
        return true
    }

    @Query("SELECT COUNT(*) FROM payroll_payouts")
    suspend fun countAllPayouts(): Int
}
