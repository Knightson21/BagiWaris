package com.luthfikarim.bagiwaris

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.luthfikarim.bagiwaris.data.WarisSessionManager
import com.luthfikarim.bagiwaris.databinding.ActivityRingkasanBinding
import com.luthfikarim.bagiwaris.domain.FaraidCalculator
import com.luthfikarim.bagiwaris.domain.FormatUtils
import com.luthfikarim.bagiwaris.domain.Gender
import com.luthfikarim.bagiwaris.domain.MaritalStatus

class KalkulatorRingkasan : AppCompatActivity() {

    private lateinit var binding: ActivityRingkasanBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRingkasanBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        binding.btnBackTop.setOnClickListener { finish() }

        binding.btnEditPewaris.setOnClickListener {
            val intent = Intent(this, KalkulatorDataPewaris::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
            startActivity(intent)
        }

        binding.btnEditAhliWaris.setOnClickListener {
            val intent = Intent(this, KalkulatorDataAhliWaris::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
            startActivity(intent)
        }

        binding.btnEditHarta.setOnClickListener {
            finish()
        }

        binding.btnHitungHasil.setOnClickListener {
            startActivity(Intent(this, KalkulatorHasil::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        renderSummary()
    }

    private fun renderSummary() {
        val draft = WarisSessionManager.getDraft(this)
        val previewResult = FaraidCalculator.calculate(draft)
        val asset = draft.assetType

        binding.tvSummaryPewaris.text = buildString {
            appendLine("Nama : ${draft.namaPewaris.ifBlank { "Pewaris" }}")
            appendLine("Jenis Kelamin : ${draft.gender.label}")
            append("Status : ${draft.maritalStatus.label}")
        }

        val heirs = mutableListOf<String>()
        if (draft.maritalStatus == MaritalStatus.SUDAH_MENIKAH) {
            if (draft.hasLivingHusband) {
                heirs += "• Suami (1 orang)"
            } else if (draft.effectiveWifeCount > 0) {
                heirs += "• Istri (${draft.effectiveWifeCount} orang)"
            } else {
                val spouseTitle = if (draft.gender == Gender.LAKI_LAKI) "Istri" else "Suami"
                heirs += "• $spouseTitle : ${draft.spouseCondition.label}"
            }
        }
        if (draft.anakLakiLaki > 0) heirs += "• Anak Laki-laki : ${draft.anakLakiLaki} orang"
        if (draft.anakPerempuan > 0) heirs += "• Anak Perempuan : ${draft.anakPerempuan} orang"
        if (draft.cucuLakiLaki > 0) heirs += "• Cucu Laki-laki (dari Anak Lk) : ${draft.cucuLakiLaki} orang"
        if (draft.cucuPerempuan > 0) heirs += "• Cucu Perempuan (dari Anak Lk) : ${draft.cucuPerempuan} orang"
        if (draft.ayahHidup) heirs += "• Ayah : Masih Hidup"
        if (draft.ibuHidup) heirs += "• Ibu : Masih Hidup"
        if (draft.kakekHidup) heirs += "• Kakek (Ayah dari Ayah) : Masih Hidup"
        if (draft.nenekIbuHidup) heirs += "• Nenek (Ibu dari Ibu) : Masih Hidup"
        if (draft.nenekAyahHidup) heirs += "• Nenek (Ibu dari Ayah) : Masih Hidup"
        if (draft.saudaraKandungLaki > 0) heirs += "• Saudara Kandung Laki-laki : ${draft.saudaraKandungLaki} orang"
        if (draft.saudaraKandungPerempuan > 0) heirs += "• Saudari Kandung Perempuan : ${draft.saudaraKandungPerempuan} orang"
        if (draft.saudaraSeayahLaki > 0) heirs += "• Saudara Seayah Laki-laki : ${draft.saudaraSeayahLaki} orang"
        if (draft.saudaraSeayahPerempuan > 0) heirs += "• Saudari Seayah Perempuan : ${draft.saudaraSeayahPerempuan} orang"
        if (draft.saudaraSeibuLaki > 0) heirs += "• Saudara Seibu Laki-laki : ${draft.saudaraSeibuLaki} orang"
        if (draft.saudaraSeibuPerempuan > 0) heirs += "• Saudari Seibu Perempuan : ${draft.saudaraSeibuPerempuan} orang"

        binding.tvSummaryAhliWaris.text = if (heirs.isEmpty()) {
            "Tidak ada ahli waris yang dimasukkan (harta akan masuk ke Baitul Mal)."
        } else {
            heirs.joinToString("\n")
        }

        binding.tvSummaryHarta.text = buildString {
            appendLine("Jenis Harta : ${asset.label}")
            appendLine("Harta Kotor : ${FormatUtils.formatAmount(previewResult.hartaKotor, asset)}")
            if (previewResult.biayaJenazah > 0) {
                appendLine("Biaya Jenazah : −${FormatUtils.formatAmount(previewResult.biayaJenazah, asset)}")
            }
            if (previewResult.hutang > 0) {
                appendLine("Hutang : −${FormatUtils.formatAmount(previewResult.hutang, asset)}")
            }
            if (previewResult.wasiatDiakui > 0) {
                val capNote = if (previewResult.wasiatMelebihiSepertiga) " (maks 1/3)" else ""
                appendLine("Wasiat : −${FormatUtils.formatAmount(previewResult.wasiatDiakui, asset)}$capNote")
            }
            append("Harta Bersih : ${FormatUtils.formatAmount(previewResult.hartaBersih, asset)}")
        }
    }
}
