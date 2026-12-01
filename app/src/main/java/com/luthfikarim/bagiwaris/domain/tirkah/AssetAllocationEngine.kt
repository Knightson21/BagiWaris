package com.luthfikarim.bagiwaris.domain.tirkah

import com.luthfikarim.bagiwaris.domain.AssetType
import com.luthfikarim.bagiwaris.domain.FaraidCalculator
import com.luthfikarim.bagiwaris.domain.FormatUtils
import com.luthfikarim.bagiwaris.domain.WarisResult
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Integrates directly with the audited [FaraidCalculator] (without modifying its algorithm)
 * to compute exact nominal entitlements from multi-asset Tirkah inventory and perform
 * asset allocation across all 4 required distribution modes.
 */
object AssetAllocationEngine {

    data class EstateSummary(
        val totalGrossOwnedEstate: Double,
        val totalNonOwnedExcluded: Double,
        val biayaJenazah: Double,
        val hutang: Double,
        val wasiatDiakui: Double,
        val wasiatMelebihiSepertiga: Boolean,
        val netDistributableEstate: Double,
        val faraidResult: WarisResult
    )

    data class AutoRecommendationResult(
        val recommendedAllocations: List<AssetAllocationItem>,
        val totalAbsoluteDeviation: Double,
        val disclaimer: String
    )

    /**
     * Computes gross owned Tirkah, excluded partial-ownership portions, Tirkah deductions,
     * and net distributable estate using the existing audited [FaraidCalculator].
     */
    fun computeEstateSummary(tirkahCase: TirkahCase): EstateSummary {
        var totalGross100 = BigDecimal.ZERO
        var totalOwned = BigDecimal.ZERO

        for (asset in tirkahCase.assets) {
            val fullVal = BigDecimal.valueOf(asset.grossMarketValue)
            val ownedVal = BigDecimal.valueOf(asset.effectiveEstateValue())
            totalGross100 += fullVal
            totalOwned += ownedVal
        }

        val excluded = (totalGross100 - totalOwned).max(BigDecimal.ZERO)
        val grossOwnedDouble = totalOwned.setScale(2, RoundingMode.HALF_UP).toDouble()

        val syncedInput = tirkahCase.warisInput.copy(
            hartaKotor = grossOwnedDouble,
            assetType = AssetType.UANG
        )
        val faraid = FaraidCalculator.calculate(syncedInput)

        return EstateSummary(
            totalGrossOwnedEstate = grossOwnedDouble,
            totalNonOwnedExcluded = excluded.setScale(2, RoundingMode.HALF_UP).toDouble(),
            biayaJenazah = faraid.biayaJenazah,
            hutang = faraid.hutang,
            wasiatDiakui = faraid.wasiatDiakui,
            wasiatMelebihiSepertiga = faraid.wasiatMelebihiSepertiga,
            netDistributableEstate = faraid.hartaBersih,
            faraidResult = faraid
        )
    }

    /**
     * Expands audited [FaraidCalculator] shares into individual [HeirProfile] records while
     * preserving existing legal capacity and guardian metadata per heir.
     */
    fun syncFaraidTargets(tirkahCase: TirkahCase): TirkahCase {
        val summary = computeEstateSummary(tirkahCase)
        val existingByName = tirkahCase.heirProfiles.associateBy { it.displayName }

        val updatedProfiles = mutableListOf<HeirProfile>()
        for (share in summary.faraidResult.shares) {
            val cleanBaseName = share.heirName.replace(Regex("\\s*\\(\\d+\\s+orang\\)"), "").trim()
            val count = max(1, share.count)
            for (i in 1..count) {
                val label = if (count > 1) "$cleanBaseName $i" else cleanBaseName
                val prev = existingByName[label]
                val target = share.perPersonFraction.multiplyAmount(summary.netDistributableEstate)
                val exactTarget = BigDecimal.valueOf(target).setScale(2, RoundingMode.HALF_UP).toDouble()

                updatedProfiles += HeirProfile(
                    id = prev?.id ?: "heir_${cleanBaseName.lowercase().replace(Regex("[^a-z0-9]+"), "_")}_$i",
                    displayName = label,
                    relationLabel = cleanBaseName,
                    fraction = share.perPersonFraction,
                    dalil = share.reason,
                    legalCapacity = prev?.legalCapacity ?: LegalCapacity.CAKAP_HUKUM,
                    guardianName = prev?.guardianName ?: "",
                    targetEntitlement = exactTarget
                )
            }
        }

        return tirkahCase.copy(heirProfiles = updatedProfiles)
    }

    /**
     * Adds a new asset to the Tirkah inventory with audit logging and refreshed targets.
     */
    fun addAsset(
        tirkahCase: TirkahCase,
        asset: TirkahAsset,
        actor: String = "Pengguna",
        reason: String = "Penambahan aset inventaris Tirkah"
    ): Result<TirkahCase> {
        if (tirkahCase.isFinalized) {
            return Result.failure(IllegalStateException("Kasus sudah disahkan. Tidak dapat menambah aset ke pembagian yang sudah selesai."))
        }
        val normalizedAsset = asset.copy(
            ownershipPercentage = asset.ownershipPercentage.coerceIn(0.0, 100.0)
        )
        val updated = tirkahCase.copy(assets = tirkahCase.assets + normalizedAsset)
        val audited = AuditTrailManager.append(
            tirkahCase = updated,
            actor = actor,
            actionType = AuditActionType.ADD_ASSET,
            entityId = normalizedAsset.id,
            beforeData = "-",
            afterData = "${normalizedAsset.name} (${normalizedAsset.category.label}, kepemilikan ${normalizedAsset.ownershipPercentage}%, nilai efektif ${FormatUtils.formatAmount(normalizedAsset.effectiveEstateValue(), AssetType.UANG)})",
            reason = reason
        )
        return Result.success(syncFaraidTargets(audited))
    }

    /**
     * Updates partial ownership percentage of an asset (e.g., 50% joint marital property).
     */
    fun updateAssetOwnership(
        tirkahCase: TirkahCase,
        assetId: String,
        newOwnershipPercentage: Double,
        newOwnershipStatus: String,
        actor: String = "Pengguna",
        reason: String = "Pembaruan porsi kepemilikan pewaris"
    ): Result<TirkahCase> {
        if (tirkahCase.isFinalized) {
            return Result.failure(IllegalStateException("Kasus sudah disahkan dan terkunci."))
        }
        val oldAsset = tirkahCase.assets.firstOrNull { it.id == assetId }
            ?: return Result.failure(IllegalArgumentException("Aset tidak ditemukan"))

        val clamped = newOwnershipPercentage.coerceIn(0.0, 100.0)
        val newAsset = oldAsset.copy(
            ownershipPercentage = clamped,
            ownershipStatus = newOwnershipStatus.ifBlank { oldAsset.ownershipStatus }
        )
        val updated = tirkahCase.copy(
            assets = tirkahCase.assets.map { if (it.id == assetId) newAsset else it }
        )
        val audited = AuditTrailManager.append(
            tirkahCase = updated,
            actor = actor,
            actionType = AuditActionType.UPDATE_OWNERSHIP,
            entityId = assetId,
            beforeData = "${oldAsset.ownershipPercentage}% (${oldAsset.ownershipStatus})",
            afterData = "${newAsset.ownershipPercentage}% (${newAsset.ownershipStatus})",
            reason = reason
        )
        return Result.success(syncFaraidTargets(audited))
    }

    /**
     * MODE 1 & MODE 4: Assign an asset (full indivisible item or a specific portion of a divisible item)
     * to an heir, automatically tagging the appropriate Shafi'i Fiqh Qismah classification.
     */
    fun assignAssetToHeir(
        tirkahCase: TirkahCase,
        assetId: String,
        heirId: String,
        allocatedAmount: Double? = null,
        mode: DistributionMode = tirkahCase.distributionMode,
        actor: String = "Pengguna",
        reason: String = "Alokasi aset ke ahli waris"
    ): Result<TirkahCase> {
        if (tirkahCase.isFinalized) {
            return Result.failure(IllegalStateException("Kasus sudah disahkan dan tidak dapat diubah alokasinya."))
        }
        val synced = syncFaraidTargets(tirkahCase)
        val asset = synced.assets.firstOrNull { it.id == assetId }
            ?: return Result.failure(IllegalArgumentException("Aset tidak ditemukan"))
        val heir = synced.heirProfiles.firstOrNull { it.id == heirId }
            ?: return Result.failure(IllegalArgumentException("Ahli waris tidak ditemukan"))

        val effectiveValue = asset.effectiveEstateValue()
        val existingAllocations = synced.allocations.toMutableList()

        // If indivisible, remove any prior allocation of the same asset so one item isn't double-assigned
        val prevOwners = existingAllocations.filter { it.assetId == assetId }
        if (!asset.isDivisible) {
            existingAllocations.removeAll { it.assetId == assetId }
        } else {
            // For divisible assets, remove previous allocation to the SAME heir so we update cleanly
            existingAllocations.removeAll { it.assetId == assetId && it.heirId == heirId }
        }

        val alreadyAllocatedOthers = existingAllocations
            .filter { it.assetId == assetId }
            .sumOf { it.allocatedAmount }
        val remainingAvailable = max(0.0, effectiveValue - alreadyAllocatedOthers)

        val finalAmount = if (asset.isDivisible && allocatedAmount != null) {
            allocatedAmount.coerceIn(0.0, remainingAvailable)
        } else {
            if (asset.isDivisible) remainingAvailable else effectiveValue
        }

        val portionPct = if (effectiveValue > 0.0) {
            (finalAmount / effectiveValue) * 100.0
        } else 100.0

        val mechanism = classifyFiqhMechanism(
            asset = asset,
            mode = mode,
            heir = heir,
            allAssets = synced.assets
        )
        val explanation = buildAllocationExplanation(asset, heir, finalAmount, mechanism)

        if (finalAmount > 0.0) {
            existingAllocations += AssetAllocationItem(
                assetId = assetId,
                heirId = heirId,
                allocatedAmount = BigDecimal.valueOf(finalAmount).setScale(2, RoundingMode.HALF_UP).toDouble(),
                sharePortionPercent = BigDecimal.valueOf(portionPct).setScale(2, RoundingMode.HALF_UP).toDouble(),
                mechanism = mechanism,
                explanation = explanation
            )
        }

        val updatedAssets = synced.assets.map { a ->
            if (a.id == assetId && a.status != AssetStatus.DIJUAL) {
                val hasAlloc = existingAllocations.any { it.assetId == assetId }
                a.copy(status = if (hasAlloc) AssetStatus.DIALOKASIKAN else AssetStatus.BELUM_DIBAGIKAN)
            } else a
        }

        val beforeDesc = if (prevOwners.isEmpty()) "Belum dialokasikan" else {
            prevOwners.joinToString(", ") { alloc ->
                val name = synced.heirProfiles.firstOrNull { it.id == alloc.heirId }?.displayName ?: alloc.heirId
                "$name (${FormatUtils.formatAmount(alloc.allocatedAmount, AssetType.UANG)})"
            }
        }
        val afterDesc = "${heir.displayName} (${FormatUtils.formatAmount(finalAmount, AssetType.UANG)}) — ${mechanism.label}"

        val nextCase = synced.copy(
            distributionMode = mode,
            assets = updatedAssets,
            allocations = existingAllocations,
            lifecycleStatus = if (synced.lifecycleStatus == CaseLifecycleStatus.VALUATION_LOCKED) {
                CaseLifecycleStatus.ALLOCATED
            } else synced.lifecycleStatus
        )
        return Result.success(
            AuditTrailManager.append(
                tirkahCase = nextCase,
                actor = actor,
                actionType = AuditActionType.CHANGE_ALLOCATION,
                entityId = assetId,
                beforeData = beforeDesc,
                afterData = afterDesc,
                reason = reason
            )
        )
    }

    /**
     * MODE 2: Combinatorial optimization recommending asset allocation closest to Faraid targets.
     * Uses exact Branch-and-Bound for <= 12 indivisible assets, falling back to Best-Fit + Local Swap.
     * Divisible assets (cash, gold, etc.) are then distributed to minimize remaining shortfalls.
     *
     * IMPORTANT: Explicitly labeled as a technical recommendation requiring mutual heir approval.
     */
    fun generateAutoRecommendation(tirkahCase: TirkahCase): AutoRecommendationResult {
        val synced = syncFaraidTargets(tirkahCase)
        val heirs = synced.heirProfiles
        if (heirs.isEmpty() || synced.assets.isEmpty()) {
            return AutoRecommendationResult(
                recommendedAllocations = emptyList(),
                totalAbsoluteDeviation = 0.0,
                disclaimer = "Rekomendasi teknis — bukan putusan hukum. Memerlukan persetujuan seluruh ahli waris."
            )
        }

        val activeAssets = synced.assets.filter { it.effectiveEstateValue() > 0.0 }
        val indivisible = activeAssets.filter { !it.isDivisible && it.status != AssetStatus.DIJUAL }
            .sortedByDescending { it.effectiveEstateValue() }
        val divisible = activeAssets.filter { it.isDivisible || it.status == AssetStatus.DIJUAL }

        val targets = heirs.map { it.targetEntitlement }.toDoubleArray()
        val assignedValues = DoubleArray(heirs.size) { 0.0 }
        val indivisibleAssignment = IntArray(indivisible.size) { -1 }

        // Step A: Optimize indivisible items
        if (indivisible.isNotEmpty()) {
            if (indivisible.size <= 12 && heirs.size <= 6) {
                val values = indivisible.map { it.effectiveEstateValue() }.toDoubleArray()
                val divisibleTotal = divisible.sumOf { it.effectiveEstateValue() }
                val bestAssign = IntArray(indivisible.size) { 0 }
                var bestScore = Double.POSITIVE_INFINITY
                val currentAssign = IntArray(indivisible.size)
                val currentSums = DoubleArray(heirs.size)

                fun search(idx: Int) {
                    if (idx == indivisible.size) {
                        // Penalize overshooting target (since divisible cash can only cover shortfalls, not excesses!)
                        var excessPenalty = 0.0
                        var shortfallTotal = 0.0
                        for (h in heirs.indices) {
                            val diff = currentSums[h] - targets[h]
                            if (diff > 0) excessPenalty += diff * 2.0 else shortfallTotal += -diff
                        }
                        val residualShortfall = abs(shortfallTotal - divisibleTotal)
                        val score = excessPenalty + residualShortfall
                        if (score < bestScore) {
                            bestScore = score
                            currentAssign.copyInto(bestAssign)
                        }
                        return
                    }
                    val itemVal = values[idx]
                    for (h in heirs.indices) {
                        currentAssign[idx] = h
                        currentSums[h] += itemVal
                        // Simple branch-and-bound pruning on excess
                        var currentExcess = 0.0
                        for (k in heirs.indices) {
                            val d = currentSums[k] - targets[k]
                            if (d > 0) currentExcess += d * 2.0
                        }
                        if (currentExcess < bestScore) {
                            search(idx + 1)
                        }
                        currentSums[h] -= itemVal
                    }
                }
                search(0)
                bestAssign.copyInto(indivisibleAssignment)
                for (i in indivisible.indices) {
                    assignedValues[indivisibleAssignment[i]] += values[i]
                }
            } else {
                // Greedy Best-Fit Decreasing for larger inventories
                for (i in indivisible.indices) {
                    val itemVal = indivisible[i].effectiveEstateValue()
                    var bestHeir = 0
                    var bestDiff = Double.POSITIVE_INFINITY
                    for (h in heirs.indices) {
                        val remainingNeed = targets[h] - assignedValues[h]
                        val score = abs(remainingNeed - itemVal) + if (itemVal > remainingNeed) (itemVal - remainingNeed) else 0.0
                        if (score < bestDiff) {
                            bestDiff = score
                            bestHeir = h
                        }
                    }
                    indivisibleAssignment[i] = bestHeir
                    assignedValues[bestHeir] += itemVal
                }
            }
        }

        val recommendations = mutableListOf<AssetAllocationItem>()

        // Add indivisible allocations
        for (i in indivisible.indices) {
            val asset = indivisible[i]
            val heir = heirs[indivisibleAssignment[i]]
            val amt = asset.effectiveEstateValue()
            val mech = classifyFiqhMechanism(asset, DistributionMode.AUTO_RECOMMENDED, heir, synced.assets)
            recommendations += AssetAllocationItem(
                assetId = asset.id,
                heirId = heir.id,
                allocatedAmount = BigDecimal.valueOf(amt).setScale(2, RoundingMode.HALF_UP).toDouble(),
                sharePortionPercent = 100.0,
                mechanism = mech,
                explanation = buildAllocationExplanation(asset, heir, amt, mech)
            )
        }

        // Step B: Distribute divisible assets (cash, gold, sold proceeds) to cover shortfalls proportionally
        for (asset in divisible) {
            val pool = asset.effectiveEstateValue()
            if (pool <= 0.0) continue

            val needs = DoubleArray(heirs.size) { h -> max(0.0, targets[h] - assignedValues[h]) }
            val totalNeed = needs.sum()

            var distributed = 0.0
            for (h in heirs.indices) {
                val share = when {
                    totalNeed > 0.01 -> {
                        if (h == heirs.lastIndex && totalNeed <= pool) {
                            min(needs[h], max(0.0, pool - distributed))
                        } else {
                            min(needs[h], pool * (needs[h] / totalNeed))
                        }
                    }
                    else -> {
                        // All targets already met (or only divisible assets exist) -> exact Faraid fraction!
                        heirs[h].fraction.multiplyAmount(pool)
                    }
                }
                val roundedShare = BigDecimal.valueOf(share).setScale(2, RoundingMode.HALF_UP).toDouble()
                if (roundedShare > 0.0) {
                    distributed += roundedShare
                    assignedValues[h] += roundedShare
                    val pct = if (pool > 0.0) (roundedShare / pool) * 100.0 else 0.0
                    val mech = if (asset.status == AssetStatus.DIJUAL) {
                        FiqhQismahMechanism.PENJUALAN_ASET
                    } else if (indivisible.isEmpty() && divisible.all { it.category == asset.category }) {
                        FiqhQismahMechanism.QISMAH_AL_IFRAZ
                    } else {
                        FiqhQismahMechanism.QISMAH_AT_TADIL
                    }
                    recommendations += AssetAllocationItem(
                        assetId = asset.id,
                        heirId = heirs[h].id,
                        allocatedAmount = roundedShare,
                        sharePortionPercent = BigDecimal.valueOf(pct).setScale(2, RoundingMode.HALF_UP).toDouble(),
                        mechanism = mech,
                        explanation = buildAllocationExplanation(asset, heirs[h], roundedShare, mech)
                    )
                }
            }

            // If surplus cash remains after filling shortfalls (e.g. gross > net due to deductions), allocate remaining by Faraid
            val leftover = pool - distributed
            if (leftover > 1.0 && totalNeed > 0.01) {
                for (h in heirs.indices) {
                    val extra = BigDecimal.valueOf(heirs[h].fraction.multiplyAmount(leftover))
                        .setScale(2, RoundingMode.HALF_UP).toDouble()
                    if (extra > 0.0) {
                        assignedValues[h] += extra
                        val existingIdx = recommendations.indexOfFirst { it.assetId == asset.id && it.heirId == heirs[h].id }
                        if (existingIdx >= 0) {
                            val prev = recommendations[existingIdx]
                            val newAmt = BigDecimal.valueOf(prev.allocatedAmount + extra).setScale(2, RoundingMode.HALF_UP).toDouble()
                            recommendations[existingIdx] = prev.copy(
                                allocatedAmount = newAmt,
                                sharePortionPercent = BigDecimal.valueOf((newAmt / pool) * 100.0).setScale(2, RoundingMode.HALF_UP).toDouble()
                            )
                        } else {
                            recommendations += AssetAllocationItem(
                                assetId = asset.id,
                                heirId = heirs[h].id,
                                allocatedAmount = extra,
                                sharePortionPercent = BigDecimal.valueOf((extra / pool) * 100.0).setScale(2, RoundingMode.HALF_UP).toDouble(),
                                mechanism = FiqhQismahMechanism.QISMAH_AL_IFRAZ,
                                explanation = buildAllocationExplanation(asset, heirs[h], extra, FiqhQismahMechanism.QISMAH_AL_IFRAZ)
                            )
                        }
                    }
                }
            }
        }

        val totalDeviation = heirs.indices.sumOf { h -> abs(assignedValues[h] - targets[h]) }
        return AutoRecommendationResult(
            recommendedAllocations = recommendations,
            totalAbsoluteDeviation = BigDecimal.valueOf(totalDeviation).setScale(2, RoundingMode.HALF_UP).toDouble(),
            disclaimer = "Hasil ini adalah rekomendasi teknis untuk mendekati nilai hak faraid, BUKAN putusan hukum. Sahnya pembagian tetap memerlukan persetujuan sukarela (Taradhi) para ahli waris."
        )
    }

    /**
     * Applies Mode 2 recommendation onto the case with audit trail.
     */
    fun applyAutoRecommendation(
        tirkahCase: TirkahCase,
        actor: String = "Pengguna",
        reason: String = "Menerapkan rekomendasi distribusi otomatis (Mode 2)"
    ): Result<TirkahCase> {
        if (tirkahCase.isFinalized) {
            return Result.failure(IllegalStateException("Kasus sudah disahkan dan terkunci."))
        }
        val synced = syncFaraidTargets(tirkahCase)
        val rec = generateAutoRecommendation(synced)
        val allocatedIds = rec.recommendedAllocations.map { it.assetId }.toSet()
        val updatedAssets = synced.assets.map { a ->
            if (a.id in allocatedIds && a.status != AssetStatus.DIJUAL) {
                a.copy(status = AssetStatus.DIALOKASIKAN)
            } else a
        }
        val nextCase = synced.copy(
            distributionMode = DistributionMode.AUTO_RECOMMENDED,
            assets = updatedAssets,
            allocations = rec.recommendedAllocations,
            lifecycleStatus = if (synced.lifecycleStatus == CaseLifecycleStatus.VALUATION_LOCKED) {
                CaseLifecycleStatus.ALLOCATED
            } else synced.lifecycleStatus
        )
        return Result.success(
            AuditTrailManager.append(
                tirkahCase = nextCase,
                actor = actor,
                actionType = AuditActionType.CHANGE_ALLOCATION,
                entityId = synced.id,
                beforeData = "${synced.allocations.size} alokasi sebelumnya",
                afterData = "${rec.recommendedAllocations.size} alokasi rekomendasi otomatis (deviasi total ${FormatUtils.formatAmount(rec.totalAbsoluteDeviation, AssetType.UANG)})",
                reason = reason
            )
        )
    }

    /**
     * MODE 3: Marks an asset as sold, records net sale proceeds, and allocates proceeds
     * strictly by exact Faraid Fraction to every heir.
     */
    fun sellAssetAndDistributeProceeds(
        tirkahCase: TirkahCase,
        assetId: String,
        netSaleProceeds: Double,
        actor: String = "Pengguna",
        reason: String = "Penjualan aset (Mode 3) dan distribusi hasil bersih sesuai Faraid"
    ): Result<TirkahCase> {
        if (tirkahCase.isFinalized) {
            return Result.failure(IllegalStateException("Kasus sudah disahkan dan terkunci."))
        }
        if (netSaleProceeds < 0.0) {
            return Result.failure(IllegalArgumentException("Hasil penjualan bersih tidak boleh negatif"))
        }
        val oldAsset = tirkahCase.assets.firstOrNull { it.id == assetId }
            ?: return Result.failure(IllegalArgumentException("Aset tidak ditemukan"))

        val soldAsset = oldAsset.copy(
            status = AssetStatus.DIJUAL,
            saleNetProceeds = netSaleProceeds,
            isDivisible = true
        )
        val updatedAssets = tirkahCase.assets.map { if (it.id == assetId) soldAsset else it }
        val synced = syncFaraidTargets(tirkahCase.copy(assets = updatedAssets))

        // Distribute the owned portion of net sale proceeds strictly by exact Faraid fraction
        val ownedProceeds = soldAsset.effectiveEstateValue()
        val remainingAllocations = synced.allocations.filterNot { it.assetId == assetId }.toMutableList()

        for (heir in synced.heirProfiles) {
            val amount = BigDecimal.valueOf(heir.fraction.multiplyAmount(ownedProceeds))
                .setScale(2, RoundingMode.HALF_UP).toDouble()
            val pct = heir.fraction.toPercentage()
            remainingAllocations += AssetAllocationItem(
                assetId = assetId,
                heirId = heir.id,
                allocatedAmount = amount,
                sharePortionPercent = BigDecimal.valueOf(pct).setScale(2, RoundingMode.HALF_UP).toDouble(),
                mechanism = FiqhQismahMechanism.PENJUALAN_ASET,
                explanation = "Hasil penjualan bersih ${soldAsset.name} (${FormatUtils.formatAmount(ownedProceeds, AssetType.UANG)}) dibagikan langsung sesuai hak faraid ${heir.fraction.toDisplayString()}."
            )
        }

        val nextCase = synced.copy(
            distributionMode = DistributionMode.ASSET_SALE,
            allocations = remainingAllocations
        )
        return Result.success(
            AuditTrailManager.append(
                tirkahCase = nextCase,
                actor = actor,
                actionType = AuditActionType.SELL_ASSET,
                entityId = assetId,
                beforeData = "${oldAsset.name} (${oldAsset.status.label}, estimasi ${FormatUtils.formatAmount(oldAsset.effectiveEstateValue(), AssetType.UANG)})",
                afterData = "${soldAsset.name} (DIJUAL, hasil bersih ${FormatUtils.formatAmount(netSaleProceeds, AssetType.UANG)}, porsi pewaris ${FormatUtils.formatAmount(ownedProceeds, AssetType.UANG)})",
                reason = reason
            )
        )
    }

    private fun classifyFiqhMechanism(
        asset: TirkahAsset,
        mode: DistributionMode,
        heir: HeirProfile,
        allAssets: List<TirkahAsset>
    ): FiqhQismahMechanism {
        if (asset.status == AssetStatus.DIJUAL || mode == DistributionMode.ASSET_SALE) {
            return FiqhQismahMechanism.PENJUALAN_ASET
        }
        if (heir.requiresGuardianProtection && mode == DistributionMode.TARADHI_AGREEMENT) {
            return FiqhQismahMechanism.PERLU_VERIFIKASI_FIKIH
        }
        val categories = allAssets.map { it.category }.toSet()
        return when {
            categories.size == 1 && asset.isDivisible -> FiqhQismahMechanism.QISMAH_AL_IFRAZ
            mode == DistributionMode.TARADHI_AGREEMENT -> FiqhQismahMechanism.TARADHI_TAKHARUJ
            categories.size == 1 && !asset.isDivisible -> FiqhQismahMechanism.QISMAH_AT_TADIL
            else -> FiqhQismahMechanism.TARADHI_TAKHARUJ
        }
    }

    private fun buildAllocationExplanation(
        asset: TirkahAsset,
        heir: HeirProfile,
        amount: Double,
        mechanism: FiqhQismahMechanism
    ): String {
        val partialNote = if (asset.ownershipPercentage < 100.0) {
            " (porsi milik pewaris ${FormatUtils.formatSmartNumber(asset.ownershipPercentage)}%)"
        } else ""
        return "${heir.displayName} (hak faraid ${heir.fraction.toDisplayString()}) menerima ${asset.name}$partialNote senilai ${FormatUtils.formatAmount(amount, AssetType.UANG)} melalui mekanisme ${mechanism.label}."
    }
}
