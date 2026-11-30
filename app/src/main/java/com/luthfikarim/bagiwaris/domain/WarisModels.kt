package com.luthfikarim.bagiwaris.domain

enum class Gender(val label: String) {
    LAKI_LAKI("Laki-laki"),
    PEREMPUAN("Perempuan")
}

enum class MaritalStatus(val label: String) {
    SUDAH_MENIKAH("Sudah Menikah"),
    BELUM_MENIKAH("Belum Menikah")
}

enum class SpouseCondition(val label: String) {
    MASIH_HIDUP("Masih Hidup"),
    CERAI_HIDUP("Cerai Hidup"),
    CERAI_MATI("Cerai Mati (Wafat Lebih Dulu)"),
    TIDAK_ADA("Belum Menikah / Tidak Ada")
}

enum class AssetType(val label: String, val unit: String) {
    UANG("Uang", "Rp"),
    EMAS("Emas", "gram"),
    TANAH("Tanah", "m²")
}

enum class ShareCategory(val label: String) {
    DZAWIL_FURUDH("Dzawil Furudh"),
    ASHABAH_BIN_NAFSI("Ashabah bin-Nafsi"),
    ASHABAH_BIL_GHAIR("Ashabah bil-Ghair"),
    ASHABAH_MAAL_GHAIR("Ashabah ma'al-Ghair"),
    FARDH_DAN_ASHABAH("Fardh + Ashabah"),
    BAITUL_MAL("Baitul Mal")
}

enum class SpecialCase(val label: String) {
    NORMAL("Pembagian Normal"),
    AUL("Kasus 'Aul"),
    RADD("Kasus Radd"),
    UMARIYATAIN("Kasus Umariyatain (Gharawain)"),
    MUSYTARAKAH("Kasus Musytarakah (Himariyah)"),
    BAITUL_MAL("Tidak Ada Ahli Waris (Baitul Mal)")
}

/**
 * Complete input state for an Islamic inheritance calculation.
 */
data class WarisInput(
    val namaPewaris: String = "",
    val gender: Gender = Gender.LAKI_LAKI,
    val maritalStatus: MaritalStatus = MaritalStatus.SUDAH_MENIKAH,
    val spouseCondition: SpouseCondition = SpouseCondition.MASIH_HIDUP,
    val jumlahIstri: Int = 1,
    val anakLakiLaki: Int = 0,
    val anakPerempuan: Int = 0,
    val cucuLakiLaki: Int = 0,
    val cucuPerempuan: Int = 0,
    val ayahHidup: Boolean = false,
    val ibuHidup: Boolean = false,
    val kakekHidup: Boolean = false,
    val nenekIbuHidup: Boolean = false,
    val nenekAyahHidup: Boolean = false,
    val saudaraKandungLaki: Int = 0,
    val saudaraKandungPerempuan: Int = 0,
    val saudaraSeayahLaki: Int = 0,
    val saudaraSeayahPerempuan: Int = 0,
    val saudaraSeibuLaki: Int = 0,
    val saudaraSeibuPerempuan: Int = 0,
    val hartaKotor: Double = 0.0,
    val biayaJenazah: Double = 0.0,
    val hutang: Double = 0.0,
    val wasiat: Double = 0.0,
    val assetType: AssetType = AssetType.UANG
) {
    val hasLivingHusband: Boolean
        get() = gender == Gender.PEREMPUAN &&
            maritalStatus == MaritalStatus.SUDAH_MENIKAH &&
            spouseCondition == SpouseCondition.MASIH_HIDUP

    val effectiveWifeCount: Int
        get() = if (
            gender == Gender.LAKI_LAKI &&
            maritalStatus == MaritalStatus.SUDAH_MENIKAH &&
            spouseCondition == SpouseCondition.MASIH_HIDUP
        ) jumlahIstri.coerceIn(1, 4) else 0
}

/**
 * Computed inheritance share for a single heir group.
 */
data class HeirShare(
    val heirName: String,
    val count: Int,
    val category: ShareCategory,
    val initialFraction: Fraction?,
    val finalFraction: Fraction,
    val perPersonFraction: Fraction,
    val totalAmount: Double,
    val perPersonAmount: Double,
    val percentage: Double,
    val reason: String
)

/**
 * Heir entered by user who is blocked (Mahjub) by a closer heir.
 */
data class BlockedHeir(
    val heirName: String,
    val count: Int,
    val blockedBy: String,
    val reason: String
)

/**
 * Complete result of a Faraid calculation.
 */
data class WarisResult(
    val input: WarisInput,
    val hartaKotor: Double,
    val biayaJenazah: Double,
    val hutang: Double,
    val wasiatDiakui: Double,
    val wasiatMelebihiSepertiga: Boolean,
    val hartaBersih: Double,
    val asalMasalahAwal: Int,
    val asalMasalahAkhir: Int,
    val specialCase: SpecialCase,
    val specialCaseNote: String?,
    val shares: List<HeirShare>,
    val blockedHeirs: List<BlockedHeir>
)
