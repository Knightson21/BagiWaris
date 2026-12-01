package com.luthfikarim.bagiwaris.domain.tirkah

import com.luthfikarim.bagiwaris.domain.Fraction
import com.luthfikarim.bagiwaris.domain.WarisInput
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

/**
 * 11 required Tirkah asset categories with default volatility profile and unit.
 */
enum class AssetCategory(
    val label: String,
    val defaultUnit: String,
    val defaultVolatility: AssetVolatilityType,
    val defaultDivisible: Boolean
) {
    UANG_TUNAI("Uang Tunai & Tabungan", "Rp", AssetVolatilityType.FIXED, true),
    EMAS_LOGAM_MULIA("Emas & Logam Mulia", "gram", AssetVolatilityType.FLUCTUATING, true),
    TANAH_PROPERTI("Tanah & Properti", "m²", AssetVolatilityType.FLUCTUATING, false),
    KENDARAAN("Kendaraan", "unit", AssetVolatilityType.FLUCTUATING, false),
    PAKAIAN_TEKSTIL("Pakaian & Tekstil", "potong", AssetVolatilityType.FIXED, false),
    PERABOT_RUMAH("Perabot Rumah Tangga", "unit", AssetVolatilityType.FIXED, false),
    ELEKTRONIK("Barang Elektronik", "unit", AssetVolatilityType.FIXED, false),
    HEWAN_TERNAK("Hewan Ternak", "ekor", AssetVolatilityType.FLUCTUATING, false),
    BARANG_DAGANGAN("Barang Dagangan", "lot", AssetVolatilityType.FLUCTUATING, true),
    KOLEKSI_ANTIK("Barang Koleksi & Antik", "item", AssetVolatilityType.HARD_TO_VALUE, false),
    LAINNYA("Aset Lainnya", "unit", AssetVolatilityType.FIXED, false)
}

enum class AssetVolatilityType(val label: String) {
    FIXED("Nilai Relatif Tetap"),
    FLUCTUATING("Nilai Fluktuatif (Pasar)"),
    HARD_TO_VALUE("Sulit Dinilai / Koleksi")
}

enum class AssetStatus(val label: String) {
    BELUM_DIBAGIKAN("Belum Dibagikan"),
    DIALOKASIKAN("Dialokasikan"),
    DISERAHKAN("Diserahkan"),
    DIJUAL("Dijual")
}

enum class ValuationApprovalStatus(val label: String) {
    BELUM_DISEPAKATI("Estimasi Belum Disepakati"),
    MENUNGGU_PERSETUJUAN("Menunggu Persetujuan"),
    DISEPAKATI("Valuasi Disepakati"),
    DITOLAK("Valuasi Ditolak / Keberatan")
}

data class AppraiserQuote(
    val id: String = UUID.randomUUID().toString(),
    val appraiserName: String,
    val source: String,
    val estimatedTotalValue: Double,
    val quoteDate: String,
    val notes: String = ""
)

/**
 * Immutable historical valuation snapshot for a single asset.
 * Changing market price creates a new snapshot rather than overwriting history.
 */
data class ValuationSnapshot(
    val id: String = UUID.randomUUID().toString(),
    val valuationDate: String, // ISO YYYY-MM-DD
    val estimatedValue: Double,
    val marketValue: Double,
    val source: String,
    val appraiserIdentity: String,
    val quotes: List<AppraiserQuote> = emptyList(),
    val approvalStatus: ValuationApprovalStatus = ValuationApprovalStatus.BELUM_DISEPAKATI,
    val isLocked: Boolean = false,
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

/**
 * Represents an individual estate asset (Tirkah) including partial ownership support.
 */
data class TirkahAsset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val category: AssetCategory,
    val quantity: Double = 1.0,
    val unit: String = category.defaultUnit,
    val physicalCondition: String = "Baik",
    val ownershipStatus: String = "Milik Penuh Pewaris",
    val ownershipPercentage: Double = 100.0, // 0..100; e.g. 50.0 if half belongs to spouse/partner
    val volatilityType: AssetVolatilityType = category.defaultVolatility,
    val isDivisible: Boolean = category.defaultDivisible,
    val status: AssetStatus = AssetStatus.BELUM_DIBAGIKAN,
    val specialNotes: String = "",
    val valuations: List<ValuationSnapshot> = emptyList(),
    val saleNetProceeds: Double? = null
) {
    val latestValuation: ValuationSnapshot?
        get() = valuations.lastOrNull()

    /**
     * Full 100% gross value of the asset (or net sale proceeds if sold).
     */
    val grossMarketValue: Double
        get() = when {
            status == AssetStatus.DIJUAL && saleNetProceeds != null -> saleNetProceeds.coerceAtLeast(0.0)
            else -> (latestValuation?.marketValue ?: 0.0).coerceAtLeast(0.0)
        }

    /**
     * Portion of the asset's value that actually belongs to the deceased's Tirkah.
     * Uses BigDecimal to prevent floating-point rounding drift.
     */
    fun effectiveEstateValue(atDate: String? = null): Double {
        val rawValue = when {
            status == AssetStatus.DIJUAL && saleNetProceeds != null -> saleNetProceeds.coerceAtLeast(0.0)
            atDate != null -> {
                val snap = valuations.lastOrNull { it.valuationDate == atDate } ?: latestValuation
                (snap?.marketValue ?: 0.0).coerceAtLeast(0.0)
            }
            else -> (latestValuation?.marketValue ?: 0.0).coerceAtLeast(0.0)
        }
        val pct = ownershipPercentage.coerceIn(0.0, 100.0)
        return BigDecimal.valueOf(rawValue)
            .multiply(BigDecimal.valueOf(pct))
            .divide(BigDecimal.valueOf(100L), 4, RoundingMode.HALF_UP)
            .toDouble()
    }
}

enum class LegalCapacity(val label: String) {
    CAKAP_HUKUM("Dewasa & Cakap Hukum (Rasyid)"),
    ANAK_DI_BAWAH_UMUR("Anak di Bawah Umur (Qashir)"),
    TIDAK_CAKAP_HUKUM("Tidak Cakap Hukum (Mahjur 'Alaih)")
}

/**
 * Individual heir expanded from FaraidCalculator output so specific assets, approvals,
 * and legal-capacity protections can be tracked per person.
 */
data class HeirProfile(
    val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val relationLabel: String,
    val fraction: Fraction,
    val dalil: String,
    val legalCapacity: LegalCapacity = LegalCapacity.CAKAP_HUKUM,
    val guardianName: String = "",
    val targetEntitlement: Double = 0.0
) {
    val requiresGuardianProtection: Boolean
        get() = legalCapacity != LegalCapacity.CAKAP_HUKUM
}

enum class DistributionMode(val label: String, val subtitle: String) {
    VALUE_BASED(
        "Mode 1: Pembagian Berdasarkan Nilai",
        "Pilih aset secara manual untuk masing-masing ahli waris."
    ),
    AUTO_RECOMMENDED(
        "Mode 2: Rekomendasi Otomatis",
        "Sistem menyusun rekomendasi kombinasi aset mendekati hak faraid (bukan putusan hukum)."
    ),
    ASSET_SALE(
        "Mode 3: Penjualan Aset",
        "Aset dijual, lalu hasil bersih dimasukkan ke kas waris dan dibagi sesuai faraid."
    ),
    TARADHI_AGREEMENT(
        "Mode 4: Kesepakatan (Taradhi)",
        "Distribusi aset berdasarkan kesepakatan sukarela seluruh ahli waris yang sah."
    )
}

/**
 * Explicit Fiqh Qismah classification distinguishing Sharia rules vs administration vs Taradhi.
 */
enum class FiqhQismahMechanism(val label: String, val fiqhNote: String) {
    QISMAH_AL_IFRAZ(
        "Qismah al-Ifraz",
        "Pembagian harta sejenis (mitsli/homogen) sesuai bagian faraid."
    ),
    QISMAH_AT_TADIL(
        "Qismah at-Ta'dil",
        "Pembagian aset sejenis berdasarkan penaksiran nilai (Taqwim) yang setara."
    ),
    QISMAH_AR_RADD_TARADHI(
        "Qismah ar-Radd (Wajib Taradhi)",
        "Pembagian disertai penyeimbang nilai; menurut Mazhab Syafi'i wajib dengan persetujuan sukarela (Taradhi) semua pihak dan tidak boleh dipaksakan."
    ),
    TARADHI_TAKHARUJ(
        "Taradhi / Kesepakatan Sukarela",
        "Pembagian lintas jenis barang atau takharuj berdasarkan kerelaan ahli waris yang cakap hukum."
    ),
    PENJUALAN_ASET(
        "Penjualan Aset (Kas Waris)",
        "Aset dijual bersama dan hasil bersihnya dibagikan tepat sesuai porsi faraid."
    ),
    PERLU_VERIFIKASI_FIKIH(
        "Memerlukan Verifikasi Ahli Fikih",
        "Terdapat unsur khilafiyah atau perwakilan anak/pihak tidak cakap hukum sehingga memerlukan verifikasi ulama faraid atau Pengadilan Agama."
    )
}

data class AssetAllocationItem(
    val id: String = UUID.randomUUID().toString(),
    val assetId: String,
    val heirId: String,
    val allocatedAmount: Double,
    val sharePortionPercent: Double = 100.0, // 100% for indivisible item, or partial % for cash/gold
    val mechanism: FiqhQismahMechanism,
    val explanation: String
)

enum class BalanceStatus(val label: String) {
    SEIMBANG("Seimbang"),
    KURANG("Kurang"),
    LEBIH("Lebih"),
    BELUM_DISEPAKATI("Belum Disepakati"),
    MEMERLUKAN_PERSETUJUAN("Memerlukan Persetujuan")
}

enum class CompensationMethod(val label: String) {
    KOMPENSASI_TUNAI("Pembayaran Kompensasi Tunai (Atas Kesepakatan)"),
    PENGALIHAN_ASET_TAMBAHAN("Pengalihan Aset Tambahan"),
    PEMBAYARAN_BERTAHAP_SEPAKAT("Pembayaran Bertahap Berdasarkan Kesepakatan"),
    PENJUALAN_SEBAGIAN_ASET("Penjualan Sebagian Aset"),
    PERUNDINGAN_ULANG("Perundingan Ulang / Revisi Alokasi")
}

/**
 * Recorded voluntary compensation. Never creates unilateral debt automatically:
 * only effective once BOTH payer and receiver explicitly consent.
 */
data class CompensationRecord(
    val id: String = UUID.randomUUID().toString(),
    val fromHeirId: String,
    val toHeirId: String,
    val amount: Double,
    val method: CompensationMethod,
    val agreedByPayer: Boolean = false,
    val agreedByReceiver: Boolean = false,
    val notes: String = ""
) {
    val isMutuallyAgreed: Boolean get() = agreedByPayer && agreedByReceiver
}

enum class ApprovalStage(val label: String) {
    VALUATION("Persetujuan Valuasi Aset"),
    ALLOCATION("Persetujuan Alokasi Aset"),
    COMPENSATION("Persetujuan Kompensasi"),
    FINAL_SETTLEMENT("Pengesahan Hasil Akhir")
}

enum class ApprovalDecision(val label: String) {
    PENDING("Menunggu"),
    APPROVED("Menyetujui"),
    OBJECTED("Menolak / Keberatan"),
    REVISION_REQUESTED("Minta Revisi")
}

data class HeirApproval(
    val heirId: String,
    val stage: ApprovalStage,
    val decision: ApprovalDecision,
    val actorName: String,
    val note: String = "",
    val timestampMillis: Long = System.currentTimeMillis()
)

enum class AuditActionType(val label: String) {
    ADD_ASSET("Penambahan Aset"),
    UPDATE_OWNERSHIP("Perubahan Kepemilikan"),
    ADD_VALUATION("Penambahan Valuasi"),
    LOCK_VALUATION("Penguncian Valuasi"),
    REVALUE_ASSET("Revaluasi Tercatat"),
    CHANGE_ALLOCATION("Perubahan Alokasi"),
    APPROVE("Persetujuan Ahli Waris"),
    REJECT_OR_OBJECT("Penolakan / Keberatan"),
    ADD_COMPENSATION("Pencatatan Kompensasi"),
    SELL_ASSET("Penjualan Aset"),
    FINALIZE_HANDOVER("Pengesahan & Serah Terima"),
    UPDATE_HEIR_CAPACITY("Perubahan Kapasitas Hukum Ahli Waris")
}

data class AuditLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val actor: String,
    val actionType: AuditActionType,
    val entityId: String,
    val beforeData: String,
    val afterData: String,
    val reason: String
)

enum class CaseLifecycleStatus(val label: String) {
    DRAFT("Draf Inventaris & Valuasi"),
    VALUATION_LOCKED("Valuasi Terkunci (Disepakati)"),
    ALLOCATED("Aset Dialokasikan (Menunggu Pengesahan)"),
    FINALIZED("Sah & Diserahterimakan (Terkunci)")
}

/**
 * Aggregate root for a complete Tirkah Asset Allocation & Valuation case.
 */
data class TirkahCase(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Pembagian Tirkah",
    val referenceValuationDate: String, // Single valuation date for the whole division (ISO YYYY-MM-DD)
    val valuationDateExceptionNote: String = "",
    val warisInput: WarisInput = WarisInput(),
    val lifecycleStatus: CaseLifecycleStatus = CaseLifecycleStatus.DRAFT,
    val assets: List<TirkahAsset> = emptyList(),
    val heirProfiles: List<HeirProfile> = emptyList(),
    val distributionMode: DistributionMode = DistributionMode.VALUE_BASED,
    val allocations: List<AssetAllocationItem> = emptyList(),
    val compensations: List<CompensationRecord> = emptyList(),
    val approvals: List<HeirApproval> = emptyList(),
    val auditLogs: List<AuditLogEntry> = emptyList(),
    val finalizedAtMillis: Long? = null
) {
    val isValuationLocked: Boolean
        get() = lifecycleStatus == CaseLifecycleStatus.VALUATION_LOCKED ||
            lifecycleStatus == CaseLifecycleStatus.ALLOCATED ||
            lifecycleStatus == CaseLifecycleStatus.FINALIZED

    val isFinalized: Boolean
        get() = lifecycleStatus == CaseLifecycleStatus.FINALIZED
}
