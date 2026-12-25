package com.example.data.report

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.util.formatDateShort
import com.example.util.formatMilliUnits
import com.example.util.formatRupiah
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Generates an A4 portrait PDF financial report using android.graphics.pdf.PdfDocument.
 * Ink-on-white flat styling with thin rules, tabular numerals, automatic page breaks,
 * and a single flat bar chart for daily omzet.
 */
object MonthlyPdfGenerator {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 36f
    private const val CONTENT_WIDTH = PAGE_WIDTH - MARGIN * 2f
    private const val FOOTER_SPACE = 32f
    private const val BOTTOM_LIMIT = PAGE_HEIGHT - MARGIN - FOOTER_SPACE

    private val INK = Color.rgb(34, 24, 20)
    private val MUTED = Color.rgb(104, 92, 86)
    private val RULE = Color.rgb(190, 182, 176)
    private val ACCENT = Color.rgb(196, 85, 45)
    private val BG_SOFT = Color.rgb(245, 242, 238)

    fun generateToFile(data: MonthlyReportData, outputFile: File): File {
        val doc = PdfDocument()
        val writer = PdfWriter(doc, data)
        try {
            writer.writeHeader()
            if (data.isEmptyPeriod) {
                writer.writeSectionTitle("Ringkasan")
                writer.writeBodyText("Tidak ada penjualan pada periode ini.")
            } else {
                writer.writeSummarySection()
                writer.writePaymentMethodSection()
                writer.writeMenuSection()
                writer.writeDailySection()
            }
            if (data.expenses.isNotEmpty()) writer.writeExpenseSection()
            if (data.promoEnabled && data.promoRows.isNotEmpty()) writer.writePromoSection()
            if (data.payrollEnabled && (data.totalPayrollPaid > 0L || data.payrollByEmployee.isNotEmpty())) {
                writer.writePayrollSection()
            }
            data.kasFlow?.let { writer.writeKasSection(it) }
            if (data.stockEnabled && data.stockRows.isNotEmpty()) writer.writeStockSection()
            writer.writeQualitySection()
            writer.finishCurrentPage()

            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile).use { fos -> doc.writeTo(fos) }
            return outputFile
        } finally {
            doc.close()
        }
    }

    private class PdfWriter(
        private val doc: PdfDocument,
        private val data: MonthlyReportData
    ) {
        private var pageNumber = 0
        private var currentPage: PdfDocument.Page? = null
        private var canvas: Canvas? = null
        private var y = MARGIN

        private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK
            textSize = 9.5f
            fontFeatureSettings = "tnum"
        }
        private val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            fontFeatureSettings = "tnum"
        }
        private val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MUTED
            textSize = 8.5f
            fontFeatureSettings = "tnum"
        }
        private val rulePaint = Paint().apply {
            color = RULE
            strokeWidth = 0.8f
        }
        private val darkRulePaint = Paint().apply {
            color = INK
            strokeWidth = 1.2f
        }
        private val barPaint = Paint().apply {
            color = ACCENT
            style = Paint.Style.FILL
        }
        private val softFillPaint = Paint().apply {
            color = BG_SOFT
            style = Paint.Style.FILL
        }

        init {
            startNewPage()
        }

        private fun startNewPage() {
            finishCurrentPage()
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = doc.startPage(info)
            currentPage = page
            canvas = page.canvas
            canvas?.drawColor(Color.WHITE)
            y = MARGIN
            if (pageNumber > 1) {
                canvas?.drawText("Laporan Bulanan · ${data.boothName} · ${data.periodLabel}", MARGIN, y + 10f, mutedPaint)
                y += 16f
                canvas?.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, rulePaint)
                y += 12f
            }
        }

        fun finishCurrentPage() {
            val page = currentPage ?: return
            val c = canvas ?: return
            val footerY = PAGE_HEIGHT - MARGIN
            c.drawLine(MARGIN, footerY - 14f, PAGE_WIDTH - MARGIN, footerY - 14f, rulePaint)
            val leftText = "Dibuat ${formatDateShort(data.generatedAtMillis)}"
            c.drawText(leftText, MARGIN, footerY, mutedPaint)
            val rightText = "Halaman $pageNumber"
            val w = mutedPaint.measureText(rightText)
            c.drawText(rightText, PAGE_WIDTH - MARGIN - w, footerY, mutedPaint)
            doc.finishPage(page)
            currentPage = null
            canvas = null
        }

        private fun ensureSpace(heightNeeded: Float) {
            if (y + heightNeeded > BOTTOM_LIMIT) {
                startNewPage()
            }
        }

        fun writeHeader() {
            val c = canvas ?: return
            c.drawText("LAPORAN KEUANGAN BULANAN", MARGIN, y + 18f, titlePaint)
            y += 26f
            c.drawText("${data.boothName} · ${data.periodLabel}", MARGIN, y + 10f, bodyBoldPaint)
            y += 16f
            if (data.quality.isCurrentMonth) {
                c.drawText("Bulan berjalan, belum final", MARGIN, y + 8f, Paint(bodyBoldPaint).apply { color = ACCENT; textSize = 9f })
                y += 14f
            }
            c.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, darkRulePaint)
            y += 14f
        }

        fun writeSectionTitle(title: String) {
            ensureSpace(28f)
            y += 6f
            val c = canvas ?: return
            c.drawText(title, MARGIN, y + 10f, sectionPaint)
            y += 14f
            c.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, rulePaint)
            y += 10f
        }

        fun writeBodyText(text: String, paint: Paint = bodyPaint) {
            ensureSpace(16f)
            canvas?.drawText(text, MARGIN, y + 9f, paint)
            y += 14f
        }

        private fun writeKeyValue(label: String, value: String, bold: Boolean = false) {
            ensureSpace(16f)
            val c = canvas ?: return
            val p = if (bold) bodyBoldPaint else bodyPaint
            c.drawText(label, MARGIN, y + 9f, p)
            val vw = p.measureText(value)
            c.drawText(value, PAGE_WIDTH - MARGIN - vw, y + 9f, p)
            y += 14f
        }

        private fun writeColumns(
            cols: List<Pair<String, Float>>, // (text, rightAlignWeightOrLeft) positive weight = left aligned width fraction
            rightAlignFlags: List<Boolean>,
            bold: Boolean = false,
            shaded: Boolean = false
        ) {
            ensureSpace(16f)
            val c = canvas ?: return
            if (shaded) {
                c.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 15f, softFillPaint)
            }
            val p = if (bold) bodyBoldPaint else bodyPaint
            var x = MARGIN + 2f
            cols.forEachIndexed { idx, (text, frac) ->
                val colW = CONTENT_WIDTH * frac - 4f
                val clipped = clipText(text, p, colW)
                if (rightAlignFlags.getOrElse(idx) { false }) {
                    val tw = p.measureText(clipped)
                    c.drawText(clipped, x + colW - tw, y + 10.5f, p)
                } else {
                    c.drawText(clipped, x, y + 10.5f, p)
                }
                x += CONTENT_WIDTH * frac
            }
            y += 15f
        }

        private fun clipText(text: String, paint: Paint, maxWidth: Float): String {
            if (paint.measureText(text) <= maxWidth) return text
            val ell = "…"
            var end = text.length
            while (end > 1 && paint.measureText(text.substring(0, end) + ell) > maxWidth) end--
            return text.substring(0, end) + ell
        }

        fun writeSummarySection() {
            writeSectionTitle("1. Ringkasan")
            writeKeyValue("Jumlah transaksi", "${data.transactionCount}")
            writeKeyValue("Total cup terjual", "${data.totalCups} cup")
            writeKeyValue("Hari buka", "${data.openDaysCount} hari")
            if (data.promoEnabled && data.promoDiscount > 0L) {
                writeKeyValue("Penjualan kotor", formatRupiah(data.grossSales))
                writeKeyValue("Diskon promo", "-${formatRupiah(data.promoDiscount)}")
            }
            writeKeyValue("Omzet bersih", formatRupiah(data.totalOmzet), bold = true)
            if (data.hppEnabled) {
                writeKeyValue("HPP tercatat", formatRupiah(data.totalHpp))
                writeKeyValue("Laba kotor (omzet ber-HPP − HPP)", formatRupiah(data.coveredOmzet - data.totalHpp))
            }
            writeKeyValue("Pengeluaran operasional", formatRupiah(data.totalExpense))
            writeKeyValue("Laba bersih (sebelum gaji)", formatRupiah(data.netProfitBeforeSalary), bold = true)
            if (data.payrollEnabled && data.totalPayrollPaid > 0L) {
                writeKeyValue("Gaji dibayar", formatRupiah(data.totalPayrollPaid))
                writeKeyValue("Laba setelah gaji", formatRupiah(data.netProfitBeforeSalary - data.totalPayrollPaid), bold = true)
            }
        }

        fun writePaymentMethodSection() {
            writeSectionTitle("2. Penjualan per Metode")
            val total = (data.tunaiTotal + data.qrisTotal).coerceAtLeast(1L)
            val tunaiPct = (data.tunaiTotal * 100.0) / total
            val qrisPct = (data.qrisTotal * 100.0) / total
            writeKeyValue("Tunai", "${formatRupiah(data.tunaiTotal)} (${String.format(Locale.US, "%.1f%%", tunaiPct)})")
            writeKeyValue("QRIS", "${formatRupiah(data.qrisTotal)} (${String.format(Locale.US, "%.1f%%", qrisPct)})")
        }

        fun writeMenuSection() {
            writeSectionTitle("3. Menu (Top 10)")
            val cols = if (data.hppEnabled) {
                listOf(0.40f, 0.12f, 0.20f, 0.16f, 0.12f)
            } else {
                listOf(0.56f, 0.18f, 0.26f)
            }
            val align = if (data.hppEnabled) listOf(false, true, true, true, true) else listOf(false, true, true)
            val header = if (data.hppEnabled) {
                listOf("Menu" to cols[0], "Cup" to cols[1], "Omzet" to cols[2], "HPP" to cols[3], "Margin" to cols[4])
            } else {
                listOf("Menu" to cols[0], "Cup" to cols[1], "Omzet" to cols[2])
            }
            writeColumns(header, align, bold = true, shaded = true)
            for (row in data.menuRows) {
                val values = if (data.hppEnabled) {
                    listOf(
                        row.name to cols[0],
                        "${row.cupsSold}" to cols[1],
                        formatRupiah(row.omzet) to cols[2],
                        (row.hpp?.let(::formatRupiah) ?: "-") to cols[3],
                        (row.marginPct?.let { String.format(Locale.US, "%.0f%%", it) } ?: "-") to cols[4]
                    )
                } else {
                    listOf(
                        row.name to cols[0],
                        "${row.cupsSold}" to cols[1],
                        formatRupiah(row.omzet) to cols[2]
                    )
                }
                writeColumns(values, align)
            }
        }

        fun writeDailySection() {
            writeSectionTitle("4. Penjualan per Hari")
            if (data.dailyRows.isNotEmpty()) {
                // ONE flat bar chart for daily omzet
                val chartHeight = 90f
                ensureSpace(chartHeight + 28f)
                val c = canvas ?: return
                val maxOmzet = data.dailyRows.maxOfOrNull { it.omzet }?.coerceAtLeast(1L) ?: 1L
                val chartTop = y + 4f
                val chartBottom = chartTop + chartHeight
                val count = data.dailyRows.size
                val slotW = CONTENT_WIDTH / count.coerceAtLeast(1)
                val barW = (slotW * 0.65f).coerceIn(2f, 18f)
                c.drawLine(MARGIN, chartBottom, PAGE_WIDTH - MARGIN, chartBottom, rulePaint)
                data.dailyRows.forEachIndexed { idx, row ->
                    val h = (row.omzet.toFloat() / maxOmzet.toFloat()) * (chartHeight - 10f)
                    val cx = MARGIN + idx * slotW + slotW / 2f
                    c.drawRect(cx - barW / 2f, chartBottom - h, cx + barW / 2f, chartBottom, barPaint)
                    if (count <= 16 || idx % 2 == 0) {
                        val lw = mutedPaint.measureText(row.dayLabel)
                        c.drawText(row.dayLabel, cx - lw / 2f, chartBottom + 10f, mutedPaint)
                    }
                }
                y = chartBottom + 20f
            }

            val cols = listOf(0.30f, 0.16f, 0.27f, 0.27f)
            val align = listOf(false, true, true, true)
            writeColumns(
                listOf("Tanggal" to cols[0], "Cup" to cols[1], "Omzet" to cols[2], "Laba Kotor" to cols[3]),
                align,
                bold = true,
                shaded = true
            )
            for (row in data.dailyRows) {
                writeColumns(
                    listOf(
                        row.dayKey to cols[0],
                        "${row.cups}" to cols[1],
                        formatRupiah(row.omzet) to cols[2],
                        formatRupiah(if (data.hppEnabled) row.profit else row.omzet) to cols[3]
                    ),
                    align
                )
            }
        }

        fun writeExpenseSection() {
            writeSectionTitle("5. Pengeluaran")
            val cols = listOf(0.24f, 0.50f, 0.26f)
            val align = listOf(false, false, true)
            writeColumns(
                listOf("Tanggal" to cols[0], "Keterangan" to cols[1], "Jumlah" to cols[2]),
                align,
                bold = true,
                shaded = true
            )
            for (e in data.expenses) {
                writeColumns(
                    listOf(
                        e.businessDayKey to cols[0],
                        e.note.ifBlank { "Pengeluaran" } to cols[1],
                        formatRupiah(e.amount) to cols[2]
                    ),
                    align
                )
            }
            writeKeyValue("Subtotal pengeluaran", formatRupiah(data.totalExpense), bold = true)
        }

        fun writePromoSection() {
            writeSectionTitle("6. Promo")
            val cols = listOf(0.42f, 0.16f, 0.16f, 0.26f)
            val align = listOf(false, true, true, true)
            writeColumns(
                listOf("Promo" to cols[0], "Dipakai" to cols[1], "Gratis" to cols[2], "Diskon" to cols[3]),
                align,
                bold = true,
                shaded = true
            )
            for (p in data.promoRows) {
                writeColumns(
                    listOf(
                        p.promoName to cols[0],
                        "${p.applications}x" to cols[1],
                        "${p.freeUnits} cup" to cols[2],
                        formatRupiah(p.discountAmount) to cols[3]
                    ),
                    align
                )
            }
            if (data.hppEnabled && data.promoFreeCupsHpp > 0L) {
                writeKeyValue("HPP cup gratis tercatat", formatRupiah(data.promoFreeCupsHpp))
            }
        }

        fun writePayrollSection() {
            writeSectionTitle("7. Gaji Karyawan")
            writeKeyValue("Total gaji dibayar", formatRupiah(data.totalPayrollPaid), bold = true)
            if (data.includeEmployeeDetails && data.payrollByEmployee.isNotEmpty()) {
                val cols = listOf(0.54f, 0.18f, 0.28f)
                val align = listOf(false, true, true)
                writeColumns(
                    listOf("Karyawan" to cols[0], "Bayar" to cols[1], "Total" to cols[2]),
                    align,
                    bold = true,
                    shaded = true
                )
                for (emp in data.payrollByEmployee) {
                    writeColumns(
                        listOf(
                            emp.employeeName to cols[0],
                            "${emp.payoutCount}x" to cols[1],
                            formatRupiah(emp.totalPaid) to cols[2]
                        ),
                        align
                    )
                }
            }
        }

        fun writeKasSection(kas: MonthlyKasFlowSummary) {
            writeSectionTitle("8. Arus Kas")
            writeKeyValue("Saldo awal periode", formatRupiah(kas.openingBalance))
            writeKeyValue("Penjualan masuk (bersih refund/void)", formatRupiah(kas.salesIn))
            writeKeyValue("Pengeluaran & biaya", formatRupiah(kas.expensesOut))
            writeKeyValue("Belanja bahan", formatRupiah(kas.stockPurchaseOut))
            if (data.payrollEnabled || kas.payrollOut != 0L) {
                writeKeyValue("Pembayaran gaji", formatRupiah(kas.payrollOut))
            }
            writeKeyValue("Tambah kas manual", formatRupiah(kas.manualAddIn))
            writeKeyValue("Ambil kas manual", formatRupiah(kas.manualTakeOut))
            writeKeyValue("Transfer antar akun (bersih)", formatRupiah(kas.netTransfer))
            writeKeyValue("Koreksi / saldo awal manual", formatRupiah(kas.correctionsNet))
            writeKeyValue("Saldo akhir periode", formatRupiah(kas.closingBalance), bold = true)
        }

        fun writeStockSection() {
            writeSectionTitle("9. Ringkasan Stok")
            val cols = listOf(0.34f, 0.20f, 0.26f, 0.20f)
            val align = listOf(false, true, true, true)
            writeColumns(
                listOf("Bahan" to cols[0], "Terpakai" to cols[1], "Dibeli" to cols[2], "Buang/Kor." to cols[3]),
                align,
                bold = true,
                shaded = true
            )
            for (s in data.stockRows) {
                val bought = if (s.boughtQtyMilli != 0L) {
                    "${formatMilliUnits(s.boughtQtyMilli)} ${s.unitLabel} (${formatRupiah(s.boughtTotalPrice)})"
                } else "-"
                writeColumns(
                    listOf(
                        s.ingredientName to cols[0],
                        "${formatMilliUnits(s.netUsedMilli)} ${s.unitLabel}" to cols[1],
                        bought to cols[2],
                        "${formatMilliUnits(s.wasteOrCorrectionMilli)} ${s.unitLabel}" to cols[3]
                    ),
                    align
                )
            }
        }

        fun writeQualitySection() {
            val q = data.quality
            writeSectionTitle("10. Catatan Kualitas Data")
            writeKeyValue("Pesanan dibatalkan (void)", "${q.voidedCount}")
            writeKeyValue("Pesanan diedit", "${q.editedCount}")
            if (data.hppEnabled) {
                writeKeyValue("Cup tanpa HPP tercatat", "${q.cupsWithoutHpp} cup")
                val covText = q.omzetCoveragePct?.let { String.format(Locale.US, "%.1f%%", it) } ?: "-"
                writeKeyValue("Cakupan omzet ber-HPP", covText)
            }
            writeKeyValue("Hari buka tanpa Tutup kasir", "${q.daysWithoutDailyClose} dari ${q.openDaysCount} hari")
            if (q.isCurrentMonth) {
                writeBodyText("Catatan: Laporan ini mencakup bulan berjalan sehingga angka belum final.", mutedPaint)
            }
        }
    }
}
