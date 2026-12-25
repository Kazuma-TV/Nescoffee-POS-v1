package com.example.data.qris

import com.example.data.local.entity.KasAccount
import com.example.data.local.entity.OrderEntity
import com.example.data.local.entity.OrderPaymentEntity
import com.example.data.local.entity.QrisNotificationEntity
import com.example.data.local.entity.QrisNotificationStatus

data class QrisDayReconciliationSummary(
    val businessDayKey: String,
    val announcedTotalAmount: Long,
    val announcedCount: Int,
    val nonSaleExcludedCount: Int,
    val posQrisTotalAmount: Long,
    val posQrisOrderCount: Int,
    val unmatchedAnnouncedCount: Int,
    val lateLinkedCount: Int
) {
    val differenceAmount: Long get() = announcedTotalAmount - posQrisTotalAmount
}

object QrisReconciliationCalculator {
    const val LATE_LINK_WINDOW_MILLIS = 10L * 60L * 1000L // 10 minutes
    const val LATE_LINK_FUTURE_GRACE_MILLIS = 60_000L // tolerate small clock skew

    fun computeDaySummary(
        businessDayKey: String,
        dayNotifications: List<QrisNotificationEntity>,
        dayOrders: List<OrderEntity>,
        dayOrderPayments: List<OrderPaymentEntity>
    ): QrisDayReconciliationSummary {
        val realAnnounced = dayNotifications.filter {
            !it.isSimulation && it.status == QrisNotificationStatus.DIUMUMKAN
        }
        val validSaleNotifications = realAnnounced.filter { !it.nonSale }
        val announcedTotal = validSaleNotifications.sumOf { it.parsedAmount ?: 0L }
        val nonSaleCount = realAnnounced.count { it.nonSale }
        val unmatchedCount = validSaleNotifications.count { it.matchedOrderId == null }
        val lateLinkedCount = validSaleNotifications.count { it.matchedOrderId != null && it.lateLinked }

        val nonVoidedOrderIds = dayOrders.asSequence()
            .filter { !it.isVoided }
            .map { it.id }
            .toHashSet()

        val qrisNetByOrder = linkedMapOf<Long, Long>()
        for (p in dayOrderPayments) {
            if (p.orderId in nonVoidedOrderIds && p.method == KasAccount.QRIS) {
                qrisNetByOrder[p.orderId] = (qrisNetByOrder[p.orderId] ?: 0L) + p.amount
            }
        }
        val posQrisTotal = qrisNetByOrder.values.sum()
        val posQrisCount = qrisNetByOrder.values.count { it > 0L }

        return QrisDayReconciliationSummary(
            businessDayKey = businessDayKey,
            announcedTotalAmount = announcedTotal,
            announcedCount = validSaleNotifications.size,
            nonSaleExcludedCount = nonSaleCount,
            posQrisTotalAmount = posQrisTotal,
            posQrisOrderCount = posQrisCount,
            unmatchedAnnouncedCount = unmatchedCount,
            lateLinkedCount = lateLinkedCount
        )
    }

    fun pickLateLinkCandidate(
        candidates: List<QrisNotificationEntity>,
        amount: Long,
        orderPaidAtMillis: Long
    ): QrisNotificationEntity? {
        val minTime = orderPaidAtMillis - LATE_LINK_WINDOW_MILLIS
        val maxTime = orderPaidAtMillis + LATE_LINK_FUTURE_GRACE_MILLIS
        return candidates
            .asSequence()
            .filter {
                !it.isSimulation &&
                    !it.nonSale &&
                    it.status == QrisNotificationStatus.DIUMUMKAN &&
                    it.matchedOrderId == null &&
                    it.parsedAmount == amount &&
                    it.receivedAt in minTime..maxTime
            }
            .sortedWith(compareByDescending<QrisNotificationEntity> { it.receivedAt }.thenByDescending { it.id })
            .firstOrNull()
    }
}
