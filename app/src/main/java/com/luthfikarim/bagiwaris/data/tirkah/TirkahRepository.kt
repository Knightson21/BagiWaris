package com.luthfikarim.bagiwaris.data.tirkah

import android.content.Context
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.luthfikarim.bagiwaris.domain.WarisInput
import com.luthfikarim.bagiwaris.domain.tirkah.AssetAllocationEngine
import com.luthfikarim.bagiwaris.domain.tirkah.AssetCategory
import com.luthfikarim.bagiwaris.domain.tirkah.TirkahAsset
import com.luthfikarim.bagiwaris.domain.tirkah.TirkahCase
import com.luthfikarim.bagiwaris.domain.tirkah.ValuationSnapshot
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Atomic file-backed JSON ledger storing the active [TirkahCase] and saved cases
 * safely in internal storage so audit trails and historical valuation snapshots persist cleanly.
 */
object TirkahRepository {

    private const val ACTIVE_CASE_FILE = "tirkah_active_case.json"
    private val gson: Gson = GsonBuilder().create()

    fun todayIsoDate(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun loadActiveCase(context: Context): TirkahCase? {
        val file = File(context.filesDir, ACTIVE_CASE_FILE)
        if (!file.exists()) return null
        return try {
            gson.fromJson(file.readText(Charsets.UTF_8), TirkahCase::class.java)
        } catch (_: Exception) {
            null
        }
    }

    fun saveActiveCase(context: Context, tirkahCase: TirkahCase) {
        val target = File(context.filesDir, ACTIVE_CASE_FILE)
        val tmp = File(context.filesDir, "$ACTIVE_CASE_FILE.tmp")
        tmp.writeText(gson.toJson(tirkahCase), Charsets.UTF_8)
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    }

    /**
     * Bootstraps a new [TirkahCase] directly from an existing [WarisInput] calculation
     * so users seamlessly transition from standard Faraid calculation into multi-asset allocation.
     */
    fun createCaseFromWarisInput(input: WarisInput): TirkahCase {
        val today = todayIsoDate()
        val initialAssets = mutableListOf<TirkahAsset>()

        if (input.hartaKotor > 0.0) {
            val category = when (input.assetType) {
                com.luthfikarim.bagiwaris.domain.AssetType.UANG -> AssetCategory.UANG_TUNAI
                com.luthfikarim.bagiwaris.domain.AssetType.EMAS -> AssetCategory.EMAS_LOGAM_MULIA
                com.luthfikarim.bagiwaris.domain.AssetType.TANAH -> AssetCategory.TANAH_PROPERTI
            }
            val assetName = when (input.assetType) {
                com.luthfikarim.bagiwaris.domain.AssetType.UANG -> "Uang Tunai / Tabungan Pewaris"
                com.luthfikarim.bagiwaris.domain.AssetType.EMAS -> "Emas Peninggalan (${input.hartaKotor} gram)"
                com.luthfikarim.bagiwaris.domain.AssetType.TANAH -> "Tanah Peninggalan (${input.hartaKotor} m²)"
            }
            // Note: If input was in grams or m², treat monetary value as editable in Valuasi tab
            val initialMarketVal = if (input.assetType == com.luthfikarim.bagiwaris.domain.AssetType.UANG) {
                input.hartaKotor
            } else {
                0.0
            }
            initialAssets += TirkahAsset(
                name = assetName,
                category = category,
                quantity = if (input.assetType == com.luthfikarim.bagiwaris.domain.AssetType.UANG) 1.0 else input.hartaKotor,
                unit = category.defaultUnit,
                valuations = listOf(
                    ValuationSnapshot(
                        valuationDate = today,
                        estimatedValue = initialMarketVal,
                        marketValue = initialMarketVal,
                        source = "Impor dari Kalkulator Faraid",
                        appraiserIdentity = "Pengguna"
                    )
                )
            )
        }

        val title = "Tirkah ${input.namaPewaris.ifBlank { "Pewaris" }}"
        val base = TirkahCase(
            title = title,
            referenceValuationDate = today,
            warisInput = input,
            assets = initialAssets
        )
        return AssetAllocationEngine.syncFaraidTargets(base)
    }
}
