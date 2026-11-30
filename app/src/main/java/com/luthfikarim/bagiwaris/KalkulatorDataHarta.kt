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

        binding.rgJenisHarta.setOnCheckedChangeListener { _, checkedId ->
            selectedAssetType = when (checkedId) {
                R.id.rbEmas -> AssetType.EMAS
                R.id.rbTanah -> AssetType.TANAH
                else -> AssetType.UANG
            }
            updateUnitLabels()
            updateLivePreview()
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

        binding.btnKembali.setOnClickListener {
            persistValues()
            finish()
        }

        binding.btnLanjut.setOnClickListener {
            onNextClicked()
        }
    }

    private fun restoreState() {
        val draft = WarisSessionManager.getDraft(this)
        selectedAssetType = draft.assetType
        when (selectedAssetType) {
            AssetType.UANG -> binding.rbUang.isChecked = true
            AssetType.EMAS -> binding.rbEmas.isChecked = true
            AssetType.TANAH -> binding.rbTanah.isChecked = true
        }

        if (draft.hartaKotor > 0) {
            binding.etHartaKotor.setText(formatEditableNumber(draft.hartaKotor))
        }
        if (draft.biayaJenazah > 0) {
            binding.etBiayaJenazah.setText(formatEditableNumber(draft.biayaJenazah))
        }
        if (draft.hutang > 0) {
            binding.etHutang.setText(formatEditableNumber(draft.hutang))
        }
        if (draft.wasiat > 0) {
            binding.etWasiat.setText(formatEditableNumber(draft.wasiat))
        }

        updateUnitLabels()
        updateLivePreview()
    }

    private fun formatEditableNumber(value: Double): String {
        val longVal = value.toLong()
        return if (value == longVal.toDouble()) longVal.toString() else value.toString()
    }

    private fun updateUnitLabels() {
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

    private fun updateLivePreview() {
        val kotor = FormatUtils.parseNumberInput(binding.etHartaKotor.text?.toString())
        val jenazah = FormatUtils.parseNumberInput(binding.etBiayaJenazah.text?.toString())
        val hutang = FormatUtils.parseNumberInput(binding.etHutang.text?.toString())
        val wasiat = FormatUtils.parseNumberInput(binding.etWasiat.text?.toString())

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
        val jenazah = FormatUtils.parseNumberInput(binding.etBiayaJenazah.text?.toString())
        val hutang = FormatUtils.parseNumberInput(binding.etHutang.text?.toString())
        val wasiat = FormatUtils.parseNumberInput(binding.etWasiat.text?.toString())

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
            binding.etHartaKotor.error = "Masukkan jumlah harta yang valid (> 0)"
            binding.etHartaKotor.requestFocus()
            return
        }

        val jenazah = FormatUtils.parseNumberInput(binding.etBiayaJenazah.text?.toString())
        val hutang = FormatUtils.parseNumberInput(binding.etHutang.text?.toString())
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
