package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.data.local.entity.QrisNotificationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface QrisNotificationDao {

    @Query("SELECT * FROM qris_notification ORDER BY receivedAt DESC, id DESC LIMIT 200")
    fun observeRecent(): Flow<List<QrisNotificationEntity>>

    @Insert
    suspend fun insert(entity: QrisNotificationEntity): Long

    @Query(
        """
        SELECT * FROM qris_notification
        WHERE packageName = :packageName
          AND parsedAmount = :parsedAmount
          AND receivedAt >= :sinceMillis
          AND status = 'DIUMUMKAN'
          AND isSimulation = 0
        ORDER BY receivedAt DESC
        LIMIT 20
        """
    )
    suspend fun getRecentAnnouncedCandidates(
        packageName: String,
        parsedAmount: Long,
        sinceMillis: Long
    ): List<QrisNotificationEntity>

    @Query("UPDATE qris_notification SET matchedOrderId = :orderId WHERE id = :id AND matchedOrderId IS NULL")
    suspend fun markMatchedOrder(id: Long, orderId: Long): Int

    @Query(
        """
        SELECT * FROM qris_notification
        WHERE status = 'DIUMUMKAN'
          AND isSimulation = 0
          AND nonSale = 0
          AND matchedOrderId IS NULL
          AND parsedAmount = :amount
          AND receivedAt >= :minTimeMillis
          AND receivedAt <= :maxTimeMillis
        ORDER BY receivedAt DESC, id DESC
        LIMIT 10
        """
    )
    suspend fun findRecentUnmatchedAnnouncedForLateLink(
        amount: Long,
        minTimeMillis: Long,
        maxTimeMillis: Long
    ): List<QrisNotificationEntity>

    @Query("UPDATE qris_notification SET matchedOrderId = :orderId, lateLinked = 1 WHERE id = :id AND matchedOrderId IS NULL")
    suspend fun markLateLinkedOrder(id: Long, orderId: Long): Int

    @Query("UPDATE qris_notification SET nonSale = :nonSale, nonSaleNote = :note WHERE id = :id")
    suspend fun setNonSale(id: Long, nonSale: Boolean, note: String?): Int

    @Query("SELECT * FROM qris_notification WHERE receivedAt >= :startMillis AND receivedAt < :endMillis ORDER BY receivedAt DESC, id DESC")
    suspend fun getNotificationsInRange(startMillis: Long, endMillis: Long): List<QrisNotificationEntity>

    @Query("SELECT * FROM qris_notification WHERE receivedAt >= :startMillis AND receivedAt < :endMillis ORDER BY receivedAt DESC, id DESC")
    fun observeNotificationsInRange(startMillis: Long, endMillis: Long): Flow<List<QrisNotificationEntity>>

    @Query("DELETE FROM qris_notification WHERE receivedAt < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long): Int

    @Query("DELETE FROM qris_notification")
    suspend fun deleteAll(): Int
}
