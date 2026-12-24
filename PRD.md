# Product Requirements Document (PRD) — EZ-Sign Print Driver & Studio

**Package:** `com.creuzerm.ezsignprintdriver`  
**Target Platform:** Android 8.0+ (`minSdk = 26`, `targetSdk = 34`) — generic across all NFC Android smartphones and responsive for foldables/tablets (including dual-pane unfolded mode)  
**Target Hardware:** Santek EZ-Sign NFC Electronic Paper Displays (`2.13"`, `2.9"`, `4.2"`, and `7.5"` in both **4-Color B/W/Y/R** and **2-Color B/W** variants)  
**Technical Reference:** [Santek EZ-Sign NFC & Android PrintService Specification](docs/SANTEK_EZSIGN_AND_PRINT_DRIVER_SPEC.md)

---

## 1. Overview & Operating Concept

### 1.1 Problem Statement
Santek EZ-Sign displays are battery-free, persistent e-paper signs updated wirelessly via NFC. While ideal for badges, desk placards, shelf tags, door signs, QR placards, and tabletop gaming props, the stock workflow has major gaps:
1. **No System Print Integration:** Users cannot select **Print → Santek EZ-Sign** from Chrome, Gmail, Google Docs, or PDF viewers.
2. **Clunky Share & Formatting Workflow:** Sharing a screenshot, photo, web snippet, or URL from Android requires manually saving files, switching apps, fighting rigid aspect ratios, and dealing with dark-mode backgrounds or poor dithering.
3. **No Hardware Quirk Calibration:** Individual EZ-Sign displays exhibit orientation/mirroring quirks (such as `flipH = true` on `4.2"` units or 90° rotated reporting on `2.9"` units) that stock tools do not calibrate per physical tag.

### 1.2 Vision: "Print to E-Ink Display"
**EZ-Sign Print Driver & Studio** turns any Santek EZ-Sign NFC display into a first-class Android print destination and Share target. Any **image**, **text**, **URL**, **PDF**, or **printable document** can be sent directly to the app, interactively cropped, scaled, color-tuned, dithered with a 1:1 live e-paper preview, and beamed straight to the physical screen over NFC—100% offline with zero cloud accounts or vendor apps.

---

## 2. Target Hardware & Auto-Detection

The driver supports the full Santek EZ-Sign NFC lineup across all **4 sizes** and both **color depths**:

| Display Size | Logical Resolution | Supported Color Modes | Approx. Refresh Time |
| :--- | :--- | :--- | :--- |
| **2.13"** | `250 × 122` | 4-Color (`B/W/Y/R`) & 2-Color (`B/W`) | `~25–30 s` (4-color) / `~3 s` (2-color) |
| **2.9"** | `296 × 128` | 4-Color (`B/W/Y/R`) & 2-Color (`B/W`) | `~25–30 s` (4-color) / `~3 s` (2-color) |
| **4.2"** | `400 × 300` | 4-Color (`B/W/Y/R`) & 2-Color (`B/W`) | `~25–30 s` (4-color) / `~3 s` (2-color) |
| **7.5"** | `800 × 480` | 4-Color (`B/W/Y/R`) & 2-Color (`B/W`) | `~25–35 s` (4-color) / `~3–5 s` (2-color) |

### Target Selection & Hardware Mismatch Handling
- **Passive Tap-to-Read Auto-Detection:** Whenever the Studio is open in the foreground and not actively writing, foreground NFC reader mode stays armed in read-only mode. Touching a Santek EZ-Sign display reads `GET INFO` without altering the screen, automatically selects the detected display size and color mode (`2.13"`, `2.9"`, `4.2"`, or `7.5"`, 4-Color or 2-Color), and displays a non-blocking **Reading / Detected** banner prompting the user to press **Write via NFC** when ready.
- **Pre-Tap Target Picker:** Users can also manually choose a canvas profile (`2.13"`, `2.9"`, `4.2"`, or `7.5"`, plus `4-Color` or `2-Color`) in the Studio so the crop frame and live preview match their intended display before tapping.
- **On-Tap `GET INFO` Verification & Mismatch Recovery:** During an active write, the driver re-verifies the hardware `A0` (resolution/color depth), `A1` (orientation), `C0` (model string), and `C1` (UID) TLVs. If the tapped physical display differs in size or color depth from the edited canvas, the app pauses before overwriting and prompts the user: **Auto-Refit & Re-Dither for Detected Display** or **Cancel**.

---

## 3. Core Entry Points & User Flows

### Flow A — System Print (`PrintService` → Foreground Studio)
Android requires a resumed foreground `Activity` for `NfcAdapter.enableReaderMode()`. Therefore, choosing **Print → Santek EZ-Sign** in any app (Chrome, Gmail, Docs, Photos, PDF viewers) routes cleanly into the interactive Studio:
1. `EzSignPrintService` receives the spooled PDF via `onPrintJobQueued()`, caches it locally, marks the job active/waiting on user action, and launches `MainActivity` (backed by a high-priority notification `PendingIntent` to guarantee reliable opening on Android 10–14+ BAL rules).
2. The Studio opens on the **PDF Page Picker & Crop/Color/Dither Editor** with the active print job banner visible.
3. Once the user taps **Write via NFC** and holds the phone against the display, `EzSignNfcWriter` updates `PrintJob.setProgress()` live and calls `PrintJob.complete()` on success (or `cancel()`/`fail()` if aborted).

### Flow B — Android Share Sheet (`ACTION_SEND` & `ACTION_VIEW`)
The app registers as a standard Android Share target and file viewer:
- **`image/*` (Photos, Screenshots, Memes):** Opens directly in the Image Crop/Color/Dither Studio.
- **`text/plain` (Notes, Quotes, Links):** Opens in the **Text Card Studio** with a **1-tap switch between Typographic Card and QR Code Card**. If the shared text contains an `http(s)://` URL, `WIFI:`, or `BEGIN:VCARD` payload, QR Code mode is automatically suggested (with the URL/title shown as an optional caption).
- **`application/pdf` (Documents, Tickets, Labels):** Opens the multi-page PDF Page Picker and renders the chosen page into the Studio canvas.

### Flow C — Standalone Studio & 1-Tap Re-Flash
Launching **EZ-Sign Print Driver** directly provides quick-start cards (*Pick Image*, *Open PDF*, *Create Text Sign*, *Create QR Sign*), **Recent & Pinned Signs**, and **Badge Calibration / Diagnostics**.

---

## 4. Functional Requirements

### 4.1 Sizing, Scaling, Cropping & Geometry
- **Interactive Viewport Gestures:** Smooth pinch-to-zoom and drag-to-pan directly inside the target display frame (`250×122`, `296×128`, `400×300`, or `800×480`).
- **Scaling Presets:** One-tap **Fit** (letterbox with selectable White/Black/Yellow/Red margin fill), **Fill / Center-Crop**, **Stretch**, and **Manual Crop Box** with corner handles.
- **Orientation & Mirroring:** 0° / 90° / 180° / 270° canvas rotation, Flip Horizontal, and Flip Vertical, separate from hardware-level `flipH` calibration.
- **PDF Page Selector:** Thumbnail strip or page stepper (`Page 1 of N`) when printing or sharing multi-page PDFs.

### 4.2 Color Pipeline, Dithering & Live WYSIWYG Preview
- **1:1 Pigment Simulation:** Renders exact physical microcapsule colors (`#000000` Black, `#FFFFFF` White, `#E49F0A` Amber/Yellow, `#DC2626` Red) at native panel pixel resolution.
- **Press-and-Hold Compare:** Holding the preview temporarily shows the unquantized source image for rapid quality checks.
- **Dithering Engines:**
  - `None / Threshold` (crisp flat fills for text, UI, logos, and line art)
  - `Floyd-Steinberg` (detailed photo error diffusion)
  - `Atkinson` (high-contrast photo/illustration dithering preserving clean whites)
  - `Bayer 4×4` (ordered halftone pattern with high LZO compression)
- **Tone & Color Tuning:**
  - **Brightness** (`-100..+100`)
  - **Contrast** (`0.4×..2.5×`)
  - **Saturation** (`0.0×..2.0×`)
  - **Red Boost** and **Yellow / Amber Boost** (pushes muted warm tones toward crisp hardware red/amber before CIELAB quantization)
  - **Invert Colors**
- **Palette Lock Modes:**
  - **4-Color Full (`B/W/Y/R`)**
  - **3-Color Accent (`B/W/R` or `B/W/Y`)** — prevents unwanted yellow speckles in red graphics or red speckles in amber graphics
  - **2-Color Monochrome (`B/W`)** — selectable on any device, mandatory on 2-color hardware
  - **Duotone / Color Remap:** Recolors dark-vs-light monochrome art or text into any two chosen pigments (e.g., Red on Black, Black on Amber, White on Red).
- **Smart Paper Cleanup:**
  - **Auto-Invert Dark Mode:** Detects dark-background screenshots/pages and inverts them for clean white-paper readability and faster LZO transfer.
  - **Whiten Background:** Clamps near-white gray backgrounds (e.g., scanned paper or gray web pages) to pure `White (1)` to eliminate dithering noise.

### 4.3 Text Cards, Quick Presets, QR Codes & Composite Overlays
- **Typographic Text Card Studio & Quick Presets:**
  - Multi-line text editor with selectable layout styles (**Standard**, **Name Badge** *"HELLO / MY NAME IS"*, **Desk Nameplate**, **Status Sign**, and **Price Tag**), automatic font sizing (or manual size slider), alignment (`Left`, `Center`, `Right`), serif/sans/mono font options, bi-level crisp rendering (no anti-aliasing halos), selectable background/foreground/accent pigment colors, and optional border.
  - One-tap **Quick Presets** for common high-visibility workflows: **Name Badge**, **Desk Nameplate**, **Price Tag**, **Sale Tag**, **In a Meeting**, **Available**, **Scan / Info QR**, and **Wi-Fi QR** (designed with broad, flexible placeholders for trade shows, markets, fairs, offices, and events).
- **QR Code Card Mode:**
  - Built-in ZXing generator supporting **URL**, **Wi-Fi (`WIFI:T:WPA;S:...;P:...;;`)**, **vCard / Contact**, and **Plain Text**.
  - Renders exact integer-pixel QR modules with enforced quiet zone, optional title/subtitle caption, and selectable accent colors (e.g., Black QR + Red/Amber header).
- **Composite Overlays (Post-Dither):**
  - Users can add a **Top/Bottom Title Banner**, **Frame Border**, or **Corner/Side QR Code** onto any shared image or PDF page.
  - Overlays are rendered directly into quantized palette indices *after* photo dithering so text and QR codes remain razor-sharp and scannable.

### 4.4 NFC Transfer, Per-Badge Calibration & Diagnostics
- **Guided NFC Tap-and-Hold Sheet:**
  - Clear visual antenna alignment prompt (`Hold phone back steady against EZ-Sign`), live stage indicator (`Connecting → Reading Tag Info → Streaming Blocks (X/N) → E-Ink Refreshing ~28s`), progress bar, elapsed/estimated timer, and **Cancel** button.
  - Holds `FLAG_KEEP_SCREEN_ON` and partial `WakeLock` throughout the transfer, retries transient polling glitches without re-sending `AUTH`, and triggers haptic feedback on completion.
- **Compression Modes:**
  - Uses the proven **LZO1X literal-only** stream by default for maximum firmware compatibility.
  - Includes an optional **Fast LZO1X-1 Compression** toggle (with per-badge override) to shorten block transfer times, especially on `4.2"` and `7.5"` displays.
- **Per-Badge UID Calibration Store:**
  - Keys each physical display by its 4-byte `C1` hardware UID (`GET INFO`).
  - Stores a user-friendly **Badge Label** (e.g., `"Office Door 4.2"`, `"Conference Badge"`), `flipH` override (default `true` on `4.2"`), rotation offset, and compression mode.
- **1-Tap Calibration Test Pattern & Tag Inspector:**
  - Generates a hardware diagnostic card featuring 4 solid color swatches, directional arrow (`UP / LEFT / RIGHT`), and resolution/UID readout to verify orientation and mirroring on any newly acquired display.
  - Displays decoded `GET INFO` TLV fields (`A0`, `A1`, `C0`, `C1`) plus raw hex for troubleshooting.

### 4.5 History, Saved Signs & Responsive Phone / Foldable UX
- **Sign History & Pinned Templates (`SignHistoryStore`):**
  - Persists recent transfers and user-pinned signs locally (thumbnail PNG + serialized edit recipe: source reference, crop/pan/zoom, rotation, color adjustments, dither mode, overlays, and target profile).
  - Supports **1-Tap Re-Flash** straight to NFC or **Re-Open in Studio** to tweak text/crop.
- **Adaptive Responsive Layout (Phones, Foldables & Tablets):**
  - **Compact Phones & Folded Cover Screens (`width < 600dp`):** Single-pane layout with a sticky top e-ink preview and scrollable tabbed bottom controls (*Crop/Fit*, *Color/Dither*, *Text/QR/Overlay*, *History*).
  - **Foldables Unfolded & Tablets (`width >= 600dp`):** Dual-pane layout with the large live 1:1 preview + NFC Write CTA pinned in the left pane and tabbed controls/history in the right pane.
  - All active edits, source bitmaps/URIs, and pending `PrintJob` state survive configuration changes across folding/unfolding and rotation.

---

## 5. Non-Functional Requirements & Verification

- **100% Offline & Privacy-Preserving:** No network permissions required; no analytics, cloud sync, or external servers.
- **Responsive Preview Performance:** Image transforms, CIELAB quantization, and dithering execute on `Dispatchers.Default` with debounced updates and reusable pixel arrays targeting `< 100 ms` preview refresh on standard Android devices.
- **Permissions & Graceful Fallbacks:**
  - Requests only `NFC`, `VIBRATE`, `WAKE_LOCK`, and runtime `POST_NOTIFICATIONS` (Android 13+, used for `PrintService` handoff notifications).
  - Detects disabled NFC hardware cleanly and offers a 1-tap shortcut to Android NFC Settings.
- **Automated Verification Targets:**
  - Pure-Kotlin unit tests (`JUnit 4`, `testOptions.unitTests.isReturnDefaultValues = true`) covering:
    1. Multi-size `1 bpp` and `2 bpp` pixel packing and 2,000-byte block alignment (`2.13"`, `2.9"`, `4.2"`, `7.5"`).
    2. LZO1X literal-only framing (including `n > 238` multi-byte headers and `11 00 00` EOF) and optional LZO1X-1 round-trip correctness.
    3. `GET INFO` TLV parsing (`A0`, `A1`, `C0`, `C1`, and `2.9"` portrait/landscape dimension normalization).
    4. APDU builder (`SELECT AID`, `AUTH`, `GET INFO`, `F0 D3` fragmenting `<= 250 B`, `F0 D4 85 80 00`, `F0 DE`).
    5. CIELAB distance quantization, palette subset locking, Duotone remap, and all 4 dithering kernels.
    6. QR / Text layout math and JSON persistence for History and Per-UID Calibration stores.
  - Physical hardware verification checklist against the `4.2"` 4-color unit (plus `2.13"`, `2.9"`, and `7.5"` units as acquired) via Share Sheet, System Print (`Chrome` / `PDF`), and Calibration Test Pattern.

---

## 6. Phased Delivery Roadmap

1. **Phase 1 — Foundation & Core Protocol Engine:**
   - Gradle/Compose project scaffold (Gradle `9.8.1`, AGP `9.4.1`, Kotlin `2.5.0`, SDK `37.2`).
   - Multi-size hardware registry, `GET INFO` TLV parser, `1 bpp` / `2 bpp` packer, LZO1X encoder, APDU framer, CIELAB quantizer, and JVM unit test suite.
2. **Phase 2 — Adaptive Studio UI, Share Intents & NFC Writer:**
   - Responsive single-pane / dual-pane Jetpack Compose Studio (`MainActivity` + `ViewModel`).
   - `ACTION_SEND` / `ACTION_VIEW` for `image/*`, `text/plain`, and `application/pdf`.
   - Interactive crop/pan/zoom/rotate, tone/dither controls, live 1:1 preview, and `EzSignNfcWriter` foreground reader mode.
3. **Phase 3 — Android System `PrintService` Integration:**
   - `EzSignPrintService` discovery session, `MediaSize` profiles, `PrintJobBridge`, BAL-safe notification + foreground Studio handoff, and live `PrintJob` progress/completion lifecycle.
4. **Phase 4 — QR Mode, Overlays, Smart Cleanup, History & Calibration:**
   - ZXing QR Card + URL auto-suggestion, post-dither banner/QR overlays, Dark-Mode Auto-Invert & Whiten Background, Duotone remap, `SignHistoryStore`, per-UID `CalibrationStore`, Calibration Test Pattern, and optional real LZO1X-1 compression.
