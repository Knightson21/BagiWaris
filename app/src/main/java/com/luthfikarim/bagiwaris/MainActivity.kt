package com.luthfikarim.bagiwaris

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.gson.Gson
import com.luthfikarim.bagiwaris.data.WarisSessionManager
import com.luthfikarim.bagiwaris.databinding.ActivityMainBinding
import com.luthfikarim.bagiwaris.domain.AssetType
import com.luthfikarim.bagiwaris.domain.Gender
import com.luthfikarim.bagiwaris.domain.MaritalStatus
import com.luthfikarim.bagiwaris.domain.SpouseCondition
import com.luthfikarim.bagiwaris.domain.WarisInput

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val gson = Gson()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        // Go straight to Step 1 (Data Pewaris) with zero extra filler screens
        binding.btnMulaiHitung.setOnClickListener {
            WarisSessionManager.resetDraft(this)
            startActivity(Intent(this, KalkulatorDataPewaris::class.java))
        }

        binding.cardTirkahWorkspace.setOnClickListener {
            startActivity(Intent(this, com.luthfikarim.bagiwaris.ui.tirkah.TirkahWorkspaceActivity::class.java))
        }

        binding.cardPanduan.setOnClickListener {
            startActivity(Intent(this, PanduanFaraidActivity::class.java))
        }

        binding.cardRiwayat.setOnClickListener {
            startActivity(Intent(this, RiwayatActivity::class.java))
        }

        binding.cardPresetKeluarga.setOnClickListener {
            openDemoPreset(
                WarisInput(
                    namaPewaris = "Simulasi Keluarga Inti",
                    gender = Gender.LAKI_LAKI,
                    maritalStatus = MaritalStatus.SUDAH_MENIKAH,
                    spouseCondition = SpouseCondition.MASIH_HIDUP,
                    jumlahIstri = 1,
                    anakLakiLaki = 1,
                    anakPerempuan = 2,
                    ibuHidup = true,
                    hartaKotor = 240_000_000.0,
                    assetType = AssetType.UANG
                )
            )
        }

        binding.cardPresetAul.setOnClickListener {
            openDemoPreset(
                WarisInput(
                    namaPewaris = "Simulasi Al-Minbariyah ('Aul)",
                    gender = Gender.LAKI_LAKI,
                    maritalStatus = MaritalStatus.SUDAH_MENIKAH,
                    spouseCondition = SpouseCondition.MASIH_HIDUP,
                    jumlahIstri = 1,
                    anakPerempuan = 2,
                    ayahHidup = true,
                    ibuHidup = true,
                    hartaKotor = 270_000_000.0,
                    assetType = AssetType.UANG
                )
            )
        }

        binding.cardAbout.setOnClickListener { showAboutDialog() }
        binding.btnInfoTop.setOnClickListener { showAboutDialog() }

        // Tactile VFX & gentle staggered entrance
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.btnMulaiHitung)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.cardTirkahWorkspace, 0.98f)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.cardPanduan, 0.98f)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.cardRiwayat, 0.98f)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.cardAbout, 0.98f)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.cardPresetKeluarga)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.cardPresetAul)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.animateEntrance(
            listOf(binding.homeHeaderRow, binding.tvGreeting, binding.btnMulaiHitung, binding.menuSurface)
        )
    }

    private fun openDemoPreset(preset: WarisInput) {
        val intent = Intent(this, KalkulatorHasil::class.java).apply {
            putExtra(KalkulatorHasil.EXTRA_INPUT_JSON, gson.toJson(preset))
            putExtra(KalkulatorHasil.EXTRA_FROM_HISTORY, false)
        }
        startActivity(intent)
    }

    override fun onResume() {
        super.onResume()
        val count = WarisSessionManager.getHistory(this).size
        binding.tvHistoryCount.text = if (count == 0) {
            "Belum ada tersimpan"
        } else {
            "$count perhitungan tersimpan"
        }
    }

    private fun showAboutDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.about_title)
            .setMessage(R.string.about_message)
            .setPositiveButton("Tutup", null)
            .show()
    }
}
