package com.luthfikarim.bagiwaris

import com.luthfikarim.bagiwaris.domain.Gender
import com.luthfikarim.bagiwaris.domain.MaritalStatus
import com.luthfikarim.bagiwaris.domain.SpouseCondition
import com.luthfikarim.bagiwaris.domain.WarisInput
import com.luthfikarim.bagiwaris.domain.tirkah.AppraiserQuote
import com.luthfikarim.bagiwaris.domain.tirkah.ApprovalDecision
import com.luthfikarim.bagiwaris.domain.tirkah.ApprovalStage
import com.luthfikarim.bagiwaris.domain.tirkah.AssetAllocationEngine
import com.luthfikarim.bagiwaris.domain.tirkah.AssetCategory
import com.luthfikarim.bagiwaris.domain.tirkah.AssetStatus
import com.luthfikarim.bagiwaris.domain.tirkah.AssetVolatilityType
import com.luthfikarim.bagiwaris.domain.tirkah.BalanceStatus
import com.luthfikarim.bagiwaris.domain.tirkah.CaseLifecycleStatus
import com.luthfikarim.bagiwaris.domain.tirkah.CompensationMethod
import com.luthfikarim.bagiwaris.domain.tirkah.DistributionMode
import com.luthfikarim.bagiwaris.domain.tirkah.EqualizationEngine
import com.luthfikarim.bagiwaris.domain.tirkah.FiqhQismahMechanism
import com.luthfikarim.bagiwaris.domain.tirkah.LegalCapacity
import com.luthfikarim.bagiwaris.domain.tirkah.TirkahAsset
import com.luthfikarim.bagiwaris.domain.tirkah.TirkahCase
import com.luthfikarim.bagiwaris.domain.tirkah.ValuationApprovalStatus
import com.luthfikarim.bagiwaris.domain.tirkah.ValuationEngine
import com.luthfikarim.bagiwaris.domain.tirkah.ValuationSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive unit test suite covering all 12 required Tirkah Asset Allocation & Valuation scenarios.
 */
class TirkahEngineTest {

    private fun twoSonsInput(): WarisInput = WarisInput(
        namaPewaris = "H. Ahmad",
        gender = Gender.LAKI_LAKI,
        maritalStatus = MaritalStatus.SUDAH_MENIKAH,
        spouseCondition = SpouseCondition.CERAI_MATI,
        anakLakiLaki = 2
    )

    private fun assetWithValue(
        name: String,
        category: AssetCategory,
        value: Double,
        date: String = "2026-11-30",
        ownershipPct: Double = 100.0,
        divisible: Boolean = category.defaultDivisible
    ): TirkahAsset = TirkahAsset(
        name = name,
        category = category,
        ownershipPercentage = ownershipPct,
        isDivisible = divisible,
        valuations = listOf(
            ValuationSnapshot(
                valuationDate = date,
                estimatedValue = value,
                marketValue = value,
                source = "Penilaian Awal",
                appraiserIdentity = "Tim Penilai"
            )
        )
    )

    // 1. Seluruh harta berupa uang (Qismah al-Ifraz)
    @Test
    fun test01_seluruhHartaBerupaUang_qismahAlIfrazSeimbang() {
        val base = TirkahCase(
            referenceValuationDate = "2026-11-30",
            warisInput = twoSonsInput()
        )
        val cash = assetWithValue("Tabungan Bank", AssetCategory.UANG_TUNAI, 100_000_000.0)
        val withAsset = AssetAllocationEngine.addAsset(base, cash).getOrThrow()
        val allocated = AssetAllocationEngine.applyAutoRecommendation(withAsset).getOrThrow()
        val eval = EqualizationEngine.evaluate(allocated)

        assertFalse(eval.hasAnyImbalance)
        assertEquals(2, eval.heirReports.size)
        eval.heirReports.forEach { r ->
            assertEquals(50_000_000.0, r.targetEntitlement, 0.01)
            assertEquals(50_000_000.0, r.receivedAssetsValue, 0.01)
            assertEquals(BalanceStatus.SEIMBANG, r.status)
        }
        assertTrue(allocated.allocations.all { it.mechanism == FiqhQismahMechanism.QISMAH_AL_IFRAZ })
    }

    // 2. Harta berupa uang dan pakaian (aset tetap + kas)
    @Test
    fun test02_hartaUangDanPakaian_seimbangDenganAutoOptimizer() {
        val base = TirkahCase(referenceValuationDate = "2026-11-30", warisInput = twoSonsInput())
        val cash = assetWithValue("Uang Tunai", AssetCategory.UANG_TUNAI, 90_000_000.0)
        val clothes = assetWithValue("Koleksi Pakaian Batik", AssetCategory.PAKAIAN_TEKSTIL, 10_000_000.0)
        assertEquals(AssetVolatilityType.FIXED, clothes.volatilityType)

        var c = AssetAllocationEngine.addAsset(base, cash).getOrThrow()
        c = AssetAllocationEngine.addAsset(c, clothes).getOrThrow()
        c = AssetAllocationEngine.applyAutoRecommendation(c).getOrThrow()

        val eval = EqualizationEngine.evaluate(c)
        assertFalse(eval.hasAnyImbalance)
        assertEquals(100_000_000.0, eval.heirReports.sumOf { it.receivedAssetsValue }, 0.01)
        eval.heirReports.forEach { assertEquals(BalanceStatus.SEIMBANG, it.status) }
    }

    // 3. Harta berupa emas, tanah, dan kendaraan (aset fluktuatif)
    @Test
    fun test03_hartaEmasTanahKendaraan_optimasiKombinatorial() {
        val base = TirkahCase(referenceValuationDate = "2026-11-30", warisInput = twoSonsInput())
        val tanah = assetWithValue("Tanah Kavling", AssetCategory.TANAH_PROPERTI, 120_000_000.0)
        val mobil = assetWithValue("Mobil Keluarga", AssetCategory.KENDARAAN, 80_000_000.0)
        val emas = assetWithValue("Emas Batangan 40gr", AssetCategory.EMAS_LOGAM_MULIA, 40_000_000.0)

        var c = AssetAllocationEngine.addAsset(base, tanah).getOrThrow()
        c = AssetAllocationEngine.addAsset(c, mobil).getOrThrow()
        c = AssetAllocationEngine.addAsset(c, emas).getOrThrow()

        val rec = AssetAllocationEngine.generateAutoRecommendation(c)
        assertTrue(rec.disclaimer.contains("bukan putusan hukum", ignoreCase = true))
        assertEquals(0.0, rec.totalAbsoluteDeviation, 0.01)

        c = AssetAllocationEngine.applyAutoRecommendation(c).getOrThrow()
        val eval = EqualizationEngine.evaluate(c)
        // Total = 240jt -> masing-masing 120jt (1 dapat tanah 120jt, 1 dapat mobil 80jt + emas 40jt)
        assertFalse(eval.hasAnyImbalance)
        eval.heirReports.forEach { assertEquals(120_000_000.0, it.receivedAssetsValue, 0.01) }
    }

    // 4. Harta terdiri dari barang yang jumlahnya tidak dapat dibagi (1 rumah -> Mode 3 Jual Aset)
    @Test
    fun test04_barangTidakDapatDibagi_modePenjualanAset() {
        val base = TirkahCase(referenceValuationDate = "2026-11-30", warisInput = twoSonsInput())
        val rumah = assetWithValue("Rumah Tinggal", AssetCategory.TANAH_PROPERTI, 200_000_000.0, divisible = false)
        var c = AssetAllocationEngine.addAsset(base, rumah).getOrThrow()

        // Mode 3: jual aset seharga bersih Rp 195.000.000 -> dibagikan rata sesuai Faraid
        c = AssetAllocationEngine.sellAssetAndDistributeProceeds(
            tirkahCase = c,
            assetId = rumah.id,
            netSaleProceeds = 195_000_000.0
        ).getOrThrow()

        assertEquals(AssetStatus.DIJUAL, c.assets.first().status)
        assertEquals(DistributionMode.ASSET_SALE, c.distributionMode)
        val eval = EqualizationEngine.evaluate(c)
        assertFalse(eval.hasAnyImbalance)
        eval.heirReports.forEach { r ->
            assertEquals(97_500_000.0, r.receivedAssetsValue, 0.01)
            assertEquals(BalanceStatus.SEIMBANG, r.status)
        }
    }

    // 5. Harta memiliki nilai fluktuatif (multi-penilai & penyimpanan riwayat snapshot)
    @Test
    fun test05_hartaFluktuatif_multiPenilaiDanRiwayatSnapshot() {
        val base = TirkahCase(referenceValuationDate = "2026-11-01", warisInput = twoSonsInput())
        val emas = assetWithValue("Emas Antam 100gr", AssetCategory.EMAS_LOGAM_MULIA, 140_000_000.0, date = "2026-11-01")
        var c = AssetAllocationEngine.addAsset(base, emas).getOrThrow()

        val quotes = listOf(
            AppraiserQuote(appraiserName = "Toko Emas A", source = "Pasar", estimatedTotalValue = 150_000_000.0, quoteDate = "2026-11-20"),
            AppraiserQuote(appraiserName = "Toko Emas B", source = "Pasar", estimatedTotalValue = 160_000_000.0, quoteDate = "2026-11-20")
        )
        c = ValuationEngine.addValuationSnapshot(
            tirkahCase = c,
            assetId = emas.id,
            valuationDate = "2026-11-20",
            manualMarketValue = null,
            source = "Survei 2 Toko Emas",
            appraiserIdentity = "Toko Emas A & B",
            quotes = quotes,
            reason = "Pembaruan harga pasar emas"
        ).getOrThrow()

        val updatedAsset = c.assets.first()
        // Historical snapshot preserved!
        assertEquals(2, updatedAsset.valuations.size)
        assertEquals(140_000_000.0, updatedAsset.valuations[0].marketValue, 0.01)
        assertEquals(155_000_000.0, updatedAsset.valuations[1].marketValue, 0.01)

        val cmp = ValuationEngine.compareLatestChange(updatedAsset)
        assertNotNull(cmp)
        assertEquals(15_000_000.0, cmp!!.deltaAmount, 0.01)
        assertTrue(cmp.isSignificant) // +10.71% >= 10%
    }

    // 6. Kenaikan harga sebelum pembagian (termasuk saat valuasi terkunci tidak mengubah diam-diam)
    @Test
    fun test06_kenaikanHargaSebelumPembagian_simulasiDanProteksiValuasiTerkunci() {
        val base = TirkahCase(referenceValuationDate = "2026-11-30", warisInput = twoSonsInput())
        val emas = assetWithValue("Emas 100gr", AssetCategory.EMAS_LOGAM_MULIA, 100_000_000.0)
        var c = AssetAllocationEngine.addAsset(base, emas).getOrThrow()
        c = ValuationEngine.lockValuation(c).getOrThrow()
        assertTrue(c.isValuationLocked)

        val sim = ValuationEngine.simulatePriceChange(c, emas.id, 120_000_000.0)
        assertFalse(sim.isPostFinalization)
        assertTrue(sim.isSignificantChange)
        assertEquals(120_000_000.0, sim.newNetEstate, 0.01)
        assertEquals(60_000_000.0, sim.heirImpacts.first().newTargetAmount, 0.01)
        assertNotNull(sim.warningMessage)
        // Original locked case was NOT silently altered!
        assertEquals(100_000_000.0, c.assets.first().effectiveEstateValue(), 0.01)
    }

    // 7. Penurunan harga sebelum pembagian
    @Test
    fun test07_penurunanHargaSebelumPembagian_memperbaruiTargetSemuaAhliWaris() {
        val base = TirkahCase(referenceValuationDate = "2026-11-30", warisInput = twoSonsInput())
        val mobil = assetWithValue("Mobil", AssetCategory.KENDARAAN, 200_000_000.0)
        var c = AssetAllocationEngine.addAsset(base, mobil).getOrThrow()

        c = ValuationEngine.addValuationSnapshot(
            tirkahCase = c,
            assetId = mobil.id,
            valuationDate = "2026-11-30",
            manualMarketValue = 160_000_000.0,
            source = "Penilai Independen",
            appraiserIdentity = "KJPP",
            reason = "Penyesuaian depresiasi kendaraan"
        ).getOrThrow()

        assertEquals(80_000_000.0, c.heirProfiles[0].targetEntitlement, 0.01)
        assertEquals(80_000_000.0, c.heirProfiles[1].targetEntitlement, 0.01)
    }

    // 8. Harga berubah SETELAH pembagian sah (FINALIZED / Tamlik) — tidak mengubah hak secara retroaktif!
    @Test
    fun test08_hargaBerubahSetelahPembagianSah_tidakBerubahRetroaktif() {
        val base = TirkahCase(referenceValuationDate = "2026-11-30", warisInput = twoSonsInput())
        val tanahA = assetWithValue("Tanah A", AssetCategory.TANAH_PROPERTI, 100_000_000.0)
        val tanahB = assetWithValue("Tanah B", AssetCategory.TANAH_PROPERTI, 100_000_000.0)
        var c = AssetAllocationEngine.addAsset(base, tanahA).getOrThrow()
        c = AssetAllocationEngine.addAsset(c, tanahB).getOrThrow()
        c = AssetAllocationEngine.assignAssetToHeir(c, tanahA.id, c.heirProfiles[0].id).getOrThrow()
        c = AssetAllocationEngine.assignAssetToHeir(c, tanahB.id, c.heirProfiles[1].id).getOrThrow()

        for (heir in c.heirProfiles) {
            c = EqualizationEngine.recordApproval(c, heir.id, ApprovalStage.FINAL_SETTLEMENT, ApprovalDecision.APPROVED, heir.displayName).getOrThrow()
        }
        c = EqualizationEngine.finalizeDistribution(c).getOrThrow()
        assertEquals(CaseLifecycleStatus.FINALIZED, c.lifecycleStatus)

        // Attempt to modify shared valuation after FINALIZED MUST fail
        val revalAttempt = ValuationEngine.addValuationSnapshot(
            tirkahCase = c,
            assetId = tanahA.id,
            valuationDate = "2026-12-15",
            manualMarketValue = 150_000_000.0,
            source = "Pasar",
            appraiserIdentity = "Penilai"
        )
        assertTrue(revalAttempt.isFailure)

        // Simulation after FINALIZED confirms Tamlik: other heir's target does NOT change!
        val sim = ValuationEngine.simulatePriceChange(c, tanahA.id, 150_000_000.0)
        assertTrue(sim.isPostFinalization)
        assertEquals(100_000_000.0, sim.heirImpacts[0].newTargetAmount, 0.01)
        assertEquals(100_000_000.0, sim.heirImpacts[1].newTargetAmount, 0.01)
        assertEquals(50_000_000.0, sim.heirImpacts[0].deltaAmount, 0.01)
        assertEquals(0.0, sim.heirImpacts[1].deltaAmount, 0.01)
    }

    // 9. Salah satu ahli waris mengambil barang bernilai lebih besar (Equalization & Voluntary Compensation)
    @Test
    fun test09_ahliWarisAmbilBarangLebihBesar_deteksiSelisihDanKompensasiSukarela() {
        val base = TirkahCase(referenceValuationDate = "2026-11-30", warisInput = twoSonsInput())
        val tanah = assetWithValue("Tanah", AssetCategory.TANAH_PROPERTI, 60_000_000.0)
        val motor = assetWithValue("Kendaraan", AssetCategory.KENDARAAN, 40_000_000.0)
        var c = AssetAllocationEngine.addAsset(base, tanah).getOrThrow()
        c = AssetAllocationEngine.addAsset(c, motor).getOrThrow()

        val heirA = c.heirProfiles[0]
        val heirB = c.heirProfiles[1]
        c = AssetAllocationEngine.assignAssetToHeir(c, tanah.id, heirA.id).getOrThrow()
        c = AssetAllocationEngine.assignAssetToHeir(c, motor.id, heirB.id).getOrThrow()

        val evalBefore = EqualizationEngine.evaluate(c)
        assertTrue(evalBefore.hasAnyImbalance)
        assertEquals(BalanceStatus.LEBIH, evalBefore.heirReports[0].status)
        assertEquals(10_000_000.0, evalBefore.heirReports[0].netDifference, 0.01)
        assertEquals(BalanceStatus.KURANG, evalBefore.heirReports[1].status)
        assertEquals(-10_000_000.0, evalBefore.heirReports[1].netDifference, 0.01)

        // Unilateral proposal (only payer checked, receiver NOT agreed) does NOT settle balance!
        var cUnilateral = EqualizationEngine.addCompensationProposal(
            tirkahCase = c,
            fromHeirId = heirA.id,
            toHeirId = heirB.id,
            amount = 10_000_000.0,
            method = CompensationMethod.KOMPENSASI_TUNAI,
            agreedByPayer = true,
            agreedByReceiver = false
        ).getOrThrow()
        val evalUnilateral = EqualizationEngine.evaluate(cUnilateral)
        assertEquals(BalanceStatus.MEMERLUKAN_PERSETUJUAN, evalUnilateral.heirReports[0].status)
        assertFalse(evalUnilateral.canFinalize)

        // Mutual consent compensation settles balance cleanly!
        var cMutual = EqualizationEngine.addCompensationProposal(
            tirkahCase = c,
            fromHeirId = heirA.id,
            toHeirId = heirB.id,
            amount = 10_000_000.0,
            method = CompensationMethod.KOMPENSASI_TUNAI,
            agreedByPayer = true,
            agreedByReceiver = true
        ).getOrThrow()
        val evalMutual = EqualizationEngine.evaluate(cMutual)
        assertFalse(evalMutual.hasAnyImbalance)
        assertEquals(BalanceStatus.SEIMBANG, evalMutual.heirReports[0].status)
        assertEquals(BalanceStatus.SEIMBANG, evalMutual.heirReports[1].status)
    }

    // 10. Salah satu ahli waris menolak valuasi
    @Test
    fun test10_ahliWarisMenolakValuasi_memblokirPenguncianDanPengesahan() {
        val base = TirkahCase(referenceValuationDate = "2026-11-30", warisInput = twoSonsInput())
        val tanah = assetWithValue("Tanah", AssetCategory.TANAH_PROPERTI, 100_000_000.0)
        var c = AssetAllocationEngine.addAsset(base, tanah).getOrThrow()

        c = EqualizationEngine.recordApproval(
            tirkahCase = c,
            heirId = c.heirProfiles[0].id,
            stage = ApprovalStage.VALUATION,
            decision = ApprovalDecision.OBJECTED,
            actorName = c.heirProfiles[0].displayName,
            note = "Harga tanah terlalu rendah dari NJOP dan pasar"
        ).getOrThrow()

        assertEquals(ValuationApprovalStatus.DITOLAK, c.assets.first().latestValuation?.approvalStatus)
        assertTrue(ValuationEngine.lockValuation(c).isFailure)

        val eval = EqualizationEngine.evaluate(c)
        assertTrue(eval.hasAnyRejection)
        assertEquals(BalanceStatus.BELUM_DISEPAKATI, eval.heirReports[0].status)
        assertFalse(eval.canFinalize)
    }

    // 11. Terdapat ahli waris anak di bawah umur (Qashir) — perlindungan wali!
    @Test
    fun test11_ahliWarisAnakDiBawahUmur_blokirPenguranganHakMeskiDisetujuiWali() {
        val base = TirkahCase(referenceValuationDate = "2026-11-30", warisInput = twoSonsInput())
        val tanah = assetWithValue("Tanah", AssetCategory.TANAH_PROPERTI, 70_000_000.0)
        val motor = assetWithValue("Motor", AssetCategory.KENDARAAN, 30_000_000.0)
        var c = AssetAllocationEngine.addAsset(base, tanah).getOrThrow()
        c = AssetAllocationEngine.addAsset(c, motor).getOrThrow()

        val dewasa = c.heirProfiles[0]
        val anakKecil = c.heirProfiles[1]

        c = EqualizationEngine.updateHeirLegalCapacity(
            tirkahCase = c,
            heirId = anakKecil.id,
            legalCapacity = LegalCapacity.ANAK_DI_BAWAH_UMUR,
            guardianName = "Paman (Wali)"
        ).getOrThrow()

        // Even under TARADHI_AGREEMENT where guardian tries to approve minor getting Rp 30jt instead of Rp 50jt:
        c = AssetAllocationEngine.assignAssetToHeir(c, tanah.id, dewasa.id, mode = DistributionMode.TARADHI_AGREEMENT).getOrThrow()
        c = AssetAllocationEngine.assignAssetToHeir(c, motor.id, anakKecil.id, mode = DistributionMode.TARADHI_AGREEMENT).getOrThrow()
        c = EqualizationEngine.recordApproval(c, dewasa.id, ApprovalStage.FINAL_SETTLEMENT, ApprovalDecision.APPROVED, dewasa.displayName).getOrThrow()
        c = EqualizationEngine.recordApproval(c, anakKecil.id, ApprovalStage.FINAL_SETTLEMENT, ApprovalDecision.APPROVED, "Paman (Wali)").getOrThrow()

        val eval = EqualizationEngine.evaluate(c)
        assertTrue(eval.hasMinorProtectionViolation)
        assertFalse(eval.canFinalize)
        assertTrue(eval.fiqhWarnings.any { it.contains("wali TIDAK berwenang mengurangi hak", ignoreCase = true) })
        assertTrue(EqualizationEngine.finalizeDistribution(c).isFailure)
    }

    // 12. Sebagian aset bukan milik penuh pewaris (50% harta bersama)
    @Test
    fun test12_kepemilikanParsial_hanyaPorsiMilikPewarisYangMasukTirkah() {
        val base = TirkahCase(referenceValuationDate = "2026-11-30", warisInput = twoSonsInput())
        val tanahBersama = assetWithValue(
            name = "Tanah Harta Bersama",
            category = AssetCategory.TANAH_PROPERTI,
            value = 400_000_000.0,
            ownershipPct = 50.0
        )
        val c = AssetAllocationEngine.addAsset(base, tanahBersama).getOrThrow()
        val summary = AssetAllocationEngine.computeEstateSummary(c)

        assertEquals(200_000_000.0, summary.totalGrossOwnedEstate, 0.01)
        assertEquals(200_000_000.0, summary.totalNonOwnedExcluded, 0.01)
        assertEquals(200_000_000.0, summary.netDistributableEstate, 0.01)
        assertEquals(100_000_000.0, c.heirProfiles[0].targetEntitlement, 0.01)
        assertEquals(100_000_000.0, c.heirProfiles[1].targetEntitlement, 0.01)
        assertTrue(c.auditLogs.isNotEmpty())
    }
}
