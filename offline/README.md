# NOVAVOICE AI Offline

Text-to-Speech neural yang berjalan sepenuhnya di HP. Tanpa API key, tanpa server, tanpa izin INTERNET.

## Mesin
`teks → normalisasi Bahasa Indonesia → potong per kalimat → Supertonic 3 (ONNX INT8, sherpa-onnx) → WAV`

Model ini **dipakai apa adanya**, tidak dilatih ulang oleh proyek ini. Yang dibuat sendiri: normalisasi,
pemotongan teks, pengelolaan memori, pemutar, riwayat, dan ekspor.

## Mengapa Supertonic 3
| Kandidat | Keputusan |
|---|---|
| Supertonic 3 int8 | **Dipakai.** 31 bahasa termasuk `id`, 5 suara feminin + 5 maskulin, sekitar 140 MB |
| Piper `id_ID-news_tts` | Ditolak: kartu model di paketnya milik suara Malayalam, asal data tidak bisa dibuktikan |
| Meta MMS `ind` | Tidak dipilih: lisensi non-komersial (CC-BY-NC) |

## Karakter dan nada
- **Karakter** (Anak-anak, Remaja, Dewasa berat, Kakek/Nenek) adalah efek tinggi nada di atas 10 suara dasar, bukan suara anak asli.
- **Nada** (Netral, Ceria, Sedih, Marah, Tenang, Semangat) mengatur kecepatan, tinggi nada, volume, dan jeda. Model tidak berakting emosi.
- **Otomatis** menebak nada tiap kalimat dari kata kunci dan tanda seru. Sindiran atau konteks tidak dipahami.

## Dipakai aplikasi lain
NovaVoice juga mesin suara Android. Aplikasi lain menyambung dengan
`TextToSpeech(context, listener, "com.novavoice.offline")`, atau pilih di Setelan HP → Text-to-speech.
Suara dan karakter mengikuti pilihan di aplikasi ini. Audio dikirim per potongan agar cepat terdengar,
tetapi tetap ada jeda karena suara dihitung di HP.

## Pasang di HP
1. GitHub → tab **Actions → Build APK Offline** → buka hasil terbaru.
2. Di **Artifacts**, unduh `NovaVoiceOffline-apk`, ekstrak, ketuk `app-debug.apk`.
3. Izinkan "Instal aplikasi tidak dikenal". Perlu Android 10+.
4. Uji offline: aktifkan **mode pesawat**, buka aplikasi, tulis teks, tekan **Generate Voice**.

## Bangun sendiri (opsional)
Perlu JDK 17, Android SDK 35, Gradle 8.11. Di Codespaces cara termudah tetap lewat Actions.
```bash
cd offline
./fetch-assets.sh        # unduh runtime + model, diperiksa dengan SHA-256
gradle assembleDebug     # hasil: app/build/outputs/apk/debug/app-debug.apk
```

## Batasan
- Belum diukur di HP fisik. Aplikasi menampilkan lama proses setiap kali membuat suara.
- Perlu sekitar 500 MB RAM kosong (perkiraan dari pengukuran di komputer ditambah cadangan). HP 3 GB ke bawah bisa gagal atau lambat.
- Kehabisan memori di kode native bisa menutup aplikasi; pemeriksaan RAM mengurangi, tidak menghilangkan, risikonya.
- Ekspor: WAV dan M4A. **MP3 belum didukung** (Android tidak punya encoder MP3 bawaan).
- Intonasi alami, tetapi belum setara layanan seperti ElevenLabs. Voice cloning tidak tersedia.
- Normalisasi teks mencakup kasus umum saja.

## Lisensi (periksa sebelum menyebarkan APK)
| Komponen | Lisensi |
|---|---|
| Bobot model Supertonic 3 | BigScience **OpenRAIL-M** |
| Kode contoh Supertonic | MIT |
| sherpa-onnx | Apache-2.0 |
| ONNX Runtime | MIT |
| eSpeak NG | GPL-3.0. Tidak dipakai model ini, tetapi pustaka sherpa-onnx bawaan dikompilasi dengannya |
| AndroidX / Compose / Kotlin | Apache-2.0 |

Untuk pemakaian pribadi Anda bisa langsung memakainya. **Jika APK disebarkan**, OpenRAIL-M mewajibkan menyertakan
salinan lisensinya ([LICENSE](https://huggingface.co/Supertone/supertonic-3/blob/main/LICENSE)) dan meneruskan
larangan pemakaiannya ke pengguna. Teks lisensi lengkap belum disertakan di repo ini. Soal eSpeak NG (GPL),
bangun sherpa-onnx tanpa eSpeak atau penuhi kewajiban GPL. Data latih model tidak dipublikasikan oleh pembuatnya.

## Melatih model sendiri
Tidak diperlukan dan tidak dilakukan di proyek ini. Melatih suara Indonesia sendiri membutuhkan rekaman
berjam-jam dengan izin pemiliknya serta GPU; itu proyek terpisah.
