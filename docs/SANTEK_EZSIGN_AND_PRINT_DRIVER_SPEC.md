# Santek EZ-Sign NFC & Android PrintService Technical Specification

**Project:** EZ-Sign Print Driver & Studio (`com.creuzerm.ezsignprintdriver`)  
**Scope:** Engineering reference for Santek EZ-Sign NFC e-paper protocols, multi-size framebuffer geometry, colorimetry/dithering, Android `PrintService` foreground NFC handoff, and build toolchain constraints.  
**Public Protocol References:** Built from publicly documented community specifications (including documentation published by `niw`, `@alt-core/nfc-eink`, and `JUN-KOBAYASHI/ezsign-nfc-tools`) alongside standard Android `PrintService` and `IsoDep` documentation.

---

## 1. Supported Hardware Matrix & Framebuffer Geometry

Santek EZ-Sign NFC displays are battery-free electrophoretic (e-paper) signs powered inductively by the 13.56 MHz NFC field during programming. They support two pigment architectures:
- **4-Color (`2 bpp`):** `0` = Black, `1` = White, `2` = Yellow/Amber, `3` = Red (`~25–30 s` refresh cycle; `45 s` polling budget).
- **2-Color (`1 bpp`):** `0` = Black, `1` = White (`~3 s` refresh cycle; `12 s` polling budget).

| Size | Color Mode | Logical Resolution | Native TX Buffer | Bytes / Row | Total Packed Bytes | 2,000-B Blocks | Default Orientation / Quirk | Verification Status |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **2.13"** | 4-Color (`2 bpp`) | `250 × 122` | TLV-derived (`A0` tag) | `ceil(txW / 4)` (likely `32 B` for `128`-aligned portrait) | `A0` derived (~`8,000 B` if `128×250`) | `4` (est.) | 90° CW portrait (`txW` stride from `GET INFO`) | *TLV-derived / needs physical verification* |
| **2.13"** | 2-Color (`1 bpp`) | `250 × 122` | TLV-derived (`A0` tag) | `ceil(txW / 8)` (likely `16 B` for `128`-aligned portrait) | `A0` derived (~`4,000 B` if `128×250`) | `2` (est.) | 90° CW portrait (`txW` stride from `GET INFO`) | *TLV-derived / needs physical verification* |
| **2.9"** | 4-Color (`2 bpp`) | `296 × 128` | `128 × 296` | `32 B` | `9,472 B` | `5` (`4 × 2000 + 1472`) | 90° CW (`txX = 127 - y, txY = x`); optional `flipH` | *Community-spec verified* |
| **2.9"** | 2-Color (`1 bpp`) | `296 × 128` | `128 × 296` | `16 B` | `4,736 B` | `3` (`2 × 2000 + 736`) | 90° CW (`txX = 127 - y, txY = x`); optional `flipH` | *Community-spec verified* |
| **4.2"** | 4-Color (`2 bpp`) | `400 × 300` | `400 × 300` | `100 B` | `30,000 B` | `15` (`15 × 2000`) | Native landscape; **requires `flipH = true`** on observed units | **Physically verified on 4.2" 4-color hardware** |
| **4.2"** | 2-Color (`1 bpp`) | `400 × 300` | `400 × 300` | `50 B` | `15,000 B` | `8` (`7 × 2000 + 1000`) | Native landscape; `flipH = true` default | *Community-spec verified* |
| **7.5"** | 4-Color (`2 bpp`) | `800 × 480` | `800 × 480` | `200 B` | `96,000 B` | `48` (`48 × 2000`) | Native landscape (`blockIndex` 0–47 fits `uint8`) | *Spec-derived / needs physical verification* |
| **7.5"** | 2-Color (`1 bpp`) | `800 × 480` | `800 × 480` | `100 B` | `48,000 B` | `24` (`24 × 2000`) | Native landscape (`blockIndex` 0–23 fits `uint8`) | *Spec-derived / needs physical verification* |

> [!NOTE]
> For **2.13" (`250 × 122`)**, `122` is not divisible by `4` (`2 bpp`) or `8` (`1 bpp`). Do not hardcode an unaligned byte stride; always inspect the `A0` TLV (`width`, `heightInBits`) returned by `GET INFO` on tap and allocate `txWidth` / `txHeight` from the controller's reported buffer geometry.

---

## 2. NFC RF Transport & ISO 7816-4 APDU Wire Protocol

### 2.1 RF & Android `IsoDep` Layer
- **Physical / Link Layer:** ISO/IEC 14443 Type-A (`13.56 MHz`).
- **Transport Layer:** ISO/IEC 14443-4 (`android.nfc.tech.IsoDep`).
- **Application Layer:** ISO/IEC 7816-4 APDUs.
- **Android Advantage:** Unlike raw PN5180 SPI firmware or Sony RC-S300 WebUSB drivers, Android's `IsoDep.transceive(byteArray)` delegates RATS activation, PCB block-number toggling (`0↔1`), ISO 14443-4 I-block chaining (`> 256` bytes across `FSC = 256`), and `S(WTX)` wait-time extension echo handling to the phone's NFC controller HAL.
- **Reader Mode Configuration (Always-On Foreground Read + Explicit Write):**
  - Keep `NfcAdapter.enableReaderMode()` active across the foreground `Activity`'s resumed lifecycle (`onResume()` → `onPause()`):
    ```kotlin
    val flags = NfcAdapter.FLAG_READER_NFC_A or
        NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or
        NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
    ```
  - When no write modal is open, `onTagDiscovered()` performs a read-only **Passive Tap-to-Read** (`SELECT AID` → `AUTH` → `GET INFO` only, with a 2 s cooldown) to auto-select the display size/color profile and show a non-blocking banner reminding the user to press **Write** to push pixels.
  - Set `isoDep.timeout = 5000` (5 seconds) after `IsoDep.get(tag)` and before `isoDep.connect()`.
  - `FLAG_READER_SKIP_NDEF_CHECK` prevents Android from probing NDEF structures and wasting RF startup time.

### 2.2 APDU Command Reference
All commands expect trailing status bytes `SW1 SW2 = 0x90 0x00`. Any other `SW1 SW2` indicates an error.

| Step | Command | Hex APDU | Parameters & Notes |
| :--- | :--- | :--- | :--- |
| **1** | **SELECT AID** | `00 A4 04 00 07 D2 76 00 00 85 01 01` | Selects NFC Forum Type 4 Tag AID `D2 76 00 00 85 01 01`. Must succeed (`90 00`) first. |
| **2** | **AUTH** | `00 20 00 01 04 20 09 12 10` | Unlocks proprietary EZ-Sign display commands. Must be sent before `D1`/`D3`/`D4`. |
| **3** | **GET INFO** | `00 D1 00 00 00` | Returns repeating TLV metadata records + `90 00`. Used for auto-detecting size, color depth, and UID. |
| **4** | **IMAGE FRAGMENT** | `F0 D3 00 <P2> <Lc> <blockIdx> <fragIdx> <data...>` | `P2 = 0x00` for intermediate fragments, `P2 = 0x01` for the final fragment of a block. `Lc = data.size + 2`. Max `data.size = 250` bytes. Wait `10 ms` between fragments. |
| **5** | **REFRESH (Non-Blocking)** | `F0 D4 85 80 00` | **Required mode.** Returns `90 00` immediately and starts the asynchronous e-paper waveform drive. *(Avoid blocking `F0 D4 85 00 00`, which stalls 30–60 s and triggers RF timeouts.)* |
| **6** | **POLL STATUS** | `F0 DE 00 00 01` | Returns `[statusByte, 0x90, 0x00]`. `0x01` = waveform updating, `0x00` = refresh complete. |

### 2.3 Protocol Error Codes & Quirk Notes
- **`SW = 69 92`:** Undocumented controller error indicating either (a) ISO 14443-4 frame/chaining corruption where an APDU exceeded `FSC = 256` without chaining, or (b) internal LZO decompression / buffer integrity mismatch on certain `SEAB...` firmware revisions when multiple fragments are rejected. Keep `maxFragmentPayload <= 250` bytes (`total APDU <= 257` bytes) and verify LZO framing strictly.

---

## 3. `GET INFO` (`00 D1 00 00 00`) TLV Parser Specification

Strip the trailing 2-byte status (`90 00`) and parse sequential `[tag: 1B][length: 1B][value: length B]` records:

| Tag | Length | Layout & Decoding |
| :--- | :--- | :--- |
| **`0xA0`** | `7 B` | `unknown(1) \| numColors(1) \| unknown(1) \| heightInBits(2 BE) \| width(2 BE)`<br>• `numColors`: `0x01` or `0x47` → **2-Color (`1 bpp`)**; `0x07` → **4-Color (`2 bpp`)**.<br>• `trueHeight = heightInBits / bpp`. |
| **`0xA1`** | `7 B` | `imageOrientation(1) \| unknown(6)`<br>• `0x00` = 90° rotated panel; `0x01` = native upright/landscape panel. |
| **`0xC0`** | `10 B` | ASCII device model / firmware identifier string (trimmed). |
| **`0xC1`** | `4 B` | Hardware UID (Big-Endian `uint32` / 8 hex chars). **Primary key for per-badge calibration overrides.** |
| **`0xB1`–`0xB3`** | `1 B` each | Unspecified status/hardware bytes; preserve in diagnostic hex dump. |
| **`0xD1`** | `7 B` | Unspecified hardware parameters; preserve in diagnostic hex dump. |

### Panel Matching Quirk (`2.9"` Devices)
Different `2.9"` hardware revisions report `A0` dimensions in either portrait (`width = 128, height = 296`) or landscape (`width = 296, height = 128`). Both denote the identical `37,888`-pixel (`9,472 B` @ 2bpp / `4,736 B` @ 1bpp) `2.9"` panel and must match cleanly to the `2.9"` profile.

---

## 4. Pixel Packing, Orientation Mapping & Block Segmentation

### 4.1 Bit Packing Rules
Row bytes always run **left-to-right** across the native transmission buffer (`txWidth × txHeight`), while pixels inside each byte are packed **right-to-left** (`p0` is the rightmost pixel in the least-significant bits):

- **4-Color (`2 bpp`, 4 pixels per byte):**
  ```kotlin
  // For x = 0, 4, 8, ... < txWidth
  val p3 = indices[rowOffset + x]     and 0x03 // leftmost pixel (bits 6..7)
  val p2 = indices[rowOffset + x + 1] and 0x03 // bits 4..5
  val p1 = indices[rowOffset + x + 2] and 0x03 // bits 2..3
  val p0 = indices[rowOffset + x + 3] and 0x03 // rightmost pixel (bits 0..1)
  outByte = (p0 or (p1 shl 2) or (p2 shl 4) or (p3 shl 6)).toByte()
  ```
- **2-Color (`1 bpp`, 8 pixels per byte; `0 = Black, 1 = White`):**
  ```kotlin
  // For x = 0, 8, 16, ... < txWidth
  var b = 0
  for (bit in 0..7) {
      val pixel = indices[rowOffset + x + (7 - bit)] and 0x01
      b = b or (pixel shl bit)
  }
  outByte = b.toByte()
  ```

### 4.2 Logical-to-Native Coordinate Transform
- **4.2" & 7.5" (Native Landscape):** When the user edits in Portrait (`300 × 400` or `480 × 800`), rotate 90° CW into landscape (`400 × 300` or `800 × 480`). Apply `flipH` according to hardware calibration (**`flipH = true`** is the verified default for 4.2" units).
- **2.9" (Native Portrait `128 × 296`):** When editing in Logical Landscape (`296 × 128`), map `(x, y)` to transmission coordinates via 90° CW rotation: `txX = 127 - y`, `txY = x`, with configurable `rotateCw` and `extraFlipH` per-UID overrides.

### 4.3 Fixed 2,000-Byte Block Stride
The display controller implicitly writes block `N` at byte offset `N × 2000` in display RAM:
- **Every block except the final block MUST be exactly `2,000` bytes** before compression.
- **Never skip a block index** (`0..blockCount - 1`), and note `blockIndex` is `uint8` (`0..255`, supporting up to `512,000` packed bytes — `7.5"` 4-color uses only `48` blocks).

---

## 5. LZO1X Compression Framing

### 5.1 Verified Default: LZO1X Literal-Only Stream
Verified against public community protocol specs and physical 4.2" hardware testing. Produces an uncompressed stream wrapped in valid miniLZO 2.10 literal-run opcodes:

```kotlin
fun lzo1xLiteralCompress(raw: ByteArray): ByteArray {
    val n = raw.size
    val out = ByteArrayOutputStream(n + 16)
    if (n <= 238) {
        out.write(n + 17)
    } else {
        out.write(0x00)
        var rem = n - 18
        while (rem > 255) {
            out.write(0x00)
            rem -= 255
        }
        out.write(rem and 0xFF)
    }
    out.write(raw)
    out.write(0x11)
    out.write(0x00)
    out.write(0x00)
    return out.toByteArray()
}
```
- **Critical Correction:** Extended literal-run length bytes in LZO1X use `0x00` continuation bytes (each representing `+255`), **not** `0xFF` as misprinted in some third-party notes.
- **Worked Example (`n = 2000`):** `rem = 2000 - 18 = 1982 = 7 × 255 + 197 (0xC5)` → header is `0x00` + seven `0x00` bytes + `0xC5` (`9` bytes) + `2,000` payload bytes + `11 00 00` (`3` bytes) = `2,012` bytes (`9` APDU fragments of `≤ 250` bytes).

### 5.2 Optional Optimization: Real LZO1X-1 Compression
A pure-Kotlin LZO1X-1 block compressor (compatible with `miniLZO 2.10`) can shrink white/solid-fill blocks from `2,012` bytes down to `~36–500` bytes (`1–2` fragments), cutting upload time on `4.2"` and especially `7.5"` (`48` blocks). Implementation rules:
- Guard with unit tests verifying round-trip decompression against the literal decompressor / Python `lzo` reference.
- If a compressed block is larger than the literal stream, emit the literal stream instead.
- Expose a per-badge / settings toggle (*Fast LZO1X-1* vs *Safe Literal-Only*) with Literal-Only enabled by default until verified on each physical model.

---

## 6. Refresh Polling, RF Power & Error Recovery

1. **Streaming Phase (`10% → 50%`):** Send all compressed blocks sequentially via `F0 D3`, fragmenting at `250` bytes with `10 ms` delay between fragments.
2. **Refresh Trigger (`52%`):** Send `F0 D4 85 80 00` (non-blocking) and verify `90 00`.
3. **RF Power Hold & Polling (`52% → 98%`):**
   - Poll `F0 DE 00 00 01` every `500 ms` up to `45 s` (4-color) or `15 s` (2-color).
   - Keep the phone screen awake (`FLAG_KEEP_SCREEN_ON`) and hold a partial `WakeLock` during the transaction so the NFC field does not collapse mid-waveform.
   - **Transient Poll Glitch Recovery:** If `isoDep.transceive(POLL_STATUS)` throws a transient `IOException`/`TagLostException`, catch and retry polling (`isoDep.close()` + `isoDep.connect()` if needed), **NEVER re-sending `AUTH` (`00 20 ...`)**, as re-authenticating can abort an active e-ink waveform refresh.
   - Exit early with success as soon as `pollRes[0] == 0x00` + `90 00`, then trigger `VibrationEffect.EFFECT_HEAVY_CLICK`.

---

## 7. Colorimetry, Quantization & Dithering Pipeline

### 7.1 Spectrally Measured 4-Color Microcapsule Palette
| Index | Pigment | Preview RGB | Hex | Measured CIELAB $(L^*, a^*, b^*)$ |
| :--- | :--- | :--- | :--- | :--- |
| `0` | **Black** | `(0, 0, 0)` | `#000000` | `(14.0, 0.0, 0.0)` |
| `1` | **White** | `(255, 255, 255)` | `#FFFFFF` | `(92.0, -1.0, 4.0)` |
| `2` | **Yellow / Amber** | `(228, 159, 10)` | `#E49F0A` | `(71.0, 18.0, 75.0)` |
| `3` | **Red** | `(220, 38, 38)` | `#DC2626` | `(48.0, 64.0, 42.0)` |

### 7.2 Color Matching & Pre-Dither Adjustments
1. **Pre-Dither Adjustments (in RGB/Luma space):**
   - **Smart Paper Cleanup:** Optional *Auto-Invert Dark Mode* (detects median luminance `< 60` and inverts) + *Whiten Paper* (snaps near-white grays above threshold to `#FFFFFF` so PDFs/screenshots produce pure white backgrounds that compress cleanly).
   - **Brightness (`-100..+100`), Contrast (`0.4×..2.5×`), Saturation (`0.0×..2.0×`), Red Boost, Yellow/Amber Boost, Invert.**
2. **Perceptual CIELAB Matching (`nearestPaletteIndex`):**
   - Convert adjusted sRGB `[0..255]` → linear RGB → XYZ (D65) → CIELAB $(L^*, a^*, b^*)$.
   - Minimize weighted perceptual distance over the **active palette subset** (`4-Color [0,1,2,3]`, `B/W/R [0,1,3]`, `B/W/Y [0,1,2]`, or `B/W [0,1]`):
     $$\text{dist} = 1.5 \cdot (L^* - p_L)^2 + (a^* - p_a)^2 + (b^* - p_b)^2$$
   - Retain optional high-saturation Red/Yellow fast-path guard when matching full 4-color palettes.
3. **Duotone / Color Remap Mode:**
   - Quantizes luminance to 1-bit (`dark` vs `light`) and maps `dark → chosenForegroundIndex` and `light → chosenBackgroundIndex` (e.g., Red on Black, Black on Amber).

### 7.3 Dithering Kernels & Post-Dither Overlay Rule
- **Supported Kernels:**
  1. `None / Threshold` (nearest palette match; crispest for vector art, diagrams, and text).
  2. `Floyd-Steinberg` (error diffusion: `7/16` right, `3/16` bottom-left, `5/16` bottom, `1/16` bottom-right).
  3. `Atkinson` (diffuses `1/8` to 6 neighbors = `6/8` total error; preserves crisp highlights and midtones on e-ink).
  4. `Bayer 4×4` ordered halftone (`offset = (BAYER_4X4[y % 4][x % 4] - 0.5f) * 48f`; zero error bleeding, high LZO compressibility).
- **Post-Dither Overlay Rule:** Text banners, borders, and ZXing QR modules MUST be composited directly into the quantized `paletteIndices` buffer **after** photo dithering. This prevents anti-aliasing halos, keeps text razor-sharp, guarantees QR scannability, and maximizes solid-run compression.

---

## 8. Android `PrintService` & Foreground NFC Handoff Architecture

### 8.1 Architectural Constraint & Handoff Pattern
Unlike Bluetooth or USB printers, Android's `NfcAdapter.enableReaderMode()` **requires a resumed foreground `Activity`**—a background `PrintService` cannot poll `IsoDep` directly. Therefore, `EzSignPrintService` acts as a system print spooler bridge into the interactive Foreground Studio:

```mermaid
sequenceDiagram
    participant App as Source App - Chrome / Docs / Gallery
    participant Spooler as Android Print Spooler
    participant Service as EzSignPrintService
    participant Bridge as PrintJobBridge
    participant Studio as MainActivity Compose Studio
    participant NFC as EzSignNfcWriter IsoDep
    participant Display as Santek EZ-Sign Display

    App->>Spooler: User taps Print -> Santek EZ-Sign
    Spooler->>Service: onPrintJobQueued with PrintJob
    Service->>Bridge: Cache PDF stream and register active PrintJob
    Service->>Service: printJob.start and block awaiting Studio NFC tap
    Service->>Studio: Launch Intent or high-priority notification
    Studio->>Bridge: Load cached PDF pages via PdfRenderer
    Studio->>Studio: User crops, scales, tunes color/dither and previews
    Studio->>NFC: User taps and holds phone on display
    NFC->>Display: SELECT AID -> AUTH -> GET INFO -> F0 D3 blocks -> F0 D4 Refresh
    loop Every 500 ms until 0x00
        NFC->>Display: F0 DE Poll Status
        NFC-->>Service: PrintJob.setProgress
    end
    NFC-->>Studio: onSuccess with elapsed seconds and haptic
    Studio->>Bridge: Complete PrintJob and clean temp PDF
    Bridge->>Service: printJob.complete
```

### 8.2 System `PrintService` Capabilities
Expose virtual printers for each size/color family (or a unified `"Santek EZ-Sign E-Ink Display"` printer with `MediaSize` entries in mils = `1/1000 inch`):
- `EZSIGN_4_2`: `"4.2\" Display (400×300)"` — `3346 × 2508` mils (`85 × 63.7 mm` active ratio `4:3`)
- `EZSIGN_2_9`: `"2.9\" Display (296×128)"` — `2634 × 1142` mils (`66.9 × 29.0 mm`)
- `EZSIGN_2_13`: `"2.13\" Badge (250×122)"` — `1911 × 933` mils (`48.55 × 23.7 mm`)
- `EZSIGN_7_5`: `"7.5\" Sign (800×480)"` — `6425 × 3846` mils (`163.2 × 97.7 mm`)
- Color modes: `PrintAttributes.COLOR_MODE_COLOR or PrintAttributes.COLOR_MODE_MONOCHROME`
- Nominal resolution: `PrintAttributes.Resolution("100dpi", "E-Ink Native", 100, 100)`
- Min margins: `PrintAttributes.Margins(0, 0, 0, 0)`

### 8.3 Manifest, Intents & Share Deduplication
- **Permissions:** `NFC`, `VIBRATE`, `WAKE_LOCK`, `POST_NOTIFICATIONS` (Android 13+ runtime request for PrintService handoff notifications), `BIND_PRINT_SERVICE` on `<service>`.
- **Hardware Feature:** `<uses-feature android:name="android.hardware.nfc" android:required="true" />`.
- **Intent Filters on `MainActivity` (`launchMode="singleTop"`):**
  - `android.intent.action.MAIN` / `LAUNCHER`
  - `android.intent.action.SEND` for `image/*`, `text/plain`, `application/pdf`
  - `android.intent.action.VIEW` for `application/pdf`, `image/*`
  - `android.nfc.action.TECH_DISCOVERED` with `res/xml/nfc_tech_filter.xml` (`IsoDep`, `NfcA`)
- **Share Intent Deduplication:** Immediately copy `EXTRA_STREAM` / `EXTRA_TEXT` / `clipData` into app state or `cacheDir` and clear `intent.action = null` so configuration changes—including foldable screen fold/unfold transitions—never re-import the same shared item.
- **Android 10+ Background Activity Launch (BAL) Safeguard:** `PrintService.onPrintJobQueued()` may run while the system print spooler is transitioning away from foreground; always attempt `startActivity(FLAG_ACTIVITY_NEW_TASK)` **and** post a high-priority notification with a `PendingIntent` so the user can always tap into the Studio Editor reliably on Android 10–14+.

---

## 9. Android Build & Toolchain Configuration

Pinned Android Gradle / Compose toolchain compatible with JDK 17/18 and Android SDK 34:

| Component | Pinned Version / Setting |
| :--- | :--- |
| **Gradle Wrapper** | `8.7` (`-Xmx4096m` optional) |
| **Android Gradle Plugin (AGP)** | `8.5.2` |
| **Kotlin & Compose Compiler Plugin** | `2.0.21` |
| **SDK / Build Tools** | `compileSdk = 34`, `buildToolsVersion = "34.0.0"`, `minSdk = 26`, `targetSdk = 34` |
| **Java Target** | `JavaVersion.VERSION_17` |
| **Jetpack Compose BOM** | `2024.09.03` (`material3`, `material-icons-extended`, `ui-tooling`) |
| **AndroidX Core / Activity / Lifecycle** | `core-ktx:1.13.1`, `activity-compose:1.9.2`, `lifecycle-runtime-ktx:2.8.6`, `lifecycle-viewmodel-compose:2.8.6` |
| **Window / Foldable Support** | `androidx.window:window:1.3.0` (optional `FoldingFeature` / responsive `WindowSizeClass`) |
| **QR Generation** | `com.google.zxing:core:3.5.3` |
| **Unit Testing** | `junit:4.13.2`, `org.json:20240303`, `testOptions { unitTests.isReturnDefaultValues = true }` |
