package com.luthfikarim.bagiwaris.domain

import java.math.BigInteger
import kotlin.math.max
import kotlin.math.min

/**
 * Core Islamic Inheritance (Ilmu Faraid / Mawaris) calculation engine.
 *
 * Follows Jumhur Ulama (Mazhab Syafi'i & Kompilasi Hukum Islam / KHI Indonesia):
 * - Exact rational arithmetic using [Fraction] (zero floating-point drift)
 * - Automatic Hijab (blocking / Mahjub) detection with explanations
 * - Estate deductions (Tajhiz, Hutang, Wasiat max 1/3)
 * - Special cases: 'Aul, Radd (excluding spouse when blood relatives exist),
 *   Umariyatain (Gharawain), and Musytarakah (Himariyah)
 *
 * Note on Kakek (paternal grandfather) with siblings: follows KHI / Abu Hanifah
 * where Kakek replaces Ayah and blocks siblings.
 */
object FaraidCalculator {

    private data class MutableAllocation(
        val key: String,
        val heirName: String,
        val count: Int,
        var category: ShareCategory,
        val initialFardh: Fraction?,
        var finalFraction: Fraction,
        val isSpouse: Boolean = false,
        var reason: String
    )

    fun calculate(rawInput: WarisInput): WarisResult {
        val input = sanitizeInput(rawInput)

        // 1. Compute net distributable estate (Tirkah -> Harta Waris Bersih)
        val hartaKotor = max(0.0, input.hartaKotor)
        val biayaJenazah = max(0.0, input.biayaJenazah)
        val hutang = max(0.0, input.hutang)
        val afterCosts = max(0.0, hartaKotor - biayaJenazah - hutang)
        val maxWasiat = afterCosts / 3.0
        val requestedWasiat = max(0.0, input.wasiat)
        val wasiatMelebihiSepertiga = requestedWasiat > maxWasiat + 0.0001
        val wasiatDiakui = min(requestedWasiat, maxWasiat)
        val hartaBersih = max(0.0, afterCosts - wasiatDiakui)

        // 2. Determine presence & Hijab (blocking)
        val hasSuami = input.hasLivingHusband
        val jumlahIstri = input.effectiveWifeCount
        val hasIstri = jumlahIstri > 0

        val anakLk = input.anakLakiLaki
        val anakPr = input.anakPerempuan
        val hasAnakLk = anakLk > 0

        val blocked = mutableListOf<BlockedHeir>()

        // Grandchildren (from Son)
        val activeCucuLk = if (hasAnakLk) 0 else input.cucuLakiLaki
        if (hasAnakLk && input.cucuLakiLaki > 0) {
            blocked += BlockedHeir(
                heirName = "Cucu Laki-laki (dari Anak Laki-laki)",
                count = input.cucuLakiLaki,
                blockedBy = "Anak Laki-laki",
                reason = "Terhalang (Mahjub) karena masih ada Anak Laki-laki yang lebih dekat derajatnya."
            )
        }

        val cucuPrBlockedByAnakLk = hasAnakLk
        val cucuPrBlockedByTwoDaughters = !hasAnakLk && anakPr >= 2 && activeCucuLk == 0
        val activeCucuPr = if (cucuPrBlockedByAnakLk || cucuPrBlockedByTwoDaughters) 0 else input.cucuPerempuan
        if (input.cucuPerempuan > 0) {
            when {
                cucuPrBlockedByAnakLk -> blocked += BlockedHeir(
                    heirName = "Cucu Perempuan (dari Anak Laki-laki)",
                    count = input.cucuPerempuan,
                    blockedBy = "Anak Laki-laki",
                    reason = "Terhalang (Mahjub) oleh Anak Laki-laki."
                )
                cucuPrBlockedByTwoDaughters -> blocked += BlockedHeir(
                    heirName = "Cucu Perempuan (dari Anak Laki-laki)",
                    count = input.cucuPerempuan,
                    blockedBy = "2 atau lebih Anak Perempuan",
                    reason = "Terhalang (Mahjub) karena bagian 2/3 perempuan telah penuh oleh 2+ Anak Perempuan dan tidak ada Cucu Laki-laki."
                )
            }
        }

        val hasMaleDescendant = anakLk > 0 || activeCucuLk > 0
        val hasFemaleDescendant = anakPr > 0 || activeCucuPr > 0
        val hasFuruWarits = hasMaleDescendant || hasFemaleDescendant
        val hasFemaleDescendantOnly = !hasMaleDescendant && hasFemaleDescendant

        // Parents & Grandparents
        val ayahHidup = input.ayahHidup
        val ibuHidup = input.ibuHidup

        val activeKakek = !ayahHidup && input.kakekHidup
        if (ayahHidup && input.kakekHidup) {
            blocked += BlockedHeir(
                heirName = "Kakek (Ayah dari Ayah)",
                count = 1,
                blockedBy = "Ayah",
                reason = "Terhalang (Mahjub) karena Ayah pewaris masih hidup."
            )
        }

        val activeNenekIbu = !ibuHidup && input.nenekIbuHidup
        if (ibuHidup && input.nenekIbuHidup) {
            blocked += BlockedHeir(
                heirName = "Nenek (Ibu dari Ibu)",
                count = 1,
                blockedBy = "Ibu",
                reason = "Terhalang (Mahjub) karena Ibu pewaris masih hidup."
            )
        }

        val activeNenekAyah = !ibuHidup && !ayahHidup && input.nenekAyahHidup
        if (input.nenekAyahHidup && (ibuHidup || ayahHidup)) {
            val blocker = buildList {
                if (ibuHidup) add("Ibu")
                if (ayahHidup) add("Ayah")
            }.joinToString(" dan ")
            blocked += BlockedHeir(
                heirName = "Nenek (Ibu dari Ayah)",
                count = 1,
                blockedBy = blocker,
                reason = "Terhalang (Mahjub) karena $blocker pewaris masih hidup."
            )
        }

        // Count ALL siblings (even if blocked!) because >= 2 siblings reduce Mother from 1/3 to 1/6
        val totalAllSiblings =
            input.saudaraKandungLaki + input.saudaraKandungPerempuan +
                input.saudaraSeayahLaki + input.saudaraSeayahPerempuan +
                input.saudaraSeibuLaki + input.saudaraSeibuPerempuan

        // Sibling blockers (male descendant, Father, or Grandfather per KHI/Hanafi)
        val maleAscendantOrDescendantBlockers = buildList {
            if (anakLk > 0) add("Anak Laki-laki")
            if (activeCucuLk > 0) add("Cucu Laki-laki")
            if (ayahHidup) add("Ayah")
            if (activeKakek) add("Kakek")
        }
        val siblingsBlockedByRoot = maleAscendantOrDescendantBlockers.isNotEmpty()
        val rootBlockerLabel = maleAscendantOrDescendantBlockers.joinToString(", ")

        // Full siblings (Saudara Kandung)
        val activeSdrKandungLk = if (siblingsBlockedByRoot) 0 else input.saudaraKandungLaki
        val activeSdrKandungPr = if (siblingsBlockedByRoot) 0 else input.saudaraKandungPerempuan

        if (siblingsBlockedByRoot && input.saudaraKandungLaki > 0) {
            blocked += BlockedHeir(
                heirName = "Saudara Kandung Laki-laki",
                count = input.saudaraKandungLaki,
                blockedBy = rootBlockerLabel,
                reason = "Terhalang (Mahjub) oleh $rootBlockerLabel."
            )
        }
        if (siblingsBlockedByRoot && input.saudaraKandungPerempuan > 0) {
            blocked += BlockedHeir(
                heirName = "Saudari Kandung Perempuan",
                count = input.saudaraKandungPerempuan,
                blockedBy = rootBlockerLabel,
                reason = "Terhalang (Mahjub) oleh $rootBlockerLabel."
            )
        }

        val fullSisterIsAsabahMaalGhair =
            activeSdrKandungLk == 0 && activeSdrKandungPr > 0 && hasFemaleDescendantOnly

        // Paternal half-siblings (Saudara Seayah)
        val paternalBrotherBlockers = buildList {
            if (siblingsBlockedByRoot) add(rootBlockerLabel)
            if (activeSdrKandungLk > 0) add("Saudara Kandung Laki-laki")
            if (fullSisterIsAsabahMaalGhair) add("Saudari Kandung (Ashabah ma'al-ghair)")
        }
        val activeSdrSeayahLk = if (paternalBrotherBlockers.isNotEmpty()) 0 else input.saudaraSeayahLaki
        if (paternalBrotherBlockers.isNotEmpty() && input.saudaraSeayahLaki > 0) {
            val blockerText = paternalBrotherBlockers.joinToString(", ")
            blocked += BlockedHeir(
                heirName = "Saudara Seayah Laki-laki",
                count = input.saudaraSeayahLaki,
                blockedBy = blockerText,
                reason = "Terhalang (Mahjub) oleh $blockerText."
            )
        }

        val paternalSisterBlockedByTwoFullSisters =
            paternalBrotherBlockers.isEmpty() &&
                activeSdrKandungPr >= 2 &&
                activeSdrSeayahLk == 0
        val activeSdrSeayahPr =
            if (paternalBrotherBlockers.isNotEmpty() || paternalSisterBlockedByTwoFullSisters) 0
            else input.saudaraSeayahPerempuan

        if (input.saudaraSeayahPerempuan > 0) {
            when {
                paternalBrotherBlockers.isNotEmpty() -> {
                    val blockerText = paternalBrotherBlockers.joinToString(", ")
                    blocked += BlockedHeir(
                        heirName = "Saudari Seayah Perempuan",
                        count = input.saudaraSeayahPerempuan,
                        blockedBy = blockerText,
                        reason = "Terhalang (Mahjub) oleh $blockerText."
                    )
                }
                paternalSisterBlockedByTwoFullSisters -> {
                    blocked += BlockedHeir(
                        heirName = "Saudari Seayah Perempuan",
                        count = input.saudaraSeayahPerempuan,
                        blockedBy = "2 atau lebih Saudari Kandung Perempuan",
                        reason = "Terhalang (Mahjub) karena bagian 2/3 telah penuh oleh 2+ Saudari Kandung dan tidak ada Saudara Seayah Laki-laki."
                    )
                }
            }
        }

        // Maternal half-siblings (Saudara Seibu - Kalalah only)
        val maternalBlockers = buildList {
            if (anakLk > 0) add("Anak Laki-laki")
            if (anakPr > 0) add("Anak Perempuan")
            if (activeCucuLk > 0) add("Cucu Laki-laki")
            if (activeCucuPr > 0) add("Cucu Perempuan")
            if (ayahHidup) add("Ayah")
            if (activeKakek) add("Kakek")
        }
        val maternalBlocked = maternalBlockers.isNotEmpty()
        val activeSdrSeibuLk = if (maternalBlocked) 0 else input.saudaraSeibuLaki
        val activeSdrSeibuPr = if (maternalBlocked) 0 else input.saudaraSeibuPerempuan
        if (maternalBlocked) {
            val blockerText = maternalBlockers.joinToString(", ")
            if (input.saudaraSeibuLaki > 0) {
                blocked += BlockedHeir(
                    heirName = "Saudara Seibu Laki-laki",
                    count = input.saudaraSeibuLaki,
                    blockedBy = blockerText,
                    reason = "Terhalang (Mahjub) oleh $blockerText (Saudara Seibu hanya mewarisi pada kondisi kalalah)."
                )
            }
            if (input.saudaraSeibuPerempuan > 0) {
                blocked += BlockedHeir(
                    heirName = "Saudari Seibu Perempuan",
                    count = input.saudaraSeibuPerempuan,
                    blockedBy = blockerText,
                    reason = "Terhalang (Mahjub) oleh $blockerText (Saudara Seibu hanya mewarisi pada kondisi kalalah)."
                )
            }
        }

        // 3. Check Special Case: UMARIYATAIN (Gharawain)
        // Only Spouse + Mother + Father, no descendants, and < 2 siblings
        val isUmariyatain = (hasSuami || hasIstri) &&
            ayahHidup && ibuHidup &&
            !hasFuruWarits &&
            totalAllSiblings < 2

        if (isUmariyatain) {
            val allocations = mutableListOf<MutableAllocation>()
            if (hasSuami) {
                allocations += MutableAllocation(
                    key = "suami",
                    heirName = "Suami",
                    count = 1,
                    category = ShareCategory.DZAWIL_FURUDH,
                    initialFardh = Fraction.HALF,
                    finalFraction = Fraction.HALF,
                    isSpouse = true,
                    reason = "Mendapat 1/2 karena pewaris tidak meninggalkan keturunan (QS. An-Nisa: 12)."
                )
                allocations += MutableAllocation(
                    key = "ibu",
                    heirName = "Ibu",
                    count = 1,
                    category = ShareCategory.DZAWIL_FURUDH,
                    initialFardh = Fraction.SIXTH,
                    finalFraction = Fraction.SIXTH,
                    reason = "Kasus Umariyatain: Ibu mendapat 1/3 dari sisa harta setelah bagian Suami (1/3 × 1/2 = 1/6)."
                )
                allocations += MutableAllocation(
                    key = "ayah",
                    heirName = "Ayah",
                    count = 1,
                    category = ShareCategory.ASHABAH_BIN_NAFSI,
                    initialFardh = null,
                    finalFraction = Fraction.THIRD,
                    reason = "Kasus Umariyatain: Ayah mendapat sisa harta sebagai Ashabah (2/6 = 1/3), yakni dua kali bagian Ibu."
                )
                return buildResult(
                    input = input,
                    hartaKotor = hartaKotor,
                    biayaJenazah = biayaJenazah,
                    hutang = hutang,
                    wasiatDiakui = wasiatDiakui,
                    wasiatMelebihiSepertiga = wasiatMelebihiSepertiga,
                    hartaBersih = hartaBersih,
                    amAwal = 6,
                    amAkhir = 6,
                    specialCase = SpecialCase.UMARIYATAIN,
                    specialCaseNote = "Kasus Umariyatain (Gharawain): Ahli waris hanya Suami, Ibu, dan Ayah. Ibu mendapat 1/3 dari sisa harta setelah bagian Suami agar bagian Ayah tetap 2× bagian Ibu.",
                    allocations = allocations,
                    blockedHeirs = blocked
                )
            } else {
                val istriLabel = if (jumlahIstri > 1) "Istri ($jumlahIstri orang)" else "Istri"
                allocations += MutableAllocation(
                    key = "istri",
                    heirName = istriLabel,
                    count = jumlahIstri,
                    category = ShareCategory.DZAWIL_FURUDH,
                    initialFardh = Fraction.QUARTER,
                    finalFraction = Fraction.QUARTER,
                    isSpouse = true,
                    reason = "Mendapat 1/4 karena pewaris tidak meninggalkan keturunan (QS. An-Nisa: 12)."
                )
                allocations += MutableAllocation(
                    key = "ibu",
                    heirName = "Ibu",
                    count = 1,
                    category = ShareCategory.DZAWIL_FURUDH,
                    initialFardh = Fraction.QUARTER,
                    finalFraction = Fraction.QUARTER,
                    reason = "Kasus Umariyatain: Ibu mendapat 1/3 dari sisa harta setelah bagian Istri (1/3 × 3/4 = 1/4)."
                )
                allocations += MutableAllocation(
                    key = "ayah",
                    heirName = "Ayah",
                    count = 1,
                    category = ShareCategory.ASHABAH_BIN_NAFSI,
                    initialFardh = null,
                    finalFraction = Fraction.HALF,
                    reason = "Kasus Umariyatain: Ayah mendapat sisa harta sebagai Ashabah (2/4 = 1/2), yakni dua kali bagian Ibu."
                )
                return buildResult(
                    input = input,
                    hartaKotor = hartaKotor,
                    biayaJenazah = biayaJenazah,
                    hutang = hutang,
                    wasiatDiakui = wasiatDiakui,
                    wasiatMelebihiSepertiga = wasiatMelebihiSepertiga,
                    hartaBersih = hartaBersih,
                    amAwal = 4,
                    amAkhir = 4,
                    specialCase = SpecialCase.UMARIYATAIN,
                    specialCaseNote = "Kasus Umariyatain (Gharawain): Ahli waris hanya Istri, Ibu, dan Ayah. Ibu mendapat 1/3 dari sisa harta setelah bagian Istri agar bagian Ayah tetap 2× bagian Ibu.",
                    allocations = allocations,
                    blockedHeirs = blocked
                )
            }
        }

        // 4. Check Special Case: MUSYTARAKAH (Himariyah - Mazhab Syafi'i)
        // Husband (1/2) + Mother/Grandmother (1/6) + >=2 Maternal Siblings (1/3) + Full Brother(s)
        val totalActiveSeibu = activeSdrSeibuLk + activeSdrSeibuPr
        val hasMotherOrGrandmother = ibuHidup || activeNenekIbu || activeNenekAyah
        val isMusytarakah = hasSuami &&
            !hasFuruWarits &&
            !ayahHidup &&
            !activeKakek &&
            hasMotherOrGrandmother &&
            totalActiveSeibu >= 2 &&
            activeSdrKandungLk >= 1

        if (isMusytarakah) {
            val allocations = mutableListOf<MutableAllocation>()
            allocations += MutableAllocation(
                key = "suami",
                heirName = "Suami",
                count = 1,
                category = ShareCategory.DZAWIL_FURUDH,
                initialFardh = Fraction.HALF,
                finalFraction = Fraction.HALF,
                isSpouse = true,
                reason = "Mendapat 1/2 karena pewaris tidak meninggalkan keturunan (QS. An-Nisa: 12)."
            )
            if (ibuHidup) {
                allocations += MutableAllocation(
                    key = "ibu",
                    heirName = "Ibu",
                    count = 1,
                    category = ShareCategory.DZAWIL_FURUDH,
                    initialFardh = Fraction.SIXTH,
                    finalFraction = Fraction.SIXTH,
                    reason = "Mendapat 1/6 karena pewaris memiliki 2 atau lebih saudara (QS. An-Nisa: 11)."
                )
            } else {
                addGrandmotherAllocations(allocations, activeNenekIbu, activeNenekAyah)
            }

            val totalSharedHeads = totalActiveSeibu + activeSdrKandungLk + activeSdrKandungPr
            val perHead = Fraction.THIRD / totalSharedHeads

            if (activeSdrSeibuLk > 0) {
                allocations += MutableAllocation(
                    key = "sdr_seibu_lk",
                    heirName = "Saudara Seibu Laki-laki",
                    count = activeSdrSeibuLk,
                    category = ShareCategory.DZAWIL_FURUDH,
                    initialFardh = perHead * activeSdrSeibuLk,
                    finalFraction = perHead * activeSdrSeibuLk,
                    reason = "Kasus Musytarakah: Berbagi bagian 1/3 secara merata (1:1) bersama Saudara Kandung."
                )
            }
            if (activeSdrSeibuPr > 0) {
                allocations += MutableAllocation(
                    key = "sdr_seibu_pr",
                    heirName = "Saudari Seibu Perempuan",
                    count = activeSdrSeibuPr,
                    category = ShareCategory.DZAWIL_FURUDH,
                    initialFardh = perHead * activeSdrSeibuPr,
                    finalFraction = perHead * activeSdrSeibuPr,
                    reason = "Kasus Musytarakah: Berbagi bagian 1/3 secara merata (1:1) bersama Saudara Kandung."
                )
            }
            if (activeSdrKandungLk > 0) {
                allocations += MutableAllocation(
                    key = "sdr_kandung_lk",
                    heirName = "Saudara Kandung Laki-laki",
                    count = activeSdrKandungLk,
                    category = ShareCategory.DZAWIL_FURUDH,
                    initialFardh = perHead * activeSdrKandungLk,
                    finalFraction = perHead * activeSdrKandungLk,
                    reason = "Kasus Musytarakah (Mazhab Syafi'i): Ikut berbagi bagian 1/3 secara merata (1:1) bersama Saudara Seibu karena sama-sama satu ibu."
                )
            }
            if (activeSdrKandungPr > 0) {
                allocations += MutableAllocation(
                    key = "sdr_kandung_pr",
                    heirName = "Saudari Kandung Perempuan",
                    count = activeSdrKandungPr,
                    category = ShareCategory.DZAWIL_FURUDH,
                    initialFardh = perHead * activeSdrKandungPr,
                    finalFraction = perHead * activeSdrKandungPr,
                    reason = "Kasus Musytarakah (Mazhab Syafi'i): Ikut berbagi bagian 1/3 secara merata (1:1) bersama Saudara Seibu."
                )
            }

            return buildResult(
                input = input,
                hartaKotor = hartaKotor,
                biayaJenazah = biayaJenazah,
                hutang = hutang,
                wasiatDiakui = wasiatDiakui,
                wasiatMelebihiSepertiga = wasiatMelebihiSepertiga,
                hartaBersih = hartaBersih,
                amAwal = 6,
                amAkhir = 6,
                specialCase = SpecialCase.MUSYTARAKAH,
                specialCaseNote = "Kasus Musytarakah (Al-Himariyah) menurut Mazhab Syafi'i: Bagian Dzawil Furudh (Suami 1/2, Ibu/Nenek 1/6, Saudara Seibu 1/3) menghabiskan harta, sehingga Saudara Kandung ikut berbagi bagian 1/3 secara rata bersama Saudara Seibu.",
                allocations = allocations,
                blockedHeirs = blocked
            )
        }

        // 5. Assign Standard Dzawil Furudh (Fixed Shares)
        val fardhList = mutableListOf<MutableAllocation>()

        // Spouse
        if (hasSuami) {
            val f = if (hasFuruWarits) Fraction.QUARTER else Fraction.HALF
            val reason = if (hasFuruWarits) {
                "Mendapat 1/4 karena pewaris meninggalkan anak/cucu (QS. An-Nisa: 12)."
            } else {
                "Mendapat 1/2 karena pewaris tidak meninggalkan anak/cucu (QS. An-Nisa: 12)."
            }
            fardhList += MutableAllocation(
                key = "suami",
                heirName = "Suami",
                count = 1,
                category = ShareCategory.DZAWIL_FURUDH,
                initialFardh = f,
                finalFraction = f,
                isSpouse = true,
                reason = reason
            )
        } else if (hasIstri) {
            val f = if (hasFuruWarits) Fraction.EIGHTH else Fraction.QUARTER
            val label = if (jumlahIstri > 1) "Istri ($jumlahIstri orang)" else "Istri"
            val sharedNote = if (jumlahIstri > 1) " Dibagi rata untuk $jumlahIstri istri." else ""
            val reason = if (hasFuruWarits) {
                "Mendapat 1/8 karena pewaris meninggalkan anak/cucu (QS. An-Nisa: 12).$sharedNote"
            } else {
                "Mendapat 1/4 karena pewaris tidak meninggalkan anak/cucu (QS. An-Nisa: 12).$sharedNote"
            }
            fardhList += MutableAllocation(
                key = "istri",
                heirName = label,
                count = jumlahIstri,
                category = ShareCategory.DZAWIL_FURUDH,
                initialFardh = f,
                finalFraction = f,
                isSpouse = true,
                reason = reason
            )
        }

        // Mother or Grandmothers
        if (ibuHidup) {
            val reduceToSixth = hasFuruWarits || totalAllSiblings >= 2
            val f = if (reduceToSixth) Fraction.SIXTH else Fraction.THIRD
            val reason = when {
                hasFuruWarits && totalAllSiblings >= 2 ->
                    "Mendapat 1/6 karena pewaris meninggalkan keturunan dan 2+ saudara (QS. An-Nisa: 11)."
                hasFuruWarits ->
                    "Mendapat 1/6 karena pewaris meninggalkan anak/cucu (QS. An-Nisa: 11)."
                totalAllSiblings >= 2 ->
                    "Mendapat 1/6 karena pewaris memiliki 2 atau lebih saudara (QS. An-Nisa: 11)."
                else ->
                    "Mendapat 1/3 karena pewaris tidak memiliki keturunan dan saudara kurang dari 2 orang (QS. An-Nisa: 11)."
            }
            fardhList += MutableAllocation(
                key = "ibu",
                heirName = "Ibu",
                count = 1,
                category = ShareCategory.DZAWIL_FURUDH,
                initialFardh = f,
                finalFraction = f,
                reason = reason
            )
        } else {
            addGrandmotherAllocations(fardhList, activeNenekIbu, activeNenekAyah)
        }

        // Father (fixed 1/6 if there is any descendant; pure asabah if no descendant)
        if (ayahHidup && hasFuruWarits) {
            fardhList += MutableAllocation(
                key = "ayah",
                heirName = "Ayah",
                count = 1,
                category = ShareCategory.DZAWIL_FURUDH,
                initialFardh = Fraction.SIXTH,
                finalFraction = Fraction.SIXTH,
                reason = if (hasMaleDescendant) {
                    "Mendapat 1/6 karena pewaris meninggalkan keturunan laki-laki (QS. An-Nisa: 11)."
                } else {
                    "Mendapat 1/6 sebagai Dzawil Furudh karena pewaris meninggalkan keturunan perempuan (QS. An-Nisa: 11)."
                }
            )
        } else if (activeKakek && hasFuruWarits) {
            fardhList += MutableAllocation(
                key = "kakek",
                heirName = "Kakek (Ayah dari Ayah)",
                count = 1,
                category = ShareCategory.DZAWIL_FURUDH,
                initialFardh = Fraction.SIXTH,
                finalFraction = Fraction.SIXTH,
                reason = if (hasMaleDescendant) {
                    "Mendapat 1/6 menggantikan posisi Ayah karena pewaris meninggalkan keturunan laki-laki."
                } else {
                    "Mendapat 1/6 menggantikan posisi Ayah karena pewaris meninggalkan keturunan perempuan."
                }
            )
        }

        // Daughters (fardh only when no sons)
        if (anakPr > 0 && anakLk == 0) {
            val f = if (anakPr == 1) Fraction.HALF else Fraction.TWO_THIRDS
            val reason = if (anakPr == 1) {
                "Mendapat 1/2 karena hanya 1 Anak Perempuan dan tidak ada Anak Laki-laki (QS. An-Nisa: 11)."
            } else {
                "Mendapat 2/3 dibagi rata karena terdapat $anakPr Anak Perempuan tanpa Anak Laki-laki (QS. An-Nisa: 11)."
            }
            fardhList += MutableAllocation(
                key = "anak_pr",
                heirName = "Anak Perempuan",
                count = anakPr,
                category = ShareCategory.DZAWIL_FURUDH,
                initialFardh = f,
                finalFraction = f,
                reason = reason
            )
        }

        // Son's Daughters (fardh only when no sons and no son's sons)
        if (activeCucuPr > 0 && activeCucuLk == 0) {
            val (f, reason) = when (anakPr) {
                0 -> if (activeCucuPr == 1) {
                    Fraction.HALF to "Mendapat 1/2 karena tidak ada Anak dan tidak ada Cucu Laki-laki."
                } else {
                    Fraction.TWO_THIRDS to "Mendapat 2/3 dibagi rata karena $activeCucuPr Cucu Perempuan tanpa Anak dan tanpa Cucu Laki-laki."
                }
                else -> // anakPr == 1
                    Fraction.SIXTH to "Mendapat 1/6 sebagai penyempurna 2/3 (Takmilah Tsulutsain) bersama 1 Anak Perempuan."
            }
            fardhList += MutableAllocation(
                key = "cucu_pr",
                heirName = "Cucu Perempuan (dari Anak Laki-laki)",
                count = activeCucuPr,
                category = ShareCategory.DZAWIL_FURUDH,
                initialFardh = f,
                finalFraction = f,
                reason = reason
            )
        }

        // Full Sisters (fardh only if no full brothers and no female descendants)
        if (activeSdrKandungPr > 0 && activeSdrKandungLk == 0 && !hasFemaleDescendantOnly) {
            val f = if (activeSdrKandungPr == 1) Fraction.HALF else Fraction.TWO_THIRDS
            val reason = if (activeSdrKandungPr == 1) {
                "Mendapat 1/2 karena 1 Saudari Kandung tanpa keturunan, Ayah, dan Saudara Kandung Laki-laki (QS. An-Nisa: 176)."
            } else {
                "Mendapat 2/3 dibagi rata untuk $activeSdrKandungPr Saudari Kandung (QS. An-Nisa: 176)."
            }
            fardhList += MutableAllocation(
                key = "sdr_kandung_pr",
                heirName = "Saudari Kandung Perempuan",
                count = activeSdrKandungPr,
                category = ShareCategory.DZAWIL_FURUDH,
                initialFardh = f,
                finalFraction = f,
                reason = reason
            )
        }

        // Paternal Half-Sisters (fardh only if no paternal half-brothers and no female descendants)
        if (activeSdrSeayahPr > 0 && activeSdrSeayahLk == 0 && !hasFemaleDescendantOnly) {
            val (f, reason) = if (activeSdrKandungPr == 0) {
                if (activeSdrSeayahPr == 1) {
                    Fraction.HALF to "Mendapat 1/2 karena 1 Saudari Seayah tanpa Saudara Kandung dan Saudara Seayah Laki-laki."
                } else {
                    Fraction.TWO_THIRDS to "Mendapat 2/3 dibagi rata untuk $activeSdrSeayahPr Saudari Seayah."
                }
            } else {
                // activeSdrKandungPr == 1
                Fraction.SIXTH to "Mendapat 1/6 sebagai penyempurna 2/3 (Takmilah Tsulutsain) bersama 1 Saudari Kandung Perempuan."
            }
            fardhList += MutableAllocation(
                key = "sdr_seayah_pr",
                heirName = "Saudari Seayah Perempuan",
                count = activeSdrSeayahPr,
                category = ShareCategory.DZAWIL_FURUDH,
                initialFardh = f,
                finalFraction = f,
                reason = reason
            )
        }

        // Maternal Half-Siblings (1/6 for 1; 1/3 shared equally 1:1 for >= 2)
        if (totalActiveSeibu > 0) {
            val totalMaternalShare = if (totalActiveSeibu == 1) Fraction.SIXTH else Fraction.THIRD
            if (activeSdrSeibuLk > 0) {
                val share = totalMaternalShare * Fraction.of(activeSdrSeibuLk, totalActiveSeibu)
                val reason = if (totalActiveSeibu == 1) {
                    "Mendapat 1/6 karena 1 Saudara Seibu dalam kondisi kalalah (QS. An-Nisa: 12)."
                } else {
                    "Berbagi bagian 1/3 secara merata (1:1 antara laki-laki dan perempuan) untuk total $totalActiveSeibu Saudara Seibu (QS. An-Nisa: 12)."
                }
                fardhList += MutableAllocation(
                    key = "sdr_seibu_lk",
                    heirName = "Saudara Seibu Laki-laki",
                    count = activeSdrSeibuLk,
                    category = ShareCategory.DZAWIL_FURUDH,
                    initialFardh = share,
                    finalFraction = share,
                    reason = reason
                )
            }
            if (activeSdrSeibuPr > 0) {
                val share = totalMaternalShare * Fraction.of(activeSdrSeibuPr, totalActiveSeibu)
                val reason = if (totalActiveSeibu == 1) {
                    "Mendapat 1/6 karena 1 Saudari Seibu dalam kondisi kalalah (QS. An-Nisa: 12)."
                } else {
                    "Berbagi bagian 1/3 secara merata (1:1 antara laki-laki dan perempuan) untuk total $totalActiveSeibu Saudara Seibu (QS. An-Nisa: 12)."
                }
                fardhList += MutableAllocation(
                    key = "sdr_seibu_pr",
                    heirName = "Saudari Seibu Perempuan",
                    count = activeSdrSeibuPr,
                    category = ShareCategory.DZAWIL_FURUDH,
                    initialFardh = share,
                    finalFraction = share,
                    reason = reason
                )
            }
        }

        // 6. Identify highest-priority Ashabah (residuary heir(s))
        val asabahGroup = identifyAsabah(
            anakLk = anakLk,
            anakPr = anakPr,
            activeCucuLk = activeCucuLk,
            activeCucuPr = activeCucuPr,
            ayahHidup = ayahHidup,
            activeKakek = activeKakek,
            hasMaleDescendant = hasMaleDescendant,
            hasFemaleDescendantOnly = hasFemaleDescendantOnly,
            activeSdrKandungLk = activeSdrKandungLk,
            activeSdrKandungPr = activeSdrKandungPr,
            activeSdrSeayahLk = activeSdrSeayahLk,
            activeSdrSeayahPr = activeSdrSeayahPr
        )

        // 7. No heirs at all -> Baitul Mal
        if (fardhList.isEmpty() && asabahGroup == null) {
            val baitulMal = listOf(
                MutableAllocation(
                    key = "baitul_mal",
                    heirName = "Baitul Mal / Kas Umat",
                    count = 1,
                    category = ShareCategory.BAITUL_MAL,
                    initialFardh = null,
                    finalFraction = Fraction.ONE,
                    reason = "Tidak terdapat ahli waris yang berhak menerima warisan sehingga harta diserahkan ke Baitul Mal."
                )
            )
            return buildResult(
                input = input,
                hartaKotor = hartaKotor,
                biayaJenazah = biayaJenazah,
                hutang = hutang,
                wasiatDiakui = wasiatDiakui,
                wasiatMelebihiSepertiga = wasiatMelebihiSepertiga,
                hartaBersih = hartaBersih,
                amAwal = 1,
                amAkhir = 1,
                specialCase = SpecialCase.BAITUL_MAL,
                specialCaseNote = "Tidak ada ahli waris yang hidup atau berhak mewarisi. Menurut syariat Islam, harta peninggalan diserahkan kepada Baitul Mal.",
                allocations = baitulMal,
                blockedHeirs = blocked
            )
        }

        // 8. Sum fixed shares and determine Normal vs 'Aul vs Radd
        val totalFardh = fardhList.fold(Fraction.ZERO) { acc, item -> acc + item.finalFraction }
        val amAwal = if (fardhList.isNotEmpty()) {
            Fraction.lcmOfDenominators(fardhList.mapNotNull { it.initialFardh })
        } else {
            asabahGroup?.totalWeight ?: 1
        }

        val finalAllocations = fardhList.toMutableList()
        var specialCase = SpecialCase.NORMAL
        var specialCaseNote: String? = null
        val amAkhir: Int

        when {
            // CASE A: 'AUL (Total fixed shares exceed 1)
            totalFardh > Fraction.ONE -> {
                specialCase = SpecialCase.AUL
                var sumNumerators = BigInteger.ZERO
                val amAwalBi = BigInteger.valueOf(amAwal.toLong())
                for (item in finalAllocations) {
                    val f = item.initialFardh ?: Fraction.ZERO
                    sumNumerators += f.numerator * (amAwalBi / f.denominator)
                    item.finalFraction = f / totalFardh
                }
                amAkhir = sumNumerators.toInt()
                specialCaseNote =
                    "Terjadi Kasus 'Aul karena jumlah bagian Dzawil Furudh (${totalFardh.toDisplayString()}) melebihi 1. Asal Masalah dinaikkan dari $amAwal menjadi $amAkhir sehingga seluruh bagian disesuaikan secara proporsional."

                // If a pure asabah exists (not already in fardhList), note that residue is exhausted
                if (asabahGroup != null && !asabahGroup.mergesIntoExistingKey) {
                    for (member in asabahGroup.members) {
                        blocked += BlockedHeir(
                            heirName = member.heirName,
                            count = member.count,
                            blockedBy = "Ashabul Furudh (Harta Habis / 'Aul)",
                            reason = "Sebagai Ashabah, tidak memperoleh sisa karena harta telah habis dibagikan kepada Dzawil Furudh."
                        )
                    }
                }
            }

            // CASE B: Exact sum == 1
            totalFardh == Fraction.ONE -> {
                amAkhir = amAwal
                if (asabahGroup != null && !asabahGroup.mergesIntoExistingKey) {
                    for (member in asabahGroup.members) {
                        blocked += BlockedHeir(
                            heirName = member.heirName,
                            count = member.count,
                            blockedBy = "Ashabul Furudh (Harta Habis)",
                            reason = "Sebagai Ashabah, tidak memperoleh sisa karena total bagian Dzawil Furudh tepat 1 (100%)."
                        )
                    }
                }
            }

            // CASE C: Residue exists (totalFardh < 1) AND there IS an Ashabah
            asabahGroup != null -> {
                val remainder = Fraction.ONE - totalFardh
                if (asabahGroup.mergesIntoExistingKey) {
                    // Father or Grandfather who already has 1/6 fardh also takes remaining residue!
                    val existing = finalAllocations.first { it.key == asabahGroup.members.first().key }
                    existing.finalFraction = existing.finalFraction + remainder
                    existing.category = ShareCategory.FARDH_DAN_ASHABAH
                    existing.reason =
                        "Mendapat 1/6 (Dzawil Furudh) ditambah sisa harta (${remainder.toDisplayString()}) sebagai Ashabah karena tidak ada keturunan laki-laki."
                } else {
                    val totalWeight = asabahGroup.totalWeight
                    for (member in asabahGroup.members) {
                        val memberShare = remainder * Fraction.of(member.weight, totalWeight)
                        finalAllocations += MutableAllocation(
                            key = member.key,
                            heirName = member.heirName,
                            count = member.count,
                            category = member.category,
                            initialFardh = null,
                            finalFraction = memberShare,
                            reason = member.reason
                        )
                    }
                }
                amAkhir = Fraction.lcmOfDenominators(finalAllocations.map { it.finalFraction })
                    .coerceAtLeast(amAwal)
            }

            // CASE D: Residue exists (totalFardh < 1) AND NO Ashabah -> RADD!
            else -> {
                specialCase = SpecialCase.RADD
                val nonSpouseHeirs = finalAllocations.filter { !it.isSpouse }
                val spouseHeirs = finalAllocations.filter { it.isSpouse }

                if (nonSpouseHeirs.isNotEmpty()) {
                    val spouseTotal = spouseHeirs.fold(Fraction.ZERO) { acc, h -> acc + h.finalFraction }
                    val distributableForBlood = Fraction.ONE - spouseTotal
                    val nonSpouseFardhSum = nonSpouseHeirs.fold(Fraction.ZERO) { acc, h -> acc + h.finalFraction }

                    for (heir in nonSpouseHeirs) {
                        val raddFraction = distributableForBlood * (heir.finalFraction / nonSpouseFardhSum)
                        heir.finalFraction = raddFraction
                        heir.reason += " Mendapat tambahan Radd secara proporsional karena tidak ada Ashabah."
                    }

                    if (spouseHeirs.isEmpty()) {
                        var sumNum = BigInteger.ZERO
                        val amAwalBi = BigInteger.valueOf(amAwal.toLong())
                        for (item in nonSpouseHeirs) {
                            val f = item.initialFardh ?: Fraction.ZERO
                            sumNum += f.numerator * (amAwalBi / f.denominator)
                        }
                        amAkhir = sumNum.toInt()
                        specialCaseNote =
                            "Terjadi Kasus Radd karena total bagian Dzawil Furudh (${totalFardh.toDisplayString()}) kurang dari 1 dan tidak ada Ashabah. Asal Masalah diturunkan dari $amAwal menjadi $amAkhir."
                    } else {
                        amAkhir = Fraction.lcmOfDenominators(finalAllocations.map { it.finalFraction })
                        specialCaseNote =
                            "Terjadi Kasus Radd karena total bagian Dzawil Furudh (${totalFardh.toDisplayString()}) kurang dari 1 dan tidak ada Ashabah. Sesuai Jumhur Ulama, sisa harta dikembalikan secara proporsional kepada ahli waris nasab (bukan Suami/Istri)."
                    }
                } else {
                    // Only Spouse exists (no blood relatives at all)
                    val spouse = spouseHeirs.first()
                    spouse.finalFraction = Fraction.ONE
                    spouse.reason += " Menerima seluruh sisa harta (Radd) sesuai KHI / pendapat Utsman bin Affan karena tidak ada ahli waris nasab lain."
                    amAkhir = 1
                    specialCaseNote =
                        "Terjadi Kasus Radd kepada Pasangan: Hanya terdapat ${spouse.heirName} tanpa ahli waris nasab lainnya. Sesuai KHI, sisa harta dikembalikan kepada pasangan (sebagian ulama menyerahkan sisa ke Baitul Mal)."
                }
            }
        }

        return buildResult(
            input = input,
            hartaKotor = hartaKotor,
            biayaJenazah = biayaJenazah,
            hutang = hutang,
            wasiatDiakui = wasiatDiakui,
            wasiatMelebihiSepertiga = wasiatMelebihiSepertiga,
            hartaBersih = hartaBersih,
            amAwal = amAwal,
            amAkhir = amAkhir,
            specialCase = specialCase,
            specialCaseNote = specialCaseNote,
            allocations = finalAllocations,
            blockedHeirs = blocked
        )
    }

    private fun addGrandmotherAllocations(
        target: MutableList<MutableAllocation>,
        activeNenekIbu: Boolean,
        activeNenekAyah: Boolean
    ) {
        if (activeNenekIbu && activeNenekAyah) {
            val halfSixth = Fraction.SIXTH / 2
            target += MutableAllocation(
                key = "nenek_ibu",
                heirName = "Nenek (Ibu dari Ibu)",
                count = 1,
                category = ShareCategory.DZAWIL_FURUDH,
                initialFardh = halfSixth,
                finalFraction = halfSixth,
                reason = "Berbagi bagian 1/6 secara rata (masing-masing 1/12) bersama Nenek dari pihak Ayah."
            )
            target += MutableAllocation(
                key = "nenek_ayah",
                heirName = "Nenek (Ibu dari Ayah)",
                count = 1,
                category = ShareCategory.DZAWIL_FURUDH,
                initialFardh = halfSixth,
                finalFraction = halfSixth,
                reason = "Berbagi bagian 1/6 secara rata (masing-masing 1/12) bersama Nenek dari pihak Ibu."
            )
        } else if (activeNenekIbu) {
            target += MutableAllocation(
                key = "nenek_ibu",
                heirName = "Nenek (Ibu dari Ibu)",
                count = 1,
                category = ShareCategory.DZAWIL_FURUDH,
                initialFardh = Fraction.SIXTH,
                finalFraction = Fraction.SIXTH,
                reason = "Mendapat 1/6 karena Ibu pewaris telah wafat."
            )
        } else if (activeNenekAyah) {
            target += MutableAllocation(
                key = "nenek_ayah",
                heirName = "Nenek (Ibu dari Ayah)",
                count = 1,
                category = ShareCategory.DZAWIL_FURUDH,
                initialFardh = Fraction.SIXTH,
                finalFraction = Fraction.SIXTH,
                reason = "Mendapat 1/6 karena Ibu dan Ayah pewaris telah wafat."
            )
        }
    }

    private data class AsabahMember(
        val key: String,
        val heirName: String,
        val count: Int,
        val weight: Int,
        val category: ShareCategory,
        val reason: String
    )

    private data class AsabahGroup(
        val members: List<AsabahMember>,
        val mergesIntoExistingKey: Boolean = false
    ) {
        val totalWeight: Int get() = members.sumOf { it.weight }
    }

    private fun identifyAsabah(
        anakLk: Int,
        anakPr: Int,
        activeCucuLk: Int,
        activeCucuPr: Int,
        ayahHidup: Boolean,
        activeKakek: Boolean,
        hasMaleDescendant: Boolean,
        hasFemaleDescendantOnly: Boolean,
        activeSdrKandungLk: Int,
        activeSdrKandungPr: Int,
        activeSdrSeayahLk: Int,
        activeSdrSeayahPr: Int
    ): AsabahGroup? {
        // 1. Sons (+ Daughters as Asabah bil-ghair, 2:1)
        if (anakLk > 0) {
            val members = mutableListOf(
                AsabahMember(
                    key = "anak_lk",
                    heirName = "Anak Laki-laki",
                    count = anakLk,
                    weight = anakLk * 2,
                    category = ShareCategory.ASHABAH_BIN_NAFSI,
                    reason = if (anakPr > 0) {
                        "Mendapat sisa harta sebagai Ashabah bersama Anak Perempuan dengan rasio 2:1 (QS. An-Nisa: 11)."
                    } else {
                        "Mendapat seluruh sisa harta sebagai Ashabah bin-Nafsi (QS. An-Nisa: 11)."
                    }
                )
            )
            if (anakPr > 0) {
                members += AsabahMember(
                    key = "anak_pr",
                    heirName = "Anak Perempuan",
                    count = anakPr,
                    weight = anakPr,
                    category = ShareCategory.ASHABAH_BIL_GHAIR,
                    reason = "Menjadi Ashabah bil-Ghair bersama Anak Laki-laki dengan rasio 1:2 (QS. An-Nisa: 11)."
                )
            }
            return AsabahGroup(members)
        }

        // 2. Son's Sons (+ Son's Daughters as Asabah bil-ghair, 2:1)
        if (activeCucuLk > 0) {
            val members = mutableListOf(
                AsabahMember(
                    key = "cucu_lk",
                    heirName = "Cucu Laki-laki (dari Anak Laki-laki)",
                    count = activeCucuLk,
                    weight = activeCucuLk * 2,
                    category = ShareCategory.ASHABAH_BIN_NAFSI,
                    reason = if (activeCucuPr > 0) {
                        "Mendapat sisa harta sebagai Ashabah bersama Cucu Perempuan dengan rasio 2:1."
                    } else {
                        "Mendapat seluruh sisa harta sebagai Ashabah bin-Nafsi menggantikan Anak Laki-laki."
                    }
                )
            )
            if (activeCucuPr > 0) {
                members += AsabahMember(
                    key = "cucu_pr",
                    heirName = "Cucu Perempuan (dari Anak Laki-laki)",
                    count = activeCucuPr,
                    weight = activeCucuPr,
                    category = ShareCategory.ASHABAH_BIL_GHAIR,
                    reason = "Menjadi Ashabah bil-Ghair bersama Cucu Laki-laki dengan rasio 1:2."
                )
            }
            return AsabahGroup(members)
        }

        // 3. Father (pure asabah if no descendants, or Fardh + Asabah if female descendants only)
        if (ayahHidup && !hasMaleDescendant) {
            return AsabahGroup(
                members = listOf(
                    AsabahMember(
                        key = "ayah",
                        heirName = "Ayah",
                        count = 1,
                        weight = 1,
                        category = ShareCategory.ASHABAH_BIN_NAFSI,
                        reason = "Mendapat sisa harta sebagai Ashabah bin-Nafsi karena pewaris tidak memiliki keturunan."
                    )
                ),
                mergesIntoExistingKey = hasFemaleDescendantOnly
            )
        }

        // 4. Grandfather (if Father is deceased)
        if (activeKakek && !hasMaleDescendant) {
            return AsabahGroup(
                members = listOf(
                    AsabahMember(
                        key = "kakek",
                        heirName = "Kakek (Ayah dari Ayah)",
                        count = 1,
                        weight = 1,
                        category = ShareCategory.ASHABAH_BIN_NAFSI,
                        reason = "Mendapat sisa harta sebagai Ashabah bin-Nafsi menggantikan posisi Ayah."
                    )
                ),
                mergesIntoExistingKey = hasFemaleDescendantOnly
            )
        }

        // 5. Full Brothers (+ Full Sisters as Asabah bil-ghair, 2:1)
        if (activeSdrKandungLk > 0) {
            val members = mutableListOf(
                AsabahMember(
                    key = "sdr_kandung_lk",
                    heirName = "Saudara Kandung Laki-laki",
                    count = activeSdrKandungLk,
                    weight = activeSdrKandungLk * 2,
                    category = ShareCategory.ASHABAH_BIN_NAFSI,
                    reason = if (activeSdrKandungPr > 0) {
                        "Mendapat sisa harta sebagai Ashabah bersama Saudari Kandung dengan rasio 2:1 (QS. An-Nisa: 176)."
                    } else {
                        "Mendapat sisa harta sebagai Ashabah bin-Nafsi (QS. An-Nisa: 176)."
                    }
                )
            )
            if (activeSdrKandungPr > 0) {
                members += AsabahMember(
                    key = "sdr_kandung_pr",
                    heirName = "Saudari Kandung Perempuan",
                    count = activeSdrKandungPr,
                    weight = activeSdrKandungPr,
                    category = ShareCategory.ASHABAH_BIL_GHAIR,
                    reason = "Menjadi Ashabah bil-Ghair bersama Saudara Kandung Laki-laki dengan rasio 1:2 (QS. An-Nisa: 176)."
                )
            }
            return AsabahGroup(members)
        }

        // 6. Full Sisters as Asabah ma'al-ghair (with female descendants only)
        if (activeSdrKandungPr > 0 && hasFemaleDescendantOnly) {
            return AsabahGroup(
                members = listOf(
                    AsabahMember(
                        key = "sdr_kandung_pr",
                        heirName = "Saudari Kandung Perempuan",
                        count = activeSdrKandungPr,
                        weight = activeSdrKandungPr,
                        category = ShareCategory.ASHABAH_MAAL_GHAIR,
                        reason = "Menjadi Ashabah ma'al-Ghair mengambil sisa harta karena bersama Anak/Cucu Perempuan."
                    )
                )
            )
        }

        // 7. Paternal Half-Brothers (+ Paternal Half-Sisters as Asabah bil-ghair, 2:1)
        if (activeSdrSeayahLk > 0) {
            val members = mutableListOf(
                AsabahMember(
                    key = "sdr_seayah_lk",
                    heirName = "Saudara Seayah Laki-laki",
                    count = activeSdrSeayahLk,
                    weight = activeSdrSeayahLk * 2,
                    category = ShareCategory.ASHABAH_BIN_NAFSI,
                    reason = if (activeSdrSeayahPr > 0) {
                        "Mendapat sisa harta sebagai Ashabah bersama Saudari Seayah dengan rasio 2:1."
                    } else {
                        "Mendapat sisa harta sebagai Ashabah bin-Nafsi."
                    }
                )
            )
            if (activeSdrSeayahPr > 0) {
                members += AsabahMember(
                    key = "sdr_seayah_pr",
                    heirName = "Saudari Seayah Perempuan",
                    count = activeSdrSeayahPr,
                    weight = activeSdrSeayahPr,
                    category = ShareCategory.ASHABAH_BIL_GHAIR,
                    reason = "Menjadi Ashabah bil-Ghair bersama Saudara Seayah Laki-laki dengan rasio 1:2."
                )
            }
            return AsabahGroup(members)
        }

        // 8. Paternal Half-Sisters as Asabah ma'al-ghair (with female descendants only)
        if (activeSdrSeayahPr > 0 && hasFemaleDescendantOnly) {
            return AsabahGroup(
                members = listOf(
                    AsabahMember(
                        key = "sdr_seayah_pr",
                        heirName = "Saudari Seayah Perempuan",
                        count = activeSdrSeayahPr,
                        weight = activeSdrSeayahPr,
                        category = ShareCategory.ASHABAH_MAAL_GHAIR,
                        reason = "Menjadi Ashabah ma'al-Ghair mengambil sisa harta karena bersama Anak/Cucu Perempuan."
                    )
                )
            )
        }

        return null
    }

    private fun sanitizeInput(input: WarisInput): WarisInput {
        return input.copy(
            jumlahIstri = input.jumlahIstri.coerceIn(0, 4),
            anakLakiLaki = max(0, input.anakLakiLaki),
            anakPerempuan = max(0, input.anakPerempuan),
            cucuLakiLaki = max(0, input.cucuLakiLaki),
            cucuPerempuan = max(0, input.cucuPerempuan),
            saudaraKandungLaki = max(0, input.saudaraKandungLaki),
            saudaraKandungPerempuan = max(0, input.saudaraKandungPerempuan),
            saudaraSeayahLaki = max(0, input.saudaraSeayahLaki),
            saudaraSeayahPerempuan = max(0, input.saudaraSeayahPerempuan),
            saudaraSeibuLaki = max(0, input.saudaraSeibuLaki),
            saudaraSeibuPerempuan = max(0, input.saudaraSeibuPerempuan),
            hartaKotor = max(0.0, input.hartaKotor),
            biayaJenazah = max(0.0, input.biayaJenazah),
            hutang = max(0.0, input.hutang),
            wasiat = max(0.0, input.wasiat)
        )
    }

    private fun buildResult(
        input: WarisInput,
        hartaKotor: Double,
        biayaJenazah: Double,
        hutang: Double,
        wasiatDiakui: Double,
        wasiatMelebihiSepertiga: Boolean,
        hartaBersih: Double,
        amAwal: Int,
        amAkhir: Int,
        specialCase: SpecialCase,
        specialCaseNote: String?,
        allocations: List<MutableAllocation>,
        blockedHeirs: List<BlockedHeir>
    ): WarisResult {
        val shares = allocations.map { alloc ->
            val safeCount = max(1, alloc.count)
            val perPersonFrac = alloc.finalFraction / safeCount
            val totalAmount = alloc.finalFraction.multiplyAmount(hartaBersih)
            val perPersonAmount = perPersonFrac.multiplyAmount(hartaBersih)
            HeirShare(
                heirName = alloc.heirName,
                count = safeCount,
                category = alloc.category,
                initialFraction = alloc.initialFardh,
                finalFraction = alloc.finalFraction,
                perPersonFraction = perPersonFrac,
                totalAmount = totalAmount,
                perPersonAmount = perPersonAmount,
                percentage = alloc.finalFraction.toPercentage(),
                reason = alloc.reason
            )
        }

        return WarisResult(
            input = input,
            hartaKotor = hartaKotor,
            biayaJenazah = biayaJenazah,
            hutang = hutang,
            wasiatDiakui = wasiatDiakui,
            wasiatMelebihiSepertiga = wasiatMelebihiSepertiga,
            hartaBersih = hartaBersih,
            asalMasalahAwal = amAwal,
            asalMasalahAkhir = amAkhir,
            specialCase = specialCase,
            specialCaseNote = specialCaseNote,
            shares = shares,
            blockedHeirs = blockedHeirs
        )
    }
}
