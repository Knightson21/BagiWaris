package com.luthfikarim.bagiwaris

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.luthfikarim.bagiwaris.data.WarisSessionManager
import com.luthfikarim.bagiwaris.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val startCalculator = {
            WarisSessionManager.resetDraft(this)
            startActivity(Intent(this, WelcomeKalkulator::class.java))
        }

        binding.cardStartCalculator.setOnClickListener { startCalculator() }
        binding.btnMulaiHitung.setOnClickListener { startCalculator() }

        binding.cardPanduan.setOnClickListener {
            startActivity(Intent(this, PanduanFaraidActivity::class.java))
        }

        binding.cardRiwayat.setOnClickListener {
            startActivity(Intent(this, RiwayatActivity::class.java))
        }

        binding.cardAbout.setOnClickListener {
            showAboutDialog()
        }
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
