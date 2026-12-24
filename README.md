# EZ-Sign Print Driver & Studio

An unofficial Android **PrintService**, **Share target**, and **NFC e-paper composition studio** for **Santek EZ-Sign** battery-free NFC electronic paper displays (`2.13"`, `2.9"`, `4.2"`, and `7.5"` in both 4-color and 2-color variants).

Print directly from Chrome, Gmail, Docs, or PDF viewers, share images/text/links from any app, interactively crop, scale, color-tune, and dither with a live 1:1 preview, and push straight to the display over NFC — 100% offline.

---

## Disclaimer & Purpose

- **Not Affiliated:** This is an independent, personal project with **no affiliation, sponsorship, or endorsement** from Santek (San Technology, Inc.) or any display manufacturer. All product names and trademarks belong to their respective owners.
- **No Reverse Engineering Performed Here:** I did **not** reverse-engineer Santek hardware, firmware, or official software. The NFC protocol implementation is built strictly from publicly documented community specifications (including work published by `niw`, `@alt-core/nfc-eink`, and `JUN-KOBAYASHI/ezsign-nfc-tools`).
- **Built for Personal Use & Shared Openly:** I built this tool for my own everyday workflow and am publishing it in case anyone else finds it useful. Issues, bug reports, hardware testing on additional display sizes, and **pull requests with improvements are warmly welcomed** so this can become even more useful for everyone.

---

## Key Features

- **Android System `PrintService` (`Santek EZ-Sign NFC`):** Select **Print → Santek EZ-Sign E-Ink (NFC)** in any app. Queued print jobs automatically open the foreground Studio Editor (required by Android for NFC ReaderMode) so you can pick PDF pages, crop, tune colors, and beam via NFC while tracking print progress.
- **Android Share Sheet (`ACTION_SEND` & `ACTION_VIEW`):**
  - **Images (`image/*`):** Opens directly in the Crop / Color / Dither Studio.
  - **Text & URLs (`text/plain`):** Formats as a crisp bi-level **Text Card** or switches to a **QR Code Card** (automatically suggested for URLs, `WIFI:` strings, and `BEGIN:VCARD` payloads).
  - **PDFs (`application/pdf`):** Built-in multi-page PDF page picker and renderer.
- **Passive Tap-to-Read Auto-Detection:** While the Studio is open in the foreground and not actively writing, NFC reader mode remains armed in read-only mode. Touching an EZ-Sign display reads its hardware `GET INFO` metadata, automatically selects the matching screen size/color mode, and shows a non-blocking banner reminding you to tap **Write** when ready to push pixels.
- **Interactive Framing & Geometry:** Pinch-to-zoom, drag-to-pan, Fit / Fill / Stretch modes, 0°/90°/180°/270° rotation, horizontal/vertical flip, margin fill color, and press-and-hold **Compare Original**.
- **Color Pipeline & Dithering:**
  - Spectrally calibrated CIELAB matching for 4-color pigments (`Black`, `White`, `Yellow/Amber`, `Red`) and 2-color (`Black`, `White`).
  - 4 dithering kernels: `None (Crisp)`, `Floyd-Steinberg`, `Atkinson`, and `Bayer 4×4`.
  - Palette locks (`4-Color`, `B/W/Red`, `B/W/Yellow`, `B/W Only`), **Duotone** ink/paper color remap, Brightness, Contrast, Saturation, Red Boost, Yellow Boost, Invert, **Auto-Invert Dark Mode Screenshots**, and **Whiten Light Gray Paper** cleanup.
- **QR Code Studio, Quick Presets & Post-Dither Overlays:** Built-in ZXing QR generator (`URL`, `Wi-Fi`, `Contact/vCard`, `Plain Text`), one-tap **Quick Presets** with dedicated layouts (**Name Badge**, **Desk Nameplate**, **Price Tag**, **Sale Tag**, **In a Meeting**, **Available**, **Scan / Info QR**, **Wi-Fi QR** — built with broad, adaptable placeholders for booths, markets, fairs, and offices), plus optional Top/Bottom Title Banners, Frame Borders, and Corner QR Stamps composited post-dither so text and QR modules stay sharp.
- **Per-Badge Calibration & 1-Tap Re-Flash History:** Keys physical tags by their `C1` hardware UID (`GET INFO`) to remember custom labels, horizontal/vertical flip overrides, and compression mode (`Safe Literal` vs `Fast LZO1X-1`), paired with a 1-tap Calibration Test Pattern and local history shelf.
- **Responsive UI:** Single-pane compact layout on standard phones (`< 600dp`) and dual-pane layout on foldables and tablets (`>= 600dp`).

---

## Supported Display Matrix

| Size | Logical Resolution | Color Modes | Verification Status |
| :--- | :--- | :--- | :--- |
| **4.2"** | `400 × 300` | 4-Color (`B/W/Y/R`) & 2-Color (`B/W`) | **4-Color physically verified on hardware** (`flipH = true` default) |
| **2.9"** | `296 × 128` | 4-Color (`B/W/Y/R`) & 2-Color (`B/W`) | Community-spec verified (PRs/hardware confirmation welcome) |
| **2.13"** | `250 × 122` | 4-Color (`B/W/Y/R`) & 2-Color (`B/W`) | TLV-derived stride (hardware confirmation welcome) |
| **7.5"** | `800 × 480` | 4-Color (`B/W/Y/R`) & 2-Color (`B/W`) | Spec-derived (hardware confirmation welcome) |

---

## Screenshots

| Studio & Quick Presets (Name Badge) | Price Tag & Color / Dither Controls | Calibration Test Pattern & Badge Tools |
| :---: | :---: | :---: |
| ![Studio & Quick Presets](docs/images/studio-preview.png) | ![Price Tag & Color Controls](docs/images/color-dither.png) | ![Calibration Test Pattern](docs/images/calibration-pattern.png) |

---

## How It Works

```mermaid
flowchart LR
    Print["System Print<br/>(Chrome / Docs / PDF)"] --> Studio["Foreground Studio<br/>(Crop, Color, Dither, QR)"]
    Share["Android Share Sheet<br/>(Image / Text / URL / PDF)"] --> Studio
    Tap["Passive Tap-to-Read<br/>(Auto-Detect Display Size)"] --> Studio
    Studio -->|"Write via NFC (IsoDep)"| Display["Santek EZ-Sign Display<br/>(2.13 / 2.9 / 4.2 / 7.5 in)"]
```

---

## Download & Install (Prebuilt APK)

> [!WARNING]
> **Security Notice — Do Not Blindly Trust Random APKs:**
> In general, you should **not** download and install unvetted APKs from the internet. Even when source code is public, anyone can compile extra or modified code into a prebuilt binary—there is no guarantee a random binary matches the published source unless you build it yourself or verify cryptographic provenance.
>
> **If you can, review the code and build locally** using `./gradlew assembleDebug` (see [Building from Source](#building-from-source)).
>
> Starting with `v1.0.1`, release APKs attached to [GitHub Releases](https://github.com/creuzerm/ezsign-print-driver/releases/latest) are built directly inside GitHub Actions (`.github/workflows/release.yml`), signed with a dedicated PII-free CI key (`CN=EZ-Sign Print Driver, O=Open Source, C=US`), and published with **GitHub Build Provenance Attestations**—provided for easy sideloading on family or secondary devices without a build environment.

1. Download the `*-release.apk` (and `SHA256SUMS.txt`) from [GitHub Releases](https://github.com/creuzerm/ezsign-print-driver/releases/latest). *(If upgrading from `v1.0.0-debug`, uninstall `v1.0.0` first because `v1.0.1+` uses the consistent CI release key.)*
2. Optional — verify cryptographic provenance and checksum before installing:
   ```bash
   gh attestation verify ezsign-print-driver-v1.0.2-release.apk --owner creuzerm
   ```
3. On Android, allow **Install unknown apps** for your browser or file manager when prompted, then install the APK.
4. Follow the one-time setup below to enable **Santek EZ-Sign NFC** in Android Printing settings.

### Automatic Updates via Obtainium

[Obtainium](https://obtainium.imranr.dev/) is a free, open-source Android app ([GitHub](https://github.com/ImranR98/Obtainium) • [Obtainium Releases](https://github.com/ImranR98/Obtainium/releases)) that tracks GitHub Releases directly and lets you install and update apps without Google Play or manual browser downloads.

> *Note: This project is **not affiliated** with Obtainium; Obtainium is mentioned purely as a convenient third-party update tool.*

**How to set up Obtainium:**
1. Install **Obtainium** on your Android phone from [obtainium.imranr.dev](https://obtainium.imranr.dev/) or [ImranR98/Obtainium Releases](https://github.com/ImranR98/Obtainium/releases).
2. Open Obtainium, tap **Add App**, and paste this repository URL:
   `https://github.com/creuzerm/ezsign-print-driver`
3. Under GitHub options, set **Filter APKs by Regular Expression** to:
   `.*-release\.apk$`
4. Tap **Add**, then **Install** (or **Update** whenever a new tagged release is published).

Alternatively, use Obtainium's **Import / Export → Import Config** with the JSON snippet below:

<details>
<summary>Importable Obtainium JSON config</summary>

```json
{
  "id": "com.creuzerm.ezsignprintdriver",
  "url": "https://github.com/creuzerm/ezsign-print-driver",
  "author": "creuzerm",
  "name": "EZ-Sign Print Driver",
  "preferredApkIndex": 0,
  "additionalSettings": "{\"apkFilterRegEx\":\".*-release\\\\.apk$\",\"includePrereleases\":false}"
}
```

</details>

> [!NOTE]
> **Android Developer Verification & Hardware Note:**
> Google is requiring sideloaded apps on certified Android devices to come from verified developers, which affects APKs from Obtainium and GitHub releases (see [keepandroidopen.org](https://keepandroidopen.org/) for community context).
> - **Installing from unverified developers:** Google's [March 2026 announcement](https://android-developers.googleblog.com/2026/03/android-developer-verification.html) describes an "advanced flow": turn on developer mode, confirm no one is pressuring you, restart, wait one day the first time, then confirm with your fingerprint, face or PIN. You can then allow such installs for 7 days or indefinitely, with a warning before each one. Check Google's current guidance if an update blocks installing or updating this app.
> - **NFC Hardware Required:** Writing to Santek EZ-Sign displays requires a device with a built-in NFC radio (for example, Amazon Fire tablets do not include NFC hardware).

---

## Quick Setup & Usage

1. **Install the App** on an NFC-capable Android device (Android 8.0+ / API 26+).
2. **Enable the Print Service (One-Time Setup):**
   - Open **Android Settings → Connections / Connected Devices → Printing**.
   - Toggle **Santek EZ-Sign NFC** on.
3. **Send Content:**
   - **Print:** From Chrome, Docs, or a PDF viewer, choose **Print → Santek EZ-Sign E-Ink (NFC)**.
   - **Share:** Use Android's **Share** sheet from your gallery, browser, or notes app and pick **EZ-Sign Print Driver**.
   - **Tap-to-Read:** Hold your phone against a display while the Studio is open to auto-detect its size before pressing **Write via NFC**.

---

## Building from Source

### Requirements
- **JDK 17 or newer**
- **Android SDK 37.2** (`compileSdk` 37.2, `build-tools;36.0.0`)
- Gradle Wrapper (`9.8.1`) included in the repo

### Steps
1. Ensure `ANDROID_HOME` is set (or create a local `local.properties` with `sdk.dir=/path/to/Android/Sdk`; `local.properties` is git-ignored).
2. Run unit tests:
   ```bash
   ./gradlew testDebugUnitTest
   ```
3. Build the debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
   Output APK: `app/build/outputs/apk/debug/app-debug.apk`. It has its own app ID (`.debug`), so it installs beside a released copy and leaves its history and calibrations alone.

### CI & Releases
- **[Build & Test](.github/workflows/build-apk.yml)** runs unit tests, Android Lint and a debug build, plus Compose UI tests on an Android 14 emulator, on every push and pull request to `main`.
- **[Release](.github/workflows/release.yml)** runs on `v*` tags (or manual dispatch). It checks the tag looks like `vX.Y.Z` with minor and patch at 99 or below, fails if the signing keystore secret is missing, runs unit tests and lint, builds the signed APK, attests its provenance and publishes it with `SHA256SUMS.txt`. It does not run the emulator UI tests itself; instead it stops unless **Build & Test** (which does) passed on the same commit, so wait for that run on `main` before tagging. A manual run also stops if the typed tag already exists on a different commit, and a new tag is created on the commit that was built.
- Both workflows use a read-only token by default (the release job alone can write releases and attestations), don't keep checkout credentials, and pass tag names and secrets through environment variables rather than pasting them into scripts.

---

## Documentation

- [Product Requirements Document](PRD.md)
- [Santek EZ-Sign NFC & Android PrintService Technical Specification](docs/SANTEK_EZSIGN_AND_PRINT_DRIVER_SPEC.md)
- [Contributing Guide](CONTRIBUTING.md)
- [Security & Verification Policy](SECURITY.md)
- [Agent & contributor rules](AGENTS.md) and [open work](TODO.md)

---

## License

Released under the [MIT License](LICENSE).
