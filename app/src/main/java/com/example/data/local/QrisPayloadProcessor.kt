package com.example.data.local

object QrisMode {
    const val STATIS = "STATIS"
    const val DINAMIS = "DINAMIS"
    val ALL = setOf(STATIS, DINAMIS)
}

data class EmvTlv(
    val tag: String,
    val value: String
) {
    fun encode(): String {
        val len = value.length
        require(len in 0..99) { "Panjang nilai tag $tag melebihi 99 karakter" }
        return "$tag${len.toString().padStart(2, '0')}$value"
    }
}

data class QrisPayloadInfo(
    val rawPayload: String,
    val tags: List<EmvTlv>,
    val pointOfInitiation: String?,
    val merchantName: String?,
    val merchantCity: String?,
    val amountValue: String?,
    val expectedCrc: String?,
    val actualCrc: String?,
    val isWellFormed: Boolean,
    val isCrcValid: Boolean,
    val errorReason: String? = null
) {
    val isValid: Boolean get() = isWellFormed && isCrcValid

    val jenisLabel: String
        get() = when (pointOfInitiation) {
            "11" -> "Statis"
            "12" -> "Dinamis"
            else -> "Tidak diketahui"
        }
}

/**
 * Pure EMV QRIS TLV parser, CRC-16/CCITT-FALSE calculator, and dynamic payload builder.
 */
object QrisPayloadProcessor {

    private const val PAYLOAD_FORMAT_PREFIX = "000201"
    private const val CRC_TAG_AND_LEN = "6304"

    /**
     * CRC-16/CCITT-FALSE: polynomial 0x1021, initial value 0xFFFF, no reflection, no final xor.
     */
    fun crc16CcittFalse(input: String): Int = crc16CcittFalse(input.toByteArray(Charsets.UTF_8))

    fun crc16CcittFalse(bytes: ByteArray): Int {
        var crc = 0xFFFF
        for (b in bytes) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) {
                    ((crc shl 1) xor 0x1021) and 0xFFFF
                } else {
                    (crc shl 1) and 0xFFFF
                }
            }
        }
        return crc and 0xFFFF
    }

    fun formatCrcHex(crc: Int): String = (crc and 0xFFFF).toString(16).uppercase().padStart(4, '0')

    fun parse(rawInput: String): QrisPayloadInfo {
        val raw = rawInput.trim()
        if (raw.isEmpty()) {
            return invalid(raw, "Payload kosong")
        }
        if (!raw.startsWith(PAYLOAD_FORMAT_PREFIX)) {
            return invalid(raw, "Payload harus diawali dengan $PAYLOAD_FORMAT_PREFIX")
        }

        val tags = mutableListOf<EmvTlv>()
        var idx = 0
        while (idx < raw.length) {
            if (idx + 4 > raw.length) {
                return invalid(raw, "Struktur TLV tidak lengkap di posisi $idx")
            }
            val tag = raw.substring(idx, idx + 2)
            val lenStr = raw.substring(idx + 2, idx + 4)
            if (!tag.all { it.isDigit() } || !lenStr.all { it.isDigit() }) {
                return invalid(raw, "Tag/panjang TLV tidak valid di posisi $idx")
            }
            val len = lenStr.toInt()
            val valueStart = idx + 4
            val valueEnd = valueStart + len
            if (valueEnd > raw.length) {
                return invalid(raw, "Panjang nilai tag $tag melebihi sisa teks")
            }
            val value = raw.substring(valueStart, valueEnd)
            tags.add(EmvTlv(tag = tag, value = value))
            idx = valueEnd
        }

        val lastTag = tags.lastOrNull()
        if (lastTag == null || lastTag.tag != "63" || lastTag.value.length != 4) {
            return invalid(raw, "Payload harus diakhiri tag 63 sepanjang 04 karakter")
        }
        if (!lastTag.value.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }) {
            return invalid(raw, "Nilai CRC pada tag 63 bukan karakter heksadesimal")
        }

        val contentUpToCrcPrefix = raw.substring(0, raw.length - 4)
        if (!contentUpToCrcPrefix.endsWith(CRC_TAG_AND_LEN)) {
            return invalid(raw, "Tag CRC harus berbentuk 6304XXXX")
        }

        val expected = formatCrcHex(crc16CcittFalse(contentUpToCrcPrefix))
        val actual = lastTag.value.uppercase()
        val crcOk = expected.equals(actual, ignoreCase = true)

        val map = tags.associate { it.tag to it.value }
        return QrisPayloadInfo(
            rawPayload = raw,
            tags = tags,
            pointOfInitiation = map["01"],
            merchantName = map["59"],
            merchantCity = map["60"],
            amountValue = map["54"],
            expectedCrc = expected,
            actualCrc = actual,
            isWellFormed = true,
            isCrcValid = crcOk,
            errorReason = if (crcOk) null else "CRC tidak valid (seharusnya $expected, tertulis $actual)"
        )
    }

    /**
     * Builds a dynamic QRIS payload for whole Rupiah [amountRupiah] > 0.
     * Preserves every existing top-level tag in original order (including tag 62),
     * sets tag 01 to "12", replaces/removes any existing tag 54 and 63, inserts tag 54
     * in ascending tag order (after tag 53, before tags 55..58), appends "6304" + uppercase CRC.
     */
    fun buildDynamicPayload(rawInput: String, amountRupiah: Long): Result<String> {
        if (amountRupiah <= 0L) {
            return Result.failure(IllegalArgumentException("Nominal harus lebih dari 0"))
        }
        val amountStr = amountRupiah.toString()
        if (amountStr.length > 13 || !amountStr.all { it.isDigit() }) {
            return Result.failure(IllegalArgumentException("Nominal terlalu panjang (maks 13 digit)"))
        }

        val parsed = parse(rawInput)
        if (!parsed.isValid) {
            return Result.failure(IllegalArgumentException(parsed.errorReason ?: "Payload QRIS tidak valid"))
        }

        // Remove existing tag 54 and tag 63; update tag 01 to "12" (or insert after tag 00 if absent)
        val filtered = parsed.tags
            .filter { it.tag != "54" && it.tag != "63" }
            .map { if (it.tag == "01") EmvTlv("01", "12") else it }
            .toMutableList()

        if (filtered.none { it.tag == "01" }) {
            val idx00 = filtered.indexOfFirst { it.tag == "00" }
            filtered.add(if (idx00 >= 0) idx00 + 1 else 0, EmvTlv("01", "12"))
        }

        // Insert tag 54 in ascending tag position: after tag 53 (or last tag < 54), before tags 55..58+
        val amountTlv = EmvTlv("54", amountStr)
        val insertIndex = run {
            val idx53 = filtered.indexOfFirst { it.tag == "53" }
            if (idx53 >= 0) {
                idx53 + 1
            } else {
                val firstGreater = filtered.indexOfFirst { (it.tag.toIntOrNull() ?: 99) > 54 }
                if (firstGreater >= 0) firstGreater else filtered.size
            }
        }
        filtered.add(insertIndex, amountTlv)

        val serializedWithoutCrc = buildString {
            for (tlv in filtered) {
                append(tlv.encode())
            }
            append(CRC_TAG_AND_LEN)
        }
        val crc = formatCrcHex(crc16CcittFalse(serializedWithoutCrc))
        return Result.success(serializedWithoutCrc + crc)
    }

    private fun invalid(raw: String, reason: String) = QrisPayloadInfo(
        rawPayload = raw,
        tags = emptyList(),
        pointOfInitiation = null,
        merchantName = null,
        merchantCity = null,
        amountValue = null,
        expectedCrc = null,
        actualCrc = null,
        isWellFormed = false,
        isCrcValid = false,
        errorReason = reason
    )
}
