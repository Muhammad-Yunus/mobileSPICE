<div align="center">

<img src="docs/wavecraft-icon.jpg" alt="mobileSPICE Icon" width="96" style="border-radius: 22px;" />

# mobileSPICE

**Real-Time Native Android SPICE Circuit Simulator, Interactive Oscilloscope, Schematic Builder & DRC Engine**

<p>
  <img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Android-Min%20SDK%2024%20%7C%20Target%2036-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android SDK" />
  <img src="https://img.shields.io/badge/Dependencies-Zero%203rd%20Party-FF6B4A?style=for-the-badge" alt="Zero Third-Party Dependencies" />
  <img src="https://img.shields.io/badge/Solver-MNA%20%2B%20Newton--Raphson-52B788?style=for-the-badge" alt="SPICE Solver" />
  <img src="https://img.shields.io/badge/CI-GitHub%20Actions-2088FF?style=for-the-badge&logo=githubactions&logoColor=white" alt="GitHub Actions CI" />
</p>

`Pure Kotlin` · `60 FPS Oscilloscope` · `Modified Nodal Analysis` · `Orthogonal Schematic Editor` · `Electrical DRC Gate`

</div>

---

## Overview

**mobileSPICE** adalah aplikasi simulator rangkaian elektronik analog/digital native Android yang dibangun sepenuhnya dengan **Kotlin**, **Jetpack Compose Material 3**, dan **Android SDK standar** tanpa third-party library eksternal. Dirancang dengan estetika **Matte Dark Charcoal**, mobileSPICE memadukan mesin solver **Modified Nodal Analysis (MNA) + Newton-Raphson + Backward Euler** pada latar belakang `60 FPS` dengan antarmuka **Dual-View** (Oscilloscope & Interactive Schematic Builder) serta mesin validasi **DRC (Design Rule Check)** yang memblokir simulasi secara ketat apabila ditemukan kesalahan wiring elektrik.

---

## App Screenshots

| RF & Modulation (`AM Modulator & Demodulator`) | Timers & Oscillators (`555 LED Flasher`) | Digital & Sequential (`3-Stage DFF Divider`) |
| :---: | :---: | :---: |
| <img src="docs/screen-am-modulator.jpg" alt="mobileSPICE AM Modulator Dual View" width="280" /> | <img src="docs/screen-led-flasher-555.jpg" alt="mobileSPICE 555 LED Flasher Dual View" width="280" /> | <img src="docs/screen-dff-divider.jpg" alt="mobileSPICE 3-Stage DFF Divider Dual View" width="280" /> |
| Gilbert Cell `100 kHz` AM carrier + envelope detector dengan live cursor tooltip & dual-opamp buffer. | Osilator astable 555 timer dengan ramp kapasitor eksponensial RC & duty cycle real-time. | Pembagi frekuensi 3-stage flip-flop berjenjang (`CLK`, `f/2`, `f/4`, `f/8`) pada logic analyzer lane. |

---

## Key Highlights

- **Hybrid Real-Time SPICE Engine (60 FPS, Zero `NaN`)**:
  - **Modified Nodal Analysis (MNA)** dengan eliminasi Gauss partial-pivoting untuk arus cabang (`V_DC`, `V_AC`, `V_PULSE`, `L`).
  - **Backward Euler Companion Models** untuk komponen reaktif (`C`, `L`) dan iterasi non-linear **Newton-Raphson** (`pnjlim` diode/LED junction limiting, BJT, NMOS, Op-Amp tanh rail saturation, serta Gilbert Cell Jacobian partial derivatives).
  - **Behavioral Mixed-Signal IC Macromodels** yang supply-gated (`555 Timer`, `Gilbert Cell`, `D-Flip-Flop`, `AND/OR/XOR/NOT`).
  - **500-Sample Circular Buffer** yang berjalan di `Dispatchers.Default` dengan parameter slider real-time.
- **Strict Electrical Design Rule Check (DRC)**:
  - Menolak menjalankan simulasi (`ERROR`) jika: referensi `GND` belum ada, pin wajib terbuka (*Open Circuit*), subcircuit terisolasi tanpa jalur kembali ke `GND`, IC aktif (`555`/`Gilbert Cell`) belum tersuplai `VCC`/`GND`, terjadi *Short Circuit* pada sumber tegangan, atau belum ada probe CH1–CH3 yang terpasang.
  - Memberi `WARNING` non-blocking untuk Op-Amp open-loop yang sengaja beroperasi sebagai komparator (misalnya Zero Crossing Detector).
- **Manual Schematic Builder & JSON Registry (`org.json`)**:
  - Tambahkan/hapus/putar komponen di grid, tarik kabel ortogonal antar-pin dengan *obstacle avoidance* & *solder junction dots*, serta tempelkan probe tegangan maupun arus (`VOLTAGE` / `CURRENT`) CH1–CH4 ke node atau cabang komponen mana pun.
  - Mendukung 10 rangkaian bawaan terkurasi dalam 5 kategori (`Timers & Oscillators`, `RF & Modulation`, `Analog & Op-Amp`, `Passive, RLC & Power`, `Digital & Sequential`) di `circuit_registry.json` + ekspor/impor skematik berbasis `org.json` + pembuatan *New Custom Circuit*.

---

## Project Structure

```text
.
├── .github/workflows/
│   └── android-ci.yml                  # GitHub Actions CI/CD (Unit Test, Debug APK, Signed Release APK & AAB)
├── app/
│   ├── build.gradle.kts                # Konfigurasi modul app, signingConfigs, Secrets Gradle Plugin
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── res/
│       │   │   ├── font/               # Bundled Plus Jakarta Sans & JetBrains Mono (.ttf)
│       │   │   ├── mipmap-*/           # Custom adaptive & legacy launcher icons WaveCraft
│       │   │   ├── raw/
│       │   │   │   └── circuit_registry.json   # Registry 10 rangkaian bawaan (5 kategori)
│       │   │   └── values/             # strings.xml, colors.xml, themes.xml
│       │   └── java/com/example/
│       │       ├── MainActivity.kt             # Single-Activity host, adaptive phone/tablet layout & BackHandler
│       │       ├── data/
│       │       │   └── CircuitJsonRegistry.kt  # Parser & serializer org.json untuk definisi rangkaian
│       │       ├── engine/
│       │       │   ├── Netlist.kt              # Union-Find netlist compiler (Node 0 = GND)
│       │       │   ├── DrcEngine.kt            # Strict electrical DRC validator & supply tracer
│       │       │   └── SpiceEngine.kt          # MNA + Newton-Raphson + Backward Euler transient solver
│       │       ├── model/
│       │       │   └── CircuitModels.kt        # ComponentType, pin geometry, WireSegment, ProbeChannel, SimulationFrame
│       │       └── ui/
│       │           ├── WaveCraftViewModel.kt   # StateFlow orchestration, 60 FPS loop & DRC simulation gate
│       │           ├── EngineeringFormat.kt    # SI metric formatting (Hz/kHz, µs/ms, mV/V)
│       │           ├── components/
│       │           │   ├── OscilloscopeCanvas.kt   # Matte waveform renderer & floating touch crosshair tooltip
│       │           │   └── SchematicCanvas.kt      # Orthogonal wire router, component symbols & pin hit-testing
│       │           ├── screens/
│       │           │   ├── ScopeScreen.kt          # Dual-view Layar 1 (Hero card, Scope Canvas, Preset & Timebase bar)
│       │           │   ├── SchematicScreen.kt      # Dual-view Layar 2 (Schematic Canvas, Probe cards, DRC pill & Dock)
│       │           │   └── InteractiveSheets.kt    # Bottom sheets: Stats & Sliders, Registry, DRC Report, Palette, JSON Export
│       │           └── theme/                  # Color.kt, Type.kt, Theme.kt (Matte Dark Charcoal tokens)
│       └── test/java/com/example/
│           ├── SpiceAndDrcTest.kt      # JVM audit test: 10 rangkaian JSON, SPICE physics & DRC blocking
│           └── ExampleRobolectricTest.kt
├── docs/                               # Dokumentasi gambar & screenshot README
├── gradle/libs.versions.toml           # Version catalog terpusat
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

---

## App System Architecture

mobileSPICE menerapkan pola **Unidirectional Data Flow (UDF) / MVVM** dengan pemisahan tegas antara definisi topologi skematik, validasi kelistrikan (**DRC Gate**), solver fisika (**SPICE Engine**), dan renderer Compose Canvas.

```text
+-------------------------------------------------------------------------+
|                           UI Layer (Compose)                            |
|   ScopeScreen <---> MainActivity (Adaptive Dual/Single) <---> Schematic |
|   (OscilloscopeCanvas, InteractiveSheets)       (SchematicCanvas, Dock) |
+-----------------------------------+-------------------------------------+
                                    | User Intents (Edit, Wire, Sliders, Timebase)
                                    v
+-------------------------------------------------------------------------+
|                    WaveCraftViewModel (StateFlow)                       |
|   - Manages circuits, active tool, probe slots & 60 FPS coroutine loop  |
|   - Enforces DRC Gate: if (!drcReport.isPass) halt solver & clear frame |
+------------------+-----------------------------------+------------------+
                   | Topology                          | Validated Netlist
                   v                                   v
+----------------------------------+   +----------------------------------+
|        Netlist & DRC Engine      |   |           SpiceEngine            |
|  - NetlistBuilder (Union-Find)   |   |  - MNA Matrix + Partial Pivoting |
|  - Ground & Energized Rail BFS   |   |  - Backward Euler (C, L)         |
|  - Open Pin / Short / IC checks  |   |  - Newton-Raphson (D, LED, OPA)  |
|  - Outputs DrcReport             |   |  - 500-Sample Circular Buffer    |
+----------------------------------+   +----------------------------------+
                   ^
                   | org.json serialization
+------------------+------------------------------------------------------+
|                   CircuitJsonRegistry (res/raw/circuit_registry.json)   |
+-------------------------------------------------------------------------+
```

---

## Tech Stack

| Layer | Teknologi | Keterangan |
| :--- | :--- | :--- |
| **Language** | Kotlin `2.4.21` | Null-safe, sealed/data classes, coroutines |
| **UI Framework** | Jetpack Compose + Material 3 (`BOM 2024.09.00`) | Custom `Canvas`, Edge-to-Edge, Adaptive `BoxWithConstraints` (`>= 840dp` tablet dual-pane) |
| **Architecture** | MVVM + StateFlow + Coroutines (`Dispatchers.Default`) | Single-Activity (`MainActivity`), type-safe state screen routing dengan `BackHandler` |
| **Data & Serialization** | Android `org.json` bawaan | Zero third-party JSON library; definisi rangkaian di `res/raw/circuit_registry.json` |
| **Math & SPICE Engine** | Pure Kotlin Standard Library | MNA dense linear solver, `pnjlim`, Backward Euler, Behavioral IC macromodels |
| **Typography** | Bundled Local TTF (`Plus Jakarta Sans`, `JetBrains Mono`) | Di-bundle lokal di `res/font/` untuk pembacaan metrik engineering yang tajam |
| **Testing** | JUnit 4 + Robolectric `4.16.1` | Audit lengkap topologi JSON, DRC error blocking, dan akurasi gelombang SPICE |
| **Build & CI/CD** | AGP `9.1.1`, Gradle Kotlin DSL, GitHub Actions | Automated unit testing, Debug APK, Signed Release APK & AAB |

---

## How to Build

### Prerequisites
- **JDK 21** (Temurin / OpenJDK 21)
- **Android SDK** (`compileSdk 36`, `minSdk 24`, `targetSdk 36`)
- **Gradle Wrapper** (sudah tersedia di `./gradlew`)

### Local Commands

1. **Clone repository & beri izin eksekusi Gradle Wrapper:**
   ```bash
   git clone <repository-url>
   cd <repository-folder>
   chmod +x gradlew
   ```

2. **Siapkan konfigurasi environment opsional (jika memakai Secrets Gradle Plugin):**
   ```bash
   touch .env
   ```

3. **Jalankan Unit Test SPICE & DRC:**
   ```bash
   ./gradlew :app:testDebugUnitTest --tests "com.example.SpiceAndDrcTest"
   ```
   *(Atau `./gradlew :app:testDebugUnitTest` saat terhubung internet untuk mengunduh artifact Robolectric SDK 36.)*

4. **Build Debug APK:**
   ```bash
   ./gradlew :app:assembleDebug
   ```
   Output APK: `app/build/outputs/apk/debug/app-debug.apk`

5. **Build Release APK & Android App Bundle (AAB):**
   ```bash
   export KEYSTORE_PATH="$(pwd)/my-upload-key.jks"
   export STORE_PASSWORD="your-store-password"
   export KEY_PASSWORD="your-key-password"
   ./gradlew :app:assembleRelease :app:bundleRelease
   ```
   Output:
   - APK: `app/build/outputs/apk/release/app-release.apk`
   - AAB: `app/build/outputs/bundle/release/app-release.aab`

---

## How to Deploy

Repository ini sudah dilengkapi pipeline **GitHub Actions** pada `.github/workflows/android-ci.yml` (`mobileSPICE Android CI Build`):

### 1. Konfigurasi GitHub Repository Secrets
Masuk ke **Settings → Secrets and variables → Actions** di repository GitHub Anda dan tambahkan secrets berikut untuk signing produksi:

| Secret Name | Wajib? | Deskripsi |
| :--- | :---: | :--- |
| `RELEASE_KEYSTORE_BASE64` | Opsional* | File keystore `.jks` (alias `upload`) yang di-encode Base64 (`base64 -w 0 my-upload-key.jks`) |
| `STORE_PASSWORD` | Opsional* | Password keystore release |
| `KEY_PASSWORD` | Opsional* | Password alias `upload` |
| `GEMINI_API_KEY` | Opsional | Opsional untuk placeholder `.env` Secrets Gradle Plugin |

> \*Jika secret keystore belum diisi, workflow otomatis membuat keystore release sementara agar build CI tetap berjalan (perlu uninstall versi lama jika mengganti key saat instalasi di perangkat).

### 2. Trigger Pipeline & Release
- **Push / Pull Request ke `main` atau `master`**: Menjalankan unit test, build Debug APK, dan mengunggah artifact `mobilespice-debug-apk` (serta `mobilespice-release-apk` & `mobilespice-release-aab` pada push branch utama).
- **Manual Dispatch (`workflow_dispatch`)**: Jalankan manual dari tab **Actions** dengan opsi toggle `build_release`.
- **Automated GitHub Release (Version Tag)**:
  ```bash
  git tag v1.0.0
  git push origin v1.0.0
  ```
  Push tag berawalan `v*` akan otomatis men-sign APK/AAB (`v1/v2/v3` via `apksigner`), memverifikasi `zipalign`, dan mempublikasikan **GitHub Release** beserta file `.apk` dan `.aab`.

---

<div align="center">
  Built natively with Kotlin & Jetpack Compose Material 3 · mobileSPICE Lab
</div>
