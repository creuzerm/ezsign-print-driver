# Contributing to EZ-Sign Print Driver & Studio

Contributions, bug fixes, and hardware verification reports are very welcome! This app was built for personal use and shared publicly so others can benefit and help improve it.

## Project Structure

```text
app/src/main/java/com/creuzerm/ezsignprintdriver/
├── protocol/      # Display profiles, APDU framing, GET INFO TLV parser, LZO1X, CIELAB quantizer & dithering
├── render/        # CanvasComposer (Image, PDF, Text Card, QR Code, Calibration Pattern, Post-Dither Overlays), PdfPageExtractor
├── nfc/           # EzSignNfcWriter (IsoDep foreground reader/writer, polling, WakeLock)
├── printservice/  # EzSignPrintService (Android PrintService) & PrintJobBridge (foreground Studio handoff)
├── data/          # CalibrationStore (per-UID overrides) & SignHistoryStore (1-tap re-flash)
└── ui/            # Jetpack Compose Studio UI & StudioViewModel
```

## Prerequisites & Local Build

- **JDK 17 or newer**
- **Android SDK 37.2** (`compileSdk` 37.2, `build-tools;36.0.0`)
- Gradle Wrapper (`9.8.1`) included in the repository

1. Set `ANDROID_HOME` (or create a local `local.properties` containing `sdk.dir=...`; `local.properties` is git-ignored).
2. Run unit tests, Android Lint, and UI test compilation:
   ```bash
   ./gradlew testDebugUnitTest lintDebug compileDebugAndroidTestKotlin
   ```
   To run the Jetpack Compose UI tests (`app/src/androidTest/.../StudioUiTest.kt`) on an attached device or emulator:
   ```bash
   ./gradlew connectedDebugAndroidTest
   ```
3. Build the debug APK:
   ```bash
   ./gradlew assembleDebug
   ```

## How You Can Help

- **Verify Other Display Sizes:** The `4.2"` 4-color model has been physically verified on hardware. If you own a `2.13"`, `2.9"`, `7.5"`, or 2-color Santek EZ-Sign display, please open a **Hardware Display Verification Report** issue with your **Inspect Tag** (`GET INFO`) output and test-pattern behavior.
- **Keep PRs Focused & Tested:** Add or update unit tests in `app/src/test/java/com/creuzerm/ezsignprintdriver/EzSignProtocolTest.kt` and Compose UI tests in `app/src/androidTest/java/com/creuzerm/ezsignprintdriver/StudioUiTest.kt`. GitHub Actions automatically runs unit tests, lint, and Android 14 emulator UI tests on every PR.
- **No Secrets or Personal Data:** Never commit keystores, APKs, `local.properties`, device UIDs, or personal assets.
