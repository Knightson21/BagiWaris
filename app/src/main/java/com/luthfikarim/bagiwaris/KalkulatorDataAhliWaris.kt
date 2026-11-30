package com.luthfikarim.bagiwaris

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.luthfikarim.bagiwaris.data.WarisSessionManager
import com.luthfikarim.bagiwaris.databinding.ActivityDataAhliWarisBinding
import com.luthfikarim.bagiwaris.databinding.ViewCounterRowBinding
import com.luthfikarim.bagiwaris.domain.Gender
import com.luthfikarim.bagiwaris.domain.MaritalStatus
import com.luthfikarim.bagiwaris.domain.SpouseCondition
import com.luthfikarim.bagiwaris.domain.WarisInput

class KalkulatorDataAhliWaris : AppCompatActivity() {

    private lateinit var binding: ActivityDataAhliWarisBinding
    private lateinit var draft: WarisInput
    private var currentSubStep = 1 // 1 = Spouse & Children, 2 = Parents & Grandparents, 3 = Siblings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDataAhliWarisBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        draft = WarisSessionManager.getDraft(this)

        setupSubStep1()
        setupSubStep2()
        setupSubStep3()

        // If unmarried, jump straight to sub-step 2 (Parents) on initial open,
        // while keeping sub-step 1 reachable or informative.
        currentSubStep = if (draft.maritalStatus == MaritalStatus.BELUM_MENIKAH) 2 else 1
        renderSubStep()

        binding.btnKembali.setOnClickListener { handleBack() }
        binding.btnLanjut.setOnClickListener { handleNext() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBack()
            }
        })
    }

    private fun setupSubStep1() {
        val isUnmarried = draft.maritalStatus == MaritalStatus.BELUM_MENIKAH
        binding.cardUnmarriedInfo.visibility = if (isUnmarried) View.VISIBLE else View.GONE
        binding.cardSpouse.visibility = if (isUnmarried) View.GONE else View.VISIBLE
        binding.cardChildren.visibility = if (isUnmarried) View.GONE else View.VISIBLE

        val spouseLabel = if (draft.gender == Gender.LAKI_LAKI) "Kondisi Istri" else "Kondisi Suami"
        binding.tvSpouseTitle.text = spouseLabel

        when (draft.spouseCondition) {
            SpouseCondition.MASIH_HIDUP -> binding.rbMasihHidup.isChecked = true
            SpouseCondition.CERAI_HIDUP -> binding.rbCeraiHidup.isChecked = true
            SpouseCondition.CERAI_MATI -> binding.rbCeraiMati.isChecked = true
            SpouseCondition.TIDAK_ADA -> binding.rbCeraiMati.isChecked = true
        }

        binding.rgSpouseCondition.setOnCheckedChangeListener { _, checkedId ->
            val condition = when (checkedId) {
                R.id.rbMasihHidup -> SpouseCondition.MASIH_HIDUP
                R.id.rbCeraiHidup -> SpouseCondition.CERAI_HIDUP
                else -> SpouseCondition.CERAI_MATI
            }
            draft = draft.copy(
                spouseCondition = condition,
                jumlahIstri = if (condition == SpouseCondition.MASIH_HIDUP && draft.gender == Gender.LAKI_LAKI) {
                    draft.jumlahIstri.coerceIn(1, 4)
                } else {
                    0
                }
            )
            updateWifeCountVisibility()
            saveDraft()
        }

        bindCounter(
            row = binding.rowJumlahIstri,
            title = "Jumlah Istri yang Masih Hidup",
            subtitle = "Maksimal 4 istri (berbagi rata bagian istri)",
            initial = draft.jumlahIstri.coerceIn(1, 4),
            min = 1,
            max = 4
        ) { value ->
            draft = draft.copy(jumlahIstri = value)
            saveDraft()
        }
        updateWifeCountVisibility()

        bindCounter(
            row = binding.rowAnakLk,
            title = "Anak Laki-laki",
            initial = draft.anakLakiLaki
        ) { value ->
            draft = draft.copy(anakLakiLaki = value)
            saveDraft()
        }

        bindCounter(
            row = binding.rowAnakPr,
            title = "Anak Perempuan",
            initial = draft.anakPerempuan
        ) { value ->
            draft = draft.copy(anakPerempuan = value)
            saveDraft()
        }

        bindCounter(
            row = binding.rowCucuLk,
            title = "Cucu Laki-laki",
            subtitle = "Dari anak laki-laki",
            initial = draft.cucuLakiLaki
        ) { value ->
            draft = draft.copy(cucuLakiLaki = value)
            saveDraft()
        }

        bindCounter(
            row = binding.rowCucuPr,
            title = "Cucu Perempuan",
            subtitle = "Dari anak laki-laki",
            initial = draft.cucuPerempuan
        ) { value ->
            draft = draft.copy(cucuPerempuan = value)
            saveDraft()
        }
    }

    private fun updateWifeCountVisibility() {
        val show = draft.gender == Gender.LAKI_LAKI &&
            draft.maritalStatus == MaritalStatus.SUDAH_MENIKAH &&
            draft.spouseCondition == SpouseCondition.MASIH_HIDUP
        binding.containerWifeCount.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            binding.rowJumlahIstri.tvCounterValue.text = draft.jumlahIstri.coerceIn(1, 4).toString()
        }
    }

    private fun setupSubStep2() {
        when {
            draft.ayahHidup && draft.ibuHidup -> binding.rbAyahHidupIbuHidup.isChecked = true
            draft.ayahHidup && !draft.ibuHidup -> binding.rbAyahHidupIbuWafat.isChecked = true
            !draft.ayahHidup && draft.ibuHidup -> binding.rbAyahWafatIbuHidup.isChecked = true
            else -> binding.rbAyahWafatIbuWafat.isChecked = true
        }

        binding.rgParentsCondition.setOnCheckedChangeListener { _, checkedId ->
            draft = when (checkedId) {
                R.id.rbAyahHidupIbuHidup -> draft.copy(ayahHidup = true, ibuHidup = true)
                R.id.rbAyahHidupIbuWafat -> draft.copy(ayahHidup = true, ibuHidup = false)
                R.id.rbAyahWafatIbuHidup -> draft.copy(ayahHidup = false, ibuHidup = true)
                else -> draft.copy(ayahHidup = false, ibuHidup = false)
            }
            saveDraft()
        }

        binding.cbKakekHidup.isChecked = draft.kakekHidup
        binding.cbNenekIbuHidup.isChecked = draft.nenekIbuHidup
        binding.cbNenekAyahHidup.isChecked = draft.nenekAyahHidup

        binding.cbKakekHidup.setOnCheckedChangeListener { _, isChecked ->
            draft = draft.copy(kakekHidup = isChecked)
            saveDraft()
        }
        binding.cbNenekIbuHidup.setOnCheckedChangeListener { _, isChecked ->
            draft = draft.copy(nenekIbuHidup = isChecked)
            saveDraft()
        }
        binding.cbNenekAyahHidup.setOnCheckedChangeListener { _, isChecked ->
            draft = draft.copy(nenekAyahHidup = isChecked)
            saveDraft()
        }
    }

    private fun setupSubStep3() {
        bindCounter(
            row = binding.rowSdrKandungLk,
            title = "Saudara Kandung Laki-laki",
            initial = draft.saudaraKandungLaki
        ) { value ->
            draft = draft.copy(saudaraKandungLaki = value)
            saveDraft()
        }

        bindCounter(
            row = binding.rowSdrKandungPr,
            title = "Saudari Kandung Perempuan",
            initial = draft.saudaraKandungPerempuan
        ) { value ->
            draft = draft.copy(saudaraKandungPerempuan = value)
            saveDraft()
        }

        bindCounter(
            row = binding.rowSdrSeayahLk,
            title = "Saudara Seayah Laki-laki",
            initial = draft.saudaraSeayahLaki
        ) { value ->
            draft = draft.copy(saudaraSeayahLaki = value)
            saveDraft()
        }

        bindCounter(
            row = binding.rowSdrSeayahPr,
            title = "Saudari Seayah Perempuan",
            initial = draft.saudaraSeayahPerempuan
        ) { value ->
            draft = draft.copy(saudaraSeayahPerempuan = value)
            saveDraft()
        }

        bindCounter(
            row = binding.rowSdrSeibuLk,
            title = "Saudara Seibu Laki-laki",
            initial = draft.saudaraSeibuLaki
        ) { value ->
            draft = draft.copy(saudaraSeibuLaki = value)
            saveDraft()
        }

        bindCounter(
            row = binding.rowSdrSeibuPr,
            title = "Saudari Seibu Perempuan",
            initial = draft.saudaraSeibuPerempuan
        ) { value ->
            draft = draft.copy(saudaraSeibuPerempuan = value)
            saveDraft()
        }
    }

    private fun bindCounter(
        row: ViewCounterRowBinding,
        title: String,
        subtitle: String? = null,
        initial: Int = 0,
        min: Int = 0,
        max: Int = 30,
        onChanged: (Int) -> Unit
    ) {
        var count = initial.coerceIn(min, max)
        row.tvCounterTitle.text = title
        if (subtitle.isNullOrBlank()) {
            row.tvCounterSubtitle.visibility = View.GONE
        } else {
            row.tvCounterSubtitle.visibility = View.VISIBLE
            row.tvCounterSubtitle.text = subtitle
        }
        row.tvCounterValue.text = count.toString()

        row.btnDecrement.setOnClickListener {
            if (count > min) {
                count--
                row.tvCounterValue.text = count.toString()
                onChanged(count)
            }
        }

        row.btnIncrement.setOnClickListener {
            if (count < max) {
                count++
                row.tvCounterValue.text = count.toString()
                onChanged(count)
            }
        }
    }

    private fun renderSubStep() {
        binding.sectionSpouseChildren.visibility = if (currentSubStep == 1) View.VISIBLE else View.GONE
        binding.sectionParents.visibility = if (currentSubStep == 2) View.VISIBLE else View.GONE
        binding.sectionSiblings.visibility = if (currentSubStep == 3) View.VISIBLE else View.GONE

        when (currentSubStep) {
            1 -> {
                binding.tvStepBadge.text = "LANGKAH 2 DARI 4 • BAGIAN 1/3"
                binding.tvStepTitle.text = "Pasangan & Keturunan"
                binding.tvStepSubtitle.text = "Pilih kondisi pasangan serta jumlah anak dan cucu yang masih hidup."
                binding.progressStep.progress = 38
                binding.btnLanjut.text = "Lanjut  →"
            }
            2 -> {
                binding.tvStepBadge.text = "LANGKAH 2 DARI 4 • BAGIAN 2/3"
                binding.tvStepTitle.text = "Orang Tua & Leluhur"
                binding.tvStepSubtitle.text = "Pilih kondisi Ayah, Ibu, serta Kakek/Nenek pewaris saat wafat."
                binding.progressStep.progress = 50
                binding.btnLanjut.text = "Lanjut  →"
            }
            3 -> {
                binding.tvStepBadge.text = "LANGKAH 2 DARI 4 • BAGIAN 3/3"
                binding.tvStepTitle.text = "Saudara Pewaris"
                binding.tvStepSubtitle.text = "Isi jumlah saudara kandung, seayah, dan seibu yang masih hidup."
                binding.progressStep.progress = 62
                binding.btnLanjut.text = "Data Harta  →"
            }
        }

        binding.scrollView.scrollTo(0, 0)
    }

    private fun handleBack() {
        saveDraft()
        val minStep = if (draft.maritalStatus == MaritalStatus.BELUM_MENIKAH) 2 else 1
        if (currentSubStep > minStep) {
            currentSubStep--
            renderSubStep()
        } else {
            finish()
        }
    }

    private fun handleNext() {
        saveDraft()
        if (currentSubStep < 3) {
            currentSubStep++
            renderSubStep()
        } else {
            startActivity(Intent(this, KalkulatorDataHarta::class.java))
        }
    }

    private fun saveDraft() {
        WarisSessionManager.saveDraft(this, draft)
    }
}
