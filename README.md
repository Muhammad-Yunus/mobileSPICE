<div align="center">

<img src="docs/wavecraft-icon.jpg" alt="mobileSPICE Icon" width="96" style="border-radius: 22px;" />

# mobileSPICE

**Real-Time Native Android SPICE Circuit Simulator, Interactive Oscilloscope, SVG Schematic Builder & DRC Engine**

<p>
  <img src="https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Android-Min%20SDK%2024%20%7C%20Target%2036-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android SDK" />
  <img src="https://img.shields.io/badge/Circuits-28%20Built--in%20Demos-FF6B4A?style=for-the-badge" alt="28 Built-in Circuits" />
  <img src="https://img.shields.io/badge/Solver-MNA%20%2B%20Newton--Raphson-52B788?style=for-the-badge" alt="SPICE Solver" />
  <img src="https://img.shields.io/badge/CI-GitHub%20Actions-2088FF?style=for-the-badge&logo=githubactions&logoColor=white" alt="GitHub Actions CI" />
</p>

`Pure Kotlin SPICE Solver` · `60 FPS Oscilloscope` · `28 Curated Circuits` · `28 Component Models` · `SVG Schematic & Live Current Flow` · `Electrical DRC Gate`

</div>

---

## Overview

**mobileSPICE** (`com.aistudio.wavecraft.spclab`) adalah aplikasi simulator rangkaian elektronik analog, daya, RF, dan digital native Android yang dibangun dengan **Kotlin**, **Jetpack Compose Material 3**, serta rendering skematik vektor berbasis **AndroidSVG** dan **Compose Canvas**. Dirancang dengan estetika **Matte Dark Charcoal**, mobileSPICE memadukan solver transient **Modified Nodal Analysis (MNA) + Newton-Raphson + Backward Euler / Trapezoidal** pada loop `60 FPS` bersama **Unified Lab View** (Osiloskop 4-Channel di panel atas dan Skematik Interaktif di panel bawah dengan rasio split `30/70`, `50/50`, `70/30` maupun mode adaptif tablet) serta mesin validasi **DRC (Design Rule Check)** yang memblokir simulasi apabila ditemukan kesalahan wiring elektrik.

---

## App Screenshots

<table align="center">
  <tr>
    <td align="center" width="33%">
      <strong>AM Modulator &amp; Demodulator</strong><br/>
      <img src="docs/screen-am-modulator.jpg" alt="AM Modulator & Demodulator" width="260" /><br/>
      <sub>Dual-MOSFET modulator + RC envelope detector</sub>
    </td>
    <td align="center" width="33%">
      <strong>Zero Crossing Detector</strong><br/>
      <img src="docs/screen-zero-crossing.jpg" alt="Zero Crossing Detector" width="260" /><br/>
      <sub>Diode-window dual op-amp comparator + AND gate</sub>
    </td>
    <td align="center" width="33%">
      <strong>Opamp Integrator</strong><br/>
      <img src="docs/screen-opamp-integrator.jpg" alt="Opamp Integrator" width="260" /><br/>
      <sub>500 Hz square-to-triangle active integrator</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <strong>DFF Divider</strong><br/>
      <img src="docs/screen-dff-divider.jpg" alt="DFF Divider" width="260" /><br/>
      <sub>3-stage cascaded D flip-flop frequency divider</sub>
    </td>
    <td align="center" width="33%">
      <strong>PCM Encoding &amp; Decoding</strong><br/>
      <img src="docs/screen-pcm-codec.jpg" alt="PCM Encoding & Decoding" width="260" /><br/>
      <sub>4-bit ADC, DAC staircase &amp; 7-segment decoder</sub>
    </td>
    <td align="center" width="33%">
      <strong>Digital Modulation Techniques</strong><br/>
      <img src="docs/screen-digital-modulation.jpg" alt="Digital Modulation Techniques" width="260" /><br/>
      <sub>Simultaneous ASK, FSK &amp; BPSK relay modulation</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <strong>Precision Rectifier (1 kHz)</strong><br/>
      <img src="docs/screen-precision-rectifier.jpg" alt="Precision Rectifier" width="260" /><br/>
      <sub>100 kV/V op-amp active half-wave rectifier</sub>
    </td>
    <td align="center" width="33%">
      <strong>RLC Sine Currents</strong><br/>
      <img src="docs/screen-rlc-sine.jpg" alt="RLC Sine Currents" width="260" /><br/>
      <sub>R, C &amp; L branch current phase shift at 2 Hz</sub>
    </td>
    <td align="center" width="33%">
      <strong>RLC Square Currents</strong><br/>
      <img src="docs/screen-rlc-square.jpg" alt="RLC Square Currents" width="260" /><br/>
      <sub>R, L &amp; C transient step current response</sub>
    </td>
  </tr>
</table>

---

## Key Highlights

- **Hybrid Real-Time SPICE Engine (Pure Kotlin, 60 FPS, Zero `NaN`)**:
  - **Modified Nodal Analysis (MNA)** dengan eliminasi Gauss partial-pivoting untuk sumber tegangan dan arus cabang (`V_DC`, `V_AC`, `V_PULSE`, `L`, `TRANSFORMER`).
  - **Backward Euler & Trapezoidal Integration** untuk komponen reaktif (`C`, `L`), disertai **Steady-State Shooting Solver** untuk kapasitor kopling AC berkonstanta waktu besar.
  - **Newton-Raphson Non-Linear Solver** dengan `pnjlim` diode/LED/RGB-LED junction limiting, model NPN BJT, NMOS FET, Op-Amp `tanh` rail saturation, serta Gilbert Cell Jacobian partial derivatives.
  - **DSO Peak Detect & High-Resolution Substepping**: substep adaptif (hingga 10 substep per sampel untuk komparator PWM segitiga & osilator RF) sehingga pulsa/notch sempit tetap tertangkap tanpa aliasing.
  - **Behavioral Mixed-Signal & Electro-Mechanical Macromodels** (`555 Timer`, `Gilbert Cell`, `D-Flip-Flop`, `AND/OR/XOR/NOT`, `4-Bit ADC`, `4-Bit DAC`, `7-Segment Decoder & Display`, `SPDT Relay`, `1:1 Transformer`, `SPST Switch`, `Voltmeter`).
- **Interactive Oscilloscope & Live Schematic Overlay**:
  - **500-Sample Circular Buffer** pada `Dispatchers.Default` dengan mode **Shared Y-Axis** maupun **Stacked Multi-Lane**, pengukuran otomatis (`Max`, `Min`, `Peak-to-Peak`, `Freq`, `RMS`, `Duty Cycle`), kontrol timebase dinamis, serta *touch crosshair tooltip*.
  - **SVG Schematic Renderer + Live Signal Overlay**: penomoran warna node CH1–CH4 langsung pada kabel skematik, **Bidirectional Current Flow Dots & Direction Arrows** (animasi aliran arus dua arah/bolak-balik pada cabang AC/transient dan satu arah pada DC), serta **Probe Signal Glyph Badges** otomatis (**Sine** `∿`, **Square/Pulse** `⊓⊔`, dan **DC** `───●`).
- **Strict Electrical Design Rule Check (DRC)**:
  - Memblokir simulasi (`ERROR`) jika referensi `GND` belum ada, pin wajib terbuka (*Open Circuit*), subcircuit terisolasi tanpa jalur ke `GND`, IC aktif belum tersuplai, terjadi *Short Circuit* pada sumber tegangan, atau belum ada probe CH1–CH4 yang terpasang.
  - Memberikan `WARNING` non-blocking untuk topologi khusus yang disengaja (seperti Op-Amp open-loop komparator pada *Zero Crossing Detector* dan *Window Comparator*).
- **Manual Schematic Builder, 28 Component Types & JSON Registry (`org.json`)**:
  - Tambah, hapus, putar (0°/90°/180°/270°), dan ubah parameter slider real-time untuk **28 jenis komponen**, tarik kabel ortogonal dengan *obstacle avoidance* (`OrthogonalWireRouter`) & *solder junction dots*, serta ekspor/impor skematik berbasis `org.json` atau buat *New Custom Circuit*.

---

## Built-in Circuit Library (28 Circuits · 5 Categories)

Seluruh rangkaian tersimpan di `app/src/main/res/raw/circuit_registry.json`:

| Kategori | Jumlah | Daftar Rangkaian Demo |
| :--- | :---: | :--- |
| **Timers & Oscillators** | 2 | Basic LED Flasher (555 Astable), Colpitts Oscillator (~50 MHz LC Tank) |
| **RF & Modulation** | 6 | AM Modulator & Demodulator, Gilbert Cell AM, Amplitude Shift Keying (OOK), Digital Modulation Techniques (ASK/FSK/BPSK), Gilbert Multiplier, PSK Modulation & Demodulation |
| **Analog & Op-Amp** | 11 | Zero Crossing Detector, Opamp Integrator Circuit, Precision Rectifier, Precision Rectifier (1kHz), Zero Crossing (500Hz), Window Comparator Circuit, Sallen-Key Lowpass Filter, Summing Amplifier, Instrumentation Amplifier, BJT Amplifier, PWM Generator |
| **Passive, RLC & Power** | 6 | RLC Sine Currents, Voltage Multiplier (4-Stage Cockcroft-Walton), RLC Square Currents, RLC Triangle Wave, Voltage Doubler (Greinacher), Basic Boost Convertor (50 kHz) |
| **Digital & Sequential** | 3 | DFF Divider (3-Stage ÷8), PCM Encoding & Decoding (4-Bit ADC/DAC + 7-Segment), RGB LED Color Control |

---

## Project Structure

```text
.
├── .github/workflows/
│   └── android-ci.yml                      # GitHub Actions CI/CD (Unit Test, Debug APK, Signed Release APK & AAB)
├── app/
│   ├── build.gradle.kts                    # Konfigurasi modul app, signingConfigs, Secrets Gradle Plugin
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── res/
│       │   │   ├── font/                   # Bundled Plus Jakarta Sans & JetBrains Mono (.ttf)
│       │   │   ├── mipmap-*/               # Custom adaptive & legacy launcher icons
│       │   │   ├── raw/
│       │   │   │   └── circuit_registry.json   # Registry 28 rangkaian bawaan (5 kategori)
│       │   │   └── values/                 # strings.xml, colors.xml, themes.xml
│       │   └── java/com/example/
│       │       ├── MainActivity.kt                 # Single-Activity host & adaptive phone/tablet layout
│       │       ├── data/
│       │       │   └── CircuitJsonRegistry.kt      # Parser & serializer org.json untuk definisi rangkaian
│       │       ├── engine/
│       │       │   ├── Netlist.kt                  # Union-Find netlist compiler (Node 0 = GND)
│       │       │   ├── OrthogonalWireRouter.kt     # Router kabel ortogonal & obstacle avoidance
│       │       │   ├── DrcEngine.kt                # Strict electrical DRC validator & supply tracer
│       │       │   └── SpiceEngine.kt              # MNA + NR + Backward Euler/Trapezoidal + Peak Detect
│       │       ├── model/
│       │       │   └── CircuitModels.kt            # 28 ComponentType, pin geometry, ProbeChannel, SimulationFrame
│       │       └── ui/
│       │           ├── WaveCraftViewModel.kt       # StateFlow orchestration, 60 FPS loop & DRC gate
│       │           ├── EngineeringFormat.kt        # SI metric formatting (Hz/kHz/MHz, µs/ms, mV/V/mA)
│       │           ├── components/
│       │           │   ├── OscilloscopeCanvas.kt       # Waveform renderer, crosshair tooltip & stacked lanes
│       │           │   ├── SchematicCanvas.kt          # Interactive schematic host, zoom/pan & pin hit-testing
│       │           │   ├── SvgSchematicGenerator.kt    # Vector SVG schematic generator (AndroidSVG)
│       │           │   └── SchematicSignalOverlay.kt   # Bidirectional current dots, arrows & DC/Sine/Square badges
│       │           ├── screens/
│       │           │   ├── UnifiedLabScreen.kt         # Unified split-screen Oscilloscope + Schematic view
│       │           │   ├── UnifiedLabComponents.kt     # Top bar, probe pills, split handle, transport & dock
│       │           │   └── InteractiveSheets.kt        # Bottom sheets: Registry, Stats/Sliders, DRC, Palette, JSON
│       │           └── theme/                      # Color.kt, Type.kt, Theme.kt (Matte Dark Charcoal tokens)
│       └── test/java/com/example/
│           ├── SpiceAndDrcTest.kt          # Audit JVM: 28 rangkaian JSON, fisika SPICE, Peak Detect, DRC & SVG
│           ├── ExampleRobolectricTest.kt   # Robolectric UI & end-to-end registry verification
│           └── ExampleUnitTest.kt
├── docs/                                   # Ikon aplikasi & 9 screenshot grid README
├── gradle/libs.versions.toml               # Version catalog terpusat
├── build.gradle.kts
├── metadata.json                           # Identitas proyek AI Studio (mobileSPICE)
├── settings.gradle.kts
└── README.md
```

---

## App System Architecture

mobileSPICE menerapkan pola **Unidirectional Data Flow (UDF) / MVVM** dengan pemisahan tegas antara definisi topologi skematik, validasi kelistrikan (**DRC Gate**), solver fisika (**SPICE Engine**), dan renderer Compose + SVG.

```text
+-------------------------------------------------------------------------+
|                           UI Layer (Compose)                            |
|   UnifiedLabScreen (Split Oscilloscope + Interactive SVG Schematic)     |
|   (OscilloscopeCanvas, SchematicCanvas, SvgSchematicGenerator, Overlay) |
+-----------------------------------+-------------------------------------+
                                    | User Intents (Edit, Wire, Sliders, Timebase)
                                    v
+-------------------------------------------------------------------------+
|                    WaveCraftViewModel (StateFlow)                       |
|   - Manages 28+ circuits, active tool, probe slots & 60 FPS loop        |
|   - Enforces DRC Gate: if (!drcReport.isPass) halt solver & clear frame |
+------------------+-----------------------------------+------------------+
                   | Topology                          | Validated Netlist
                   v                                   v
+----------------------------------+   +----------------------------------+
|    Netlist, Router & DRC Engine  |   |           SpiceEngine            |
|  - NetlistBuilder (Union-Find)   |   |  - MNA Matrix + Partial Pivoting |
|  - OrthogonalWireRouter          |   |  - Backward Euler / Trapezoidal  |
|  - Ground & Energized Rail BFS   |   |  - Newton-Raphson + Peak Detect  |
|  - Open Pin / Short / IC checks  |   |  - 500-Sample Circular Buffer    |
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
| **Language** | Kotlin `2.4.21` | Null-safe, sealed/data classes, Kotlin Coroutines & StateFlow |
| **UI Framework** | Jetpack Compose + Material 3 (`BOM 2024.09.00`) | Unified split-pane lab (`30/70`, `50/50`, `70/30`), adaptive `BoxWithConstraints` |
| **Schematic Vector** | `AndroidSVG` (`com.caverock:androidsvg-aar:1.4`) + Compose `Canvas` | SVG schematic generator dengan overlay arus bolak-balik & ikon probe DC/Sine/Square |
| **Architecture** | MVVM + StateFlow + Coroutines (`Dispatchers.Default`) | Single-Activity (`MainActivity`), type-safe sheet/screen state dengan `BackHandler` |
| **Data & Serialization** | Android `org.json` bawaan | Zero third-party JSON library; 28 definisi rangkaian di `res/raw/circuit_registry.json` |
| **Math & SPICE Engine** | Pure Kotlin Standard Library | MNA dense linear solver, `pnjlim`, Backward Euler/Trapezoidal, DSO Peak Detect, Behavioral ICs |
| **Typography** | Bundled Local TTF (`Plus Jakarta Sans`, `JetBrains Mono`) | Di-bundle lokal di `res/font/` untuk pembacaan metrik engineering yang tajam |
| **Testing** | JUnit 4 + Robolectric `4.16.1` | Audit lengkap 28 topologi JSON, DRC error blocking, akurasi gelombang SPICE & SVG generation |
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

2. **Siapkan konfigurasi environment opsional (Secrets Gradle Plugin):**
   ```bash
   touch .env
   ```

3. **Jalankan Unit Test SPICE, DRC & Robolectric:**
   ```bash
   ./gradlew :app:testDebugUnitTest --tests "com.example.SpiceAndDrcTest"
   ```
   *(Atau `./gradlew :app:testDebugUnitTest` untuk menjalankan seluruh test suite JVM + Robolectric.)*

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
