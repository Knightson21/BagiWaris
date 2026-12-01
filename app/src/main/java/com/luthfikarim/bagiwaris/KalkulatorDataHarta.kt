package com.luthfikarim.bagiwaris

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.luthfikarim.bagiwaris.data.WarisSessionManager
import com.luthfikarim.bagiwaris.databinding.ActivityDataHartaBinding
import com.luthfikarim.bagiwaris.domain.AssetType
import com.luthfikarim.bagiwaris.domain.FormatUtils
import kotlin.math.max
import kotlin.math.min

class KalkulatorDataHarta : AppCompatActivity() {

    private lateinit var binding: ActivityDataHartaBinding
    private var selectedAssetType: AssetType = AssetType.UANG

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDataHartaBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        restoreState()
        setupListeners()
    }

    private fun restoreState() {
        val draft = WarisSessionManager.getDraft(this)
        selectedAssetType = draft.assetType

        if (draft.hartaKotor > 0) {
            binding.etHartaKotor.setText(formatEditableNumber(draft.hartaKotor))
        }

        val hasDeductions = draft.biayaJenazah > 0 || draft.hutang > 0 || draft.wasiat > 0
        binding.swAdaPotongan.isChecked = hasDeductions
        binding.containerDeductions.visibility = if (hasDeductions) View.VISIBLE else View.GONE

        if (draft.biayaJenazah > 0) binding.etBiayaJenazah.setText(formatEditableNumber(draft.biayaJenazah))
        if (draft.hutang > 0) binding.etHutang.setText(formatEditableNumber(draft.hutang))
        if (draft.wasiat > 0) binding.etWasiat.setText(formatEditableNumber(draft.wasiat))

        renderAssetSelection()
        updateLivePreview()
    }

    private fun setupListeners() {
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.optUang)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.optEmas)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.optTanah)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.chip10Jt, 0.92f)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.chip50Jt, 0.92f)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.chip100Jt, 0.92f)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.chip500Jt, 0.92f)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.chip1M, 0.92f)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.btnKembali)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.btnLanjut)

        binding.optUang.setOnClickListener { selectAsset(AssetType.UANG) }
        binding.optEmas.setOnClickListener { selectAsset(AssetType.EMAS) }
        binding.optTanah.setOnClickListener { selectAsset(AssetType.TANAH) }

        binding.chip10Jt.setOnClickListener { addQuickNominal(10_000_000.0) }
        binding.chip50Jt.setOnClickListener { addQuickNominal(50_000_000.0) }
        binding.chip100Jt.setOnClickListener { addQuickNominal(100_000_000.0) }
        binding.chip500Jt.setOnClickListener { addQuickNominal(500_000_000.0) }
        binding.chip1M.setOnClickListener { addQuickNominal(1_000_000_000.0) }

        binding.swAdaPotongan.setOnCheckedChangeListener { _, isChecked ->
            com.luthfikarim.bagiwaris.ui.common.UiMotion.beginSmoothTransition(binding.hartaAnimatedRoot, 220L)
            binding.containerDeductions.visibility = if (isChecked) View.VISIBLE else View.GONE
            if (!isChecked) {
                binding.etBiayaJenazah.setText("")
                binding.etHutang.setText("")
                binding.etWasiat.setText("")
                updateLivePreview()
            }
        }

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                updateLivePreview()
            }
        }
        binding.etHartaKotor.addTextChangedListener(watcher)
        binding.etBiayaJenazah.addTextChangedListener(watcher)
        binding.etHutang.addTextChangedListener(watcher)
        binding.etWasiat.addTextChangedListener(watcher)

        val goBack = {
            persistValues()
            finish()
        }
        binding.btnBackTop.setOnClickListener { goBack() }
        binding.btnKembali.setOnClickListener { goBack() }

        binding.btnLanjut.setOnClickListener { onNextClicked() }
    }

    private fun selectAsset(type: AssetType) {
        selectedAssetType = type
        renderAssetSelection()
        updateLivePreview()
    }

    private fun renderAssetSelection() {
        binding.optUang.isSelected = selectedAssetType == AssetType.UANG
        binding.optEmas.isSelected = selectedAssetType == AssetType.EMAS
        binding.optTanah.isSelected = selectedAssetType == AssetType.TANAH

        binding.scrollQuickNominal.visibility =
            if (selectedAssetType == AssetType.UANG) View.VISIBLE else View.GONE

        binding.tvLabelHartaKotor.text = when (selectedAssetType) {
            AssetType.UANG -> "Total Harta Peninggalan (Rp)"
            AssetType.EMAS -> "Total Berat Emas Peninggalan (gram)"
            AssetType.TANAH -> "Total Luas Tanah Peninggalan (m²)"
        }
        binding.etHartaKotor.hint = when (selectedAssetType) {
            AssetType.UANG -> "Contoh: 120000000"
            AssetType.EMAS -> "Contoh: 100"
            AssetType.TANAH -> "Contoh: 500"
        }
    }

    private fun addQuickNominal(delta: Double) {
        val current = FormatUtils.parseNumberInput(binding.etHartaKotor.text?.toString())
        val updated = current + delta
        val formatted = formatEditableNumber(updated)
        binding.etHartaKotor.setText(formatted)
        binding.etHartaKotor.setSelection(formatted.length)
        binding.etHartaKotor.error = null
        updateLivePreview()
    }

    private fun formatEditableNumber(value: Double): String {
        val longVal = value.toLong()
        return if (value == longVal.toDouble()) longVal.toString() else value.toString()
    }

    private fun updateLivePreview() {
        val kotor = FormatUtils.parseNumberInput(binding.etHartaKotor.text?.toString())
        val jenazah = if (binding.swAdaPotongan.isChecked) {
            FormatUtils.parseNumberInput(binding.etBiayaJenazah.text?.toString())
        } else 0.0
        val hutang = if (binding.swAdaPotongan.isChecked) {
            FormatUtils.parseNumberInput(binding.etHutang.text?.toString())
        } else 0.0
        val wasiat = if (binding.swAdaPotongan.isChecked) {
            FormatUtils.parseNumberInput(binding.etWasiat.text?.toString())
        } else 0.0

        val afterCosts = max(0.0, kotor - jenazah - hutang)
        val maxWasiat = afterCosts / 3.0
        val effectiveWasiat = min(wasiat, maxWasiat)
        val bersih = max(0.0, afterCosts - effectiveWasiat)

        binding.tvFormattedHartaKotor.text =
            "Terbaca: ${FormatUtils.formatAmount(kotor, selectedAssetType)}"
        binding.tvWasiatWarning.visibility =
            if (wasiat > maxWasiat + 0.0001 && afterCosts > 0) View.VISIBLE else View.GONE
        binding.tvHartaBersihPreview.text = FormatUtils.formatAmount(bersih, selectedAssetType)
    }

    private fun persistValues() {
        val kotor = FormatUtils.parseNumberInput(binding.etHartaKotor.text?.toString())
        val useDeductions = binding.swAdaPotongan.isChecked
        val jenazah = if (useDeductions) FormatUtils.parseNumberInput(binding.etBiayaJenazah.text?.toString()) else 0.0
        val hutang = if (useDeductions) FormatUtils.parseNumberInput(binding.etHutang.text?.toString()) else 0.0
        val wasiat = if (useDeductions) FormatUtils.parseNumberInput(binding.etWasiat.text?.toString()) else 0.0

        WarisSessionManager.updateDraft(this) { current ->
            current.copy(
                assetType = selectedAssetType,
                hartaKotor = kotor,
                biayaJenazah = jenazah,
                hutang = hutang,
                wasiat = wasiat
            )
        }
    }

    private fun onNextClicked() {
        val kotor = FormatUtils.parseNumberInput(binding.etHartaKotor.text?.toString())
        if (kotor <= 0.0) {
            binding.etHartaKotor.error = "Masukkan jumlah harta terlebih dahulu"
            binding.etHartaKotor.requestFocus()
            return
        }

        val jenazah = if (binding.swAdaPotongan.isChecked) {
            FormatUtils.parseNumberInput(binding.etBiayaJenazah.text?.toString())
        } else 0.0
        val hutang = if (binding.swAdaPotongan.isChecked) {
            FormatUtils.parseNumberInput(binding.etHutang.text?.toString())
        } else 0.0

        if (jenazah + hutang >= kotor) {
            Toast.makeText(
                this,
                "Biaya jenazah & hutang menghabiskan seluruh harta. Tidak ada sisa harta untuk diwariskan.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        persistValues()
        startActivity(Intent(this, KalkulatorRingkasan::class.java))
    }
}
