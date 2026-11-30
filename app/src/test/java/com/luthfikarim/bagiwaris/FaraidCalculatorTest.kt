package com.luthfikarim.bagiwaris

import com.luthfikarim.bagiwaris.domain.AssetType
import com.luthfikarim.bagiwaris.domain.FaraidCalculator
import com.luthfikarim.bagiwaris.domain.FormatUtils
import com.luthfikarim.bagiwaris.domain.Fraction
import com.luthfikarim.bagiwaris.domain.Gender
import com.luthfikarim.bagiwaris.domain.MaritalStatus
import com.luthfikarim.bagiwaris.domain.ShareCategory
import com.luthfikarim.bagiwaris.domain.SpecialCase
import com.luthfikarim.bagiwaris.domain.SpouseCondition
import com.luthfikarim.bagiwaris.domain.WarisInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FaraidCalculatorTest {

    private fun assertTotalEqualsOne(result: com.luthfikarim.bagiwaris.domain.WarisResult) {
        val sum = result.shares.fold(Fraction.ZERO) { acc, share -> acc + share.finalFraction }
        assertEquals("Total distributed fractions must equal 1", Fraction.ONE, sum)
    }

    @Test
    fun istri_anakLakiDanPerempuan_rasioDuaBandingSatu() {
        // Istri (1/8) + 2 Anak Laki-laki + 1 Anak Perempuan
        // Sisa = 7/8, total weight = 2*2 + 1 = 5
        // Anak Laki-laki (2 orang): 7/8 * 4/5 = 7/10 (per orang 7/20)
        // Anak Perempuan (1 orang): 7/8 * 1/5 = 7/40
        val input = WarisInput(
            namaPewaris = "Budi",
            gender = Gender.LAKI_LAKI,
            maritalStatus = MaritalStatus.SUDAH_MENIKAH,
            spouseCondition = SpouseCondition.MASIH_HIDUP,
            jumlahIstri = 1,
            anakLakiLaki = 2,
            anakPerempuan = 1,
            hartaKotor = 400_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertEquals(SpecialCase.NORMAL, result.specialCase)
        assertTotalEqualsOne(result)

        val istri = result.shares.first { it.heirName.startsWith("Istri") }
        val anakLk = result.shares.first { it.heirName == "Anak Laki-laki" }
        val anakPr = result.shares.first { it.heirName == "Anak Perempuan" }

        assertEquals(Fraction.EIGHTH, istri.finalFraction)
        assertEquals(50_000_000.0, istri.totalAmount, 0.01)

        assertEquals(Fraction.of(7, 10), anakLk.finalFraction)
        assertEquals(140_000_000.0, anakLk.perPersonAmount, 0.01)

        assertEquals(Fraction.of(7, 40), anakPr.finalFraction)
        assertEquals(70_000_000.0, anakPr.totalAmount, 0.01)
    }

    @Test
    fun poligami_duaIstriBerbagiSeperdelapan() {
        val input = WarisInput(
            gender = Gender.LAKI_LAKI,
            maritalStatus = MaritalStatus.SUDAH_MENIKAH,
            spouseCondition = SpouseCondition.MASIH_HIDUP,
            jumlahIstri = 2,
            anakLakiLaki = 1,
            hartaKotor = 160_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertTotalEqualsOne(result)
        val istri = result.shares.first { it.heirName.startsWith("Istri") }
        assertEquals(2, istri.count)
        assertEquals(Fraction.EIGHTH, istri.finalFraction)
        assertEquals(Fraction.of(1, 16), istri.perPersonFraction)
        assertEquals(20_000_000.0, istri.totalAmount, 0.01)
        assertEquals(10_000_000.0, istri.perPersonAmount, 0.01)
    }

    @Test
    fun suami_ibu_ayah_anakPerempuan_ayahFardhDanAshabah() {
        // Pewaris Perempuan: 1 Anak Pr (1/2) + Ibu (1/6) + Ayah (1/6 + sisa)
        // Tanpa suami (cerai mati) -> 1/2 + 1/6 + 1/6 = 5/6 -> sisa 1/6 untuk Ayah -> Ayah total 1/3
        val input = WarisInput(
            gender = Gender.PEREMPUAN,
            maritalStatus = MaritalStatus.SUDAH_MENIKAH,
            spouseCondition = SpouseCondition.CERAI_MATI,
            anakPerempuan = 1,
            ibuHidup = true,
            ayahHidup = true,
            hartaKotor = 120_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertEquals(SpecialCase.NORMAL, result.specialCase)
        assertTotalEqualsOne(result)

        val ayah = result.shares.first { it.heirName == "Ayah" }
        assertEquals(ShareCategory.FARDH_DAN_ASHABAH, ayah.category)
        assertEquals(Fraction.THIRD, ayah.finalFraction)
        assertEquals(40_000_000.0, ayah.totalAmount, 0.01)
    }

    @Test
    fun kasusUmariyatain_suamiIbuAyah() {
        // Suami 1/2, Ibu 1/3 dari sisa = 1/6, Ayah 1/3 (AM = 6)
        val input = WarisInput(
            gender = Gender.PEREMPUAN,
            maritalStatus = MaritalStatus.SUDAH_MENIKAH,
            spouseCondition = SpouseCondition.MASIH_HIDUP,
            ibuHidup = true,
            ayahHidup = true,
            hartaKotor = 60_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertEquals(SpecialCase.UMARIYATAIN, result.specialCase)
        assertEquals(6, result.asalMasalahAkhir)
        assertTotalEqualsOne(result)

        assertEquals(Fraction.HALF, result.shares.first { it.heirName == "Suami" }.finalFraction)
        assertEquals(Fraction.SIXTH, result.shares.first { it.heirName == "Ibu" }.finalFraction)
        assertEquals(Fraction.THIRD, result.shares.first { it.heirName == "Ayah" }.finalFraction)
    }

    @Test
    fun kasusUmariyatain_istriIbuAyah() {
        // Istri 1/4, Ibu 1/3 dari sisa (3/4) = 1/4, Ayah 1/2 (AM = 4)
        val input = WarisInput(
            gender = Gender.LAKI_LAKI,
            maritalStatus = MaritalStatus.SUDAH_MENIKAH,
            spouseCondition = SpouseCondition.MASIH_HIDUP,
            jumlahIstri = 1,
            ibuHidup = true,
            ayahHidup = true,
            hartaKotor = 100_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertEquals(SpecialCase.UMARIYATAIN, result.specialCase)
        assertEquals(4, result.asalMasalahAkhir)
        assertTotalEqualsOne(result)

        assertEquals(Fraction.QUARTER, result.shares.first { it.heirName.startsWith("Istri") }.finalFraction)
        assertEquals(Fraction.QUARTER, result.shares.first { it.heirName == "Ibu" }.finalFraction)
        assertEquals(Fraction.HALF, result.shares.first { it.heirName == "Ayah" }.finalFraction)
    }

    @Test
    fun kasusAul_alMinbariyah_24NaikKe27() {
        // Al-Minbariyah (kasus masyhur Ali bin Abi Thalib r.a.):
        // Istri (1/8 = 3/24) + 2 Anak Pr (2/3 = 16/24) + Ayah (1/6 = 4/24) + Ibu (1/6 = 4/24)
        // Total = 27/24 -> 'Aul: AM 24 -> 27
        val input = WarisInput(
            gender = Gender.LAKI_LAKI,
            maritalStatus = MaritalStatus.SUDAH_MENIKAH,
            spouseCondition = SpouseCondition.MASIH_HIDUP,
            jumlahIstri = 1,
            anakPerempuan = 2,
            ayahHidup = true,
            ibuHidup = true,
            hartaKotor = 270_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertEquals(SpecialCase.AUL, result.specialCase)
        assertEquals(24, result.asalMasalahAwal)
        assertEquals(27, result.asalMasalahAkhir)
        assertTotalEqualsOne(result)

        assertEquals(Fraction.of(3, 27), result.shares.first { it.heirName.startsWith("Istri") }.finalFraction)
        assertEquals(Fraction.of(16, 27), result.shares.first { it.heirName == "Anak Perempuan" }.finalFraction)
        assertEquals(Fraction.of(4, 27), result.shares.first { it.heirName == "Ayah" }.finalFraction)
        assertEquals(Fraction.of(4, 27), result.shares.first { it.heirName == "Ibu" }.finalFraction)
        assertEquals(30_000_000.0, result.shares.first { it.heirName.startsWith("Istri") }.totalAmount, 0.01)
    }

    @Test
    fun kasusAul_suamiDanDuaSaudariKandung_6NaikKe7() {
        // Suami (1/2 = 3/6) + 2 Saudari Kandung (2/3 = 4/6) -> AM 6 naik jadi 7
        val input = WarisInput(
            gender = Gender.PEREMPUAN,
            maritalStatus = MaritalStatus.SUDAH_MENIKAH,
            spouseCondition = SpouseCondition.MASIH_HIDUP,
            saudaraKandungPerempuan = 2,
            hartaKotor = 70_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertEquals(SpecialCase.AUL, result.specialCase)
        assertEquals(6, result.asalMasalahAwal)
        assertEquals(7, result.asalMasalahAkhir)
        assertTotalEqualsOne(result)

        assertEquals(Fraction.of(3, 7), result.shares.first { it.heirName == "Suami" }.finalFraction)
        assertEquals(Fraction.of(4, 7), result.shares.first { it.heirName == "Saudari Kandung Perempuan" }.finalFraction)
    }

    @Test
    fun kasusRadd_tanpaPasangan_ibuDanSatuAnakPerempuan() {
        // Ibu (1/6) + 1 Anak Pr (1/2 = 3/6) -> total 4/6 < 1, no Asabah -> Radd: AM 6 turun jadi 4
        // Ibu -> 1/4, Anak Pr -> 3/4
        val input = WarisInput(
            gender = Gender.LAKI_LAKI,
            maritalStatus = MaritalStatus.SUDAH_MENIKAH,
            spouseCondition = SpouseCondition.CERAI_MATI,
            anakPerempuan = 1,
            ibuHidup = true,
            hartaKotor = 100_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertEquals(SpecialCase.RADD, result.specialCase)
        assertEquals(6, result.asalMasalahAwal)
        assertEquals(4, result.asalMasalahAkhir)
        assertTotalEqualsOne(result)

        assertEquals(Fraction.QUARTER, result.shares.first { it.heirName == "Ibu" }.finalFraction)
        assertEquals(Fraction.of(3, 4), result.shares.first { it.heirName == "Anak Perempuan" }.finalFraction)
    }

    @Test
    fun kasusRadd_denganPasangan_pasanganTidakMendapatRadd() {
        // Istri (1/8) + Ibu (1/6) + 1 Anak Pr (1/2)
        // Sisa setelah Istri = 7/8; rasio Ibu : Anak Pr = 1/6 : 3/6 = 1 : 3
        // Ibu = 7/8 * 1/4 = 7/32; Anak Pr = 7/8 * 3/4 = 21/32; Istri tetap 1/8 = 4/32
        val input = WarisInput(
            gender = Gender.LAKI_LAKI,
            maritalStatus = MaritalStatus.SUDAH_MENIKAH,
            spouseCondition = SpouseCondition.MASIH_HIDUP,
            jumlahIstri = 1,
            anakPerempuan = 1,
            ibuHidup = true,
            hartaKotor = 320_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertEquals(SpecialCase.RADD, result.specialCase)
        assertTotalEqualsOne(result)

        assertEquals(Fraction.EIGHTH, result.shares.first { it.heirName.startsWith("Istri") }.finalFraction)
        assertEquals(Fraction.of(7, 32), result.shares.first { it.heirName == "Ibu" }.finalFraction)
        assertEquals(Fraction.of(21, 32), result.shares.first { it.heirName == "Anak Perempuan" }.finalFraction)
    }

    @Test
    fun kasusMusytarakah_suamiIbuDuaSaudaraSeibuDanSaudaraKandung() {
        // Suami (1/2) + Ibu (1/6) + 2 Sdr Seibu Lk + 1 Sdr Kandung Lk -> Musytarakah!
        // 1/3 dibagi rata untuk 3 orang (masing-masing 1/9)
        val input = WarisInput(
            gender = Gender.PEREMPUAN,
            maritalStatus = MaritalStatus.SUDAH_MENIKAH,
            spouseCondition = SpouseCondition.MASIH_HIDUP,
            ibuHidup = true,
            saudaraSeibuLaki = 2,
            saudaraKandungLaki = 1,
            hartaKotor = 180_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertEquals(SpecialCase.MUSYTARAKAH, result.specialCase)
        assertTotalEqualsOne(result)

        assertEquals(Fraction.HALF, result.shares.first { it.heirName == "Suami" }.finalFraction)
        assertEquals(Fraction.SIXTH, result.shares.first { it.heirName == "Ibu" }.finalFraction)
        assertEquals(Fraction.of(2, 9), result.shares.first { it.heirName == "Saudara Seibu Laki-laki" }.finalFraction)
        assertEquals(Fraction.of(1, 9), result.shares.first { it.heirName == "Saudara Kandung Laki-laki" }.finalFraction)
    }

    @Test
    fun saudaraSeibu_berbagiRataSatuBandingSatu() {
        // Kalalah: 1 Saudara Seibu Lk + 1 Saudari Seibu Pr -> total 2 -> 1/3 dibagi rata (masing-masing 1/6)
        // Plus 1 Saudara Kandung Lk sebagai Ashabah -> sisa 2/3
        val input = WarisInput(
            gender = Gender.LAKI_LAKI,
            maritalStatus = MaritalStatus.BELUM_MENIKAH,
            spouseCondition = SpouseCondition.TIDAK_ADA,
            saudaraSeibuLaki = 1,
            saudaraSeibuPerempuan = 1,
            saudaraKandungLaki = 1,
            hartaKotor = 60_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertEquals(SpecialCase.NORMAL, result.specialCase)
        assertTotalEqualsOne(result)

        assertEquals(Fraction.SIXTH, result.shares.first { it.heirName == "Saudara Seibu Laki-laki" }.finalFraction)
        assertEquals(Fraction.SIXTH, result.shares.first { it.heirName == "Saudari Seibu Perempuan" }.finalFraction)
        assertEquals(Fraction.TWO_THIRDS, result.shares.first { it.heirName == "Saudara Kandung Laki-laki" }.finalFraction)
    }

    @Test
    fun ibuDenganDuaSaudaraTerhalangAyah_tetapTurunKeSeperenam() {
        // Ayah hidup + Ibu hidup + 2 Saudara Kandung (terhalang Ayah!)
        // Meski terhalang Ayah, keberadaan >= 2 saudara tetap menurunkan bagian Ibu dari 1/3 ke 1/6!
        val input = WarisInput(
            gender = Gender.LAKI_LAKI,
            maritalStatus = MaritalStatus.BELUM_MENIKAH,
            spouseCondition = SpouseCondition.TIDAK_ADA,
            ayahHidup = true,
            ibuHidup = true,
            saudaraKandungLaki = 2,
            hartaKotor = 60_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertEquals(SpecialCase.NORMAL, result.specialCase)
        assertTotalEqualsOne(result)

        assertEquals(Fraction.SIXTH, result.shares.first { it.heirName == "Ibu" }.finalFraction)
        assertEquals(Fraction.of(5, 6), result.shares.first { it.heirName == "Ayah" }.finalFraction)
        assertTrue(result.blockedHeirs.any { it.heirName == "Saudara Kandung Laki-laki" })
    }

    @Test
    fun asabahMaalGhair_anakPerempuanDenganSaudariKandung_menghalangiSaudaraSeayah() {
        // 1 Anak Perempuan (1/2) + 1 Saudari Kandung (Ashabah ma'al-ghair = 1/2) + 1 Saudara Seayah Lk (Mahjub!)
        val input = WarisInput(
            gender = Gender.LAKI_LAKI,
            maritalStatus = MaritalStatus.SUDAH_MENIKAH,
            spouseCondition = SpouseCondition.CERAI_MATI,
            anakPerempuan = 1,
            saudaraKandungPerempuan = 1,
            saudaraSeayahLaki = 1,
            hartaKotor = 100_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertEquals(SpecialCase.NORMAL, result.specialCase)
        assertTotalEqualsOne(result)

        val saudariKandung = result.shares.first { it.heirName == "Saudari Kandung Perempuan" }
        assertEquals(ShareCategory.ASHABAH_MAAL_GHAIR, saudariKandung.category)
        assertEquals(Fraction.HALF, saudariKandung.finalFraction)
        assertTrue(result.blockedHeirs.any { it.heirName == "Saudara Seayah Laki-laki" })
    }

    @Test
    fun cucuPerempuan_takmilahSeperenamDenganSatuAnakPerempuan() {
        // 1 Anak Perempuan (1/2) + 1 Cucu Perempuan (1/6) + 1 Saudara Kandung Lk (Ashabah = 1/3)
        val input = WarisInput(
            gender = Gender.LAKI_LAKI,
            maritalStatus = MaritalStatus.SUDAH_MENIKAH,
            spouseCondition = SpouseCondition.CERAI_MATI,
            anakPerempuan = 1,
            cucuPerempuan = 1,
            saudaraKandungLaki = 1,
            hartaKotor = 60_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertTotalEqualsOne(result)
        assertEquals(Fraction.HALF, result.shares.first { it.heirName == "Anak Perempuan" }.finalFraction)
        assertEquals(Fraction.SIXTH, result.shares.first { it.heirName.startsWith("Cucu Perempuan") }.finalFraction)
        assertEquals(Fraction.THIRD, result.shares.first { it.heirName == "Saudara Kandung Laki-laki" }.finalFraction)
    }

    @Test
    fun hijab_nenekDanKakekTerhalangOrangTua() {
        val input = WarisInput(
            gender = Gender.LAKI_LAKI,
            maritalStatus = MaritalStatus.BELUM_MENIKAH,
            spouseCondition = SpouseCondition.TIDAK_ADA,
            ayahHidup = true,
            ibuHidup = true,
            kakekHidup = true,
            nenekIbuHidup = true,
            nenekAyahHidup = true,
            hartaKotor = 90_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertTotalEqualsOne(result)
        assertEquals(3, result.blockedHeirs.size)
        assertEquals(Fraction.THIRD, result.shares.first { it.heirName == "Ibu" }.finalFraction)
        assertEquals(Fraction.TWO_THIRDS, result.shares.first { it.heirName == "Ayah" }.finalFraction)
    }

    @Test
    fun tidakAdaAhliWaris_masukBaitulMal() {
        val input = WarisInput(
            gender = Gender.LAKI_LAKI,
            maritalStatus = MaritalStatus.BELUM_MENIKAH,
            spouseCondition = SpouseCondition.TIDAK_ADA,
            hartaKotor = 50_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertEquals(SpecialCase.BAITUL_MAL, result.specialCase)
        assertEquals(1, result.shares.size)
        assertEquals(ShareCategory.BAITUL_MAL, result.shares.first().category)
        assertEquals(50_000_000.0, result.shares.first().totalAmount, 0.01)
    }

    @Test
    fun potonganTirkah_wasiatDibatasiMaksimalSepertiga() {
        // Harta kotor 100jt, jenazah 5jt, hutang 5jt -> sisa 90jt
        // Wasiat diminta 50jt (> 1/3 dari 90jt = 30jt) -> wasiat diakui 30jt -> harta bersih 60jt
        val input = WarisInput(
            gender = Gender.LAKI_LAKI,
            maritalStatus = MaritalStatus.SUDAH_MENIKAH,
            spouseCondition = SpouseCondition.MASIH_HIDUP,
            jumlahIstri = 1,
            anakLakiLaki = 1,
            hartaKotor = 100_000_000.0,
            biayaJenazah = 5_000_000.0,
            hutang = 5_000_000.0,
            wasiat = 50_000_000.0
        )
        val result = FaraidCalculator.calculate(input)

        assertTrue(result.wasiatMelebihiSepertiga)
        assertEquals(30_000_000.0, result.wasiatDiakui, 0.01)
        assertEquals(60_000_000.0, result.hartaBersih, 0.01)
        assertEquals(7_500_000.0, result.shares.first { it.heirName.startsWith("Istri") }.totalAmount, 0.01)
        assertEquals(52_500_000.0, result.shares.first { it.heirName == "Anak Laki-laki" }.totalAmount, 0.01)
    }

    @Test
    fun formatUtils_parsingDanFormattingIndonesia() {
        assertEquals(120_000_000.0, FormatUtils.parseNumberInput("120.000.000"), 0.001)
        assertEquals(125.5, FormatUtils.parseNumberInput("125,5"), 0.001)
        assertEquals("Rp 120.000.000", FormatUtils.formatAmount(120_000_000.0, AssetType.UANG))
        assertEquals("50,5 gram", FormatUtils.formatAmount(50.5, AssetType.EMAS))
        assertEquals("250 m²", FormatUtils.formatAmount(250.0, AssetType.TANAH))
        assertFalse(FormatUtils.buildShareableReport(
            FaraidCalculator.calculate(WarisInput(namaPewaris = "Hasan", anakLakiLaki = 1, hartaKotor = 10_000_000.0))
        ).isBlank())
    }
}
