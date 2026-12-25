package com.example.data.promo

import com.example.data.local.entity.PromoEntity
import com.example.util.BusinessCalendar
import java.util.Calendar
import java.util.TimeZone

data class PromoCartLineInput(
    val lineKey: String,
    val menuItemId: Long,
    val itemName: String,
    val unitPriceWithVariants: Long,
    val quantity: Int
)

data class PromoLineResult(
    val lineKey: String,
    val grossAmount: Long,
    val discountAmount: Long,
    val netAmount: Long,
    val freeUnits: Int,
    val promoId: Long?,
    val promoNameSnapshot: String?
)

data class AppliedPromoResult(
    val promo: PromoEntity,
    val applications: Int,
    val freeUnits: Int,
    val discountAmount: Long
)

data class PromoHint(
    val promoId: Long,
    val promoName: String,
    val message: String,
    val missingQty: Int,
    val rewardQty: Int,
    val quickAddMenuItemIds: List<Long>
)

data class PromoEvaluationResult(
    val grossTotal: Long,
    val totalDiscount: Long,
    val netTotal: Long,
    val totalFreeUnits: Int,
    val lineResults: Map<String, PromoLineResult>,
    val appliedPromos: List<AppliedPromoResult>,
    val hints: List<PromoHint>
) {
    companion object {
        fun empty(lines: List<PromoCartLineInput>): PromoEvaluationResult {
            val map = lines.associate { l ->
                val gross = l.unitPriceWithVariants * l.quantity
                l.lineKey to PromoLineResult(
                    lineKey = l.lineKey,
                    grossAmount = gross,
                    discountAmount = 0L,
                    netAmount = gross,
                    freeUnits = 0,
                    promoId = null,
                    promoNameSnapshot = null
                )
            }
            val gross = map.values.sumOf { it.grossAmount }
            return PromoEvaluationResult(
                grossTotal = gross,
                totalDiscount = 0L,
                netTotal = gross,
                totalFreeUnits = 0,
                lineResults = map,
                appliedPromos = emptyList(),
                hints = emptyList()
            )
        }
    }
}

/**
 * Pure-Kotlin deterministic engine for "Beli X Gratis Y" promos.
 * Supports:
 * - Same group or separate buy/free groups (and overlapping groups)
 * - Always discounts the cheapest eligible free unit(s) so seller revenue is protected
 * - Priority ordering (higher priority first, then lower id)
 * - Optional maxFreePerOrder cap
 * - Schedule filtering (date range, days of week 1..7, startHour..endHour incl. overnight wrap)
 * - Per-cart excluded promo IDs ("Lepas promo")
 * - Next-reward hint strip with up to 6 quick-add menu item IDs
 */
object PromoEngine {

    private data class UnitSlot(
        val index: Int,
        val lineKey: String,
        val menuItemId: Long,
        val unitPrice: Long
    )

    fun isPromoActiveAt(
        promo: PromoEntity,
        nowMillis: Long,
        cutoffHour: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        if (!promo.active) return false
        if (promo.buyQty <= 0 || promo.freeQty <= 0) return false

        val businessDay = BusinessCalendar.businessDayKey(nowMillis, cutoffHour)
        promo.startDate?.takeIf { it.isNotBlank() }?.let { start ->
            if (businessDay < start) return false
        }
        promo.endDate?.takeIf { it.isNotBlank() }?.let { end ->
            if (businessDay > end) return false
        }

        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        promo.daysOfWeek?.takeIf { it.isNotBlank() }?.let { csv ->
            val allowed = parseDaysOfWeek(csv)
            if (allowed.isNotEmpty()) {
                val isoDay = calendarDayToIso(cal.get(Calendar.DAY_OF_WEEK))
                if (isoDay !in allowed) return false
            }
        }

        val sh = promo.startHour
        val eh = promo.endHour
        if (sh != null && eh != null) {
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            val inWindow = if (sh <= eh) {
                hour in sh..eh
            } else {
                // Overnight window (e.g. 22..4)
                hour >= sh || hour <= eh
            }
            if (!inWindow) return false
        }
        return true
    }

    fun parseDaysOfWeek(csv: String): Set<Int> {
        return csv.split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
            .toSet()
    }

    private fun calendarDayToIso(calDay: Int): Int = when (calDay) {
        Calendar.MONDAY -> 1
        Calendar.TUESDAY -> 2
        Calendar.WEDNESDAY -> 3
        Calendar.THURSDAY -> 4
        Calendar.FRIDAY -> 5
        Calendar.SATURDAY -> 6
        Calendar.SUNDAY -> 7
        else -> 1
    }

    fun evaluate(
        lines: List<PromoCartLineInput>,
        promos: List<PromoEntity>,
        groupItems: Map<Long, Set<Long>>,
        nowMillis: Long,
        cutoffHour: Int,
        disabledPromoIds: Set<Long> = emptySet(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): PromoEvaluationResult {
        if (lines.isEmpty()) {
            return PromoEvaluationResult(0L, 0L, 0L, 0, emptyMap(), emptyList(), emptyList())
        }

        val activePromos = promos
            .filter { it.id !in disabledPromoIds && isPromoActiveAt(it, nowMillis, cutoffHour, timeZone) }
            .sortedWith(compareByDescending<PromoEntity> { it.priority }.thenBy { it.id })

        if (activePromos.isEmpty()) {
            return PromoEvaluationResult.empty(lines)
        }

        val slots = mutableListOf<UnitSlot>()
        lines.forEach { line ->
            repeat(line.quantity.coerceAtLeast(0)) {
                slots.add(
                    UnitSlot(
                        index = slots.size,
                        lineKey = line.lineKey,
                        menuItemId = line.menuItemId,
                        unitPrice = line.unitPriceWithVariants.coerceAtLeast(0L)
                    )
                )
            }
        }

        val used = BooleanArray(slots.size)
        val lineDiscount = mutableMapOf<String, Long>()
        val lineFree = mutableMapOf<String, Int>()
        val linePromoId = mutableMapOf<String, Long>()
        val linePromoName = mutableMapOf<String, String>()
        val applied = mutableListOf<AppliedPromoResult>()
        val hints = mutableListOf<PromoHint>()

        activePromos.forEach { promo ->
            val buySet = groupItems[promo.buyGroupId].orEmpty()
            val freeSet = groupItems[promo.freeGroupId].orEmpty()
            if (buySet.isEmpty() || freeSet.isEmpty()) return@forEach

            var promoApps = 0
            var promoFreeUnits = 0
            var promoDiscount = 0L
            val maxFree = promo.maxFreePerOrder?.takeIf { it > 0 }

            while (true) {
                if (maxFree != null && promoFreeUnits + promo.freeQty > maxFree) break

                val availBuy = slots.filter { !used[it.index] && it.menuItemId in buySet }
                val availFree = slots.filter { !used[it.index] && it.menuItemId in freeSet }

                if (availBuy.size < promo.buyQty || availFree.size < promo.freeQty) break

                // Prefer giving the cheapest eligible unit(s) for free and consuming
                // highest-priced eligible units as the paid "buy" requirement.
                val chosenFree = mutableListOf<UnitSlot>()
                val chosenBuy = mutableListOf<UnitSlot>()
                val tempUsed = mutableSetOf<Int>()

                // Pick buy units first from slots that are ONLY in buySet (to leave free-only or cheaper units available)
                val buyCandidates = availBuy.sortedWith(
                    compareBy<UnitSlot> { if (it.menuItemId in freeSet) 1 else 0 }
                        .thenByDescending { it.unitPrice }
                        .thenBy { it.index }
                )
                for (slot in buyCandidates) {
                    if (chosenBuy.size >= promo.buyQty) break
                    chosenBuy.add(slot)
                    tempUsed.add(slot.index)
                }

                // Now pick cheapest remaining free units
                val remainingFree = availFree
                    .filter { it.index !in tempUsed }
                    .sortedWith(compareBy<UnitSlot> { it.unitPrice }.thenBy { it.index })

                if (remainingFree.size < promo.freeQty) {
                    // Retry picking free units first (cheapest) when overlap blocked above
                    chosenBuy.clear()
                    chosenFree.clear()
                    tempUsed.clear()
                    val freeCandidates = availFree.sortedWith(
                        compareBy<UnitSlot> { if (it.menuItemId in buySet) 1 else 0 }
                            .thenBy { it.unitPrice }
                            .thenBy { it.index }
                    )
                    for (slot in freeCandidates) {
                        if (chosenFree.size >= promo.freeQty) break
                        chosenFree.add(slot)
                        tempUsed.add(slot.index)
                    }
                    val remainingBuy = availBuy
                        .filter { it.index !in tempUsed }
                        .sortedWith(compareByDescending<UnitSlot> { it.unitPrice }.thenBy { it.index })
                    if (remainingBuy.size < promo.buyQty) break
                    chosenBuy.addAll(remainingBuy.take(promo.buyQty))
                } else {
                    chosenFree.addAll(remainingFree.take(promo.freeQty))
                }

                // Commit application
                chosenBuy.forEach { used[it.index] = true }
                chosenFree.forEach { slot ->
                    used[slot.index] = true
                    lineDiscount[slot.lineKey] = (lineDiscount[slot.lineKey] ?: 0L) + slot.unitPrice
                    lineFree[slot.lineKey] = (lineFree[slot.lineKey] ?: 0) + 1
                    if (!linePromoId.containsKey(slot.lineKey)) {
                        linePromoId[slot.lineKey] = promo.id
                        linePromoName[slot.lineKey] = promo.name
                    }
                    promoDiscount += slot.unitPrice
                    promoFreeUnits += 1
                }
                promoApps += 1
            }

            if (promoApps > 0) {
                applied.add(
                    AppliedPromoResult(
                        promo = promo,
                        applications = promoApps,
                        freeUnits = promoFreeUnits,
                        discountAmount = promoDiscount
                    )
                )
            }

            // Hint computation: if not capped out and user already has at least 1 matching buy unit
            val canTriggerMore = maxFree == null || (promoFreeUnits + promo.freeQty <= maxFree)
            if (canTriggerMore) {
                val leftBuy = slots.filter { !used[it.index] && it.menuItemId in buySet }
                val leftFree = slots.filter { !used[it.index] && it.menuItemId in freeSet }
                val hint = buildHintForPromo(promo, buySet, freeSet, leftBuy, leftFree)
                if (hint != null) hints.add(hint)
            }
        }

        val lineResults = lines.associate { line ->
            val gross = line.unitPriceWithVariants * line.quantity
            val disc = (lineDiscount[line.lineKey] ?: 0L).coerceAtMost(gross)
            val free = lineFree[line.lineKey] ?: 0
            line.lineKey to PromoLineResult(
                lineKey = line.lineKey,
                grossAmount = gross,
                discountAmount = disc,
                netAmount = gross - disc,
                freeUnits = free,
                promoId = linePromoId[line.lineKey],
                promoNameSnapshot = linePromoName[line.lineKey]
            )
        }

        val grossTotal = lineResults.values.sumOf { it.grossAmount }
        val totalDiscount = lineResults.values.sumOf { it.discountAmount }
        val totalFreeUnits = lineResults.values.sumOf { it.freeUnits }

        return PromoEvaluationResult(
            grossTotal = grossTotal,
            totalDiscount = totalDiscount,
            netTotal = (grossTotal - totalDiscount).coerceAtLeast(0L),
            totalFreeUnits = totalFreeUnits,
            lineResults = lineResults,
            appliedPromos = applied,
            hints = hints
        )
    }

    private fun buildHintForPromo(
        promo: PromoEntity,
        buySet: Set<Long>,
        freeSet: Set<Long>,
        leftBuy: List<UnitSlot>,
        leftFree: List<UnitSlot>
    ): PromoHint? {
        if (leftBuy.isEmpty()) return null
        val sameGroup = buySet == freeSet
        return if (sameGroup) {
            val bundleSize = promo.buyQty + promo.freeQty
            val missing = bundleSize - leftBuy.size
            if (missing in 1..promo.freeQty || (leftBuy.size >= 1 && missing in 1 until bundleSize)) {
                PromoHint(
                    promoId = promo.id,
                    promoName = promo.name,
                    message = "Tambah $missing lagi untuk dapat gratis ${promo.freeQty} (${promo.name})",
                    missingQty = missing,
                    rewardQty = promo.freeQty,
                    quickAddMenuItemIds = buySet.take(6)
                )
            } else null
        } else {
            val missingBuy = (promo.buyQty - leftBuy.size).coerceAtLeast(0)
            val missingFree = (promo.freeQty - leftFree.size).coerceAtLeast(0)
            when {
                missingBuy == 0 && missingFree > 0 -> PromoHint(
                    promoId = promo.id,
                    promoName = promo.name,
                    message = "Ambil $missingFree item gratis (${promo.name})",
                    missingQty = missingFree,
                    rewardQty = promo.freeQty,
                    quickAddMenuItemIds = freeSet.take(6)
                )
                missingBuy in 1 until promo.buyQty -> PromoHint(
                    promoId = promo.id,
                    promoName = promo.name,
                    message = "Tambah $missingBuy lagi untuk dapat gratis ${promo.freeQty} (${promo.name})",
                    missingQty = missingBuy,
                    rewardQty = promo.freeQty,
                    quickAddMenuItemIds = buySet.take(6)
                )
                else -> null
            }
        }
    }

    /** Validates a promo definition before saving. Returns null when valid or an Indonesian error message. */
    fun validatePromo(
        name: String,
        buyGroupId: Long?,
        buyQty: Int,
        freeGroupId: Long?,
        freeQty: Int,
        maxFreePerOrder: Int?,
        startDate: String?,
        endDate: String?,
        startHour: Int?,
        endHour: Int?,
        groupItemCounts: Map<Long, Int>
    ): String? {
        if (name.isBlank()) return "Nama promo wajib diisi."
        if (buyGroupId == null || buyGroupId <= 0L) return "Pilih kelompok beli."
        if (freeGroupId == null || freeGroupId <= 0L) return "Pilih kelompok gratis."
        if ((groupItemCounts[buyGroupId] ?: 0) == 0) return "Kelompok beli harus berisi minimal 1 menu."
        if ((groupItemCounts[freeGroupId] ?: 0) == 0) return "Kelompok gratis harus berisi minimal 1 menu."
        if (buyQty <= 0) return "Jumlah beli (X) harus minimal 1."
        if (freeQty <= 0) return "Jumlah gratis (Y) harus minimal 1."
        if (maxFreePerOrder != null && maxFreePerOrder < freeQty) {
            return "Maksimal gratis per pesanan harus >= jumlah gratis ($freeQty)."
        }
        if (!startDate.isNullOrBlank() && !endDate.isNullOrBlank() && startDate > endDate) {
            return "Tanggal mulai tidak boleh melewati tanggal selesai."
        }
        if ((startHour == null) != (endHour == null)) {
            return "Isi kedua jam mulai dan selesai, atau kosongkan keduanya."
        }
        if (startHour != null && startHour !in 0..23) return "Jam mulai harus antara 0–23."
        if (endHour != null && endHour !in 0..23) return "Jam selesai harus antara 0–23."
        return null
    }
}
