# Product Requirements Document (PRD): EZ-Sign Print Driver & Studio

| | |
| :--- | :--- |
| **Package** | `com.creuzerm.ezsignprintdriver` |
| **Baseline** | `v1.0.2` plus `main` at `a873558` and unreleased P0 fixes (section 8) |
| **Last reviewed** | 2026-12-24 (requirements checked against source code) |
| **Platform** | Android 8.0+ (`minSdk 26`, `targetSdk 34`), NFC required |
| **Target hardware** | Santek EZ-Sign NFC e-paper displays: `2.13"`, `2.9"`, `4.2"`, `7.5"`, in 4-color and 2-color |
| **Technical reference** | [NFC & PrintService Specification](docs/SANTEK_EZSIGN_AND_PRINT_DRIVER_SPEC.md) |

This PRD defines **what** the product must do and why. Wire formats, APDUs, color math, and toolchain versions belong in the technical specification.

**How to read requirements**

- **Priority:** `P0` = the product fails its purpose without it; `P1` = important; `P2` = useful, can wait.
- **Status:** `Shipped` = implemented in code; `Partial` = implemented with a gap listed in [section 8](#8-known-gaps); `Planned` = not implemented. `Shipped` does not mean verified on every display size; see [section 5](#5-supported-hardware).
- Items marked **(proposed)** are draft product decisions awaiting owner confirmation.

---

## 1. Problem & Vision

### 1.1 Problem
Santek EZ-Sign displays are battery-free e-paper signs updated over NFC. They suit badges, desk placards, shelf tags, door signs, and tabletop props, but the stock workflow has major gaps:

1. **No system print integration.** Users cannot choose **Print → Santek EZ-Sign** from Chrome, Gmail, Docs, or a PDF viewer.
2. **Clunky sharing and formatting.** Putting a screenshot, photo, or link on a display means saving files, switching apps, and fighting aspect ratios, dark backgrounds, and poor dithering.
3. **No per-display calibration.** Individual displays have orientation and mirroring quirks that stock tools do not remember.

### 1.2 Vision: "Print to E-Ink Display"
Make any EZ-Sign display a first-class Android print destination and Share target. Any image, text, URL, PDF, or printable document can be cropped, color-tuned, previewed as it will appear on e-paper, and written over NFC, entirely offline and without an account or vendor app.

---

## 2. Users & Use Cases (proposed)

| User | Job to be done | Main features |
| :--- | :--- | :--- |
| **Office or event organizer** | "Make a badge, nameplate, or room sign in under a minute." | Quick Presets, Text Cards, history |
| **Market, fair, or booth seller** | "Label items with readable prices and a scannable link." | Price/Sale Tag, QR cards, re-flash |
| **Everyday Android user** | "Put what is on my phone onto the display." | Print, Share, PDF page picker, crop |
| **Maker or tabletop gamer** | "Make art and props look good in four pigments." | Dithering, palette lock, duotone, overlays |
| **Owner of an unverified display size** | "Find out whether my display works, and fix its orientation." | Tag Inspector, test pattern, calibration |

---

## 3. Goals, Success Measures & Non-Goals

### 3.1 Success measures (proposed)
The app has no telemetry, so measures rely on manual tests, CI, and community hardware reports. **No baselines have been recorded yet.**

| Goal | Measure | Target |
| :--- | :--- | :--- |
| Reliable writes | Successful writes on verified hardware, phone held steady | ≥ 19 of 20 consecutive attempts |
| Honest results | Writes reported successful without a refresh-complete response | 0 |
| Fast path to a sign | Time from opening the app to pressing **Write**, using a preset | ≤ 60 s |
| Responsive editing | Preview refresh after a control change, `4.2"` canvas on a mid-range phone | < 100 ms |
| Scannable QR codes | Codes read by a stock phone camera, at each supported size | 100% of the QR test set |
| Hardware coverage | Size/color profiles physically verified | 8 of 8 (currently 1 of 8) |

### 3.2 Non-goals
- Cloud accounts, sync, analytics, or remote display management.
- Unattended or background writes. Android NFC reader mode needs a foreground activity.
- Displays from other manufacturers, or modifying display firmware.
- iOS, desktop, or devices without NFC.
- Batch writing or fleet management of many displays **(proposed)**.
- Full page-layout or image-editing tools.

---

## 4. Core User Flows

### Flow A: System Print
1. The user chooses **Print → Santek EZ-Sign E-Ink (NFC)** in any app, with a display size and color or monochrome.
2. The app buffers the document, marks the job as waiting, and opens the Studio. A high-priority notification provides a fallback if Android blocks the direct launch.
3. The Studio shows the requested size, a page picker, and an active-job banner with **Cancel**.
4. The user edits, taps **Write**, and holds the phone to the display. Print progress updates, and the job completes on success.

*One-time setup:* the user must enable **Santek EZ-Sign NFC** in Android's Printing settings.

### Flow B: Share or Open With
- **Image:** opens in the crop, color, and dither editor.
- **Text:** opens as a Text Card, or as a QR Card when it looks like a link, `WIFI:`, or vCard payload. A banner switches between the two.
- **PDF:** opens in the page picker and editor.

### Flow C: Standalone Studio
The user picks an image, opens a PDF, or starts from a Text Card, QR Card, or Quick Preset, then writes. Completed signs appear in history for one-tap re-flashing.

### Flow D: Tap-to-Read
1. With the Studio open and no NFC dialog showing, the user touches a display.
2. The app reads its metadata **without changing the screen**, selects the matching profile, registers the display, and shows a banner.
3. The user presses **Write** when ready. If the app is closed, tapping a display can launch it through Android's NFC dispatch.

### Flow E: Set Up a New Display
The user inspects the tag, writes the calibration test pattern, compares it with the preview, then labels the display and adjusts Flip H, Flip V, or compression. The settings are reused whenever that display is tapped.

---

## 5. Supported Hardware

| Size | Resolution | Expected refresh (4-color / 2-color) | Verification |
| :--- | :--- | :--- | :--- |
| **2.13"** | `250 × 122` | `~25–30 s` / `~3 s` | Unverified; buffer geometry read from the tag |
| **2.9"** | `296 × 128` | `~25–30 s` / `~3 s` | Community specification only |
| **4.2"** | `400 × 300` | `~25–30 s` / `~3 s` | **4-color physically verified**; 2-color from community specification |
| **7.5"** | `800 × 480` | `~25–35 s` / `~3–5 s` | Unverified; derived from specification |

Refresh times exclude upload time. A profile counts as verified when a hardware report confirms its `GET INFO` output, a correctly oriented test pattern, and a completed content write.

---

## 6. Functional Requirements

### 6.1 Input & Entry Points

| ID | Requirement and acceptance criteria | Priority | Status |
| :--- | :--- | :--- | :--- |
| **IN-1** | **System printer.** Offers one printer with all four display sizes, zero margins, and color or monochrome. The chosen size and color select the matching Studio profile. | P0 | Shipped |
| **IN-2** | **Print handoff.** A queued job opens the Studio directly or through a notification. Its banner stays visible until the job completes or is cancelled; a new job replaces the previous one. | P0 | Shipped |
| **IN-3** | **Print job lifecycle.** Progress is reported during the write. Only a successful write of that job's content completes it; cancelling ends it and deletes the buffered PDF. | P0 | Partial ([G-5](#8-known-gaps)) |
| **IN-4** | **Share and open.** Accepts shared images, plain text, and PDFs, and opens image and PDF files. Only `content://` files from other apps are accepted; anything else is refused with a message. Rotating or folding does not import the item twice. | P0 | Shipped |
| **IN-5** | **QR suggestion.** Shared links, `WIFI:`, and vCard text open as a QR Card that encodes **exactly the shared payload**, with one tap to use text instead. | P1 | Shipped |
| **IN-6** | **PDF pages.** Multi-page documents show `Page X of N` with previous/next controls. | P0 | Shipped |
| **IN-7** | **File pickers.** Images and PDFs can be opened from the Studio using Android's document picker, with no storage permission. | P0 | Shipped |
| **IN-8** | **Decode errors.** An unreadable shared or picked image or PDF shows a message and leaves the current design unchanged. | P1 | Shipped |

### 6.2 Canvas & Framing

| ID | Requirement and acceptance criteria | Priority | Status |
| :--- | :--- | :--- | :--- |
| **CV-1** | **Display profile.** The user can choose any size and color mode before tapping. The canvas and preview update to match. | P0 | Shipped |
| **CV-2** | **Portrait/landscape canvas.** The user can toggle orientation. On `4.2"` and `7.5"`, loading an image selects the orientation that matches it. | P0 | Shipped |
| **CV-3** | **Scaling.** Fit, Fill, and Stretch presets, with a selectable margin color. | P0 | Shipped |
| **CV-4** | **Pan and zoom.** Pinch, drag, and a zoom slider from `0.25×` to `4×`. | P0 | Shipped |
| **CV-5** | **Image rotation and flip.** 90° steps plus horizontal and vertical flip, separate from display calibration. One action resets all framing. | P1 | Shipped |
| **CV-6** | **Manual crop box** with corner handles. | P2 | Planned |

### 6.3 Color, Dithering & Preview

| ID | Requirement and acceptance criteria | Priority | Status |
| :--- | :--- | :--- | :--- |
| **CL-1** | **E-paper preview.** Shows the same palette pixels sent to the display, at native resolution and in simulated pigment colors. | P0 | Shipped |
| **CL-2** | **Compare.** Press and hold shows the image before color processing. | P1 | Shipped |
| **CL-3** | **Dithering.** None (Crisp), Floyd-Steinberg, Atkinson (default), and Bayer 4×4. | P0 | Shipped |
| **CL-4** | **Tone controls.** Brightness `-100..+100`, contrast `0.4–2.5×`, saturation `0–2×`, red and yellow boost `0.5–2×`, invert, and reset. | P1 | Shipped |
| **CL-5** | **Palette lock.** 4-Color, B/W/Red, B/W/Yellow, and B/W Only. 2-color displays always use B/W and hide color-only controls. | P0 | Shipped |
| **CL-6** | **Duotone.** Maps dark and light areas to any two pigments on 4-color displays. | P2 | Shipped |
| **CL-7** | **Paper cleanup.** Optional auto-invert for mostly dark images, and an adjustable threshold that turns light gray to white. Both are off by default. | P1 | Shipped |

These controls apply to images and PDFs. Text and QR cards use direct palette colors and are not dithered.

### 6.4 Text, QR & Overlays

| ID | Requirement and acceptance criteria | Priority | Status |
| :--- | :--- | :--- | :--- |
| **TX-1** | **Text Cards.** Header, body, and footer fields with Standard, Name Badge, Nameplate, Status Sign, and Price Tag layouts. | P0 | Shipped |
| **TX-2** | **Typography.** Sans Bold, Serif Bold, Mono Bold, and Sans Clean; left, center, or right alignment; auto-fit or a manual size of `10–72 px`; text drawn without anti-aliasing. | P1 | Shipped |
| **TX-3** | **Card colors.** Selectable background, text, and accent pigments, plus an optional border. Text matching its background is changed to a contrasting color. | P1 | Shipped |
| **TX-4** | **Quick Presets.** Name Badge, Desk Nameplate, Price Tag, Sale Tag, In a Meeting, Available, Scan / Info QR, and Wi-Fi QR. One tap loads an editable design. | P0 | Shipped |
| **TX-5** | **Adaptive layouts.** Price Tags use a side-by-side layout on wide shelf-tag canvases and a stacked layout elsewhere. QR Cards place captions beside or around the code to suit the canvas. | P1 | Shipped |
| **QR-1** | **QR types.** URL, Wi-Fi (WPA, WEP, or open), contact (name, phone, email), and plain text, with optional title, subtitle, border, and pigment colors. | P0 | Shipped |
| **QR-2** | **Scannability.** Modules use whole pixels and a compliant quiet zone. A payload too large for the canvas is reported to the user. | P0 | Partial ([G-6](#8-known-gaps)) |
| **OV-1** | **Overlays.** Top or bottom banner, frame border of `0–12 px`, and a corner QR stamp (bottom right, bottom left, or top right). Drawn after dithering to stay sharp; not applied to the test pattern. | P1 | Shipped |

### 6.5 NFC Reading & Writing

| ID | Requirement and acceptance criteria | Priority | Status |
| :--- | :--- | :--- | :--- |
| **NF-1** | **Tap-to-Read.** Reads and selects the matching profile without altering the display. Shows reading, detected, and error states, and offers **Write**. | P0 | Partial ([G-14](#8-known-gaps)) |
| **NF-2** | **Explicit write.** Pixels are never sent unless the user has pressed **Write** or **Flash**. | P0 | Shipped |
| **NF-3** | **Mismatch protection.** Before sending pixels, the app compares the recognized size and color mode with the design. On mismatch it offers **Auto-Refit & Retry** or **Cancel**, and preserves the content being written. | P0 | Partial ([G-7](#8-known-gaps)) |
| **NF-4** | **Guided transfer.** Shows alignment guidance, stage, block count, percentage, elapsed and expected refresh time, and **Cancel Transfer**. The screen stays on. | P0 | Shipped |
| **NF-5** | **Trustworthy completion.** Success, haptic feedback, and history appear only after the display reports that its refresh is complete. A timeout is reported as an error. | P0 | Shipped |
| **NF-6** | **Recovery.** Brief connection loss during refresh is retried without re-authenticating. After an error, the user can tap again to retry. | P0 | Shipped |
| **NF-7** | **NFC unavailable.** If NFC is off, the write dialog links to NFC settings. If the device has no NFC, the app says so. | P1 | Partial ([G-8](#8-known-gaps)) |
| **NF-8** | **Compression.** Safe Literal by default, with optional Fast LZO1X-1. The default applies to newly registered displays; each display can override it. | P1 | Partial ([G-9](#8-known-gaps)) |

### 6.6 Calibration & Diagnostics

| ID | Requirement and acceptance criteria | Priority | Status |
| :--- | :--- | :--- | :--- |
| **CA-1** | **Automatic registration.** Any successful tag read that returns a UID saves the display locally, keeping existing user settings. | P1 | Shipped |
| **CA-2** | **Per-display settings.** Editable label, Flip H, Flip V, and compression, applied by UID on every write. Entries can be deleted. | P0 | Partial ([G-13](#8-known-gaps)) |
| **CA-3** | **Per-display rotation.** The user can set a rotation offset. | P1 | Partial ([G-10](#8-known-gaps)) |
| **CA-4** | **Test pattern.** Shows available pigment swatches, corner labels, an UP marker, and size/color information. | P0 | Shipped |
| **CA-5** | **Tag Inspector.** Shows matched model, device name, UID, reported dimensions, color depth, orientation, and raw metadata without writing. | P1 | Shipped |

### 6.7 History & Layout

| ID | Requirement and acceptance criteria | Priority | Status |
| :--- | :--- | :--- | :--- |
| **HS-1** | **Sign history.** Successful writes are saved with a thumbnail. Keeps all pinned signs and the 20 most recent unpinned signs. | P1 | Shipped |
| **HS-2** | **Re-flash, pin, and delete.** One tap prepares a saved sign for writing with its original pixels. | P0 | Shipped |
| **HS-3** | **Reopen in Studio.** Saved signs keep an editable recipe (source, framing, color, text, and overlays) so they can be changed later. | P1 | Planned |
| **UI-1** | **Adaptive layout.** Below `600dp`, one pane with the preview above tabbed controls. At `600dp` and wider, preview and controls appear side by side. | P0 | Shipped |
| **UI-2** | **State retention.** Edits and active print jobs survive rotation and folding. | P0 | Shipped |
| **UI-3** | **Draft recovery.** The current design survives Android ending the app process in the background. | P2 | Planned |

---

## 7. Non-Functional Requirements

| ID | Requirement | Priority | Status |
| :--- | :--- | :--- | :--- |
| **NR-1** | **Offline.** The app requests no network permission and contains no analytics, account, or cloud service. | P0 | Shipped |
| **NR-2** | **Local data stays local.** Signs, Wi-Fi credentials shown in them, display UIDs, and labels do not leave the device unless the user exports them. | P0 | Shipped |
| **NR-3** | **Minimal permissions.** Only `NFC`, `VIBRATE`, `WAKE_LOCK`, and, on Android 13+, `POST_NOTIFICATIONS`. The app remains usable if notifications are denied. | P0 | Shipped |
| **NR-4** | **Performance.** Meets the preview target in section 3.1. Rendering runs off the main thread and slider updates are debounced. | P1 | Partial (not benchmarked) |
| **NR-5** | **Accessibility (proposed).** All controls have TalkBack labels, color choices are named, touch targets are at least `48dp`, and text scaling does not hide actions. | P1 | Partial ([G-11](#8-known-gaps)) |
| **NR-6** | **Trusted releases.** Tagged releases are built and signed in GitHub Actions with a SHA-256 checksum and build provenance attestation. | P1 | Shipped |
| **NR-7** | **Update path.** Release APKs use consistent signing and naming so users can update in place, including through Obtainium. | P1 | Shipped |

### 7.1 Verification

| Area | Current coverage |
| :--- | :--- |
| **JVM unit tests** | Pixel packing, orientation mapping, block counts, compression round trips, APDU fragments, tag parsing, color quantization, dither execution, calibration storage, QR payload helpers, shared-payload fidelity, refresh timeout, tap handling, saved-sign refitting, shared-file policy, and malformed tag replies |
| **UI tests** (Android 14 emulator) | Size and color selection, presets, tabs, test pattern, inspector dialog, and print-service registration |
| **CI on pull requests and `main`** | Unit tests, lint, debug build, and UI tests |
| **Manual hardware test** | `4.2"` 4-color only |
| **Missing** | On-device write timeout and mismatch flows, history storage, end-to-end print jobs, QR scan tests, accessibility, and performance |

A requirement is done when its acceptance criteria pass, automated tests cover any logic that can run without hardware, and NFC changes have been checked on a physical display.

---

## 8. Known Gaps

Found by code review on 2026-12-24. They have not been reproduced on a device.

G-1 to G-4 and G-12 were fixed on 2026-12-24 and removed from this list: false success after a refresh timeout, placeholder data in shared Wi-Fi and contact QR codes, Auto-Refit replacing a saved sign, app data included in Android backup, and a failed inspection leading to a write. Automated tests cover all except the backup change. **None has been checked on a physical display or phone yet.**

| ID | Gap | Impact | Priority |
| :--- | :--- | :--- | :--- |
| **G-5** | Any successful write completes the active print job, even a re-flash or unrelated design. | A document can be marked printed when it was not. | P1 |
| **G-6** | QR codes use a one-module quiet zone; the QR standard calls for four. Codes that cannot be generated fail silently, and oversized codes are not checked for fit. | Some codes may be hard to scan, clipped, or missing. | P1 |
| **G-7** | If the tag's size is not recognized or its metadata cannot be read, the write continues with the selected profile. | Pixels may be sent to an unsupported display without warning. | P1 |
| **G-8** | The app detects missing NFC hardware but shows only the generic "NFC is turned off" message. | Misleading on sideloaded devices without NFC. | P2 |
| **G-9** | The default compression choice is not saved between launches. | The user must set it again. | P2 |
| **G-10** | A rotation offset is stored and applied, but there is no control to change it. | Displays that need rotation cannot be calibrated. | P1 |
| **G-11** | Pigment swatches have no accessible names and are `30dp` wide. | Hard to use with TalkBack or limited dexterity. | P1 |
| **G-13** | Editing a label moves that display to the top of the list, while the text cursor stays in place. | With two or more displays, further typing can change a different display's label. | P1 |
| **G-14** | If a write or inspection interrupts a passive read, the app still considers the read in progress. | Tap-to-Read can stop working until the app restarts. | P1 |
| **G-15** | The "Ready to Print" notification is not removed when its job completes or is cancelled in the Studio. | A finished job can still look pending. | P2 |

---

## 9. Roadmap

| Milestone | Scope | Status |
| :--- | :--- | :--- |
| **1. Protocol foundation** | Display profiles, tag parsing, packing, compression, color engine, unit tests | Done |
| **2. Studio and NFC writing** | Adaptive UI, Share and Open With, editing, preview, NFC writer | Done |
| **3. System printing** | Print service, Studio handoff, job progress | Done, except G-5 |
| **4. Signs and calibration** | QR, overlays, cleanup, history, calibration, test pattern, fast compression | Done, except HS-3 and gaps above |
| **5. Presets and distribution** | Quick Presets, UI tests, attested releases, Obtainium support | Done |
| **6. Trust and correctness (proposed next)** | G-1 to G-4 and G-12 (fixed, hardware check pending); G-5 to G-7, G-13, G-14 | In progress |
| **7. Calibration and accessibility (proposed)** | G-8 to G-11, G-15, QR scan and performance baselines | Not started |
| **8. Editable history (proposed)** | HS-3, then CV-6 and UI-3 | Not started |

Hardware verification of the remaining seven profiles continues alongside these milestones as displays or community reports become available.

---

## 10. Dependencies, Risks & Open Questions

### 10.1 Dependencies and risks

| Risk | Response |
| :--- | :--- |
| The protocol comes from community documentation, and firmware may differ. | Safe Literal compression by default, Tag Inspector, and hardware reports |
| Seven of eight profiles are not physically verified. | State verification status clearly; prioritize G-7 and G-10 |
| Phone movement or a weak antenna position interrupts writes. | Alignment guidance, polling recovery, and clear errors |
| Android may restrict background launches or change printing behavior. | Notification fallback; test handoff on each new Android version |
| Android Developer Verification may add steps to sideloading from 2027. | Installation guidance in the [README](README.md) |

### 10.2 Open questions for the product owner
1. Are the users, success targets, and non-goals marked **(proposed)** correct?
2. Backup and device transfer are now off for all app data, so pinned signs and calibration do not move to a new phone. Is a manual export needed?
3. For an unrecognized display, should the app block the write or allow it after a warning?
4. Should editable history (HS-3) come before calibration and accessibility work?
5. Will distribution stay GitHub-only, or should Google Play or F-Droid be considered?

---

## 11. Revision History

| Date | Change |
| :--- | :--- |
| 2026-12-24 | Checked the PRD against the code. Added users, success measures, non-goals, requirement IDs, acceptance criteria, priorities, status, known gaps, risks, and open questions. Added shipped features that were missing and moved implementation detail to the technical specification. |
| 2026-12-24 | Marked P0 gaps G-1 to G-4 and G-12 as fixed. |
| 2026-12-15 | Initial PRD, then Quick Presets and card layouts. |
