package com.luthfikarim.bagiwaris

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.luthfikarim.bagiwaris.data.WarisSessionManager
import com.luthfikarim.bagiwaris.databinding.ActivityDataPewarisBinding
import com.luthfikarim.bagiwaris.domain.Gender
import com.luthfikarim.bagiwaris.domain.MaritalStatus
import com.luthfikarim.bagiwaris.domain.SpouseCondition

class KalkulatorDataPewaris : AppCompatActivity() {

    private lateinit var binding: ActivityDataPewarisBinding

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

        binding.btnKembali.setOnClickListener {
            persistCurrentValues()
            finish()
        }

        binding.btnLanjut.setOnClickListener {
            onNextClicked()
        }
    }

    private fun restoreState() {
        val draft = WarisSessionManager.getDraft(this)
        binding.etNamaPewaris.setText(draft.namaPewaris)

        when (draft.gender) {
            Gender.LAKI_LAKI -> binding.rbLakiLaki.isChecked = true
            Gender.PEREMPUAN -> binding.rbPerempuan.isChecked = true
        }

        when (draft.maritalStatus) {
            MaritalStatus.SUDAH_MENIKAH -> binding.rbSudahMenikah.isChecked = true
            MaritalStatus.BELUM_MENIKAH -> binding.rbBelumMenikah.isChecked = true
        }
    }

    private fun persistCurrentValues(): Boolean {
        val name = binding.etNamaPewaris.text.toString().trim()
        val gender = when (binding.rgGender.checkedRadioButtonId) {
            R.id.rbLakiLaki -> Gender.LAKI_LAKI
            R.id.rbPerempuan -> Gender.PEREMPUAN
            else -> null
        }
        val maritalStatus = when (binding.rgMaritalStatus.checkedRadioButtonId) {
            R.id.rbSudahMenikah -> MaritalStatus.SUDAH_MENIKAH
            R.id.rbBelumMenikah -> MaritalStatus.BELUM_MENIKAH
            else -> null
        }

        if (gender == null || maritalStatus == null) return false

        WarisSessionManager.updateDraft(this) { current ->
            val resetForUnmarried = maritalStatus == MaritalStatus.BELUM_MENIKAH
            current.copy(
                namaPewaris = name,
                gender = gender,
                maritalStatus = maritalStatus,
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
        return true
    }

    private fun onNextClicked() {
        val name = binding.etNamaPewaris.text.toString().trim()
        if (name.isEmpty()) {
            binding.etNamaPewaris.error = "Nama pewaris tidak boleh kosong"
            binding.etNamaPewaris.requestFocus()
            return
        }

        if (binding.rgGender.checkedRadioButtonId == -1) {
            Toast.makeText(this, "Pilih jenis kelamin pewaris terlebih dahulu", Toast.LENGTH_SHORT).show()
            return
        }

        if (binding.rgMaritalStatus.checkedRadioButtonId == -1) {
            Toast.makeText(this, "Pilih status pernikahan pewaris terlebih dahulu", Toast.LENGTH_SHORT).show()
            return
        }

        persistCurrentValues()
        startActivity(Intent(this, KalkulatorDataAhliWaris::class.java))
    }
}
