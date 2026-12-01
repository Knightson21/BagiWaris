package com.luthfikarim.bagiwaris

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.luthfikarim.bagiwaris.data.WarisSessionManager
import com.luthfikarim.bagiwaris.databinding.ActivityDataPewarisBinding
import com.luthfikarim.bagiwaris.domain.Gender
import com.luthfikarim.bagiwaris.domain.MaritalStatus
import com.luthfikarim.bagiwaris.domain.SpouseCondition

class KalkulatorDataPewaris : AppCompatActivity() {

    private lateinit var binding: ActivityDataPewarisBinding
    private var selectedGender: Gender = Gender.LAKI_LAKI
    private var selectedMaritalStatus: MaritalStatus = MaritalStatus.SUDAH_MENIKAH

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDataPewarisBinding.inflate(layoutInflater)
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
        binding.etNamaPewaris.setText(draft.namaPewaris)
        selectedGender = draft.gender
        selectedMaritalStatus = draft.maritalStatus
        renderSelections()
    }

    private fun setupListeners() {
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.optLakiLaki)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.optPerempuan)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.optSudahMenikah)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.optBelumMenikah)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.btnLanjut)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.animateEntrance(listOf(binding.formContainer))

        binding.optLakiLaki.setOnClickListener {
            selectedGender = Gender.LAKI_LAKI
            renderSelections()
            com.luthfikarim.bagiwaris.ui.common.UiMotion.popView(binding.tvOptLaki, 1.08f)
        }
        binding.optPerempuan.setOnClickListener {
            selectedGender = Gender.PEREMPUAN
            renderSelections()
            com.luthfikarim.bagiwaris.ui.common.UiMotion.popView(binding.tvOptPerempuan, 1.08f)
        }

        binding.optSudahMenikah.setOnClickListener {
            selectedMaritalStatus = MaritalStatus.SUDAH_MENIKAH
            renderSelections()
            com.luthfikarim.bagiwaris.ui.common.UiMotion.popView(binding.tvOptSudahMenikah, 1.08f)
        }
        binding.optBelumMenikah.setOnClickListener {
            selectedMaritalStatus = MaritalStatus.BELUM_MENIKAH
            renderSelections()
            com.luthfikarim.bagiwaris.ui.common.UiMotion.popView(binding.tvOptBelumMenikah, 1.08f)
        }

        binding.btnBackTop.setOnClickListener {
            persistCurrentValues()
            finish()
        }

        binding.btnLanjut.setOnClickListener {
            persistCurrentValues()
            startActivity(Intent(this, KalkulatorDataAhliWaris::class.java))
        }
    }

    private fun renderSelections() {
        val activeColor = ContextCompat.getColor(this, R.color.gold_primary)
        val defaultColor = ContextCompat.getColor(this, R.color.text_primary)

        val isMale = selectedGender == Gender.LAKI_LAKI
        binding.optLakiLaki.isSelected = isMale
        binding.optPerempuan.isSelected = !isMale
        binding.tvOptLaki.setTextColor(if (isMale) activeColor else defaultColor)
        binding.tvOptPerempuan.setTextColor(if (!isMale) activeColor else defaultColor)

        val isMarried = selectedMaritalStatus == MaritalStatus.SUDAH_MENIKAH
        binding.optSudahMenikah.isSelected = isMarried
        binding.optBelumMenikah.isSelected = !isMarried
        binding.tvOptSudahMenikah.setTextColor(if (isMarried) activeColor else defaultColor)
        binding.tvOptBelumMenikah.setTextColor(if (!isMarried) activeColor else defaultColor)
    }

    private fun persistCurrentValues() {
        val rawName = binding.etNamaPewaris.text?.toString()?.trim().orEmpty()
        val resetForUnmarried = selectedMaritalStatus == MaritalStatus.BELUM_MENIKAH

        WarisSessionManager.updateDraft(this) { current ->
            current.copy(
                namaPewaris = rawName,
                gender = selectedGender,
                maritalStatus = selectedMaritalStatus,
                spouseCondition = if (resetForUnmarried) {
                    SpouseCondition.TIDAK_ADA
                } else if (current.spouseCondition == SpouseCondition.TIDAK_ADA) {
                    SpouseCondition.MASIH_HIDUP
                } else {
                    current.spouseCondition
                },
                jumlahIstri = if (resetForUnmarried) 0 else current.jumlahIstri.coerceIn(1, 4),
                anakLakiLaki = if (resetForUnmarried) 0 else current.anakLakiLaki,
                anakPerempuan = if (resetForUnmarried) 0 else current.anakPerempuan,
                cucuLakiLaki = if (resetForUnmarried) 0 else current.cucuLakiLaki,
                cucuPerempuan = if (resetForUnmarried) 0 else current.cucuPerempuan
            )
        }
    }
}
