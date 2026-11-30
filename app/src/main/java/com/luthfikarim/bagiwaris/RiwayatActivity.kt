package com.luthfikarim.bagiwaris

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.gson.Gson
import com.luthfikarim.bagiwaris.data.WarisSessionManager
import com.luthfikarim.bagiwaris.databinding.ActivityRiwayatBinding
import com.luthfikarim.bagiwaris.databinding.ItemHistoryBinding
import com.luthfikarim.bagiwaris.domain.FaraidCalculator
import com.luthfikarim.bagiwaris.domain.FormatUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RiwayatActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRiwayatBinding
    private val gson = Gson()
    private val dateFormat = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRiwayatBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        binding.btnKembali.setOnClickListener { finish() }

        binding.btnHapusSemua.setOnClickListener {
            val history = WarisSessionManager.getHistory(this)
            if (history.isEmpty()) return@setOnClickListener

            MaterialAlertDialogBuilder(this)
                .setTitle("Hapus Semua Riwayat?")
                .setMessage("Seluruh riwayat perhitungan waris yang tersimpan akan dihapus secara permanen.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus") { _, _ ->
                    WarisSessionManager.clearHistory(this)
                    renderHistory()
                }
                .show()
        }

        renderHistory()
    }

    private fun renderHistory() {
        val list = WarisSessionManager.getHistory(this)
        binding.containerHistory.removeAllViews()

        if (list.isEmpty()) {
            binding.emptyState.visibility = View.VISIBLE
            binding.btnHapusSemua.visibility = View.GONE
            return
        }

        binding.emptyState.visibility = View.GONE
        binding.btnHapusSemua.visibility = View.VISIBLE

        val inflater = LayoutInflater.from(this)
        list.forEach { entry ->
            val itemBinding = ItemHistoryBinding.inflate(inflater, binding.containerHistory, false)
            val result = FaraidCalculator.calculate(entry.input)

            itemBinding.tvHistoryName.text = entry.input.namaPewaris.ifBlank { "Tanpa Nama" }
            itemBinding.tvHistoryAmount.text =
                FormatUtils.formatAmount(result.hartaBersih, entry.input.assetType)

            val dateStr = dateFormat.format(Date(entry.timestampMillis))
            val heirCount = result.shares.sumOf { it.count }
            itemBinding.tvHistoryMeta.text =
                "${entry.input.gender.label} • $heirCount penerima • ${result.specialCase.label} • $dateStr"

            itemBinding.root.setOnClickListener {
                val intent = Intent(this, KalkulatorHasil::class.java).apply {
                    putExtra(KalkulatorHasil.EXTRA_INPUT_JSON, gson.toJson(entry.input))
                    putExtra(KalkulatorHasil.EXTRA_FROM_HISTORY, true)
                }
                startActivity(intent)
            }

            itemBinding.btnDeleteHistoryItem.setOnClickListener {
                WarisSessionManager.deleteFromHistory(this, entry.id)
                renderHistory()
            }

            binding.containerHistory.addView(itemBinding.root)
        }
    }
}
