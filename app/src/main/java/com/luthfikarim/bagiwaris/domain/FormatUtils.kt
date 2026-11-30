package com.luthfikarim.bagiwaris.domain

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

object FormatUtils {

    private val idSymbols = DecimalFormatSymbols(Locale("id", "ID")).apply {
        groupingSeparator = '.'
        decimalSeparator = ','
    }

    private val integerFormatter = DecimalFormat("#,##0", idSymbols)
    private val decimalFormatter = DecimalFormat("#,##0.##", idSymbols)
    private val percentFormatter = DecimalFormat("0.##", idSymbols)

    fun formatAmount(amount: Double, assetType: AssetType): String {
        return when (assetType) {
            AssetType.UANG -> "Rp ${integerFormatter.format(amount.roundToLong())}"
            AssetType.EMAS -> "${formatSmartNumber(amount)} gram"
            AssetType.TANAH -> "${formatSmartNumber(amount)} m²"
        }
    }

    fun formatSmartNumber(value: Double): String {
        val rounded = value.roundToLong().toDouble()
        return if (abs(value - rounded) < 0.005) {
            integerFormatter.format(rounded.toLong())
        } else {
            decimalFormatter.format(value)
        }
    }

    fun formatPercentage(percentage: Double): String = "${percentFormatter.format(percentage)}%"

    /**
     * Parses Indonesian or international formatted numbers (e.g. "100.000.000", "100,5", "100.5").
     */
    fun parseNumberInput(raw: String?): Double {
        if (raw.isNullOrBlank()) return 0.0
        val cleaned = raw.trim().replace("Rp", "", ignoreCase = true).replace(" ", "")
        if (cleaned.isEmpty()) return 0.0

        val hasComma = cleaned.contains(',')
        val dotCount = cleaned.count { it == '.' }

        val normalized = when {
            hasComma -> cleaned.replace(".", "").replace(",", ".")
            dotCount > 1 -> cleaned.replace(".", "")
            dotCount == 1 -> {
                val afterDot = cleaned.substringAfter('.')
                if (afterDot.length == 3 && cleaned.substringBefore('.').length in 1..3) {
                    cleaned.replace(".", "")
                } else {
                    cleaned
                }
            }
            else -> cleaned
        }
        return normalized.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    }

    /**
     * Generates a clean, shareable Indonesian text report of the calculation result.
     */
    fun buildShareableReport(result: WarisResult): String {
        val input = result.input
        val asset = input.assetType
        val sb = StringBuilder()
        sb.appendLine("══════════════════════════════")
        sb.appendLine("  HASIL PERHITUNGAN WARIS")
        sb.appendLine("  Aplikasi BagiWaris!")
        sb.appendLine("══════════════════════════════")
        sb.appendLine("Pewaris       : ${input.namaPewaris.ifBlank { "-" }} (${input.gender.label})")
        sb.appendLine("Jenis Harta   : ${asset.label}")
        sb.appendLine("Harta Kotor   : ${formatAmount(result.hartaKotor, asset)}")
        if (result.biayaJenazah > 0) {
            sb.appendLine("Biaya Jenazah : -${formatAmount(result.biayaJenazah, asset)}")
        }
        if (result.hutang > 0) {
            sb.appendLine("Hutang        : -${formatAmount(result.hutang, asset)}")
        }
        if (result.wasiatDiakui > 0) {
            val note = if (result.wasiatMelebihiSepertiga) " (dibatasi maks 1/3)" else ""
            sb.appendLine("Wasiat        : -${formatAmount(result.wasiatDiakui, asset)}$note")
        }
        sb.appendLine("Harta Bersih  : ${formatAmount(result.hartaBersih, asset)}")
        sb.appendLine("Asal Masalah  : ${if (result.asalMasalahAwal != result.asalMasalahAkhir) "${result.asalMasalahAwal} → ${result.asalMasalahAkhir}" else "${result.asalMasalahAkhir}"}")
        sb.appendLine("Status Kasus  : ${result.specialCase.label}")
        result.specialCaseNote?.let {
            sb.appendLine("Catatan       : $it")
        }
        sb.appendLine()
        sb.appendLine("── PEMBAGIAN AHLI WARIS ──")
        result.shares.forEachIndexed { idx, share ->
            val countSuffix = if (share.count > 1 && !share.heirName.contains("orang")) {
                " (${share.count} orang)"
            } else {
                ""
            }
            sb.appendLine("${idx + 1}. ${share.heirName}$countSuffix")
            sb.appendLine("   Status   : ${share.category.label}")
            sb.appendLine("   Bagian   : ${share.finalFraction.toDisplayString()} (${formatPercentage(share.percentage)})")
            sb.appendLine("   Total    : ${formatAmount(share.totalAmount, asset)}")
            if (share.count > 1) {
                sb.appendLine("   Per Orang: ${formatAmount(share.perPersonAmount, asset)} (${share.perPersonFraction.toDisplayString()})")
            }
            sb.appendLine("   Dalil    : ${share.reason}")
        }

        if (result.blockedHeirs.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("── AHLI WARIS TERHALANG (MAHJUB) ──")
            result.blockedHeirs.forEach { b ->
                sb.appendLine("• ${b.heirName} (${b.count} orang) — Terhalang oleh ${b.blockedBy}")
            }
        }

        sb.appendLine()
        sb.appendLine("Dihitung menggunakan BagiWaris! (Ilmu Faraid)")
        return sb.toString()
    }
}
