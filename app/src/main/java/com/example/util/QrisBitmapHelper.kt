package com.example.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File

/**
 * Offline ZXing QR encoder (error correction M, quiet zone 4, pure black on white, >= 800px)
 * and decoder helpers for QRIS static images and dynamic payloads.
 */
object QrisBitmapHelper {

    private const val MAX_QR_CACHE_SIZE = 4
    private val ENCODE_HINTS = mapOf(
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        EncodeHintType.MARGIN to 4,
        EncodeHintType.CHARACTER_SET to "UTF-8"
    )
    private val DECODE_HINTS = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.CHARACTER_SET to "UTF-8"
    )
    private val qrCacheLock = Any()
    private val qrBitmapCache = object : LinkedHashMap<String, Bitmap>(MAX_QR_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            return size > MAX_QR_CACHE_SIZE
        }
    }

    fun generateQrBitmap(payload: String, sizePx: Int = 800): Bitmap {
        val targetSize = sizePx.coerceAtLeast(800)
        val cacheKey = "$targetSize:$payload"
        synchronized(qrCacheLock) {
            val cached = qrBitmapCache[cacheKey]
            if (cached != null && !cached.isRecycled) {
                return cached
            }
        }
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, targetSize, targetSize, ENCODE_HINTS)
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
        synchronized(qrCacheLock) {
            qrBitmapCache[cacheKey] = bitmap
        }
        return bitmap
    }

    fun decodeQrFromBitmap(bitmap: Bitmap): Result<String> = runCatching {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)
        val reader = QRCodeReader()
        try {
            val result = reader.decode(BinaryBitmap(HybridBinarizer(source)), DECODE_HINTS)
            result.text
        } catch (_: Exception) {
            reader.reset()
            val fallback = reader.decode(BinaryBitmap(GlobalHistogramBinarizer(source)), DECODE_HINTS)
            fallback.text
        }
    }

    fun decodeQrFromFile(path: String): Result<String> = runCatching {
        val file = File(path)
        require(file.exists() && file.isFile) { "File gambar QRIS tidak ditemukan" }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxDim / sample > 1600) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeFile(path, opts)
            ?: throw IllegalStateException("Gagal membaca bitmap gambar QRIS")
        try {
            decodeQrFromBitmap(bitmap).getOrThrow()
        } finally {
            bitmap.recycle()
        }
    }
}
