package com.luthfikarim.bagiwaris

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.luthfikarim.bagiwaris.databinding.ActivityPanduanBinding

class PanduanFaraidActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPanduanBinding

    private data class GuideSection(
        val title: String,
        val body: String
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPanduanBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val sections = listOf(
            GuideSection(
                title = "1. Kewajiban Sebelum Membagi Waris (Tirkah)",
                body = "Sebelum harta waris dibagikan kepada ahli waris, 3 hak berikut wajib ditunaikan terlebih dahulu secara berurutan:\n" +
                    "• Biaya pengurusan jenazah (Tajhiz) secara wajar.\n" +
                    "• Pelunasan seluruh hutang pewaris (baik hutang kepada manusia maupun hutang kepada Allah seperti zakat/nadzar).\n" +
                    "• Pelaksanaan wasiat pewaris (maksimal 1/3 dari sisa harta setelah biaya jenazah & hutang, dan tidak ditujukan kepada ahli waris kecuali seluruh ahli waris ridha)."
            ),
            GuideSection(
                title = "2. Bagian Pasti (Ashabul Furudh)",
                body = "Al-Qur'an (QS. An-Nisa: 11, 12, 176) menetapkan 6 pecahan bagian pasti:\n" +
                    "• Suami: 1/2 (jika tidak ada anak/cucu), 1/4 (jika ada anak/cucu).\n" +
                    "• Istri: 1/4 (jika tidak ada anak/cucu), 1/8 (jika ada anak/cucu). Jika lebih dari 1 istri, dibagi rata.\n" +
                    "• Anak Perempuan (tanpa Anak Laki-laki): 1/2 (jika 1 orang), 2/3 (jika ≥ 2 orang).\n" +
                    "• Ibu: 1/3 (jika tidak ada anak/cucu dan saudara < 2 orang), 1/6 (jika ada anak/cucu atau saudara ≥ 2 orang).\n" +
                    "• Ayah: 1/6 (jika ada anak/cucu laki-laki), 1/6 + Ashabah (jika hanya ada anak/cucu perempuan), atau Ashabah murni (jika tidak ada keturunan).\n" +
                    "• Saudara Seibu (kondisi kalalah): 1/6 (jika 1 orang), 1/3 dibagi rata 1:1 laki-laki dan perempuan (jika ≥ 2 orang)."
            ),
            GuideSection(
                title = "3. Ashabah (Penerima Sisa Harta)",
                body = "Ahli waris Ashabah menerima sisa harta setelah Dzawil Furudh mengambil bagiannya:\n" +
                    "• Anak Laki-laki bersama Anak Perempuan berbagi sisa dengan rasio 2 : 1.\n" +
                    "• Ayah atau Kakek menjadi Ashabah bila tidak ada keturunan laki-laki.\n" +
                    "• Saudara Kandung / Seayah menjadi Ashabah bila tidak terhalang oleh keturunan laki-laki atau Ayah.\n" +
                    "• Saudari Kandung / Seayah dapat menjadi Ashabah ma'al-ghair jika bersama anak/cucu perempuan tanpa saudara laki-laki."
            ),
            GuideSection(
                title = "4. Hijab / Penghalang (Mahjub)",
                body = "Ahli waris yang lebih dekat menghalangi ahli waris yang lebih jauh:\n" +
                    "• Anak Laki-laki menghalangi Cucu (dari anak laki-laki) dan seluruh Saudara.\n" +
                    "• Ayah menghalangi Kakek, Nenek dari pihak Ayah, dan seluruh Saudara.\n" +
                    "• Ibu menghalangi semua Nenek (baik dari pihak Ibu maupun Ayah).\n" +
                    "• Keturunan (anak/cucu), Ayah, dan Kakek menghalangi Saudara Seibu."
            ),
            GuideSection(
                title = "5. Kasus Khusus dalam Ilmu Faraid",
                body = "• 'Aul: Terjadi bila total pecahan Dzawil Furudh melebihi 1. Asal Masalah dinaikkan agar seluruh ahli waris tetap menerima secara proporsional.\n" +
                    "• Radd: Terjadi bila total pecahan Dzawil Furudh kurang dari 1 dan tidak ada Ashabah. Sisa harta dikembalikan secara proporsional kepada ahli waris nasab (bukan pasangan menurut Jumhur Ulama).\n" +
                    "• Umariyatain (Gharawain): Jika ahli waris hanya Pasangan + Ibu + Ayah, Ibu mendapat 1/3 dari sisa setelah pasangan agar bagian Ayah tetap 2× bagian Ibu.\n" +
                    "• Musytarakah (Mazhab Syafi'i): Jika Suami (1/2) + Ibu/Nenek (1/6) + ≥2 Saudara Seibu (1/3) + Saudara Kandung, maka Saudara Kandung ikut berbagi 1/3 secara rata bersama Saudara Seibu."
            )
        )

        sections.forEach { section ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_card_clean)
                val pad = dpToPx(18)
                setPadding(pad, pad, pad, pad)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dpToPx(12)
                }
            }

            val tvTitle = TextView(this).apply {
                text = section.title
                setTextColor(ContextCompat.getColor(context, R.color.emerald_primary))
                textSize = 15.5f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }

            val tvBody = TextView(this).apply {
                text = section.body
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                textSize = 13.5f
                setLineSpacing(0f, 1.35f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dpToPx(8)
                }
            }

            card.addView(tvTitle)
            card.addView(tvBody)
            binding.containerPanduan.addView(card)
        }

        binding.btnBackTop.setOnClickListener { finish() }
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()
}
