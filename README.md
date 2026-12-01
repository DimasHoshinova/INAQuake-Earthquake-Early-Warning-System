# InaQuake EEWS

Sistem Pemantau Gempa Bumi & Peringatan Dini Tsunami Indonesia bergaya **JQuake** untuk 3 platform (**Windows**, **Website**, dan **Android**) yang terhubung langsung dengan data publik **BMKG / InaTEWS**.

---

## Struktur Proyek

| Folder | Platform | Teknologi Utama |
| :--- | :--- | :--- |
| [`EEWS Windows App`](./EEWS%20Windows%20App) | Desktop Windows | **Tauri v2** (Rust core + React + TypeScript + MapLibre GL) |
| [`EEWS Website`](./EEWS%20Website) | Web Browser | **React + TypeScript + Vite + MapLibre GL** |
| [`EEWS Android App`](./EEWS%20Android%20App) | Mobile Android | **Kotlin + Jetpack Compose** + Foreground Service |

---

## Fitur Utama

* **Sumber Data Live BMKG:**
  * `https://cdn.bmkg.go.id/datagempa.json` — Info gempa dirasakan terbaru (`InaTEWS`).
  * `https://data.bmkg.go.id/DataMKG/TEWS/gempadirasakan.json` — Daftar 15 gempa dirasakan terakhir.
  * `https://cdn.bmkg.go.id/3mgempaQL.json` — Daftar gempa terkini (*Quick List*), dilengkapi filter **Indonesia / Global**.
  * `https://cdn.bmkg.go.id/katalog_gempa.json` — Katalog gempa merusak historis.
  * `https://cdn.bmkg.go.id/last30tsunamievent.xml` — Peringatan dini tsunami CAP XML (`<wzarea>` dan observasi *tide gauge* `<obsarea>`).
* **Visualisasi Peta Radar Gelap ala JQuake:**
  * Peta gelap bersih tanpa label bawaan yang mengganggu, dilengkapi **100+ titik kota/kabupaten dan pulau terpencil di Indonesia** (termasuk Sabang, Simeulue, Nias, Mentawai, Enggano, Natuna, Karimunjawa, Sumba, Alor, Rote, Sangihe, Talaud, Morotai, Kei, Aru, Tanimbar, Raja Ampat, hingga Merauke).
  * Titik kota berubah warna sesuai estimasi **MMI lokal** saat terjadi gempa aktif/simulasi.
  * Animasi gelombang **P-Wave** ($6{,}0\text{ km/s}$) dan **S-Wave** ($3{,}5\text{ km/s}$) beserta *countdown* ketibaan gelombang S.
* **Garis Pesisir Peringatan Tsunami (1:10m):**
  * Garis berliku mengikuti kontur asli pantai Indonesia dengan 3 level warna:
    * **Ungu (`#c026d3`)** — **AWAS** (> 3 m)
    * **Merah (`#ef4444`)** — **SIAGA** (1 – 3 m)
    * **Kuning (`#eab308`)** — **WASPADA** (0 – 1 m)
* **Perilaku Pintar & Mode Uji Coba:**
  * **Auto-Standby 5 Menit** & klik ulang item gempa untuk kembali ke tampilan default.
  * **Mode Simulasi Gempa**, **Simulasi Tsunami**, tombol **Matikan Simulasi**, dan sintesis alarm suara/getar.
  * **Windows:** *Close-to-Tray* (tetap memantau di *System Tray* saat tombol `X` diklik) & *auto-focus* jendela untuk gempa $M \ge 5{,}0$.
  * **Android:** Default **Hero Card ringan** dengan toggle **`Peta: OFF / ON`**, *Foreground Service* pemantau latar belakang, serta build **Release APK** yang dioptimalkan dengan R8.

> **Catatan:** Feed publik BMKG bersifat *rapid post-event* (rilis setelah parameter gempa tervalidasi), bukan *stream* P-wave sub-detik. Mesin kalkulasi dan animasi gelombang P/S di proyek ini dirancang modular sehingga siap disambungkan ke *stream* real-time resmi (seperti akses InaEEWS) atau *Backend Relay* di masa mendatang.

---

## Cara Menjalankan

### 1. Windows App (`EEWS Windows App`)
Prasyarat: **Rust** (`cargo`), **Node.js**, dan WebView2 (bawaan Windows 10/11).
```powershell
cd "EEWS Windows App"
npm install
npx tauri dev
```
Untuk membangun installer produksi:
```powershell
npx tauri build
```

### 2. Website (`EEWS Website`)
```powershell
cd "EEWS Website"
npm install
npm run dev
```
Build produksi:
```powershell
npm run build
```

### 3. Android App (`EEWS Android App`)
Buka folder `EEWS Android App` di **Android Studio**, atau build langsung via Gradle:
```powershell
cd "EEWS Android App"
.\gradlew.bat assembleRelease
```
File APK hasil build tersedia di `app/build/outputs/apk/release/app-release.apk`.
