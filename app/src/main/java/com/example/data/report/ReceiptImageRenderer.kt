package com.example.data.report

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.example.data.local.entity.OrderWithLines
import com.example.data.local.entity.PaymentMethod
import com.example.util.formatDateTimeShort
import com.example.util.formatOrderNumber
import com.example.util.formatRupiah
import java.io.File
import java.io.FileOutputStream

@Immutable
data class ReceiptLineItem(
    val quantity: Int,
    val name: String,
    val variantSummary: String,
    val grossLineTotal: Long,
    val discountAmount: Long,
    val netLineTotal: Long,
    val promoName: String?,
    val freeUnits: Int
)

@Immutable
data class ReceiptData(
    val boothName: String,
    val orderNumber: Int,
    val businessDayKey: String,
    val createdAtFormatted: String,
    val paymentMethod: String,
    val items: List<ReceiptLineItem>,
    val subtotalGross: Long,
    val totalDiscount: Long,
    val totalAmount: Long,
    val cashReceived: Long,
    val changeAmount: Long,
    val isVoided: Boolean,
    val voidReason: String?,
    val editCount: Int
)

/**
 * Pure JVM-testable receipt model builder + native Canvas PNG renderer (API 24+, no WebView).
 */
object ReceiptImageRenderer {

    private const val RECEIPTS_DIR = "receipts"
    private const val MAX_CACHE_AGE_MS = 24L * 60L * 60L * 1000L

    fun buildReceiptData(
        boothName: String,
        orderWithLines: OrderWithLines
    ): ReceiptData {
        val order = orderWithLines.order
        val items = orderWithLines.lines.map { lwv ->
            val gross = lwv.line.lineTotalSnapshot
            val discount = lwv.line.discountAmount.coerceAtLeast(0L)
            ReceiptLineItem(
                quantity = lwv.line.quantity,
                name = lwv.line.itemNameSnapshot,
                variantSummary = lwv.variants.joinToString(" • ") { it.optionNameSnapshot },
                grossLineTotal = gross,
                discountAmount = discount,
                netLineTotal = (gross - discount).coerceAtLeast(0L),
                promoName = lwv.line.promoNameSnapshot?.takeIf { it.isNotBlank() },
                freeUnits = lwv.line.freeUnits.coerceAtLeast(0)
            )
        }
        val subtotalGross = items.sumOf { it.grossLineTotal }
        val totalDiscount = items.sumOf { it.discountAmount }
        return ReceiptData(
            boothName = boothName.trim().ifEmpty { "Nescaffee" },
            orderNumber = order.orderNumber,
            businessDayKey = order.businessDayKey,
            createdAtFormatted = formatDateTimeShort(order.createdAtMillis),
            paymentMethod = order.paymentMethod,
            items = items,
            subtotalGross = subtotalGross,
            totalDiscount = totalDiscount,
            totalAmount = order.totalAmount,
            cashReceived = order.cashReceived,
            changeAmount = order.changeAmount,
            isVoided = order.isVoided,
            voidReason = order.voidReason?.takeIf { it.isNotBlank() },
            editCount = order.editCount
        )
    }

    fun renderBitmap(data: ReceiptData, widthPx: Int = 720): Bitmap {
        val pad = 44f
        val contentWidth = (widthPx - pad * 2f).toInt().coerceAtLeast(100)

        val inkDark = Color.parseColor("#1C1917")
        val inkMuted = Color.parseColor("#57534E")
        val inkSuccess = Color.parseColor("#15803D")
        val inkDanger = Color.parseColor("#B91C1C")
        val bgDanger = Color.parseColor("#FEE2E2")
        val bgBadge = Color.parseColor("#F5F5F4")
        val dividerColor = Color.parseColor("#D6D3D1")

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 42f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkMuted
            textSize = 24f
            textAlign = Paint.Align.CENTER
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 26f
            fontFeatureSettings = "tnum"
        }
        val bodyBoldPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            fontFeatureSettings = "tnum"
        }
        val smallMutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkMuted
            textSize = 22f
            fontFeatureSettings = "tnum"
        }
        val promoPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkSuccess
            textSize = 21f
            fontFeatureSettings = "tnum"
        }
        val totalLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val totalAmountPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (data.isVoided) inkDanger else inkDark
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            fontFeatureSettings = "tnum"
            textAlign = Paint.Align.RIGHT
        }
        val valueRightPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 25f
            fontFeatureSettings = "tnum"
            textAlign = Paint.Align.RIGHT
        }
        val dangerTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDanger
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = dividerColor
            strokeWidth = 2f
            pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
        }
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        fun buildStatic(text: CharSequence, paint: TextPaint, width: Int): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .build()

        // Measure dynamic height first
        var y = pad + 44f // Booth name
        y += 34f // Subtitle (order #)
        y += 30f // Date/time
        if (data.isVoided) y += 64f
        if (data.editCount > 0) y += 34f
        y += 28f // Divider
        y += 38f // Payment method row
        y += 26f // Divider

        val itemLayouts = data.items.map { item ->
            val priceWidth = bodyBoldPaint.measureText(formatRupiah(item.netLineTotal)) + 20f
            val nameWidth = (contentWidth - priceWidth).toInt().coerceAtLeast(120)
            val titleText = "${item.quantity}x ${item.name}" +
                if (item.freeUnits > 0) " (Gratis ${item.freeUnits})" else ""
            val titleLayout = buildStatic(titleText, bodyBoldPaint, nameWidth)
            val varLayout = item.variantSummary.takeIf { it.isNotBlank() }?.let {
                buildStatic(it, smallMutedPaint, nameWidth)
            }
            val promoLine = if (item.discountAmount > 0L) {
                val label = item.promoName?.let { "Promo $it" } ?: "Diskon"
                "$label (-${formatRupiah(item.discountAmount)})"
            } else null
            val promoLayout = promoLine?.let { buildStatic(it, promoPaint, nameWidth) }

            var h = titleLayout.height.toFloat()
            if (varLayout != null) h += varLayout.height + 4f
            if (promoLayout != null) h += promoLayout.height + 4f
            h += 18f
            y += h
            Triple(item, Triple(titleLayout, varLayout, promoLayout), h)
        }

        y += 20f // Divider
        if (data.totalDiscount > 0L) {
            y += 34f // Subtotal
            y += 34f // Diskon
        }
        y += 52f // TOTAL
        if (data.paymentMethod == PaymentMethod.TUNAI && !data.isVoided) {
            y += 34f // Tunai diterima
            y += 34f // Kembalian
        }
        y += 34f // Divider
        y += 40f // Footer thank you
        y += pad

        val totalHeight = y.toInt().coerceAtLeast(360)
        val bitmap = Bitmap.createBitmap(widthPx, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        // Subtle outer border frame for clean sharing
        boxPaint.style = Paint.Style.STROKE
        boxPaint.strokeWidth = 2f
        boxPaint.color = dividerColor
        canvas.drawRect(1f, 1f, widthPx - 1f, totalHeight - 1f, boxPaint)
        boxPaint.style = Paint.Style.FILL

        val cx = widthPx / 2f
        var cy = pad + 36f

        canvas.drawText(data.boothName, cx, cy, titlePaint)
        cy += 34f
        canvas.drawText(
            "Pesanan ${formatOrderNumber(data.orderNumber)} • ${data.businessDayKey}",
            cx,
            cy,
            subtitlePaint
        )
        cy += 30f
        canvas.drawText(data.createdAtFormatted, cx, cy, subtitlePaint)
        cy += 18f

        if (data.isVoided) {
            cy += 8f
            val rect = RectF(pad, cy, widthPx - pad, cy + 44f)
            boxPaint.color = bgDanger
            canvas.drawRoundRect(rect, 10f, 10f, boxPaint)
            val voidLabel = data.voidReason?.let { "DIBATALKAN: $it" } ?: "DIBATALKAN (VOID)"
            canvas.drawText(voidLabel, cx, cy + 30f, dangerTextPaint)
            cy += 56f
        }
        if (data.editCount > 0) {
            cy += 4f
            val badgePaint = TextPaint(smallMutedPaint).apply { textAlign = Paint.Align.CENTER }
            canvas.drawText("Telah diedit (${data.editCount}x)", cx, cy + 20f, badgePaint)
            cy += 30f
        }

        cy += 12f
        canvas.drawLine(pad, cy, widthPx - pad, cy, dashedPaint)
        cy += 32f

        // Payment method pill row
        boxPaint.color = bgBadge
        canvas.drawText("Metode bayar", pad, cy, bodyPaint)
        valueRightPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(data.paymentMethod, widthPx - pad, cy, valueRightPaint)
        valueRightPaint.typeface = Typeface.DEFAULT
        cy += 18f
        canvas.drawLine(pad, cy, widthPx - pad, cy, dashedPaint)
        cy += 22f

        // Items
        for ((item, layouts, rowHeight) in itemLayouts) {
            val (titleLayout, varLayout, promoLayout) = layouts
            val startY = cy
            canvas.save()
            canvas.translate(pad, cy)
            titleLayout.draw(canvas)
            cy += titleLayout.height
            if (varLayout != null) {
                cy += 4f
                canvas.translate(0f, titleLayout.height + 4f)
                varLayout.draw(canvas)
                cy += varLayout.height
            }
            canvas.restore()

            if (promoLayout != null) {
                val promoTop = startY + titleLayout.height + (varLayout?.let { it.height + 4f } ?: 0f) + 4f
                canvas.save()
                canvas.translate(pad, promoTop)
                promoLayout.draw(canvas)
                canvas.restore()
            }

            canvas.drawText(
                formatRupiah(item.netLineTotal),
                widthPx - pad,
                startY + 22f,
                valueRightPaint
            )
            cy = startY + rowHeight
        }

        canvas.drawLine(pad, cy, widthPx - pad, cy, dashedPaint)
        cy += 28f

        if (data.totalDiscount > 0L) {
            canvas.drawText("Subtotal", pad, cy, bodyPaint)
            canvas.drawText(formatRupiah(data.subtotalGross), widthPx - pad, cy, valueRightPaint)
            cy += 34f
            val discLabelPaint = TextPaint(promoPaint).apply { textSize = 25f }
            val discRightPaint = TextPaint(promoPaint).apply {
                textSize = 25f
                textAlign = Paint.Align.RIGHT
            }
            canvas.drawText("Diskon promo", pad, cy, discLabelPaint)
            canvas.drawText("-${formatRupiah(data.totalDiscount)}", widthPx - pad, cy, discRightPaint)
            cy += 34f
        }

        cy += 6f
        canvas.drawText("TOTAL", pad, cy, totalLabelPaint)
        canvas.drawText(formatRupiah(data.totalAmount), widthPx - pad, cy, totalAmountPaint)
        cy += 28f

        if (data.paymentMethod == PaymentMethod.TUNAI && !data.isVoided) {
            cy += 8f
            canvas.drawText("Tunai diterima", pad, cy, smallMutedPaint)
            val mutedRight = TextPaint(smallMutedPaint).apply { textAlign = Paint.Align.RIGHT }
            canvas.drawText(formatRupiah(data.cashReceived), widthPx - pad, cy, mutedRight)
            cy += 30f
            canvas.drawText("Kembalian", pad, cy, smallMutedPaint)
            canvas.drawText(formatRupiah(data.changeAmount), widthPx - pad, cy, mutedRight)
            cy += 18f
        }

        cy += 16f
        canvas.drawLine(pad, cy, widthPx - pad, cy, dashedPaint)
        cy += 34f

        canvas.drawText("Terima kasih telah memesan di ${data.boothName}!", cx, cy, subtitlePaint)
        return bitmap
    }

    fun saveReceiptPngToCache(context: Context, data: ReceiptData): File {
        val dir = File(context.cacheDir, RECEIPTS_DIR).apply { mkdirs() }
        cleanupOldReceipts(dir)
        val fileName = "struk_${data.businessDayKey}_${data.orderNumber}_${System.currentTimeMillis()}.png"
        val outFile = File(dir, fileName)
        val bitmap = renderBitmap(data)
        try {
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
        } finally {
            bitmap.recycle()
        }
        return outFile
    }

    private fun cleanupOldReceipts(dir: File) {
        val cutoff = System.currentTimeMillis() - MAX_CACHE_AGE_MS
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    fun shareReceiptImage(context: Context, pngFile: File, preferWhatsApp: Boolean) {
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, pngFile)
        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (preferWhatsApp) {
            val waPackages = listOf("com.whatsapp", "com.whatsapp.w4b")
            for (pkg in waPackages) {
                val waIntent = Intent(baseIntent).apply { setPackage(pkg) }
                try {
                    context.startActivity(waIntent)
                    return
                } catch (_: ActivityNotFoundException) {
                    // Try next WhatsApp package or fallback to chooser
                }
            }
        }
        val chooser = Intent.createChooser(baseIntent, "Bagikan struk").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }
}
