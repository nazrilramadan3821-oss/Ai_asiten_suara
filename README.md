# NOVAVOICE AI

Aplikasi Android AI Voice Generator (Kotlin + Jetpack Compose) dengan backend Node.js.
Suara dibuat oleh API resmi **ElevenLabs**. Tidak terafiliasi dengan ElevenLabs.

## Fitur
| Fitur | Keterangan | Kebutuhan |
|---|---|---|
| Text to Speech | Gaya bicara, kecepatan, intonasi, ekspresi, MP3/WAV | API key |
| Voice Library | Filter gender/usia, tombol coba | API key |
| Voice Design | Suara dari deskripsi, pratinjau lalu simpan | API key (tergantung paket) |
| Voice Cloning | Rekam/unggah suara sendiri + persetujuan | Umumnya paket berbayar (Starter ke atas) |
| AI Dubbing | Audio/video ke bahasa lain | Boros kredit; paket gratis memberi watermark |
| Audio Studio | Putar, jeda, ulangi, unduh, ganti nama, hapus | - |

Gaya bicara adalah *preset pengaturan suara*, bukan model terpisah. Bahasa mengikuti teks yang Anda tulis.

## Biaya (periksa harga terbaru: https://elevenlabs.io/pricing)
- **Gratis:** sekitar 10.000 kredit/bulan, **tanpa hak komersial** dan wajib mencantumkan ElevenLabs.
- **Berbayar:** mulai sekitar US$6/bulan (Starter).
- WAV atau fitur tertentu bisa ditolak pada paket rendah; aplikasi akan menampilkan pesannya.
- Alternatif: `TTS_PROVIDER=openai` (berbayar, hanya Text to Speech).
- GitHub Codespaces dan Actions punya kuota gratis bulanan yang terbatas.

## 1. Ambil API key
1. Daftar di https://elevenlabs.io
2. Buka **Developers → API Keys → Create API Key**, beri izin yang diperlukan, lalu salin.

**Jangan** menempelkan API key ke chat, README, kode, atau commit. Repo ini publik.

## 2. Jalankan backend di GitHub Codespaces (dari HP)
1. Buka repo ini di Chrome, aktifkan **Situs desktop**.
2. Tombol **Code → Codespaces → Create codespace on main**.
3. Cara aman menyimpan kunci: GitHub **Settings → Codespaces → Secrets → New secret**
   (`ELEVENLABS_API_KEY`, `AUTH_SECRET`, `INVITE_CODE`), pilih repo ini, lalu buat ulang/restart codespace.
   - `AUTH_SECRET`: hasil `openssl rand -hex 32`
   - `INVITE_CODE`: kode rahasia buatan Anda
4. Di terminal:
   ```bash
   cd backend
   npm start
   ```
   (Tanpa Secrets: `cp .env.example .env`, isi nilainya, lalu `npm start`.)
5. Tab **Ports** → port **8787** → tekan lama → **Port Visibility → Public**.
6. Salin alamatnya (`https://....app.github.dev`). Buka `alamat/health`; harus muncul `{"ok":true}`.

Codespace akan tidur jika tidak dipakai: jalankan lagi sebelum memakai aplikasi. Untuk pemakaian tetap,
pindahkan backend ke hosting Node.js dengan HTTPS. Data akun ada di `backend/data/` (hilang jika codespace dihapus).

## 3. Bangun APK
APK dibangun otomatis oleh **GitHub Actions** setiap ada push.
1. Tab **Actions → Build APK** → buka proses bertanda centang hijau.
   (Manual: **Run workflow**.)
2. Di bagian **Artifacts**, unduh `NovaVoiceAI-debug-apk` (ZIP), lalu ekstrak.
3. Ketuk `app-debug.apk`, izinkan **Instal aplikasi tidak dikenal**. Perlu Android 10 ke atas.

Ini APK *debug* untuk pemakaian pribadi. Tanda tangannya berbeda di tiap build, jadi hapus versi lama
sebelum memasang yang baru (riwayat audio di aplikasi ikut terhapus; unduh dulu yang penting).
Untuk Play Store diperlukan APK/AAB rilis dengan keystore milik Anda.

## 4. Uji
- Daftar akun di aplikasi (alamat server + kode undangan).
- Voice Library → **Coba**, lalu **Pakai**.
- Text to Speech → tulis "Halo, selamat datang di NovaVoice." → **Buat audio** → Putar → Unduh.
- Audio Studio → ganti nama dan hapus.

Tes otomatis: `cd backend && npm test`; tes Android berjalan di GitHub Actions.
Tes memakai penyedia tiruan, jadi **suara asli baru teruji setelah API key Anda dipasang**.

## Struktur
```
backend/            server Node.js (tanpa dependensi)
  src/app.js        rute, kuota, kepemilikan suara
  src/auth.js       login, token, pembatas permintaan
  src/providers/    elevenlabs.js, openai.js  (ganti lewat TTS_PROVIDER)
  test/
android/            aplikasi Kotlin + Compose
.github/workflows/  build APK
.devcontainer/      konfigurasi Codespaces
```
Konfigurasi contoh (tanpa rahasia): `backend/.env.example`.

## Penanganan error
| Pesan | Solusi |
|---|---|
| Server tidak bisa dijangkau | Jalankan `npm start`, set port Public |
| API key ditolak | Periksa key, izin, dan sisa kredit ElevenLabs |
| Fitur tidak tersedia pada paket | Upgrade paket ElevenLabs |
| Batas kuota bulanan | Naikkan `MONTHLY_CHAR_LIMIT` |

## Keamanan dan privasi
- API key hanya ada di backend. Kata sandi disimpan sebagai hash scrypt.
- Audio hasil TTS hanya disimpan di HP. Teks, rekaman, dan file dubbing dikirim ke penyedia suara.
- Suara buatan bersifat pribadi per akun dan bisa dihapus.
- Jangan mengkloning suara orang lain tanpa izin. Aplikasi meminta pernyataan persetujuan, tetapi
  tidak bisa memverifikasi identitas secara otomatis; verifikasi tambahan mengikuti ElevenLabs.
- Catatan: endpoint dubbing `/v1/dubbing` yang dipakai sudah ditandai *deprecated* oleh ElevenLabs.
  Masih terdokumentasi, tetapi mungkin perlu diperbarui nanti.

## Versi offline (tanpa server)
Lihat [offline/README.md](offline/README.md).
