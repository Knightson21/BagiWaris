package com.luthfikarim.bagiwaris.ui.tirkah

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.gson.Gson
import com.luthfikarim.bagiwaris.KalkulatorDataPewaris
import com.luthfikarim.bagiwaris.R
import com.luthfikarim.bagiwaris.data.WarisSessionManager
import com.luthfikarim.bagiwaris.data.tirkah.TirkahRepository
import com.luthfikarim.bagiwaris.databinding.ActivityTirkahWorkspaceBinding
import com.luthfikarim.bagiwaris.domain.AssetType
import com.luthfikarim.bagiwaris.domain.FormatUtils
import com.luthfikarim.bagiwaris.domain.Gender
import com.luthfikarim.bagiwaris.domain.MaritalStatus
import com.luthfikarim.bagiwaris.domain.SpouseCondition
import com.luthfikarim.bagiwaris.domain.WarisInput
import com.luthfikarim.bagiwaris.domain.tirkah.AppraiserQuote
import com.luthfikarim.bagiwaris.domain.tirkah.ApprovalDecision
import com.luthfikarim.bagiwaris.domain.tirkah.ApprovalStage
import com.luthfikarim.bagiwaris.domain.tirkah.AssetAllocationEngine
import com.luthfikarim.bagiwaris.domain.tirkah.AssetCategory
import com.luthfikarim.bagiwaris.domain.tirkah.AssetStatus
import com.luthfikarim.bagiwaris.domain.tirkah.BalanceStatus
import com.luthfikarim.bagiwaris.domain.tirkah.CompensationMethod
import com.luthfikarim.bagiwaris.domain.tirkah.DistributionMode
import com.luthfikarim.bagiwaris.domain.tirkah.EqualizationEngine
import com.luthfikarim.bagiwaris.domain.tirkah.HeirProfile
import com.luthfikarim.bagiwaris.domain.tirkah.LegalCapacity
import com.luthfikarim.bagiwaris.domain.tirkah.TirkahAsset
import com.luthfikarim.bagiwaris.domain.tirkah.TirkahCase
import com.luthfikarim.bagiwaris.domain.tirkah.ValuationEngine
import com.luthfikarim.bagiwaris.domain.tirkah.ValuationSnapshot
import com.luthfikarim.bagiwaris.ui.common.PieChartView
import com.luthfikarim.bagiwaris.ui.common.PngReportExporter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 7-Module Tirkah Asset Allocation & Valuation Engine Workspace:
 * 1. Inventaris Harta
 * 2. Penilaian Aset (Taqwim & Fluktuasi)
 * 3. Perhitungan Hak Faraid (Dalil & Kapasitas Hukum)
 * 4. Distribusi Aset (4 Mode)
 * 5. Penyeimbang Nilai (Equalization & Compensation)
 * 6. Persetujuan Ahli Waris & Pengesahan
 * 7. Riwayat Audit & Laporan (PNG & Teks)
 */
class TirkahWorkspaceActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_BOOTSTRAP_WARIS_JSON = "extra_bootstrap_waris_json"
    }

    private lateinit var binding: ActivityTirkahWorkspaceBinding
    private lateinit var tirkahCase: TirkahCase
    private var selectedTabIndex = 0
    private val tabLabels = listOf(
        "1. Inventaris",
        "2. Valuasi",
        "3. Hak Faraid",
        "4. Distribusi",
        "5. Penyeimbang",
        "6. Persetujuan",
        "7. Audit & Laporan"
    )
    private val dateTimeFormat = SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id", "ID"))

    private val chartColors by lazy {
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
        binding = ActivityTirkahWorkspaceBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        tirkahCase = resolveInitialCase()
        TirkahRepository.saveActiveCase(this, tirkahCase)

        binding.btnBackTop.setOnClickListener { finish() }
        binding.btnExportPngTop.setOnClickListener { showPngExportOptions() }

        buildTabBar()
        renderCurrentTab()
    }

    private fun resolveInitialCase(): TirkahCase {
        val bootstrapJson = intent.getStringExtra(EXTRA_BOOTSTRAP_WARIS_JSON)
        if (!bootstrapJson.isNullOrBlank()) {
            try {
                val input = Gson().fromJson(bootstrapJson, WarisInput::class.java)
                if (input != null) {
                    return TirkahRepository.createCaseFromWarisInput(input)
                }
            } catch (_: Exception) {
                // fallback below
            }
        }
        val existing = TirkahRepository.loadActiveCase(this)
        if (existing != null) return AssetAllocationEngine.syncFaraidTargets(existing)

        // Default starter case with sample nuclear family so user can immediately explore
        val draft = WarisSessionManager.getDraft(this)
        val starterInput = if (draft.namaPewaris.isNotBlank() || draft.anakLakiLaki > 0 || draft.anakPerempuan > 0 || draft.ayahHidup || draft.ibuHidup) {
            draft
        } else {
            WarisInput(
                namaPewaris = "Almarhum H. Ahmad",
                gender = Gender.LAKI_LAKI,
                maritalStatus = MaritalStatus.SUDAH_MENIKAH,
                spouseCondition = SpouseCondition.MASIH_HIDUP,
                jumlahIstri = 1,
                anakLakiLaki = 1,
                anakPerempuan = 1,
                ibuHidup = true
            )
        }
        return TirkahRepository.createCaseFromWarisInput(starterInput)
    }

    private fun updateCase(newCase: TirkahCase) {
        tirkahCase = AssetAllocationEngine.syncFaraidTargets(newCase)
        TirkahRepository.saveActiveCase(this, tirkahCase)
        renderCurrentTab()
    }

    private fun buildTabBar() {
        binding.tabContainer.removeAllViews()
        tabLabels.forEachIndexed { idx, label ->
            val pill = TextView(this).apply {
                text = label
                textSize = 12.5f
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(14), dp(8), dp(14), dp(8))
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener {
                    selectedTabIndex = idx
                    buildTabBar()
                    renderCurrentTab()
                    binding.contentScroll.scrollTo(0, 0)
                }
            }

            if (idx == selectedTabIndex) {
                pill.setBackgroundResource(R.drawable.bg_button_primary)
                pill.setTextColor(ContextCompat.getColor(this, R.color.text_on_gold))
            } else {
                pill.setBackgroundResource(R.drawable.bg_option_card)
                pill.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            }
            com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(pill, 0.94f)
            binding.tabContainer.addView(pill)
        }
    }

    private fun renderCurrentTab() {
        binding.tvCaseTitle.text = tirkahCase.title
        binding.tvCaseStatus.text = "${tirkahCase.lifecycleStatus.label}  •  Valuasi ${tirkahCase.referenceValuationDate}"

        binding.contentContainer.removeAllViews()
        when (selectedTabIndex) {
            0 -> renderTab1Inventory()
            1 -> renderTab2Valuation()
            2 -> renderTab3Faraid()
            3 -> renderTab4Distribution()
            4 -> renderTab5Equalization()
            5 -> renderTab6Approvals()
            6 -> renderTab7AuditAndReports()
        }
        val children = (0 until binding.contentContainer.childCount).map { binding.contentContainer.getChildAt(it) }
        com.luthfikarim.bagiwaris.ui.common.UiMotion.animateEntrance(children, baseDelayMs = 15L, stepDelayMs = 35L)
    }

    // ==================== TAB 1: INVENTARIS HARTA ====================
    private fun renderTab1Inventory() {
        val summary = AssetAllocationEngine.computeEstateSummary(tirkahCase)

        // Hero + Pie Chart Card
        val heroCard = createCard()
        heroCard.addView(createTitle("Inventaris Harta Peninggalan (Tirkah)"))
        heroCard.addView(
            createBody(
                "Total Porsi Milik Pewaris: ${FormatUtils.formatAmount(summary.totalGrossOwnedEstate, AssetType.UANG)}\n" +
                    (if (summary.totalNonOwnedExcluded > 0) "Porsi Milik Pihak Lain / Pasangan (Dikeluarkan): ${FormatUtils.formatAmount(summary.totalNonOwnedExcluded, AssetType.UANG)}\n" else "") +
                    "Harta Bersih Siap Dibagi: ${FormatUtils.formatAmount(summary.netDistributableEstate, AssetType.UANG)}"
            )
        )

        if (tirkahCase.assets.isNotEmpty()) {
            val pie = PieChartView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(190), dp(190)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = dp(12)
                    bottomMargin = dp(8)
                }
            }
            val byCategory = tirkahCase.assets.groupBy { it.category }
                .map { (cat, list) -> cat.label to list.sumOf { it.effectiveEstateValue() } }
                .filter { it.second > 0.0 }
            val slices = byCategory.mapIndexed { i, pair ->
                PieChartView.Slice(pair.first, pair.second, chartColors[i % chartColors.size])
            }
            pie.setData(slices, "${tirkahCase.assets.size} Aset")
            heroCard.addView(pie)

            // Legend
            byCategory.forEachIndexed { i, (label, value) ->
                val pct = if (summary.totalGrossOwnedEstate > 0) (value / summary.totalGrossOwnedEstate) * 100.0 else 0.0
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(3), 0, dp(3))
                }
                val dot = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(8) }
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(chartColors[i % chartColors.size])
                    }
                }
                row.addView(dot)
                row.addView(createBody("$label: ${FormatUtils.formatAmount(value, AssetType.UANG)} (${FormatUtils.formatPercentage(pct)})"))
                heroCard.addView(row)
            }
        }

        // Action Buttons
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            }
        }
        if (!tirkahCase.isFinalized) {
            btnRow.addView(
                createPrimaryButton("+ Tambah Aset") { showAddAssetDialog() }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6) }
                }
            )
            btnRow.addView(
                createSecondaryButton("Muat Contoh Aset") { loadSampleMultiAssetCase() }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginStart = dp(6) }
                }
            )
            heroCard.addView(btnRow)
        }
        binding.contentContainer.addView(heroCard)

        // Asset List
        if (tirkahCase.assets.isEmpty()) {
            val empty = createInfoBanner("Belum ada aset di inventaris. Tekan \"+ Tambah Aset\" atau \"Muat Contoh Aset\" untuk mulai mencatat uang, emas, tanah, kendaraan, pakaian, dll.")
            binding.contentContainer.addView(empty)
        } else {
            for (asset in tirkahCase.assets) {
                val card = createCard()
                card.addView(createTitle("${asset.name} (${asset.category.label})"))
                card.addView(
                    createBadge(
                        "${asset.status.label} • ${asset.volatilityType.label}",
                        if (asset.status == AssetStatus.DIJUAL) R.color.status_warn else R.color.emerald_primary
                    )
                )
                val effective = asset.effectiveEstateValue()
                card.addView(
                    createAmountText(FormatUtils.formatAmount(effective, AssetType.UANG))
                )
                card.addView(
                    createBody(
                        "Jumlah: ${FormatUtils.formatSmartNumber(asset.quantity)} ${asset.unit}  •  Kondisi: ${asset.physicalCondition}\n" +
                            "Kepemilikan Pewaris: ${FormatUtils.formatSmartNumber(asset.ownershipPercentage)}% (${asset.ownershipStatus})\n" +
                            "Nilai Pasar 100%: ${FormatUtils.formatAmount(asset.grossMarketValue, AssetType.UANG)}" +
                            if (asset.specialNotes.isNotBlank()) "\nCatatan: ${asset.specialNotes}" else ""
                    )
                )
                if (!tirkahCase.isFinalized) {
                    val actions = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            topMargin = dp(8)
                        }
                    }
                    actions.addView(
                        createSecondaryButton("Ubah Kepemilikan %") { showEditOwnershipDialog(asset) }.apply {
                            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(6) }
                        }
                    )
                    actions.addView(
                        createSecondaryButton("Valuasi / Harga") {
                            selectedTabIndex = 1
                            buildTabBar()
                            renderCurrentTab()
                        }.apply {
                            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(6) }
                        }
                    )
                    card.addView(actions)
                }
                binding.contentContainer.addView(card)
            }
        }
    }

    // ==================== TAB 2: PENILAIAN ASET (TAQWIM) ====================
    private fun renderTab2Valuation() {
        val dateCheck = ValuationEngine.checkSingleValuationDate(tirkahCase)
        val headerCard = createCard()
        headerCard.addView(createTitle("Mesin Penilaian Aset (Taqwim)"))
        headerCard.addView(
            createBody(
                "Tanggal Valuasi Acuan Tunggal: ${tirkahCase.referenceValuationDate}\n" +
                    "Status Valuasi: ${if (tirkahCase.isValuationLocked) "TERKUNCI (Disepakati)" else "Terbuka (Dapat Dinilai/Direvisi)"}"
            )
        )

        if (!dateCheck.isConsistent) {
            headerCard.addView(
                createInfoBanner("Terdapat ${dateCheck.mismatchedAssets.size} aset dengan tanggal penilaian berbeda dari ${dateCheck.referenceDate}. Disarankan menyamakan tanggal valuasi atau mencatat alasan pengecualian.")
            )
        }

        if (!tirkahCase.isFinalized) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(10)
                }
            }
            if (!tirkahCase.isValuationLocked) {
                row.addView(
                    createPrimaryButton("Kunci Valuasi") {
                        ValuationEngine.lockValuation(tirkahCase).fold(
                            onSuccess = {
                                updateCase(it)
                                toast("Valuasi seluruh aset berhasil dikunci")
                            },
                            onFailure = { toast(it.message ?: "Gagal mengunci valuasi") }
                        )
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6) }
                    }
                )
            }
            row.addView(
                createSecondaryButton("Ubah Tgl Acuan") { showEditReferenceDateDialog() }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
                }
            )
            headerCard.addView(row)
        }
        binding.contentContainer.addView(headerCard)

        if (tirkahCase.assets.isEmpty()) {
            binding.contentContainer.addView(createInfoBanner("Tambahkan aset di Tab 1 (Inventaris) terlebih dahulu untuk melakukan penilaian."))
            return
        }

        for (asset in tirkahCase.assets) {
            val card = createCard()
            card.addView(createTitle(asset.name))
            val latest = asset.latestValuation
            val statusText = latest?.approvalStatus?.label ?: "Belum Dinilai"
            card.addView(createBadge("${asset.volatilityType.label} • $statusText", R.color.emerald_primary))
            card.addView(createAmountText(FormatUtils.formatAmount(asset.effectiveEstateValue(), AssetType.UANG)))

            val cmp = ValuationEngine.compareLatestChange(asset)
            if (cmp != null) {
                val sign = if (cmp.deltaAmount >= 0) "+" else "−"
                val warnPrefix = if (cmp.isSignificant) "⚠ PERUBAHAN SIGNIFIKAN: " else "Perubahan: "
                card.addView(
                    createInfoBanner(
                        "$warnPrefix$sign${FormatUtils.formatAmount(abs(cmp.deltaAmount), AssetType.UANG)} (${FormatUtils.formatPercentage(cmp.deltaPercent)}) dari ${cmp.fromDate} → ${cmp.toDate}"
                    )
                )
            }

            // Valuation Snapshot History Timeline
            val timeline = buildString {
                append("Riwayat Snapshot Harga (${asset.valuations.size}):")
                asset.valuations.forEachIndexed { idx, s ->
                    append("\n${idx + 1}. [${s.valuationDate}] ${FormatUtils.formatAmount(s.marketValue, AssetType.UANG)} — ${s.source} (${s.appraiserIdentity})")
                }
            }
            card.addView(createBody(timeline))

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(10)
                }
            }
            if (!tirkahCase.isFinalized) {
                btnRow.addView(
                    createPrimaryButton("+ Valuasi / Multi-Penilai") { showAddValuationDialog(asset) }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(42), 1.15f).apply { marginEnd = dp(6) }
                    }
                )
            }
            btnRow.addView(
                createSecondaryButton("Simulasi Harga") { showPriceSimulationDialog(asset) }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f)
                }
            )
            card.addView(btnRow)
            binding.contentContainer.addView(card)
        }
    }

    // ==================== TAB 3: PERHITUNGAN HAK FARAID ====================
    private fun renderTab3Faraid() {
        val summary = AssetAllocationEngine.computeEstateSummary(tirkahCase)
        val faraid = summary.faraidResult

        val card = createCard()
        card.addView(createTitle("Integrasi Mesin Faraid & Target Nominal"))
        card.addView(createBadge("${faraid.specialCase.label} • AM ${faraid.asalMasalahAkhir}", R.color.emerald_primary))
        card.addView(
            createBody(
                "Harta Kotor Milik Pewaris: ${FormatUtils.formatAmount(summary.totalGrossOwnedEstate, AssetType.UANG)}\n" +
                    "Biaya Jenazah: −${FormatUtils.formatAmount(summary.biayaJenazah, AssetType.UANG)} | Hutang: −${FormatUtils.formatAmount(summary.hutang, AssetType.UANG)} | Wasiat: −${FormatUtils.formatAmount(summary.wasiatDiakui, AssetType.UANG)}\n" +
                    "Total Harta Bersih (Target Distribusi): ${FormatUtils.formatAmount(summary.netDistributableEstate, AssetType.UANG)}"
            )
        )
        if (!tirkahCase.isFinalized) {
            card.addView(
                createSecondaryButton("Ubah Data Ahli Waris / Kewajiban") {
                    WarisSessionManager.saveDraft(this, tirkahCase.warisInput)
                    startActivity(Intent(this, KalkulatorDataPewaris::class.java))
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply {
                        topMargin = dp(10)
                    }
                }
            )
        }
        binding.contentContainer.addView(card)

        for (heir in tirkahCase.heirProfiles) {
            val hCard = createCard()
            hCard.addView(createTitle(heir.displayName))
            val capColor = if (heir.requiresGuardianProtection) R.color.status_danger else R.color.emerald_primary
            val capLabel = if (heir.guardianName.isNotBlank()) {
                "${heir.legalCapacity.label} • Wali: ${heir.guardianName}"
            } else heir.legalCapacity.label
            hCard.addView(createBadge("Bagian ${heir.fraction.toDisplayString()} (${FormatUtils.formatPercentage(heir.fraction.toPercentage())}) • $capLabel", capColor))
            hCard.addView(createAmountText("Target Hak: ${FormatUtils.formatAmount(heir.targetEntitlement, AssetType.UANG)}"))
            hCard.addView(createBody("Dalil: ${heir.dalil}"))

            if (!tirkahCase.isFinalized) {
                hCard.addView(
                    createSecondaryButton("Atur Kapasitas Hukum / Wali (Anak / Mahjur)") {
                        showEditHeirCapacityDialog(heir)
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)).apply {
                            topMargin = dp(8)
                        }
                    }
                )
            }
            binding.contentContainer.addView(hCard)
        }
    }

    // ==================== TAB 4: DISTRIBUSI ASET (4 MODE) ====================
    private fun renderTab4Distribution() {
        val modeCard = createCard()
        modeCard.addView(createTitle("Pilih Mode Distribusi Aset"))
        modeCard.addView(createBody("Mode aktif: ${tirkahCase.distributionMode.label}\n${tirkahCase.distributionMode.subtitle}"))

        if (!tirkahCase.isFinalized) {
            val modeButtons = listOf(
                DistributionMode.VALUE_BASED to "Mode 1: Manual (Nilai)",
                DistributionMode.AUTO_RECOMMENDED to "Mode 2: Rekomendasi Otomatis",
                DistributionMode.ASSET_SALE to "Mode 3: Jual Aset (Kas)",
                DistributionMode.TARADHI_AGREEMENT to "Mode 4: Kesepakatan Taradhi"
            )
            modeButtons.forEach { (mode, label) ->
                val isSelected = tirkahCase.distributionMode == mode
                val btn = if (isSelected) {
                    createPrimaryButton("✓ $label") { onDistributionModeSelected(mode) }
                } else {
                    createSecondaryButton(label) { onDistributionModeSelected(mode) }
                }
                btn.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply {
                    topMargin = dp(8)
                }
                modeCard.addView(btn)
            }
        }
        binding.contentContainer.addView(modeCard)

        if (tirkahCase.distributionMode == DistributionMode.AUTO_RECOMMENDED) {
            binding.contentContainer.addView(
                createInfoBanner("Catatan Syar'i: Rekomendasi otomatis hanyalah alat bantu optimasi teknis — BUKAN putusan hukum. Sahnya pembagian barang tetap memerlukan persetujuan sukarela (Taradhi) seluruh ahli waris.")
            )
        }

        // Asset Assignment List
        for (asset in tirkahCase.assets) {
            val card = createCard()
            card.addView(createTitle("${asset.name} (${FormatUtils.formatAmount(asset.effectiveEstateValue(), AssetType.UANG)})"))

            val allocs = tirkahCase.allocations.filter { it.assetId == asset.id }
            if (allocs.isEmpty()) {
                card.addView(createBody("Status: Belum dialokasikan ke ahli waris manapun."))
            } else {
                val desc = allocs.joinToString("\n") { a ->
                    val hName = tirkahCase.heirProfiles.firstOrNull { it.id == a.heirId }?.displayName ?: a.heirId
                    "• $hName → ${FormatUtils.formatAmount(a.allocatedAmount, AssetType.UANG)} [${a.mechanism.label}]\n  ${a.explanation}"
                }
                card.addView(createBody(desc))
            }

            if (!tirkahCase.isFinalized) {
                val actions = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(8)
                    }
                }
                actions.addView(
                    createPrimaryButton("Alokasikan") { showAssignAssetDialog(asset) }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(6) }
                    }
                )
                if (asset.status != AssetStatus.DIJUAL) {
                    actions.addView(
                        createSecondaryButton("Jual Aset (Mode 3)") { showSellAssetDialog(asset) }.apply {
                            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(6) }
                        }
                    )
                }
                card.addView(actions)
            }
            binding.contentContainer.addView(card)
        }
    }

    // ==================== TAB 5: PENYEIMBANG NILAI (EQUALIZATION) ====================
    private fun renderTab5Equalization() {
        val eval = EqualizationEngine.evaluate(tirkahCase)

        if (eval.fiqhWarnings.isNotEmpty()) {
            val warnCard = createInfoBanner(eval.fiqhWarnings.joinToString("\n\n"))
            binding.contentContainer.addView(warnCard)
        }

        val summaryCard = createCard()
        summaryCard.addView(createTitle("Penyeimbang Nilai (Equalization & Compensation)"))
        summaryCard.addView(
            createBody(
                "Aset Belum Dialokasikan: ${eval.unallocatedAssets.size} item (${FormatUtils.formatAmount(eval.totalUnallocatedValue, AssetType.UANG)})\n" +
                    "Prinsip Fikih (Qismah ar-Radd): Kompensasi TIDAK pernah dibebankan sebagai utang sepihak tanpa persetujuan pembayar dan penerima."
            )
        )
        if (!tirkahCase.isFinalized && tirkahCase.heirProfiles.size >= 2) {
            summaryCard.addView(
                createPrimaryButton("+ Catat Kompensasi Sukarela") { showAddCompensationDialog() }.apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)).apply {
                        topMargin = dp(10)
                    }
                }
            )
        }
        binding.contentContainer.addView(summaryCard)

        // Per-heir visual comparison cards
        for (rep in eval.heirReports) {
            val card = createCard()
            card.addView(createTitle(rep.heir.displayName))

            val statusColor = when (rep.status) {
                BalanceStatus.SEIMBANG -> R.color.status_success
                BalanceStatus.LEBIH -> R.color.status_warn
                BalanceStatus.KURANG, BalanceStatus.BELUM_DISEPAKATI -> R.color.status_danger
                BalanceStatus.MEMERLUKAN_PERSETUJUAN -> R.color.chart_3
            }
            card.addView(createBadge(rep.status.label.uppercase(), statusColor))

            // Visual Progress Comparison Bar
            val pct = if (rep.targetEntitlement > 0) {
                ((rep.receivedAssetsValue / rep.targetEntitlement) * 100.0).toInt().coerceIn(0, 100)
            } else 100
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = pct
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8)).apply {
                    topMargin = dp(8)
                    bottomMargin = dp(6)
                }
            }
            card.addView(bar)

            val diffPrefix = when {
                rep.netDifference > 1.0 -> "Lebih +${FormatUtils.formatAmount(rep.netDifference, AssetType.UANG)}"
                rep.netDifference < -1.0 -> "Kurang −${FormatUtils.formatAmount(abs(rep.netDifference), AssetType.UANG)}"
                else -> "Seimbang (Rp 0)"
            }
            card.addView(
                createBody(
                    "Hak Faraid: ${FormatUtils.formatAmount(rep.targetEntitlement, AssetType.UANG)}\n" +
                        "Nilai Aset Diterima: ${FormatUtils.formatAmount(rep.receivedAssetsValue, AssetType.UANG)}\n" +
                        "Kompensasi Disepakati: Masuk +${FormatUtils.formatAmount(rep.agreedCompensationIn, AssetType.UANG)} | Keluar −${FormatUtils.formatAmount(rep.agreedCompensationOut, AssetType.UANG)}\n" +
                        "Selisih Akhir: $diffPrefix\n" +
                        rep.explanation
                )
            )
            if (rep.suggestedMethods.isNotEmpty()) {
                card.addView(
                    createBody("Opsi Penyelesaian: " + rep.suggestedMethods.joinToString(" • ") { it.label })
                )
            }
            binding.contentContainer.addView(card)
        }

        // Recorded Compensations List
        if (tirkahCase.compensations.isNotEmpty()) {
            val cCard = createCard()
            cCard.addView(createTitle("Daftar Kompensasi Tercatat"))
            for (comp in tirkahCase.compensations) {
                val payer = tirkahCase.heirProfiles.firstOrNull { it.id == comp.fromHeirId }?.displayName ?: comp.fromHeirId
                val receiver = tirkahCase.heirProfiles.firstOrNull { it.id == comp.toHeirId }?.displayName ?: comp.toHeirId
                val consent = if (comp.isMutuallyAgreed) "✓ Disepakati Kedua Pihak" else "⏳ Menunggu Persetujuan Kedua Pihak"
                cCard.addView(
                    createBody("• $payer → $receiver: ${FormatUtils.formatAmount(comp.amount, AssetType.UANG)}\n  ${comp.method.label} ($consent)")
                )
            }
            binding.contentContainer.addView(cCard)
        }
    }

    // ==================== TAB 6: PERSETUJUAN AHLI WARIS ====================
    private fun renderTab6Approvals() {
        val eval = EqualizationEngine.evaluate(tirkahCase)

        val statusCard = createCard()
        statusCard.addView(createTitle("Persetujuan Individual & Pengesahan"))
        if (tirkahCase.isFinalized) {
            statusCard.addView(createBadge("PEMBAGIAN SAH & TERKUNCI (TAMLIK)", R.color.status_success))
            statusCard.addView(
                createBody("Pembagian telah disahkan dan diserahterimakan. Perubahan harga pasar setelah pengesahan sepenuhnya menjadi risiko/keuntungan masing-masing penerima.")
            )
        } else if (eval.blockingReasons.isNotEmpty()) {
            statusCard.addView(createBadge("BELUM SIAP DISAHKAN", R.color.status_warn))
            statusCard.addView(createBody("Syarat yang masih perlu dipenuhi:\n• " + eval.blockingReasons.joinToString("\n• ")))
        } else {
            statusCard.addView(createBadge("SIAP DISAHKAN", R.color.status_success))
            statusCard.addView(createBody("Seluruh persyaratan fikih, keseimbangan nilai, dan persetujuan ahli waris telah terpenuhi."))
        }

        if (!tirkahCase.isFinalized) {
            statusCard.addView(
                createPrimaryButton("Sahkan & Kunci Pembagian (Serah Terima)") {
                    EqualizationEngine.finalizeDistribution(tirkahCase).fold(
                        onSuccess = {
                            updateCase(it)
                            toast("Pembagian harta waris resmi disahkan & dikunci!")
                        },
                        onFailure = {
                            MaterialAlertDialogBuilder(this)
                                .setTitle("Belum Dapat Disahkan")
                                .setMessage(it.message)
                                .setPositiveButton("Mengerti", null)
                                .show()
                        }
                    )
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                        topMargin = dp(10)
                    }
                }
            )
        }
        binding.contentContainer.addView(statusCard)

        // Per-Heir Approval Cards
        for (heir in tirkahCase.heirProfiles) {
            val hCard = createCard()
            hCard.addView(createTitle(heir.displayName))
            if (heir.requiresGuardianProtection) {
                hCard.addView(
                    createInfoBanner("Perhatian Wali (${heir.legalCapacity.label}): Persetujuan wali tidak sah bila mengurangi hak faraid pihak yang diwakili.")
                )
            }

            val stageSummary = ApprovalStage.values().joinToString("\n") { st ->
                val app = tirkahCase.approvals.lastOrNull { it.heirId == heir.id && it.stage == st }
                val dec = app?.decision?.label ?: "Menunggu"
                val note = if (!app?.note.isNullOrBlank()) " — ${app?.note}" else ""
                "• ${st.label}: $dec$note"
            }
            hCard.addView(createBody(stageSummary))

            if (!tirkahCase.isFinalized) {
                val btnRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(8)
                    }
                }
                btnRow.addView(
                    createPrimaryButton("Catat Persetujuan") { showRecordApprovalDialog(heir, ApprovalDecision.APPROVED) }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(6) }
                    }
                )
                btnRow.addView(
                    createSecondaryButton("Ajukan Keberatan") { showRecordApprovalDialog(heir, ApprovalDecision.OBJECTED) }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(6) }
                    }
                )
                hCard.addView(btnRow)
            }
            binding.contentContainer.addView(hCard)
        }
    }

    // ==================== TAB 7: AUDIT TRAIL & LAPORAN ====================
    private fun renderTab7AuditAndReports() {
        val reportCard = createCard()
        reportCard.addView(createTitle("Ekspor Laporan & Dokumentasi"))
        reportCard.addView(
            createBody("Ekspor laporan lengkap pembagian aset Tirkah (termasuk dalil faraid, nilai aset, selisih, dan status persetujuan) dalam format gambar PNG atau teks.")
        )

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10)
            }
        }
        row.addView(
            createPrimaryButton("Ekspor PNG") { showPngExportOptions() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6) }
            }
        )
        row.addView(
            createSecondaryButton("Salin Laporan Teks") { copyTirkahTextReport() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginStart = dp(6) }
            }
        )
        reportCard.addView(row)
        binding.contentContainer.addView(reportCard)

        // Audit Trail Timeline
        val auditCard = createCard()
        auditCard.addView(createTitle("Jejak Audit Tidak Dapat Dihapus (${tirkahCase.auditLogs.size})"))
        if (tirkahCase.auditLogs.isEmpty()) {
            auditCard.addView(createBody("Belum ada aktivitas tercatat."))
        } else {
            val reversed = tirkahCase.auditLogs.reversed()
            for (log in reversed) {
                val time = dateTimeFormat.format(Date(log.timestampMillis))
                auditCard.addView(
                    createBody(
                        "[$time] ${log.actionType.label} — oleh ${log.actor}\n" +
                            "Sebelum: ${log.beforeData}\n" +
                            "Sesudah: ${log.afterData}\n" +
                            "Alasan: ${log.reason}\n"
                    )
                )
            }
        }
        binding.contentContainer.addView(auditCard)
    }

    // ==================== INTERACTIVE DIALOGS ====================

    private fun showAddAssetDialog() {
        val layout = createDialogFormLayout()
        val etName = addFormInput(layout, "Nama Aset (mis. Tanah Kebun / Emas 50gr)")
        val spCat = Spinner(this).apply {
            adapter = ArrayAdapter(this@TirkahWorkspaceActivity, android.R.layout.simple_spinner_dropdown_item, AssetCategory.values().map { it.label })
        }
        layout.addView(createBody("Kategori Aset:"))
        layout.addView(spCat)

        val etQty = addFormInput(layout, "Jumlah / Kuantitas (mis. 1)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL, "1")
        val etCondition = addFormInput(layout, "Kondisi Fisik (mis. Baik / Terawat)", InputType.TYPE_CLASS_TEXT, "Baik")
        val etOwnershipPct = addFormInput(layout, "Porsi Kepemilikan Pewaris % (mis. 100 atau 50)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL, "100")
        val etValue = addFormInput(layout, "Nilai Pasar 100% dalam Rupiah (mis. 150000000)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etAppraiser = addFormInput(layout, "Sumber / Identitas Penilai (mis. KJPP / Harga Pasar)", InputType.TYPE_CLASS_TEXT, "Penilaian Pasar")
        val etNotes = addFormInput(layout, "Catatan Khusus (opsional)")

        MaterialAlertDialogBuilder(this)
            .setTitle("Tambah Aset Tirkah")
            .setView(wrapScroll(layout))
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan Aset") { _, _ ->
                val name = etName.text.toString().trim()
                val value = FormatUtils.parseNumberInput(etValue.text.toString())
                if (name.isBlank() || value <= 0.0) {
                    toast("Nama aset dan nilai pasar (> 0) wajib diisi")
                    return@setPositiveButton
                }
                val cat = AssetCategory.values()[spCat.selectedItemPosition]
                val qty = FormatUtils.parseNumberInput(etQty.text.toString()).coerceAtLeast(0.01)
                val pct = FormatUtils.parseNumberInput(etOwnershipPct.text.toString()).coerceIn(1.0, 100.0)
                val ownerLabel = if (pct < 100.0) "Kepemilikan Parsial ($pct% milik pewaris)" else "Milik Penuh Pewaris"
                val asset = TirkahAsset(
                    name = name,
                    category = cat,
                    quantity = qty,
                    unit = cat.defaultUnit,
                    physicalCondition = etCondition.text.toString().trim().ifBlank { "Baik" },
                    ownershipStatus = ownerLabel,
                    ownershipPercentage = pct,
                    specialNotes = etNotes.text.toString().trim(),
                    valuations = listOf(
                        ValuationSnapshot(
                            valuationDate = tirkahCase.referenceValuationDate,
                            estimatedValue = value,
                            marketValue = value,
                            source = etAppraiser.text.toString().trim().ifBlank { "Input Manual" },
                            appraiserIdentity = etAppraiser.text.toString().trim().ifBlank { "Pengguna" }
                        )
                    )
                )
                AssetAllocationEngine.addAsset(tirkahCase, asset).fold(
                    onSuccess = {
                        updateCase(it)
                        toast("Aset \"${asset.name}\" ditambahkan")
                    },
                    onFailure = { toast(it.message ?: "Gagal menambah aset") }
                )
            }
            .show()
    }

    private fun loadSampleMultiAssetCase() {
        val today = tirkahCase.referenceValuationDate
        val sampleAssets = listOf(
            TirkahAsset(
                name = "Tanah & Rumah Tinggal (Harta Bersama 50%)",
                category = AssetCategory.TANAH_PROPERTI,
                quantity = 200.0,
                unit = "m²",
                ownershipStatus = "Harta Bersama (50% Milik Pewaris)",
                ownershipPercentage = 50.0,
                valuations = listOf(ValuationSnapshot(valuationDate = today, estimatedValue = 400_000_000.0, marketValue = 400_000_000.0, source = "NJOP & Pasar", appraiserIdentity = "KJPP Lokal"))
            ),
            TirkahAsset(
                name = "Tabungan Bank Syariah",
                category = AssetCategory.UANG_TUNAI,
                quantity = 1.0,
                unit = "Rp",
                valuations = listOf(ValuationSnapshot(valuationDate = today, estimatedValue = 120_000_000.0, marketValue = 120_000_000.0, source = "Rekening Koran", appraiserIdentity = "Bank Syariah"))
            ),
            TirkahAsset(
                name = "Emas Batangan Antam",
                category = AssetCategory.EMAS_LOGAM_MULIA,
                quantity = 50.0,
                unit = "gram",
                valuations = listOf(ValuationSnapshot(valuationDate = today, estimatedValue = 75_000_000.0, marketValue = 75_000_000.0, source = "Harga Buyback Antam", appraiserIdentity = "Butik Emas"))
            ),
            TirkahAsset(
                name = "Mobil Keluarga",
                category = AssetCategory.KENDARAAN,
                quantity = 1.0,
                unit = "unit",
                valuations = listOf(ValuationSnapshot(valuationDate = today, estimatedValue = 85_000_000.0, marketValue = 85_000_000.0, source = "Pasar Mobil Bekas", appraiserIdentity = "Showroom"))
            )
        )
        var current = tirkahCase
        for (a in sampleAssets) {
            AssetAllocationEngine.addAsset(current, a, reason = "Memuat contoh multi-aset Tirkah").onSuccess { current = it }
        }
        updateCase(current)
        toast("4 contoh aset berhasil dimuat")
    }

    private fun showEditOwnershipDialog(asset: TirkahAsset) {
        val layout = createDialogFormLayout()
        val etPct = addFormInput(layout, "Persentase Milik Pewaris (1 - 100)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL, FormatUtils.formatSmartNumber(asset.ownershipPercentage))
        val etStatus = addFormInput(layout, "Keterangan Kepemilikan", InputType.TYPE_CLASS_TEXT, asset.ownershipStatus)
        val etReason = addFormInput(layout, "Alasan Perubahan (wajib untuk Audit)", InputType.TYPE_CLASS_TEXT, "Penyesuaian porsi harta bersama")

        MaterialAlertDialogBuilder(this)
            .setTitle("Kepemilikan: ${asset.name}")
            .setView(wrapScroll(layout))
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan") { _, _ ->
                val pct = FormatUtils.parseNumberInput(etPct.text.toString()).coerceIn(1.0, 100.0)
                AssetAllocationEngine.updateAssetOwnership(
                    tirkahCase = tirkahCase,
                    assetId = asset.id,
                    newOwnershipPercentage = pct,
                    newOwnershipStatus = etStatus.text.toString().trim(),
                    reason = etReason.text.toString().trim()
                ).fold(
                    onSuccess = {
                        updateCase(it)
                        toast("Porsi kepemilikan diperbarui")
                    },
                    onFailure = { toast(it.message ?: "Gagal memperbarui") }
                )
            }
            .show()
    }

    private fun showEditReferenceDateDialog() {
        val layout = createDialogFormLayout()
        val etDate = addFormInput(layout, "Tanggal Valuasi Acuan (YYYY-MM-DD)", InputType.TYPE_CLASS_TEXT, tirkahCase.referenceValuationDate)
        val etException = addFormInput(layout, "Catatan Pengecualian Tanggal (jika ada)", InputType.TYPE_CLASS_TEXT, tirkahCase.valuationDateExceptionNote)

        MaterialAlertDialogBuilder(this)
            .setTitle("Tanggal Valuasi Acuan")
            .setView(wrapScroll(layout))
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan") { _, _ ->
                val newDate = etDate.text.toString().trim().ifBlank { tirkahCase.referenceValuationDate }
                updateCase(
                    tirkahCase.copy(
                        referenceValuationDate = newDate,
                        valuationDateExceptionNote = etException.text.toString().trim()
                    )
                )
            }
            .show()
    }

    private fun showAddValuationDialog(asset: TirkahAsset) {
        val layout = createDialogFormLayout()
        val etDate = addFormInput(layout, "Tanggal Penilaian (YYYY-MM-DD)", InputType.TYPE_CLASS_TEXT, tirkahCase.referenceValuationDate)
        val etQuote1 = addFormInput(layout, "Nilai Penilai 1 (Rp)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etName1 = addFormInput(layout, "Nama Penilai 1", InputType.TYPE_CLASS_TEXT, "Penilai 1")
        val etQuote2 = addFormInput(layout, "Nilai Penilai 2 — Opsional (Rp)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etName2 = addFormInput(layout, "Nama Penilai 2 (opsional)", InputType.TYPE_CLASS_TEXT, "Penilai 2")
        val etReason = addFormInput(layout, "Alasan Penilaian / Revaluasi", InputType.TYPE_CLASS_TEXT, "Pembaruan harga pasar")

        MaterialAlertDialogBuilder(this)
            .setTitle("Snapshot Valuasi Baru: ${asset.name}")
            .setView(wrapScroll(layout))
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan Snapshot") { _, _ ->
                val q1 = FormatUtils.parseNumberInput(etQuote1.text.toString())
                val q2 = FormatUtils.parseNumberInput(etQuote2.text.toString())
                if (q1 <= 0.0) {
                    toast("Masukkan nilai penilai 1 (> 0)")
                    return@setPositiveButton
                }
                val date = etDate.text.toString().trim().ifBlank { tirkahCase.referenceValuationDate }
                val quotes = mutableListOf(
                    AppraiserQuote(
                        appraiserName = etName1.text.toString().trim().ifBlank { "Penilai 1" },
                        source = "Penilaian Independen",
                        estimatedTotalValue = q1,
                        quoteDate = date
                    )
                )
                if (q2 > 0.0) {
                    quotes += AppraiserQuote(
                        appraiserName = etName2.text.toString().trim().ifBlank { "Penilai 2" },
                        source = "Penilaian Independen",
                        estimatedTotalValue = q2,
                        quoteDate = date
                    )
                }
                ValuationEngine.addValuationSnapshot(
                    tirkahCase = tirkahCase,
                    assetId = asset.id,
                    valuationDate = date,
                    manualMarketValue = null,
                    source = if (quotes.size > 1) "Rata-rata ${quotes.size} Penilai" else "Input Manual",
                    appraiserIdentity = quotes.joinToString(", ") { it.appraiserName },
                    quotes = quotes,
                    reason = etReason.text.toString().trim()
                ).fold(
                    onSuccess = {
                        updateCase(it)
                        toast("Snapshot harga baru berhasil dicatat")
                    },
                    onFailure = { toast(it.message ?: "Gagal menyimpan valuasi") }
                )
            }
            .show()
    }

    private fun showPriceSimulationDialog(asset: TirkahAsset) {
        val layout = createDialogFormLayout()
        val etSimValue = addFormInput(
            layout,
            "Masukkan Harga Pasar Simulasi (Rp)",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,
            asset.grossMarketValue.toLong().toString()
        )
        MaterialAlertDialogBuilder(this)
            .setTitle("Simulasi Fluktuasi Harga: ${asset.name}")
            .setView(wrapScroll(layout))
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simulasikan") { _, _ ->
                val simVal = FormatUtils.parseNumberInput(etSimValue.text.toString())
                val res = ValuationEngine.simulatePriceChange(tirkahCase, asset.id, simVal)
                val msg = buildString {
                    appendLine("Nilai Efektif Lama: ${FormatUtils.formatAmount(res.oldEffectiveValue, AssetType.UANG)}")
                    appendLine("Nilai Efektif Baru: ${FormatUtils.formatAmount(res.newEffectiveValue, AssetType.UANG)} (${FormatUtils.formatPercentage(res.deltaPercent)})")
                    appendLine("Harta Bersih: ${FormatUtils.formatAmount(res.oldNetEstate, AssetType.UANG)} → ${FormatUtils.formatAmount(res.newNetEstate, AssetType.UANG)}")
                    res.warningMessage?.let {
                        appendLine()
                        appendLine("Catatan: $it")
                    }
                    appendLine()
                    appendLine("Dampak per Ahli Waris:")
                    res.heirImpacts.forEach { imp ->
                        val sign = if (imp.deltaAmount >= 0) "+" else "−"
                        appendLine("• ${imp.heirName}: ${FormatUtils.formatAmount(imp.oldTargetAmount, AssetType.UANG)} → ${FormatUtils.formatAmount(imp.newTargetAmount, AssetType.UANG)} ($sign${FormatUtils.formatAmount(abs(imp.deltaAmount), AssetType.UANG)})")
                    }
                }
                MaterialAlertDialogBuilder(this)
                    .setTitle("Hasil Simulasi Fluktuasi")
                    .setMessage(msg)
                    .setPositiveButton("Tutup", null)
                    .show()
            }
            .show()
    }

    private fun showEditHeirCapacityDialog(heir: HeirProfile) {
        val layout = createDialogFormLayout()
        val spCap = Spinner(this).apply {
            adapter = ArrayAdapter(this@TirkahWorkspaceActivity, android.R.layout.simple_spinner_dropdown_item, LegalCapacity.values().map { it.label })
            setSelection(heir.legalCapacity.ordinal)
        }
        layout.addView(createBody("Status Cakap Hukum:"))
        layout.addView(spCap)
        val etGuardian = addFormInput(layout, "Nama Wali / Pengampu (jika belum dewasa / mahjur)", InputType.TYPE_CLASS_TEXT, heir.guardianName)

        MaterialAlertDialogBuilder(this)
            .setTitle("Kapasitas Hukum: ${heir.displayName}")
            .setView(wrapScroll(layout))
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan") { _, _ ->
                val cap = LegalCapacity.values()[spCap.selectedItemPosition]
                EqualizationEngine.updateHeirLegalCapacity(
                    tirkahCase = tirkahCase,
                    heirId = heir.id,
                    legalCapacity = cap,
                    guardianName = etGuardian.text.toString().trim()
                ).fold(
                    onSuccess = {
                        updateCase(it)
                        toast("Status hukum ${heir.displayName} diperbarui")
                    },
                    onFailure = { toast(it.message ?: "Gagal memperbarui") }
                )
            }
            .show()
    }

    private fun onDistributionModeSelected(mode: DistributionMode) {
        if (mode == DistributionMode.AUTO_RECOMMENDED) {
            AssetAllocationEngine.applyAutoRecommendation(tirkahCase).fold(
                onSuccess = {
                    updateCase(it)
                    toast("Rekomendasi distribusi otomatis diterapkan (memerlukan persetujuan para pihak)")
                },
                onFailure = { toast(it.message ?: "Gagal menjalankan optimasi") }
            )
        } else {
            updateCase(tirkahCase.copy(distributionMode = mode))
        }
    }

    private fun showAssignAssetDialog(asset: TirkahAsset) {
        if (tirkahCase.heirProfiles.isEmpty()) {
            toast("Belum ada ahli waris")
            return
        }
        val layout = createDialogFormLayout()
        val spHeir = Spinner(this).apply {
            adapter = ArrayAdapter(this@TirkahWorkspaceActivity, android.R.layout.simple_spinner_dropdown_item, tirkahCase.heirProfiles.map { it.displayName })
        }
        layout.addView(createBody("Pilih Penerima:"))
        layout.addView(spHeir)

        var etAmount: EditText? = null
        if (asset.isDivisible) {
            etAmount = addFormInput(
                layout,
                "Nominal dari aset ini (Rp) — maks ${FormatUtils.formatAmount(asset.effectiveEstateValue(), AssetType.UANG)}",
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            )
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Alokasikan: ${asset.name}")
            .setView(wrapScroll(layout))
            .setNegativeButton("Batal", null)
            .setPositiveButton("Alokasikan") { _, _ ->
                val heir = tirkahCase.heirProfiles[spHeir.selectedItemPosition]
                val customAmount = etAmount?.text?.toString()?.let {
                    if (it.isBlank()) null else FormatUtils.parseNumberInput(it)
                }
                AssetAllocationEngine.assignAssetToHeir(
                    tirkahCase = tirkahCase,
                    assetId = asset.id,
                    heirId = heir.id,
                    allocatedAmount = customAmount
                ).fold(
                    onSuccess = {
                        updateCase(it)
                        toast("${asset.name} dialokasikan ke ${heir.displayName}")
                    },
                    onFailure = { toast(it.message ?: "Gagal mengalokasikan") }
                )
            }
            .show()
    }

    private fun showSellAssetDialog(asset: TirkahAsset) {
        val layout = createDialogFormLayout()
        val etProceeds = addFormInput(
            layout,
            "Hasil Bersih Penjualan 100% (Rp)",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,
            asset.grossMarketValue.toLong().toString()
        )
        MaterialAlertDialogBuilder(this)
            .setTitle("Catat Penjualan Aset: ${asset.name}")
            .setMessage("Hasil bersih penjualan (porsi milik pewaris) akan langsung dibagikan sesuai pecahan Faraid.")
            .setView(wrapScroll(layout))
            .setNegativeButton("Batal", null)
            .setPositiveButton("Catat Penjualan") { _, _ ->
                val proceeds = FormatUtils.parseNumberInput(etProceeds.text.toString())
                AssetAllocationEngine.sellAssetAndDistributeProceeds(
                    tirkahCase = tirkahCase,
                    assetId = asset.id,
                    netSaleProceeds = proceeds
                ).fold(
                    onSuccess = {
                        updateCase(it)
                        toast("Penjualan dicatat & hasil dibagi sesuai Faraid")
                    },
                    onFailure = { toast(it.message ?: "Gagal mencatat penjualan") }
                )
            }
            .show()
    }

    private fun showAddCompensationDialog() {
        val layout = createDialogFormLayout()
        val names = tirkahCase.heirProfiles.map { it.displayName }

        val spFrom = Spinner(this).apply {
            adapter = ArrayAdapter(this@TirkahWorkspaceActivity, android.R.layout.simple_spinner_dropdown_item, names)
        }
        val spTo = Spinner(this).apply {
            adapter = ArrayAdapter(this@TirkahWorkspaceActivity, android.R.layout.simple_spinner_dropdown_item, names)
            if (names.size > 1) setSelection(1)
        }
        val spMethod = Spinner(this).apply {
            adapter = ArrayAdapter(this@TirkahWorkspaceActivity, android.R.layout.simple_spinner_dropdown_item, CompensationMethod.values().map { it.label })
        }

        layout.addView(createBody("Dari Ahli Waris (Pihak Lebih):"))
        layout.addView(spFrom)
        layout.addView(createBody("Kepada Ahli Waris (Pihak Kurang):"))
        layout.addView(spTo)
        layout.addView(createBody("Metode Penyeimbang:"))
        layout.addView(spMethod)

        val etAmount = addFormInput(layout, "Nominal Kompensasi (Rp)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val cbPayer = CheckBox(this).apply { text = "Pihak pembayar menyetujui secara sukarela (Taradhi)" }
        val cbReceiver = CheckBox(this).apply { text = "Pihak penerima menyetujui secara sukarela (Taradhi)" }
        layout.addView(cbPayer)
        layout.addView(cbReceiver)

        MaterialAlertDialogBuilder(this)
            .setTitle("Catat Kompensasi Sukarela")
            .setView(wrapScroll(layout))
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan") { _, _ ->
                val fromHeir = tirkahCase.heirProfiles[spFrom.selectedItemPosition]
                val toHeir = tirkahCase.heirProfiles[spTo.selectedItemPosition]
                val amt = FormatUtils.parseNumberInput(etAmount.text.toString())
                val method = CompensationMethod.values()[spMethod.selectedItemPosition]

                EqualizationEngine.addCompensationProposal(
                    tirkahCase = tirkahCase,
                    fromHeirId = fromHeir.id,
                    toHeirId = toHeir.id,
                    amount = amt,
                    method = method,
                    agreedByPayer = cbPayer.isChecked,
                    agreedByReceiver = cbReceiver.isChecked
                ).fold(
                    onSuccess = {
                        updateCase(it)
                        toast("Rencana kompensasi dicatat")
                    },
                    onFailure = { toast(it.message ?: "Gagal mencatat kompensasi") }
                )
            }
            .show()
    }

    private fun showRecordApprovalDialog(heir: HeirProfile, decision: ApprovalDecision) {
        val layout = createDialogFormLayout()
        val spStage = Spinner(this).apply {
            adapter = ArrayAdapter(this@TirkahWorkspaceActivity, android.R.layout.simple_spinner_dropdown_item, ApprovalStage.values().map { it.label })
        }
        layout.addView(createBody("Tahap Persetujuan:"))
        layout.addView(spStage)
        val etNote = addFormInput(
            layout,
            if (decision == ApprovalDecision.APPROVED) "Catatan (opsional)" else "Alasan Keberatan / Revisi (wajib diisi)"
        )

        MaterialAlertDialogBuilder(this)
            .setTitle("${decision.label} — ${heir.displayName}")
            .setView(wrapScroll(layout))
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan") { _, _ ->
                val stage = ApprovalStage.values()[spStage.selectedItemPosition]
                val note = etNote.text.toString().trim()
                if (decision != ApprovalDecision.APPROVED && note.isBlank()) {
                    toast("Mohon isi alasan keberatan")
                    return@setPositiveButton
                }
                EqualizationEngine.recordApproval(
                    tirkahCase = tirkahCase,
                    heirId = heir.id,
                    stage = stage,
                    decision = decision,
                    actorName = if (heir.guardianName.isNotBlank()) "${heir.guardianName} (Wali ${heir.displayName})" else heir.displayName,
                    note = note
                ).fold(
                    onSuccess = {
                        updateCase(it)
                        toast("${decision.label} dicatat untuk ${heir.displayName}")
                    },
                    onFailure = { toast(it.message ?: "Gagal menyimpan persetujuan") }
                )
            }
            .show()
    }

    private fun showPngExportOptions() {
        val options = arrayOf("Simpan Gambar PNG ke Galeri", "Bagikan Gambar PNG (WhatsApp / Lainnya)")
        MaterialAlertDialogBuilder(this)
            .setTitle("Ekspor Laporan Tirkah (PNG)")
            .setItems(options) { _, which ->
                val bitmap = PngReportExporter.renderTirkahCaseBitmap(tirkahCase)
                if (which == 0) {
                    PngReportExporter.saveToGallery(this, bitmap, "BagiWaris_Tirkah").fold(
                        onSuccess = { path -> toast("PNG tersimpan di $path") },
                        onFailure = { err -> toast("Gagal menyimpan PNG: ${err.message}") }
                    )
                } else {
                    PngReportExporter.sharePng(this, bitmap, "BagiWaris_Tirkah", "Bagikan Laporan Tirkah (PNG)").onFailure {
                        toast("Gagal membagikan PNG: ${it.message}")
                    }
                }
            }
            .show()
    }

    private fun copyTirkahTextReport() {
        val summary = AssetAllocationEngine.computeEstateSummary(tirkahCase)
        val eval = EqualizationEngine.evaluate(tirkahCase)
        val text = buildString {
            appendLine("=== LAPORAN DISTRIBUSI ASET TIRKAH ===")
            appendLine("Judul: ${tirkahCase.title}")
            appendLine("Tanggal Valuasi: ${tirkahCase.referenceValuationDate}")
            appendLine("Status: ${tirkahCase.lifecycleStatus.label}")
            appendLine("Harta Bersih: ${FormatUtils.formatAmount(summary.netDistributableEstate, AssetType.UANG)}")
            appendLine()
            eval.heirReports.forEach { rep ->
                appendLine("• ${rep.heir.displayName} (${rep.heir.fraction.toDisplayString()})")
                appendLine("  Hak Faraid: ${FormatUtils.formatAmount(rep.targetEntitlement, AssetType.UANG)}")
                appendLine("  Aset Diterima: ${FormatUtils.formatAmount(rep.receivedAssetsValue, AssetType.UANG)}")
                appendLine("  Status: ${rep.status.label}")
                appendLine("  Dalil: ${rep.heir.dalil}")
            }
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Laporan Tirkah BagiWaris", text))
        toast("Laporan Tirkah disalin ke clipboard")
    }

    // ==================== UI BUILDER HELPERS ====================

    private fun createCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.bg_card_clean)
        val pad = dp(16)
        setPadding(pad, pad, pad, pad)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(12)
        }
    }

    private fun createInfoBanner(text: String): TextView = TextView(this).apply {
        this.text = text
        setBackgroundResource(R.drawable.bg_info_banner)
        setTextColor(ContextCompat.getColor(context, R.color.status_warn))
        textSize = 12.5f
        setLineSpacing(0f, 1.3f)
        val pad = dp(12)
        setPadding(pad, pad, pad, pad)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(10)
            topMargin = dp(4)
        }
    }

    private fun createTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(ContextCompat.getColor(context, R.color.text_primary))
        textSize = 15.5f
        setTypeface(typeface, Typeface.BOLD)
    }

    private fun createAmountText(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(ContextCompat.getColor(context, R.color.gold_primary))
        textSize = 20f
        setTypeface(typeface, Typeface.BOLD)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(6)
            bottomMargin = dp(4)
        }
    }

    private fun createBody(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        textSize = 13f
        setLineSpacing(0f, 1.32f)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(6)
        }
    }

    private fun createBadge(text: String, colorRes: Int): TextView = TextView(this).apply {
        this.text = text
        setBackgroundResource(R.drawable.bg_badge_gold)
        setTextColor(ContextCompat.getColor(context, colorRes))
        textSize = 11.5f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(10), dp(4), dp(10), dp(4))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(6)
        }
    }

    private fun createPrimaryButton(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        setBackgroundResource(R.drawable.bg_button_primary)
        setTextColor(ContextCompat.getColor(context, R.color.text_on_gold))
        textSize = 13.5f
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(this)
    }

    private fun createSecondaryButton(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        setBackgroundResource(R.drawable.bg_button_secondary)
        setTextColor(ContextCompat.getColor(context, R.color.gold_primary))
        textSize = 13f
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        com.luthfikarim.bagiwaris.ui.common.UiMotion.attachPressFeedback(this)
    }

    private fun createDialogFormLayout(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val pad = dp(18)
        setPadding(pad, dp(10), pad, dp(10))
    }

    private fun addFormInput(
        container: LinearLayout,
        hintText: String,
        inputType: Int = InputType.TYPE_CLASS_TEXT,
        initial: String = ""
    ): EditText {
        val et = EditText(this).apply {
            hint = hintText
            this.inputType = inputType
            if (initial.isNotBlank()) setText(initial)
            setBackgroundResource(R.drawable.bg_input_field)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        }
        container.addView(et)
        return et
    }

    private fun wrapScroll(view: View): ScrollView = ScrollView(this).apply { addView(view) }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
