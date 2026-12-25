# TODO — Shared Work List

The one work list for this repository. Rules are in [AGENTS.md](AGENTS.md). This repository is public: no passwords, device IDs, or personal details here.

To claim an item, put your name and branch next to it and push that change before starting. When done, move it to **Done** with the date.

## Needs the owner
- **Check the P0 fixes on a phone and a real sign** before release: a normal write still reports success, moving the phone away during the refresh gives an error, and a shared Wi-Fi code scans correctly.

## Security & reliability
- **PRD known gaps:** none open from the 2026-12-24 review ([PRD.md section 8](PRD.md#8-known-gaps)); the fixes still need a phone and a real sign (see Needs the owner).

## Maintenance
- **Raise `targetSdk` above 34.** `targetSdk` stays at 34, which sideloading allows, because raising it changes behaviour. 35 makes every screen draw edge to edge; 36 turns on predictive back and ignores fixed orientation and size limits on large screens. Check NFC writing and rotation on a phone afterwards.
- **Tests:** unit tests cover the protocol and tag-reply parsing. Add tests for `CanvasComposer`, `ColorQuantizer` edge cases and the print-service bridge (these need Robolectric for `Bitmap` and `Canvas`).

## Done
- 2026-12-25 (`claude`): With the owner's OK: CI and releases use Gradle's open source caching (`cache-provider: basic`), like the other apps. Closed G-6 (four-module QR border; a code that can't be made or won't fit says so), G-7 (**Display Not Recognized** warning with **Write Anyway**) and G-10 (**Rotate 180°** for each display). Covered by `KnownGapsTest`. Not tried on a phone or a real sign.
- 2026-12-25 (`claude`): Closed PRD gaps G-5, G-8, G-9, G-11, G-13, G-14 and G-15. Only a write of the print job's own document finishes that job (not a re-flash or another design); a phone without NFC says so instead of "NFC is turned off"; the default compression is kept between launches; colour swatches are 48 dp with spoken names; editing a display's label keeps its place in the list; a write or inspection that cuts off Tap-to-Read no longer leaves it stuck; the "Ready to Print" notice goes away when its job finishes or is cancelled in the Studio. GitHub Actions are pinned to commit SHAs (Dependabot keeps them current). Covered by `KnownGapsTest`, except the swatches and the notice. Not tried on a phone or a real sign.
- 2026-12-24 (`claude`): Debug builds have their own app ID (`.debug`) and names, so a test build installs beside the released app and leaves its history and calibrations alone. The release is unchanged. Not tried on a phone.
- 2026-12-24 (`claude`): Build tools and libraries updated and Gradle download checksum added: AGP 9.4.1, Gradle 9.8.1 (with checksum), Kotlin 2.5.0, `compileSdk` 37.2, Compose BOM 2026.12.00 and current AndroidX libraries. Same versions as the other three Android repos. Not tried on a phone; verified by CI only.
- 2026-12-24 (`claude`): Dependabot alerts and security updates turned on.
- 2026-12-24 (`claude`, `claude/p0-write-safety`): PRD rewritten against the code with requirement IDs, statuses and known gaps. Fixed: a refresh that never confirms is an error, not a success; shared Wi-Fi and contact text goes into the QR code unchanged; Auto-Refit keeps the saved sign when re-flashing; a failed Inspect Tag never leads to a write; app data is excluded from Android backup and device transfer. Covered by `WriteSafetyTest`, except the backup change. Not tried on a phone or a real sign.
- 2026-12-24 (`claude`): Added `.github/dependabot.yml`: one grouped pull request a month for GitHub Actions, and up to two for Gradle (build tools, libraries). The Gradle ones started with the build tools update.
- 2026-12-24 (`claude`): Releases check that **Build & Test** (including the emulator UI tests) passed on the commit being released, and refuse a major version that would overflow `versionCode`. A manual run refuses a tag that already points at another commit, and new tags go on the commit that was built. Display sizes over 1600 px from a tag are treated as unknown, so a faulty tag can't size a huge bitmap. The refresh poll reads a status byte only when the reply has one (`EzSignProtocol.pollStatusByte`). The README's developer-verification note now matches Google's March 2026 announcement; the menu path and the `adb` claim, which no source backed, are gone. Not tried on a real sign; verified by CI only.
- 2026-12-23 (`claude`): Code and security review. Share and Open with accept only `content://` links from other apps (`IncomingUriPolicy`); `file` removed from the intent filters. Workflows use read-only tokens by default; the release validates the tag, fails without the keystore secret, runs lint, and passes versions through `env`. Not tried on a device; verified by CI only.
