# BagiWaris! — Aplikasi Kalkulator Waris Islam (Ilmu Faraid)

Aplikasi Android berbasis Kotlin untuk menghitung pembagian harta warisan menurut **Ilmu Faraid (Hukum Waris Islam)** mengacu pada Al-Qur'an (QS. An-Nisa: 11, 12, 176), Jumhur Ulama (Mazhab Syafi'i), dan Kompilasi Hukum Islam (KHI).

## Fitur Utama

- **Mesin Perhitungan Faraid Presisi Eksak (`Fraction` berbasis `BigInteger`)** — bebas galat pembulatan pecahan.
- **Ahli Waris Lengkap**:
  - Pasangan (Suami / Istri hingga 4 istri)
  - Keturunan (Anak Laki-laki, Anak Perempuan, serta Cucu Laki-laki & Perempuan dari Anak Laki-laki)
  - Orang Tua & Leluhur (Ayah, Ibu, Kakek dari pihak Ayah, Nenek dari pihak Ibu & Ayah)
  - Saudara (Kandung, Seayah, dan Seibu — Laki-laki & Perempuan)
- **Deteksi Otomatis Kaidah Faraid**:
  - **Hijab / Mahjub** (menampilkan alasan siapa yang menghalangi)
  - **'Aul** (penyesuaian proporsional Asal Masalah ketika total fardh > 1, misal kasus Al-Minbariyah 24 → 27)
  - **Radd** (pengembalian sisa harta kepada ahli waris nasab jika tidak ada Ashabah)
  - **Umariyatain (Gharawain)** & **Musytarakah (Himariyah)**
  - **Baitul Mal** jika tidak terdapat ahli waris yang berhak
- **Potongan Kewajiban (Tirkah)**: Biaya pengurusan jenazah (*Tajhiz*), pelunasan hutang (*Dain*), dan wasiat (otomatis dibatasi maksimal 1/3 sesuai syariat).
- **Multi-Jenis Harta**: Uang (`Rp`), Emas (`gram`), dan Tanah (`m²`) dengan format angka Indonesia.
- **Panduan Ilmu Faraid**: Referensi cepat aturan Ashabul Furudh, Ashabah, Hijab, dan kasus khusus.
- **Riwayat & Ekspor Laporan**: Simpan hasil perhitungan ke riwayat lokal, salin ke clipboard, atau bagikan langsung via WhatsApp/aplikasi pesan.

## Struktur Proyek

```text
app/src/main/java/com/luthfikarim/bagiwaris/
├── domain/
│   ├── Fraction.kt            # Aritmetika pecahan eksak (BigInteger)
│   ├── WarisModels.kt         # Model input, bagian ahli waris, dan hasil
│   ├── FaraidCalculator.kt    # Mesin perhitungan Ilmu Faraid
│   └── FormatUtils.kt         # Format mata uang/satuan & pembuat laporan teks
├── data/
│   └── WarisSessionManager.kt # Persistensi draft wizard & riwayat perhitungan
├── SplashScreenActivity.kt
├── MainActivity.kt
├── WelcomeKalkulator.kt
├── KalkulatorDataPewaris.kt
├── KalkulatorDataAhliWaris.kt
├── KalkulatorDataHarta.kt
├── KalkulatorRingkasan.kt
├── KalkulatorHasil.kt
├── PanduanFaraidActivity.kt
└── RiwayatActivity.kt
```

## Cara Build & Menjalankan Unit Test

Pastikan Android SDK (API 34) dan JDK 17+ terpasang:

```bash
# Menjalankan unit test mesin Faraid
./gradlew testDebugUnitTest

# Membangun APK Debug
./gradlew assembleDebug
```

## Catatan

Aplikasi ini dirancang sebagai alat bantu edukasi dan perhitungan cepat berdasarkan Ilmu Faraid. Untuk sengketa atau perkara hukum waris yang sangat kompleks, tetap disarankan berkonsultasi dengan ulama faraid atau Pengadilan Agama setempat.
