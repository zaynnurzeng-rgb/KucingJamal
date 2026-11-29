# 🐱 Kucing Jamal 3D — Virtual Pet AI & Asisten PR Tsundere

**Kucing Jamal** adalah aplikasi *virtual pet* Android berbasis **Kotlin, Jetpack Compose, dan Google Filament (3D Native)** yang memadukan interaksi kucing 3D di dalam kamar dengan kecerdasan **Gemini AI**.

Jamal punya kepribadian **tsundere**—ketus, jutek, pemarah, dan suka ngomel kalau diganggu—tetapi tetap membantu menjawab obrolan, melatih kuis, dan mengerjakan soal PR secara rinci.

---

## ✨ Fitur Utama (v2.0 — Full 3D)

### 🐾 Karakter & Kamar 3D Interaktif (Google Filament)
* **Render 3D Native (`glTF 2.0 / .glb`):** Karakter 3D beranimasi penuh (60+ klip) di dalam ruangan 3D lengkap dengan pencahayaan studio 3 arah, *ambient* IBL, reset *rest pose* tiap frame, dan stabilisasi posisi (*anti-amblas & anti-menjauh*).
* **Lip-Sync Audio Reaktif:** Gerakan mulut 3D menyesuaikan amplitudo suara secara *real-time* saat Jamal berbicara lewat TTS maupun Mode Tirukan.
* **UI Kasual Game 3D:** Top HUD hijau limau dengan bar status bergaris miring, tombol bulat *bevel* 3D krem, dan panel dialog berkepala *teal*—tanpa sistem *store* atau koin.
* **Sistem Mood & Kenyang (*Real-time*):** Tersimpan permanen, berkurang perlahan seiring waktu, dan memengaruhi sikap AI serta animasi *idle* Jamal (`breathingL`, `hungryL`, `happyL`).
* **Zona Sentuh, Elus & *Idle* Otomatis:**
  * Ketuk kepala (jatuh & bangkit), perut, kaki kiri, atau kaki kanan untuk reaksi 3D dan efek suara berbeda.
  * **Usap (*swipe*)** kepala atau perut untuk mengelus Jamal hingga mendengkur (`swipePurrsL`).
  * Jika didiamkan lebih dari 20 detik, Jamal otomatis menguap atau bersiul.
* **6 Tombol Aksi 3D:** Makan (suap–kunyah–telan atau menolak saat kenyang), Minum, Sendawa, Muter Mata, Cuek/Hela Napas, dan Jailin Ekor.

### 📚 Asisten AI, Tutor PR, Kuis 3 Bintang & Memori
* **Foto PR (Kamera Langsung & Galeri):** Ambil foto soal langsung lewat kamera (`FileProvider` + auto-rotasi EXIF) atau galeri, lengkap dengan pratinjau foto dan kolom catatan tambahan.
* **Mode Tutor PR & Rich Text:** Jawaban PR tampil rapi dengan format **tebal** dan poin daftar, tombol **Putar Suara** di tiap balasan, serta tombol cepat **Jelaskan Lebih Simpel** dan **Bikin 1 Soal Latihan**.
* **Mini-Game Kuis Kilat (3 Soal):** Kuis pilihan ganda buatan Gemini dengan topik bebas dan tingkat kesulitan (*Santai / Normal / Susah*), pembahasan singkat, kartu skor **COMPLETED (1–3 bintang)**, dan rekor pribadi permanen.
* **Riwayat Chat & Memori Jangka Panjang (🧠):** Riwayat chat tersimpan lokal di HP; fakta penting tentang pengguna dicatat otomatis dan tetap diingat meski riwayat chat dibersihkan.

### 🔊 Suara Native AI Penuh, Tirukan Offline & Notifikasi
* **Gemini Native TTS Penuh:** Membacakan jawaban panjang secara utuh tanpa terpotong dengan 5 pilihan suara (`Puck`, `Fenrir`, `Charon`, `Kore`, `Aoede`), tombol **Stop Bicara**, dan *cache* audio PCM permanen (`jamal_tts_v4`).
* **Mode Tirukan Suara Klasik (100% Offline):** Rekam suaramu lewat mikrofon dan dengarkan Jamal menirukannya dengan *pitch* kucing (`1.15x`–`1.75x`) tanpa koneksi internet dan nol kuota API.
* **Notifikasi Pengingat Tsundere (*Offline*):** Pengingat lokal via `AlarmManager` saat Jamal kelaparan atau lama tidak dibuka, dilengkapi saklar aktif/nonaktif dan tombol **TES** di menu **⚙️ Option**.

### 🛡️ Arsitektur Anti-Limit
* **Rantai Fallback Model Otomatis:**
  `gemini-4-hydrogen` → `gemini-3.5-flash-lite` → `gemini-3.6-flash` → `gemma-4-31b-a4b-it`
* **Rotasi Multi API Key:** Mendukung banyak API Key dari Project/akun berbeda dengan pelacakan aktif terpisah untuk **Chat** dan **Suara (TTS)**.

---

## 🛠️ Teknologi yang Digunakan

| Komponen | Teknologi |
| :--- | :--- |
| **Bahasa & UI** | Kotlin, Jetpack Compose (Material 3) |
| **Engine 3D** | Google Filament (`filament-android`, `gltfio-android`, `filament-utils-android` 1.52.0) |
| **Networking** | OkHttp 4, Gemini REST API (`v1beta`) |
| **Audio & Suara** | `AudioTrack` (PCM 24kHz + deteksi amplitudo), `AudioRecord` (Pitch Shift Offline), `SoundPool`, Android `SpeechRecognizer` |
| **Notifikasi & Storage** | `AlarmManager`, `NotificationCompat`, JSON Local Storage & `SharedPreferences` |
| **Build & CI/CD** | Gradle 8.9, R8/ProGuard, GitHub Actions (Auto-Signed Release APK & Auto GitHub Releases) |

---

## 📂 Struktur Utama Proyek

```text
app/src/main/
├── assets/models/
│   ├── jamal_3d.glb               # Model karakter 3D beranimasi (60+ klip)
│   └── jamal_room.glb             # Interior kamar 3D (Tom House)
└── java/com/jamal/kucingjamal/
    ├── MainActivity.kt            # Layar utama, interaksi sentuh, panel chat & Option
    ├── Jamal3DScene.kt            # Engine 3D Google Filament, stabilizer & lip-sync reaktif
    ├── SplashScreen.kt            # Splash loading screen 0%–100%
    ├── GameUiComponents.kt        # Komponen UI game 3D, striped bar & parser rich text
    ├── GeminiClient.kt            # Client Gemini API, fallback chain, kuis, TTS & rotasi key
    ├── QuizGame.kt                # Mini-game Kuis Kilat 3 soal & kartu skor 3 bintang
    ├── VoiceMimicEngine.kt        # Engine rekam suara & pitch-shift 100% offline
    ├── JamalReminderReceiver.kt   # Penjadwal & penerima notifikasi pengingat offline
    ├── PetStateStorage.kt         # Penyimpanan & decay status Mood dan Kenyang
    ├── MemoryStorage.kt           # Memori jangka panjang otomatis tentang pengguna
    ├── ChatStorage.kt             # Penyimpanan riwayat chat permanen
    └── AppSettingsStorage.kt      # Pengaturan suara, pitch, kecepatan animasi, notif & cache
```

---

## 🚀 Build & Rilis Otomatis (GitHub Actions)

Setiap *push* ke branch `main` otomatis membangun **Release APK** dan menerbitkannya ke halaman **Releases** repositori ini.

### Secrets GitHub Actions
Buka **Settings → Secrets and variables → Actions** lalu tambahkan:
* `GEMINI_API_KEY` *(wajib)* — API Key utama dari Google AI Studio.
* `GEMINI_API_KEY_2`, `GEMINI_API_KEY_3` *(opsional)* — API Key cadangan untuk rotasi otomatis.
* `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` *(opsional)* — *keystore* permanen untuk tanda tangan rilis.

---

## 🎨 Kredit Aset 3D & Lisensi

* **Karakter 3D:** [Talking tom the cat](https://sketchfab.com/3d-models/talking-tom-the-cat-51bc182cb1244f05b5ecb78aebe1e673) oleh eliasespada628 (https://sketchfab.com/eliasespada628) — Lisensi `CC-BY-4.0 (http://creativecommons.org/licenses/by/4.0/)`
* **Ruangan 3D:** [Talking Tom and friends 2 Tom House](https://sketchfab.com/3d-models/talking-tom-and-friends-2-tom-house-c68333e6223842be87f3dac14186cd87) oleh Outfit7_2121 (https://sketchfab.com/Outfit7_2121) — Lisensi `CC-BY-4.0 (http://creativecommons.org/licenses/by/4.0/)`

---

## 📱 Persyaratan Perangkat
* Android 8.0 (API 26) atau lebih baru (ABI `arm64-v8a` / `armeabi-v7a`).
* Izin **Mikrofon** (Ngobrol AI & Mode Tirukan), **Kamera** (Foto PR), dan **Notifikasi** (Pengingat Tsundere).
