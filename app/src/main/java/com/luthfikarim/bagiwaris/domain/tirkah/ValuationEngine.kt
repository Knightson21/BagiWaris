package com.luthfikarim.bagiwaris.domain.tirkah

import com.luthfikarim.bagiwaris.domain.FormatUtils
import com.luthfikarim.bagiwaris.domain.AssetType
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Asset Valuation & Price Fluctuation Engine (Taqwim).
 *
 * Key Sharia & accounting guarantees:
 * 1. Never mutates historical snapshots; every new price is appended as a new snapshot.
 * 2. Enforces single reference valuation date across a division unless an explicit exception is recorded.
 * 3. Before finalization: price changes update shared estate estimates (if locked, surfaces warning without silent overwrite).
 * 4. After finalization (FINALIZED / Tamlik): price changes belong strictly to each owner; NEVER triggers retroactive re-division.
 */
object ValuationEngine {

    const val SIGNIFICANT_CHANGE_THRESHOLD_PERCENT = 10.0

    data class PriceComparison(
        val assetId: String,
        val assetName: String,
        val fromDate: String,
        val toDate: String,
        val previousValue: Double,
        val currentValue: Double,
        val deltaAmount: Double,
        val deltaPercent: Double,
        val isSignificant: Boolean
    )

    data class PriceSimulationResult(
        val assetId: String,
        val assetName: String,
        val oldEffectiveValue: Double,
        val newEffectiveValue: Double,
        val oldNetEstate: Double,
        val newNetEstate: Double,
        val deltaPercent: Double,
        val isSignificantChange: Boolean,
        val isPostFinalization: Boolean,
        val warningMessage: String?,
        val heirImpacts: List<HeirPriceImpact>
    )

    data class HeirPriceImpact(
        val heirId: String,
        val heirName: String,
        val oldTargetAmount: Double,
        val newTargetAmount: Double,
        val deltaAmount: Double
    )

    data class DateConsistencyCheck(
        val referenceDate: String,
        val mismatchedAssets: List<TirkahAsset>,
        val hasExceptionNote: Boolean
    ) {
        val isConsistent: Boolean get() = mismatchedAssets.isEmpty() || hasExceptionNote
    }

    /**
     * Adds an immutable valuation snapshot (manual or aggregated from multiple appraiser quotes).
     * If case is FINALIZED, rejects modifying shared valuation (asset risk/gain belongs to recipient).
     */
    fun addValuationSnapshot(
        tirkahCase: TirkahCase,
        assetId: String,
        valuationDate: String,
        manualMarketValue: Double?,
        source: String,
        appraiserIdentity: String,
        quotes: List<AppraiserQuote> = emptyList(),
        notes: String = "",
        actor: String = "Pengguna",
        reason: String = "Penilaian aset baru"
    ): Result<TirkahCase> {
        if (tirkahCase.isFinalized) {
            return Result.failure(
                IllegalStateException(
                    "Pembagian sudah disahkan (Tamlik). Perubahan harga setelah serah terima menjadi risiko/keuntungan masing-masing penerima dan tidak boleh mengubah pembagian secara retroaktif."
                )
            )
        }

        val asset = tirkahCase.assets.firstOrNull { it.id == assetId }
            ?: return Result.failure(IllegalArgumentException("Aset tidak ditemukan"))

        if (tirkahCase.isValuationLocked && reason.isBlank()) {
            return Result.failure(
                IllegalStateException("Valuasi sudah dikunci. Revaluasi memerlukan alasan tertulis yang tercatat di audit trail.")
            )
        }

        val computedMarketValue = when {
            manualMarketValue != null && manualMarketValue >= 0.0 -> manualMarketValue
            quotes.isNotEmpty() -> averageQuoteValue(quotes)
            else -> return Result.failure(IllegalArgumentException("Nilai pasar atau penawaran penilai harus diisi"))
        }

        val previousSnapshot = asset.latestValuation
        val newSnapshot = ValuationSnapshot(
            valuationDate = valuationDate.ifBlank { tirkahCase.referenceValuationDate },
            estimatedValue = if (quotes.isNotEmpty()) averageQuoteValue(quotes) else computedMarketValue,
            marketValue = computedMarketValue,
            source = source.ifBlank { if (quotes.isNotEmpty()) "Rata-rata ${quotes.size} Penilai" else "Input Manual" },
            appraiserIdentity = appraiserIdentity.ifBlank {
                quotes.joinToString(", ") { it.appraiserName }.ifBlank { actor }
            },
            quotes = quotes,
            approvalStatus = ValuationApprovalStatus.BELUM_DISEPAKATI,
            isLocked = false,
            notes = notes
        )

        val updatedAsset = asset.copy(valuations = asset.valuations + newSnapshot)
        val updatedAssets = tirkahCase.assets.map { if (it.id == assetId) updatedAsset else it }

        // If valuation was previously locked, revaluing opens it back to DRAFT so heirs must re-approve!
        val nextLifecycle = if (tirkahCase.isValuationLocked) {
            CaseLifecycleStatus.DRAFT
        } else {
            tirkahCase.lifecycleStatus
        }

        val action = if (tirkahCase.isValuationLocked) AuditActionType.REVALUE_ASSET else AuditActionType.ADD_VALUATION
        val beforeStr = previousSnapshot?.let {
            "${FormatUtils.formatAmount(it.marketValue, AssetType.UANG)} (${it.valuationDate})"
        } ?: "Belum dinilai"
        val afterStr = "${FormatUtils.formatAmount(newSnapshot.marketValue, AssetType.UANG)} (${newSnapshot.valuationDate})"

        val nextCase = tirkahCase.copy(
            assets = updatedAssets,
            lifecycleStatus = nextLifecycle
        )
        val audited = AuditTrailManager.append(
            tirkahCase = nextCase,
            actor = actor,
            actionType = action,
            entityId = assetId,
            beforeData = beforeStr,
            afterData = afterStr,
            reason = reason
        )
        return Result.success(AssetAllocationEngine.syncFaraidTargets(audited))
    }

    /**
     * Averages multiple appraiser quotes cleanly with BigDecimal.
     */
    fun averageQuoteValue(quotes: List<AppraiserQuote>): Double {
        if (quotes.isEmpty()) return 0.0
        val sum = quotes.fold(BigDecimal.ZERO) { acc, q -> acc + BigDecimal.valueOf(q.estimatedTotalValue.coerceAtLeast(0.0)) }
        return sum.divide(BigDecimal.valueOf(quotes.size.toLong()), 2, RoundingMode.HALF_UP).toDouble()
    }

    /**
     * Locks valuation across all assets once heirs agree (no unagreed rejection present).
     */
    fun lockValuation(
        tirkahCase: TirkahCase,
        actor: String = "Pengguna",
        reason: String = "Penguncian valuasi berdasarkan kesepakatan"
    ): Result<TirkahCase> {
        if (tirkahCase.isFinalized) {
            return Result.failure(IllegalStateException("Kasus sudah disahkan."))
        }

        val hasValuationRejection = tirkahCase.approvals.any {
            it.stage == ApprovalStage.VALUATION &&
                (it.decision == ApprovalDecision.OBJECTED || it.decision == ApprovalDecision.REVISION_REQUESTED)
        }
        if (hasValuationRejection) {
            return Result.failure(
                IllegalStateException("Valuasi tidak dapat dikunci karena masih ada ahli waris yang menolak/mengajukan keberatan valuasi.")
            )
        }

        val lockedAssets = tirkahCase.assets.map { asset ->
            val snaps = asset.valuations.mapIndexed { idx, snap ->
                if (idx == asset.valuations.lastIndex) {
                    snap.copy(isLocked = true, approvalStatus = ValuationApprovalStatus.DISEPAKATI)
                } else snap
            }
            asset.copy(valuations = snaps)
        }

        val updated = tirkahCase.copy(
            assets = lockedAssets,
            lifecycleStatus = CaseLifecycleStatus.VALUATION_LOCKED
        )
        return Result.success(
            AuditTrailManager.append(
                tirkahCase = updated,
                actor = actor,
                actionType = AuditActionType.LOCK_VALUATION,
                entityId = tirkahCase.id,
                beforeData = tirkahCase.lifecycleStatus.label,
                afterData = CaseLifecycleStatus.VALUATION_LOCKED.label,
                reason = reason
            )
        )
    }

    /**
     * Compares an asset's valuation across two snapshots (or latest vs previous).
     */
    fun compareLatestChange(asset: TirkahAsset): PriceComparison? {
        if (asset.valuations.size < 2) return null
        val prev = asset.valuations[asset.valuations.size - 2]
        val curr = asset.valuations.last()
        return compareBetween(asset, prev, curr)
    }

    fun compareBetweenDates(
        asset: TirkahAsset,
        fromDate: String,
        toDate: String
    ): PriceComparison? {
        val fromSnap = asset.valuations.lastOrNull { it.valuationDate == fromDate } ?: return null
        val toSnap = asset.valuations.lastOrNull { it.valuationDate == toDate } ?: return null
        return compareBetween(asset, fromSnap, toSnap)
    }

    private fun compareBetween(
        asset: TirkahAsset,
        prev: ValuationSnapshot,
        curr: ValuationSnapshot
    ): PriceComparison {
        val delta = curr.marketValue - prev.marketValue
        val pct = if (prev.marketValue > 0.0) (delta / prev.marketValue) * 100.0 else 0.0
        return PriceComparison(
            assetId = asset.id,
            assetName = asset.name,
            fromDate = prev.valuationDate,
            toDate = curr.valuationDate,
            previousValue = prev.marketValue,
            currentValue = curr.marketValue,
            deltaAmount = delta,
            deltaPercent = pct,
            isSignificant = abs(pct) >= SIGNIFICANT_CHANGE_THRESHOLD_PERCENT
        )
    }

    /**
     * Checks that all assets share the single case reference valuation date unless an exception is documented.
     */
    fun checkSingleValuationDate(tirkahCase: TirkahCase): DateConsistencyCheck {
        val mismatched = tirkahCase.assets.filter { asset ->
            val latest = asset.latestValuation
            latest != null && latest.valuationDate != tirkahCase.referenceValuationDate
        }
        return DateConsistencyCheck(
            referenceDate = tirkahCase.referenceValuationDate,
            mismatchedAssets = mismatched,
            hasExceptionNote = tirkahCase.valuationDateExceptionNote.isNotBlank()
        )
    }

    /**
     * Simulates impact of a market price fluctuation on every heir's entitlement WITHOUT mutating the case.
     * Respects post-finalization (Tamlik) immutability and locked-valuation warnings.
     */
    fun simulatePriceChange(
        tirkahCase: TirkahCase,
        assetId: String,
        simulatedGrossMarketValue: Double
    ): PriceSimulationResult {
        val asset = tirkahCase.assets.first { it.id == assetId }
        val oldEffective = asset.effectiveEstateValue()
        val newEffective = BigDecimal.valueOf(simulatedGrossMarketValue.coerceAtLeast(0.0))
            .multiply(BigDecimal.valueOf(asset.ownershipPercentage.coerceIn(0.0, 100.0)))
            .divide(BigDecimal.valueOf(100L), 4, RoundingMode.HALF_UP)
            .toDouble()

        val oldSummary = AssetAllocationEngine.computeEstateSummary(tirkahCase)
        val deltaPct = if (oldEffective > 0.0) ((newEffective - oldEffective) / oldEffective) * 100.0 else 0.0
        val significant = abs(deltaPct) >= SIGNIFICANT_CHANGE_THRESHOLD_PERCENT

        // After finalization: ownership already transferred (Tamlik) -> NO retroactive change to other heirs!
        if (tirkahCase.isFinalized) {
            val recipientIds = tirkahCase.allocations
                .filter { it.assetId == assetId }
                .map { it.heirId }
                .toSet()
            val impacts = tirkahCase.heirProfiles.map { heir ->
                val delta = if (heir.id in recipientIds) newEffective - oldEffective else 0.0
                HeirPriceImpact(
                    heirId = heir.id,
                    heirName = heir.displayName,
                    oldTargetAmount = heir.targetEntitlement,
                    newTargetAmount = heir.targetEntitlement, // Entitlement DOES NOT change retroactively!
                    deltaAmount = delta
                )
            }
            return PriceSimulationResult(
                assetId = assetId,
                assetName = asset.name,
                oldEffectiveValue = oldEffective,
                newEffectiveValue = newEffective,
                oldNetEstate = oldSummary.netDistributableEstate,
                newNetEstate = oldSummary.netDistributableEstate,
                deltaPercent = deltaPct,
                isSignificantChange = significant,
                isPostFinalization = true,
                warningMessage = "Pembagian telah sah & diserahterimakan (Tamlik). Perubahan harga aset sepenuhnya menjadi risiko/keuntungan pemilik penerima aset tersebut dan tidak mengubah hak ahli waris lain.",
                heirImpacts = impacts
            )
        }

        // Before finalization: simulate impact on shared estate & every heir's target entitlement
        val simulatedAsset = asset.copy(
            valuations = asset.valuations + ValuationSnapshot(
                valuationDate = tirkahCase.referenceValuationDate,
                estimatedValue = simulatedGrossMarketValue,
                marketValue = simulatedGrossMarketValue,
                source = "Simulasi Fluktuasi",
                appraiserIdentity = "Simulasi"
            )
        )
        val simulatedCase = AssetAllocationEngine.syncFaraidTargets(
            tirkahCase.copy(assets = tirkahCase.assets.map { if (it.id == assetId) simulatedAsset else it })
        )
        val newSummary = AssetAllocationEngine.computeEstateSummary(simulatedCase)

        val impacts = tirkahCase.heirProfiles.map { oldHeir ->
            val newHeir = simulatedCase.heirProfiles.firstOrNull { it.id == oldHeir.id }
            val newTarget = newHeir?.targetEntitlement ?: oldHeir.targetEntitlement
            HeirPriceImpact(
                heirId = oldHeir.id,
                heirName = oldHeir.displayName,
                oldTargetAmount = oldHeir.targetEntitlement,
                newTargetAmount = newTarget,
                deltaAmount = newTarget - oldHeir.targetEntitlement
            )
        }

        val warning = when {
            tirkahCase.isValuationLocked && significant ->
                "PERINGATAN: Valuasi sebelumnya sudah dikunci, namun harga pasar berubah signifikan (${FormatUtils.formatPercentage(deltaPct)}). Perubahan ini hanya bersifat informasi; revaluasi memerlukan persetujuan ulang & catatan audit."
            tirkahCase.isValuationLocked ->
                "Valuasi sudah dikunci. Simulasi ini hanya bersifat informasi dan tidak mengubah kesepakatan secara diam-diam."
            significant ->
                "Peringatan Fluktuasi Signifikan (${FormatUtils.formatPercentage(deltaPct)}): Disarankan memperbarui snapshot valuasi sebelum pembagian disahkan."
            else -> null
        }

        return PriceSimulationResult(
            assetId = assetId,
            assetName = asset.name,
            oldEffectiveValue = oldEffective,
            newEffectiveValue = newEffective,
            oldNetEstate = oldSummary.netDistributableEstate,
            newNetEstate = newSummary.netDistributableEstate,
            deltaPercent = deltaPct,
            isSignificantChange = significant,
            isPostFinalization = false,
            warningMessage = warning,
            heirImpacts = impacts
        )
    }
}
