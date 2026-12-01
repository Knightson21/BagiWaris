package com.luthfikarim.bagiwaris.domain.tirkah

import com.luthfikarim.bagiwaris.domain.AssetType
import com.luthfikarim.bagiwaris.domain.FormatUtils
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Equalization, Compensation, Approval, & Minor/Incapacitated Heir Protection Engine.
 *
 * Shafi'i Fiqh safeguards enforced:
 * 1. Qismah ar-Radd / compensation NEVER imposes unilateral debt on an heir without explicit dual consent.
 * 2. Any valuation or allocation objection (OBJECTED / REVISION_REQUESTED) blocks finalization.
 * 3. Guardian of a minor (Qashir) or incapacitated heir (Mahjur 'Alaih) CANNOT reduce the heir's
 *    Faraid entitlement; any shortfall triggers a hard warning and blocks automatic finalization.
 */
object EqualizationEngine {

    private const val BALANCE_TOLERANCE_RUPIAH = 1.0

    data class HeirBalanceReport(
        val heir: HeirProfile,
        val allocatedItems: List<AssetAllocationItem>,
        val targetEntitlement: Double,
        val receivedAssetsValue: Double,
        val agreedCompensationIn: Double,
        val agreedCompensationOut: Double,
        val pendingCompensationIn: Double,
        val pendingCompensationOut: Double,
        val rawDifference: Double,     // receivedAssetsValue - targetEntitlement
        val netDifference: Double,     // (receivedAssetsValue + agreedIn - agreedOut) - targetEntitlement
        val status: BalanceStatus,
        val minorProtectionViolated: Boolean,
        val suggestedMethods: List<CompensationMethod>,
        val explanation: String
    )

    data class CaseEqualizationSummary(
        val heirReports: List<HeirBalanceReport>,
        val unallocatedAssets: List<TirkahAsset>,
        val totalUnallocatedValue: Double,
        val hasAnyImbalance: Boolean,
        val hasAnyRejection: Boolean,
        val hasMinorProtectionViolation: Boolean,
        val canFinalize: Boolean,
        val blockingReasons: List<String>,
        val fiqhWarnings: List<String>
    )

    fun evaluate(tirkahCase: TirkahCase): CaseEqualizationSummary {
        val synced = AssetAllocationEngine.syncFaraidTargets(tirkahCase)
        val hasValuationRejection = synced.approvals.any {
            it.stage == ApprovalStage.VALUATION &&
                (it.decision == ApprovalDecision.OBJECTED || it.decision == ApprovalDecision.REVISION_REQUESTED)
        }
        val hasAllocationRejection = synced.approvals.any {
            it.stage == ApprovalStage.ALLOCATION &&
                (it.decision == ApprovalDecision.OBJECTED || it.decision == ApprovalDecision.REVISION_REQUESTED)
        }
        val hasAnyRejection = synced.approvals.any {
            it.decision == ApprovalDecision.OBJECTED || it.decision == ApprovalDecision.REVISION_REQUESTED
        }

        val reports = mutableListOf<HeirBalanceReport>()
        val fiqhWarnings = mutableListOf<String>()
        val blockingReasons = mutableListOf<String>()

        // Single valuation date check
        val dateCheck = ValuationEngine.checkSingleValuationDate(synced)
        if (!dateCheck.isConsistent) {
            fiqhWarnings += "Terdapat ${dateCheck.mismatchedAssets.size} aset dengan tanggal valuasi berbeda dari tanggal acuan (${dateCheck.referenceDate}). Catat alasan pengecualian yang disetujui para pihak."
        }

        for (heir in synced.heirProfiles) {
            val items = synced.allocations.filter { it.heirId == heir.id }
            val received = items.fold(BigDecimal.ZERO) { acc, i -> acc + BigDecimal.valueOf(i.allocatedAmount) }
            val target = BigDecimal.valueOf(heir.targetEntitlement)

            val agreedIn = synced.compensations
                .filter { it.toHeirId == heir.id && it.isMutuallyAgreed }
                .fold(BigDecimal.ZERO) { acc, c -> acc + BigDecimal.valueOf(c.amount) }
            val agreedOut = synced.compensations
                .filter { it.fromHeirId == heir.id && it.isMutuallyAgreed }
                .fold(BigDecimal.ZERO) { acc, c -> acc + BigDecimal.valueOf(c.amount) }

            val pendingIn = synced.compensations
                .filter { it.toHeirId == heir.id && !it.isMutuallyAgreed }
                .fold(BigDecimal.ZERO) { acc, c -> acc + BigDecimal.valueOf(c.amount) }
            val pendingOut = synced.compensations
                .filter { it.fromHeirId == heir.id && !it.isMutuallyAgreed }
                .fold(BigDecimal.ZERO) { acc, c -> acc + BigDecimal.valueOf(c.amount) }

            val rawDiff = (received - target).setScale(2, RoundingMode.HALF_UP).toDouble()
            val netDiff = (received + agreedIn - agreedOut - target).setScale(2, RoundingMode.HALF_UP).toDouble()

            val heirRejected = synced.approvals.any {
                it.heirId == heir.id &&
                    (it.decision == ApprovalDecision.OBJECTED || it.decision == ApprovalDecision.REVISION_REQUESTED)
            }
            val heirHasPendingComp = pendingIn > BigDecimal.ZERO || pendingOut > BigDecimal.ZERO

            val minorViolated = heir.requiresGuardianProtection && netDiff < -BALANCE_TOLERANCE_RUPIAH
            if (minorViolated) {
                fiqhWarnings += "PERINGATAN PERLINDUNGAN ${heir.legalCapacity.label.uppercase()}: ${heir.displayName} menerima nilai kurang ${FormatUtils.formatAmount(abs(netDiff), AssetType.UANG)} dari hak faraidnya. Menurut Mazhab Syafi'i, wali TIDAK berwenang mengurangi hak anak di bawah umur / pihak tidak cakap hukum."
                blockingReasons += "Hak ${heir.displayName} (${heir.legalCapacity.label}) belum terpenuhi penuh (kurang ${FormatUtils.formatAmount(abs(netDiff), AssetType.UANG)})."
            } else if (heir.requiresGuardianProtection) {
                fiqhWarnings += "Catatan Wali: ${heir.displayName} berstatus ${heir.legalCapacity.label}. Persetujuan wali hanya sah sepanjang memenuhi penuh hak faraid dan membawa maslahat."
            }

            val status = when {
                heirRejected || hasValuationRejection -> BalanceStatus.BELUM_DISEPAKATI
                heirHasPendingComp -> BalanceStatus.MEMERLUKAN_PERSETUJUAN
                abs(netDiff) <= BALANCE_TOLERANCE_RUPIAH -> BalanceStatus.SEIMBANG
                netDiff > BALANCE_TOLERANCE_RUPIAH -> BalanceStatus.LEBIH
                else -> BalanceStatus.KURANG
            }

            val suggestions = when (status) {
                BalanceStatus.LEBIH -> listOf(
                    CompensationMethod.KOMPENSASI_TUNAI,
                    CompensationMethod.PEMBAYARAN_BERTAHAP_SEPAKAT,
                    CompensationMethod.PENJUALAN_SEBAGIAN_ASET,
                    CompensationMethod.PERUNDINGAN_ULANG
                )
                BalanceStatus.KURANG -> listOf(
                    CompensationMethod.PENGALIHAN_ASET_TAMBAHAN,
                    CompensationMethod.KOMPENSASI_TUNAI,
                    CompensationMethod.PENJUALAN_SEBAGIAN_ASET,
                    CompensationMethod.PERUNDINGAN_ULANG
                )
                BalanceStatus.MEMERLUKAN_PERSETUJUAN, BalanceStatus.BELUM_DISEPAKATI -> listOf(
                    CompensationMethod.PERUNDINGAN_ULANG
                )
                BalanceStatus.SEIMBANG -> emptyList()
            }

            val explanation = when (status) {
                BalanceStatus.SEIMBANG ->
                    "Hak faraid terpenuhi seimbang (${FormatUtils.formatAmount(heir.targetEntitlement, AssetType.UANG)})."
                BalanceStatus.LEBIH ->
                    "Menerima kelebihan ${FormatUtils.formatAmount(netDiff, AssetType.UANG)}. Dalam Mazhab Syafi'i (Qismah ar-Radd), kompensasi penyeimbang wajib disetujui secara sukarela (Taradhi) oleh pihak yang membayar maupun menerima — tidak boleh dibebankan sepihak."
                BalanceStatus.KURANG ->
                    "Menerima kekurangan ${FormatUtils.formatAmount(abs(netDiff), AssetType.UANG)}. Dapat diselesaikan melalui pengalihan aset tambahan, kompensasi tunai yang disepakati, penjualan aset, atau perundingan ulang."
                BalanceStatus.MEMERLUKAN_PERSETUJUAN ->
                    "Terdapat rencana kompensasi yang masih menunggu persetujuan kedua belah pihak."
                BalanceStatus.BELUM_DISEPAKATI ->
                    "Terdapat keberatan/penolakan dari ahli waris sehingga valuasi atau alokasi perlu direvisi."
            }

            reports += HeirBalanceReport(
                heir = heir,
                allocatedItems = items,
                targetEntitlement = heir.targetEntitlement,
                receivedAssetsValue = received.setScale(2, RoundingMode.HALF_UP).toDouble(),
                agreedCompensationIn = agreedIn.setScale(2, RoundingMode.HALF_UP).toDouble(),
                agreedCompensationOut = agreedOut.setScale(2, RoundingMode.HALF_UP).toDouble(),
                pendingCompensationIn = pendingIn.setScale(2, RoundingMode.HALF_UP).toDouble(),
                pendingCompensationOut = pendingOut.setScale(2, RoundingMode.HALF_UP).toDouble(),
                rawDifference = rawDiff,
                netDifference = netDiff,
                status = status,
                minorProtectionViolated = minorViolated,
                suggestedMethods = suggestions,
                explanation = explanation
            )
        }

        // Identify unallocated assets
        val unallocated = mutableListOf<TirkahAsset>()
        var unallocatedTotal = BigDecimal.ZERO
        for (asset in synced.assets) {
            val allocatedSum = synced.allocations
                .filter { it.assetId == asset.id }
                .fold(BigDecimal.ZERO) { acc, a -> acc + BigDecimal.valueOf(a.allocatedAmount) }
            val effective = BigDecimal.valueOf(asset.effectiveEstateValue())
            val rem = effective - allocatedSum
            if (rem > BigDecimal.valueOf(BALANCE_TOLERANCE_RUPIAH)) {
                unallocated += asset
                unallocatedTotal += rem
            }
        }

        if (hasValuationRejection) blockingReasons += "Masih ada ahli waris yang menolak/mengajukan keberatan valuasi aset."
        if (hasAllocationRejection) blockingReasons += "Masih ada ahli waris yang menolak alokasi aset."
        if (synced.compensations.any { !it.isMutuallyAgreed }) {
            blockingReasons += "Terdapat kompensasi penyeimbang yang belum disetujui kedua belah pihak."
        }
        val anyImbalance = reports.any { abs(it.netDifference) > BALANCE_TOLERANCE_RUPIAH }
        if (anyImbalance && synced.distributionMode != DistributionMode.TARADHI_AGREEMENT) {
            blockingReasons += "Masih terdapat selisih nilai antarahli waris yang belum diseimbangkan atau disepakati melalui Taradhi."
        }
        if (synced.heirProfiles.isNotEmpty()) {
            val approvedFinalCount = synced.heirProfiles.count { heir ->
                synced.approvals.any {
                    it.heirId == heir.id &&
                        it.stage == ApprovalStage.FINAL_SETTLEMENT &&
                        it.decision == ApprovalDecision.APPROVED
                }
            }
            if (approvedFinalCount < synced.heirProfiles.size) {
                blockingReasons += "Persetujuan akhir baru diberikan oleh $approvedFinalCount dari ${synced.heirProfiles.size} ahli waris."
            }
        }

        return CaseEqualizationSummary(
            heirReports = reports,
            unallocatedAssets = unallocated,
            totalUnallocatedValue = unallocatedTotal.setScale(2, RoundingMode.HALF_UP).toDouble(),
            hasAnyImbalance = anyImbalance,
            hasAnyRejection = hasAnyRejection,
            hasMinorProtectionViolation = reports.any { it.minorProtectionViolated },
            canFinalize = blockingReasons.isEmpty() && !synced.isFinalized && synced.heirProfiles.isNotEmpty(),
            blockingReasons = blockingReasons,
            fiqhWarnings = fiqhWarnings.distinct()
        )
    }

    /**
     * Proposes a voluntary compensation record. Does NOT impose unilateral debt:
     * requires explicit agreement by both payer and receiver.
     */
    fun addCompensationProposal(
        tirkahCase: TirkahCase,
        fromHeirId: String,
        toHeirId: String,
        amount: Double,
        method: CompensationMethod,
        agreedByPayer: Boolean,
        agreedByReceiver: Boolean,
        notes: String = "",
        actor: String = "Pengguna",
        reason: String = "Pencatatan rencana kompensasi penyeimbang (Qismah ar-Radd / Taradhi)"
    ): Result<TirkahCase> {
        if (tirkahCase.isFinalized) {
            return Result.failure(IllegalStateException("Kasus sudah disahkan dan terkunci."))
        }
        if (fromHeirId == toHeirId) {
            return Result.failure(IllegalArgumentException("Pihak pembayar dan penerima kompensasi tidak boleh sama."))
        }
        if (amount <= 0.0) {
            return Result.failure(IllegalArgumentException("Nominal kompensasi harus lebih dari 0."))
        }
        val payer = tirkahCase.heirProfiles.firstOrNull { it.id == fromHeirId }
            ?: return Result.failure(IllegalArgumentException("Ahli waris pembayar tidak ditemukan."))
        val receiver = tirkahCase.heirProfiles.firstOrNull { it.id == toHeirId }
            ?: return Result.failure(IllegalArgumentException("Ahli waris penerima tidak ditemukan."))

        val record = CompensationRecord(
            fromHeirId = fromHeirId,
            toHeirId = toHeirId,
            amount = BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP).toDouble(),
            method = method,
            agreedByPayer = agreedByPayer,
            agreedByReceiver = agreedByReceiver,
            notes = notes
        )

        val updated = tirkahCase.copy(compensations = tirkahCase.compensations + record)
        val statusText = if (record.isMutuallyAgreed) "Disepakati kedua pihak" else "Menunggu persetujuan kedua pihak"
        return Result.success(
            AuditTrailManager.append(
                tirkahCase = updated,
                actor = actor,
                actionType = AuditActionType.ADD_COMPENSATION,
                entityId = record.id,
                beforeData = "-",
                afterData = "${payer.displayName} → ${receiver.displayName}: ${FormatUtils.formatAmount(record.amount, AssetType.UANG)} (${method.label}, $statusText)",
                reason = reason
            )
        )
    }

    /**
     * Records an individual heir's approval, objection, or revision request at a given stage.
     */
    fun recordApproval(
        tirkahCase: TirkahCase,
        heirId: String,
        stage: ApprovalStage,
        decision: ApprovalDecision,
        actorName: String,
        note: String = ""
    ): Result<TirkahCase> {
        if (tirkahCase.isFinalized) {
            return Result.failure(IllegalStateException("Kasus sudah disahkan dan tidak dapat diubah persetujuannya."))
        }
        val heir = tirkahCase.heirProfiles.firstOrNull { it.id == heirId }
            ?: return Result.failure(IllegalArgumentException("Ahli waris tidak ditemukan."))

        val previous = tirkahCase.approvals.lastOrNull { it.heirId == heirId && it.stage == stage }
        val filtered = tirkahCase.approvals.filterNot { it.heirId == heirId && it.stage == stage }
        val newEntry = HeirApproval(
            heirId = heirId,
            stage = stage,
            decision = decision,
            actorName = actorName.ifBlank { heir.displayName },
            note = note
        )

        // If valuation is rejected, mark latest asset valuations as DITOLAK and unlock valuation
        var updatedAssets = tirkahCase.assets
        var nextLifecycle = tirkahCase.lifecycleStatus
        if (stage == ApprovalStage.VALUATION &&
            (decision == ApprovalDecision.OBJECTED || decision == ApprovalDecision.REVISION_REQUESTED)
        ) {
            updatedAssets = tirkahCase.assets.map { asset ->
                val snaps = asset.valuations.mapIndexed { idx, s ->
                    if (idx == asset.valuations.lastIndex) {
                        s.copy(isLocked = false, approvalStatus = ValuationApprovalStatus.DITOLAK)
                    } else s
                }
                asset.copy(valuations = snaps)
            }
            nextLifecycle = CaseLifecycleStatus.DRAFT
        }

        val updated = tirkahCase.copy(
            assets = updatedAssets,
            approvals = filtered + newEntry,
            lifecycleStatus = nextLifecycle
        )

        val action = if (decision == ApprovalDecision.APPROVED) {
            AuditActionType.APPROVE
        } else {
            AuditActionType.REJECT_OR_OBJECT
        }

        return Result.success(
            AuditTrailManager.append(
                tirkahCase = updated,
                actor = actorName.ifBlank { heir.displayName },
                actionType = action,
                entityId = heirId,
                beforeData = "${stage.label}: ${previous?.decision?.label ?: "Belum ada"}",
                afterData = "${stage.label}: ${decision.label}" + if (note.isNotBlank()) " ($note)" else "",
                reason = note.ifBlank { "${heir.displayName} — ${decision.label} pada ${stage.label}" }
            )
        )
    }

    /**
     * Updates an heir's legal capacity (e.g., Minor / Incapacitated) and guardian name.
     */
    fun updateHeirLegalCapacity(
        tirkahCase: TirkahCase,
        heirId: String,
        legalCapacity: LegalCapacity,
        guardianName: String = "",
        actor: String = "Pengguna",
        reason: String = "Pembaruan status cakap hukum ahli waris"
    ): Result<TirkahCase> {
        if (tirkahCase.isFinalized) {
            return Result.failure(IllegalStateException("Kasus sudah disahkan dan terkunci."))
        }
        val oldHeir = tirkahCase.heirProfiles.firstOrNull { it.id == heirId }
            ?: return Result.failure(IllegalArgumentException("Ahli waris tidak ditemukan."))
        val updatedHeirs = tirkahCase.heirProfiles.map {
            if (it.id == heirId) it.copy(legalCapacity = legalCapacity, guardianName = guardianName) else it
        }
        val updated = tirkahCase.copy(heirProfiles = updatedHeirs)
        return Result.success(
            AuditTrailManager.append(
                tirkahCase = updated,
                actor = actor,
                actionType = AuditActionType.UPDATE_HEIR_CAPACITY,
                entityId = heirId,
                beforeData = "${oldHeir.displayName}: ${oldHeir.legalCapacity.label}",
                afterData = "${oldHeir.displayName}: ${legalCapacity.label}" + if (guardianName.isNotBlank()) " (Wali: $guardianName)" else "",
                reason = reason
            )
        )
    }

    /**
     * Finalizes and locks the division & handover (Tamlik) ONLY if all Sharia & approval guards pass.
     */
    fun finalizeDistribution(
        tirkahCase: TirkahCase,
        actor: String = "Pengguna",
        reason: String = "Pengesahan dan serah terima pembagian harta waris"
    ): Result<TirkahCase> {
        val eval = evaluate(tirkahCase)
        if (!eval.canFinalize) {
            return Result.failure(
                IllegalStateException(
                    "Pembagian belum dapat disahkan:\n• " + eval.blockingReasons.joinToString("\n• ")
                )
            )
        }

        val handedOverAssets = tirkahCase.assets.map { asset ->
            if (asset.status == AssetStatus.DIALOKASIKAN) {
                asset.copy(status = AssetStatus.DISERAHKAN)
            } else asset
        }

        val finalized = tirkahCase.copy(
            assets = handedOverAssets,
            lifecycleStatus = CaseLifecycleStatus.FINALIZED,
            finalizedAtMillis = System.currentTimeMillis()
        )
        return Result.success(
            AuditTrailManager.append(
                tirkahCase = finalized,
                actor = actor,
                actionType = AuditActionType.FINALIZE_HANDOVER,
                entityId = tirkahCase.id,
                beforeData = tirkahCase.lifecycleStatus.label,
                afterData = CaseLifecycleStatus.FINALIZED.label,
                reason = reason
            )
        )
    }
}
