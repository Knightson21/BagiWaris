package com.luthfikarim.bagiwaris

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.gson.Gson
import com.luthfikarim.bagiwaris.data.WarisSessionManager
import com.luthfikarim.bagiwaris.databinding.ActivityHasilBinding
import com.luthfikarim.bagiwaris.databinding.ItemBlockedHeirBinding
import com.luthfikarim.bagiwaris.databinding.ItemHeirShareBinding
import com.luthfikarim.bagiwaris.domain.FaraidCalculator
import com.luthfikarim.bagiwaris.domain.FormatUtils
import com.luthfikarim.bagiwaris.domain.Gender
import com.luthfikarim.bagiwaris.domain.SpecialCase
import com.luthfikarim.bagiwaris.domain.WarisInput
import com.luthfikarim.bagiwaris.domain.WarisResult

class KalkulatorHasil : AppCompatActivity() {

    companion object {
        const val EXTRA_INPUT_JSON = "extra_input_json"
        const val EXTRA_FROM_HISTORY = "extra_from_history"
    }

    private lateinit var binding: ActivityHasilBinding
    private lateinit var currentInput: WarisInput
    private lateinit var currentResult: WarisResult
    private var alreadySaved = false

    private val chartColors by lazy {
        listOf(
            ContextCompat.getColor(this, R.color.gold_bright),
            ContextCompat.getColor(this, R.color.chart_3),
            ContextCompat.getColor(this, R.color.chart_5),
            ContextCompat.getColor(this, R.color.chart_4),
            ContextCompat.getColor(this, R.color.chart_6),
            ContextCompat.getColor(this, R.color.emerald_light)
        )
    }

    private val cardDotColors by lazy {
        listOf(
            ContextCompat.getColor(this, R.color.chart_1),
            ContextCompat.getColor(this, R.color.chart_2),
            ContextCompat.getColor(this, R.color.chart_3),
            ContextCompat.getColor(this, R.color.chart_4),
            ContextCompat.getColor(this, R.color.chart_5),
            ContextCompat.getColor(this, R.color.chart_6)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHasilBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val inputJson = intent.getStringExtra(EXTRA_INPUT_JSON)
        alreadySaved = intent.getBooleanExtra(EXTRA_FROM_HISTORY, false)
        currentInput = if (!inputJson.isNullOrBlank()) {
            try {
                Gson().fromJson(inputJson, WarisInput::class.java) ?: WarisSessionManager.getDraft(this)
            } catch (_: Exception) {
                WarisSessionManager.getDraft(this)
            }
        } else {
            WarisSessionManager.getDraft(this)
        }

        currentResult = FaraidCalculator.calculate(currentInput)
        renderResult(currentResult)
        setupActions()
    }

    private fun renderResult(result: WarisResult) {
        val asset = result.input.assetType
        val prefix = if (result.input.gender == Gender.LAKI_LAKI) "Almarhum" else "Almarhumah"
        val nama = result.input.namaPewaris.ifBlank { "Pewaris" }
        binding.tvPewarisSubtitle.text = "$prefix $nama • ${asset.label}"

        com.luthfikarim.bagiwaris.ui.common.UiMotion.animateAmount(
            binding.tvTotalHartaBersih,
            result.hartaBersih,
            asset
        )
        com.luthfikarim.bagiwaris.ui.common.UiMotion.animateEntrance(
            listOf(binding.heroResultCard, binding.btnOpenTirkah, binding.containerHeirShares)
        )
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.btnExportPng)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.btnShare)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.btnCopy)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.btnSaveHistory)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.btnOpenTirkah)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.btnBeranda)
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(binding.btnHitungBaru)

        val totalDeductions = result.biayaJenazah + result.hutang + result.wasiatDiakui
        if (totalDeductions > 0) {
            binding.tvDeductionSummary.visibility = View.VISIBLE
            binding.tvDeductionSummary.text =
                "Harta Kotor ${FormatUtils.formatAmount(result.hartaKotor, asset)} − Potongan ${FormatUtils.formatAmount(totalDeductions, asset)}"
        } else {
            binding.tvDeductionSummary.visibility = View.GONE
        }

        binding.tvAsalMasalah.text = if (result.asalMasalahAwal != result.asalMasalahAkhir) {
            "${result.asalMasalahAwal} → ${result.asalMasalahAkhir}"
        } else {
            result.asalMasalahAkhir.toString()
        }

        val totalPeople = result.shares.sumOf { it.count }
        binding.tvTotalHeirCount.text = if (result.specialCase == SpecialCase.BAITUL_MAL) {
            "Baitul Mal"
        } else {
            "$totalPeople orang"
        }

        binding.tvSpecialCaseBadge.text = result.specialCase.label.uppercase()
        when (result.specialCase) {
            SpecialCase.NORMAL ->
                binding.tvSpecialCaseBadge.setTextColor(ContextCompat.getColor(this, R.color.emerald_primary))
            SpecialCase.BAITUL_MAL ->
                binding.tvSpecialCaseBadge.setTextColor(ContextCompat.getColor(this, R.color.status_danger))
            else ->
                binding.tvSpecialCaseBadge.setTextColor(ContextCompat.getColor(this, R.color.status_warn))
        }

        if (!result.specialCaseNote.isNullOrBlank()) {
            binding.cardSpecialCaseNote.visibility = View.VISIBLE
            binding.tvSpecialCaseNote.text = result.specialCaseNote
        } else {
            binding.cardSpecialCaseNote.visibility = View.GONE
        }

        // Stacked proportion bar inside Emerald hero card
        binding.proportionBarContainer.removeAllViews()
        result.shares.forEachIndexed { index, share ->
            val weight = share.percentage.toFloat().coerceAtLeast(1f)
            val segment = View(this).apply {
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight)
                if (index > 0) lp.marginStart = dpToPx(2)
                layoutParams = lp
                background = GradientDrawable().apply {
                    setColor(chartColors[index % chartColors.size])
                    cornerRadius = dpToPx(4).toFloat()
                }
            }
            binding.proportionBarContainer.addView(segment)
        }

        val inflater = LayoutInflater.from(this)
        binding.containerHeirShares.removeAllViews()
        result.shares.forEachIndexed { index, share ->
            val itemBinding = ItemHeirShareBinding.inflate(inflater, binding.containerHeirShares, false)
            val dotColor = cardDotColors[index % cardDotColors.size]

            itemBinding.viewColorDot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(dotColor)
            }

            val displayTitle = if (share.count > 1 && !share.heirName.contains("orang")) {
                "${share.heirName} (${share.count} orang)"
            } else {
                share.heirName
            }
            itemBinding.tvHeirName.text = displayTitle

            val fracLabel = if (
                share.initialFraction != null &&
                share.initialFraction != share.finalFraction
            ) {
                "${share.initialFraction.toDisplayString()} → ${share.finalFraction.toDisplayString()} • ${FormatUtils.formatPercentage(share.percentage)}"
            } else {
                "${share.finalFraction.toDisplayString()} • ${FormatUtils.formatPercentage(share.percentage)}"
            }
            itemBinding.tvFractionBadge.text = fracLabel
            itemBinding.tvCategory.text = share.category.label
            itemBinding.tvTotalAmount.text = FormatUtils.formatAmount(share.totalAmount, asset)

            if (share.count > 1) {
                itemBinding.tvPerPersonAmount.visibility = View.VISIBLE
                itemBinding.tvPerPersonAmount.text =
                    "Per Orang: ${FormatUtils.formatAmount(share.perPersonAmount, asset)} (${share.perPersonFraction.toDisplayString()})"
            } else {
                itemBinding.tvPerPersonAmount.visibility = View.GONE
            }

            itemBinding.tvReason.text = share.reason
            binding.containerHeirShares.addView(itemBinding.root)
        }

        if (result.blockedHeirs.isNotEmpty()) {
            binding.sectionBlockedHeirs.visibility = View.VISIBLE
            binding.containerBlockedHeirs.removeAllViews()
            result.blockedHeirs.forEach { blocked ->
                val bBinding = ItemBlockedHeirBinding.inflate(inflater, binding.containerBlockedHeirs, false)
                val suffix = if (blocked.count > 1) " (${blocked.count} orang)" else ""
                bBinding.tvBlockedName.text = "${blocked.heirName}$suffix"
                bBinding.tvBlockedReason.text = blocked.reason
                binding.containerBlockedHeirs.addView(bBinding.root)
            }
        } else {
            binding.sectionBlockedHeirs.visibility = View.GONE
        }

        if (alreadySaved) {
            binding.tvSaveHistoryLabel.text = "Tersimpan ✓"
            binding.btnSaveHistory.isEnabled = false
            binding.btnSaveHistory.alpha = 0.7f
        }
    }

    private fun setupActions() {
        binding.btnBackTop.setOnClickListener { finish() }

        // Allow quick editing of the current calculation without starting over
        binding.btnEditDataTop.setOnClickListener {
            WarisSessionManager.saveDraft(this, currentInput)
            val intent = Intent(this, KalkulatorDataPewaris::class.java)
            startActivity(intent)
        }

        binding.btnShare.setOnClickListener {
            val report = FormatUtils.buildShareableReport(currentResult)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Hasil Perhitungan Waris - ${currentInput.namaPewaris.ifBlank { "Pewaris" }}")
                putExtra(Intent.EXTRA_TEXT, report)
            }
            startActivity(Intent.createChooser(sendIntent, "Bagikan Hasil Perhitungan Waris"))
        }

        binding.btnCopy.setOnClickListener {
            val report = FormatUtils.buildShareableReport(currentResult)
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Hasil BagiWaris", report))
            Toast.makeText(this, "Hasil perhitungan disalin ke clipboard", Toast.LENGTH_SHORT).show()
        }

        binding.btnSaveHistory.setOnClickListener {
            if (!alreadySaved) {
                WarisSessionManager.saveToHistory(this, currentInput)
                alreadySaved = true
                binding.tvSaveHistoryLabel.text = "Tersimpan ✓"
                binding.btnSaveHistory.isEnabled = false
                binding.btnSaveHistory.alpha = 0.7f
                Toast.makeText(this, "Disimpan ke Riwayat Perhitungan", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnExportPng.setOnClickListener {
            val options = arrayOf("Simpan Gambar PNG ke Galeri", "Bagikan Gambar PNG (WhatsApp / Lainnya)")
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Ekspor Hasil ke PNG")
                .setItems(options) { _, which ->
                    val bitmap = com.luthfikarim.bagiwaris.ui.common.PngReportExporter.renderFaraidResultBitmap(currentResult)
                    if (which == 0) {
                        com.luthfikarim.bagiwaris.ui.common.PngReportExporter.saveToGallery(this, bitmap, "BagiWaris_Faraid").fold(
                            onSuccess = { path -> Toast.makeText(this, "PNG tersimpan di $path", Toast.LENGTH_LONG).show() },
                            onFailure = { err -> Toast.makeText(this, "Gagal menyimpan PNG: ${err.message}", Toast.LENGTH_LONG).show() }
                        )
                    } else {
                        com.luthfikarim.bagiwaris.ui.common.PngReportExporter.sharePng(
                            this,
                            bitmap,
                            "BagiWaris_Faraid",
                            "Bagikan Hasil Perhitungan Waris (PNG)"
                        ).onFailure { err ->
                            Toast.makeText(this, "Gagal membagikan PNG: ${err.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                .show()
        }

        binding.btnOpenTirkah.setOnClickListener {
            val intent = Intent(this, com.luthfikarim.bagiwaris.ui.tirkah.TirkahWorkspaceActivity::class.java).apply {
                putExtra(
                    com.luthfikarim.bagiwaris.ui.tirkah.TirkahWorkspaceActivity.EXTRA_BOOTSTRAP_WARIS_JSON,
                    Gson().toJson(currentInput)
                )
            }
            startActivity(intent)
        }

        binding.btnBeranda.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            startActivity(intent)
            finish()
        }

        binding.btnHitungBaru.setOnClickListener {
            WarisSessionManager.resetDraft(this)
            val intent = Intent(this, KalkulatorDataPewaris::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
            startActivity(intent)
            finish()
        }
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()
}