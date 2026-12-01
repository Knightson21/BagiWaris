package com.luthfikarim.bagiwaris

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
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
        setupTabsAndNavigation()

        currentSubStep = if (draft.maritalStatus == MaritalStatus.BELUM_MENIKAH) 2 else 1
        renderSubStep()
    }

    private fun setupTabsAndNavigation() {
        binding.tabStep1.setOnClickListener {
            currentSubStep = 1
            renderSubStep()
        }
        binding.tabStep2.setOnClickListener {
            currentSubStep = 2
            renderSubStep()
        }
        binding.tabStep3.setOnClickListener {
            currentSubStep = 3
            renderSubStep()
        }

        binding.btnBackTop.setOnClickListener { handleBack() }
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

        binding.tvSpouseTitle.text = if (draft.gender == Gender.LAKI_LAKI) {
            "Kondisi Istri Saat Pewaris Wafat"
        } else {
            "Kondisi Suami Saat Pewaris Wafat"
        }

        binding.optSpouseHidup.setOnClickListener {
            draft = draft.copy(
                spouseCondition = SpouseCondition.MASIH_HIDUP,
                jumlahIstri = if (draft.gender == Gender.LAKI_LAKI) draft.jumlahIstri.coerceIn(1, 4) else 0
            )
            renderSpouseSelection()
            saveDraft()
        }
        binding.optSpouseCeraiHidup.setOnClickListener {
            draft = draft.copy(spouseCondition = SpouseCondition.CERAI_HIDUP, jumlahIstri = 0)
            renderSpouseSelection()
            saveDraft()
        }
        binding.optSpouseCeraiMati.setOnClickListener {
            draft = draft.copy(spouseCondition = SpouseCondition.CERAI_MATI, jumlahIstri = 0)
            renderSpouseSelection()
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
        renderSpouseSelection()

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

        val hasGrandchildren = draft.cucuLakiLaki > 0 || draft.cucuPerempuan > 0
        binding.swAdaCucu.isChecked = hasGrandchildren
        binding.containerGrandchildren.visibility = if (hasGrandchildren) View.VISIBLE else View.GONE

        binding.swAdaCucu.setOnCheckedChangeListener { _, isChecked ->
            binding.containerGrandchildren.visibility = if (isChecked) View.VISIBLE else View.GONE
            if (!isChecked) {
                draft = draft.copy(cucuLakiLaki = 0, cucuPerempuan = 0)
                binding.rowCucuLk.tvCounterValue.text = "0"
                binding.rowCucuPr.tvCounterValue.text = "0"
                updateCounterColor(binding.rowCucuLk, 0)
                updateCounterColor(binding.rowCucuPr, 0)
                saveDraft()
            }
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

    private fun renderSpouseSelection() {
        binding.optSpouseHidup.isSelected = draft.spouseCondition == SpouseCondition.MASIH_HIDUP
        binding.optSpouseCeraiHidup.isSelected = draft.spouseCondition == SpouseCondition.CERAI_HIDUP
        binding.optSpouseCeraiMati.isSelected =
            draft.spouseCondition == SpouseCondition.CERAI_MATI ||
            draft.spouseCondition == SpouseCondition.TIDAK_ADA

        val showWifeCount = draft.gender == Gender.LAKI_LAKI &&
            draft.maritalStatus == MaritalStatus.SUDAH_MENIKAH &&
            draft.spouseCondition == SpouseCondition.MASIH_HIDUP
        binding.containerWifeCount.visibility = if (showWifeCount) View.VISIBLE else View.GONE
        if (showWifeCount) {
            val count = draft.jumlahIstri.coerceIn(1, 4)
            binding.rowJumlahIstri.tvCounterValue.text = count.toString()
            updateCounterColor(binding.rowJumlahIstri, count)
        }
    }

    private fun setupSubStep2() {
        binding.swAyahHidup.isChecked = draft.ayahHidup
        binding.swIbuHidup.isChecked = draft.ibuHidup
        binding.swKakekHidup.isChecked = draft.kakekHidup
        binding.swNenekIbuHidup.isChecked = draft.nenekIbuHidup
        binding.swNenekAyahHidup.isChecked = draft.nenekAyahHidup

        binding.swAyahHidup.setOnCheckedChangeListener { _, isChecked ->
            draft = draft.copy(
                ayahHidup = isChecked,
                kakekHidup = if (isChecked) false else draft.kakekHidup,
                nenekAyahHidup = if (isChecked) false else draft.nenekAyahHidup
            )
            if (isChecked) {
                binding.swKakekHidup.isChecked = false
                binding.swNenekAyahHidup.isChecked = false
            }
            updateGrandparentsVisibility()
            saveDraft()
        }

        binding.swIbuHidup.setOnCheckedChangeListener { _, isChecked ->
            draft = draft.copy(
                ibuHidup = isChecked,
                nenekIbuHidup = if (isChecked) false else draft.nenekIbuHidup,
                nenekAyahHidup = if (isChecked) false else draft.nenekAyahHidup
            )
            if (isChecked) {
                binding.swNenekIbuHidup.isChecked = false
                binding.swNenekAyahHidup.isChecked = false
            }
            updateGrandparentsVisibility()
            saveDraft()
        }

        binding.swKakekHidup.setOnCheckedChangeListener { _, isChecked ->
            draft = draft.copy(kakekHidup = isChecked)
            saveDraft()
        }
        binding.swNenekIbuHidup.setOnCheckedChangeListener { _, isChecked ->
            draft = draft.copy(nenekIbuHidup = isChecked)
            saveDraft()
        }
        binding.swNenekAyahHidup.setOnCheckedChangeListener { _, isChecked ->
            draft = draft.copy(nenekAyahHidup = isChecked)
            saveDraft()
        }

        updateGrandparentsVisibility()
    }

    private fun updateGrandparentsVisibility() {
        val showKakek = !draft.ayahHidup
        val showNenekIbu = !draft.ibuHidup
        val showNenekAyah = !draft.ibuHidup && !draft.ayahHidup

        binding.swKakekHidup.visibility = if (showKakek) View.VISIBLE else View.GONE
        binding.swNenekIbuHidup.visibility = if (showNenekIbu) View.VISIBLE else View.GONE
        binding.swNenekAyahHidup.visibility = if (showNenekAyah) View.VISIBLE else View.GONE
        binding.cardGrandparents.visibility =
            if (showKakek || showNenekIbu || showNenekAyah) View.VISIBLE else View.GONE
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
        updateCounterColor(row, count)

        row.btnDecrement.setOnClickListener {
            if (count > min) {
                count--
                row.tvCounterValue.text = count.toString()
                updateCounterColor(row, count)
                onChanged(count)
            }
        }

        row.btnIncrement.setOnClickListener {
            if (count < max) {
                count++
                row.tvCounterValue.text = count.toString()
                updateCounterColor(row, count)
                onChanged(count)
            }
        }
    }

    private fun updateCounterColor(row: ViewCounterRowBinding, count: Int) {
        val colorRes = if (count > 0) R.color.emerald_primary else R.color.text_muted
        row.tvCounterValue.setTextColor(ContextCompat.getColor(this, colorRes))
    }

    private fun renderSubStep() {
        binding.sectionSpouseChildren.visibility = if (currentSubStep == 1) View.VISIBLE else View.GONE
        binding.sectionParents.visibility = if (currentSubStep == 2) View.VISIBLE else View.GONE
        binding.sectionSiblings.visibility = if (currentSubStep == 3) View.VISIBLE else View.GONE

        styleTab(binding.tabStep1, active = currentSubStep == 1)
        styleTab(binding.tabStep2, active = currentSubStep == 2)
        styleTab(binding.tabStep3, active = currentSubStep == 3)

        when (currentSubStep) {
            1 -> {
                binding.tvTopSubtitle.text = "Langkah 2 dari 4 • Pasangan & Keturunan"
                binding.btnLanjut.text = "Lanjut: Orang Tua  →"
            }
            2 -> {
                binding.tvTopSubtitle.text = "Langkah 2 dari 4 • Orang Tua & Leluhur"
                binding.btnLanjut.text = "Lanjut: Saudara  →"
            }
            3 -> {
                binding.tvTopSubtitle.text = "Langkah 2 dari 4 • Saudara Pewaris"
                binding.btnLanjut.text = "Lanjut ke Data Harta  →"
                val blockedByParentsOrSons = draft.ayahHidup || draft.anakLakiLaki > 0
                binding.tvSiblingSmartHint.text = if (blockedByParentsOrSons) {
                    "Catatan: Saudara akan terhalang (Mahjub) karena ada Ayah/Anak Laki-laki, namun jika jumlah saudara ≥ 2 orang, bagian Ibu tetap berkurang dari 1/3 menjadi 1/6."
                } else {
                    "Isi jumlah saudara yang masih hidup saat pewaris wafat (biarkan 0 jika tidak ada)."
                }
            }
        }

        binding.scrollView.scrollTo(0, 0)
    }

    private fun styleTab(tab: android.widget.TextView, active: Boolean) {
        if (active) {
            tab.alpha = 1.0f
            tab.setTextColor(ContextCompat.getColor(this, R.color.emerald_primary))
        } else {
            tab.alpha = 0.65f
            tab.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        }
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
