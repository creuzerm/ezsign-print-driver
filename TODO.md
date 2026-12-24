# TODO — Shared Work List

The one work list for this repository. Rules are in [AGENTS.md](AGENTS.md). This repository is public: no passwords, device IDs, or personal details here.

To claim an item, put your name and branch next to it and push that change before starting. When done, move it to **Done** with the date.

## Needs the owner
- **Check the P0 fixes on a phone and a real sign** before release: a normal write still reports success, moving the phone away during the refresh gives an error, and a shared Wi-Fi code scans correctly.

## Security & reliability
- **PRD known gaps:** the open items, with priorities, are in [PRD.md section 8](PRD.md#8-known-gaps).

## Maintenance
- **Toolchain refresh:** AGP 8.5.2, Gradle 8.7, Kotlin 2.0.21, `compileSdk`/`targetSdk` 34, Compose BOM 2024.09 and the AndroidX libraries are a year or more old. Update with ThermalBannerPrinter, PrintImposer and ThermalBannerIcons, which share the same setup.
- **Pin GitHub Actions to commit SHAs** (version in a comment). `.github/dependabot.yml` is in place and will keep the pins current.
- **Gradle wrapper checksum:** add `distributionSha256Sum` to `gradle/wrapper/gradle-wrapper.properties` from the official Gradle checksum page, ideally with the toolchain refresh.
- **Tests:** unit tests cover the protocol and tag-reply parsing. Add tests for `CanvasComposer`, `ColorQuantizer` edge cases and the print-service bridge (these need Robolectric for `Bitmap` and `Canvas`).

## Done
- 2026-12-24 (`claude`): Dependabot alerts and security updates turned on.
- 2026-12-24 (`claude`, `claude/p0-write-safety`): PRD rewritten against the code with requirement IDs, statuses and known gaps. Fixed: a refresh that never confirms is an error, not a success; shared Wi-Fi and contact text goes into the QR code unchanged; Auto-Refit keeps the saved sign when re-flashing; a failed Inspect Tag never leads to a write; app data is excluded from Android backup and device transfer. Covered by `WriteSafetyTest`, except the backup change. Not tried on a phone or a real sign.
- 2026-12-24 (`claude`): Added `.github/dependabot.yml`: one grouped pull request a month for GitHub Actions, and up to two for Gradle (build tools, libraries). Gradle ones are paused (`open-pull-requests-limit: 0`) until the toolchain refresh merges; set the limit to 5 in that change.
- 2026-12-24 (`claude`): Releases check that **Build & Test** (including the emulator UI tests) passed on the commit being released, and refuse a major version that would overflow `versionCode`. A manual run refuses a tag that already points at another commit, and new tags go on the commit that was built. Display sizes over 1600 px from a tag are treated as unknown, so a faulty tag can't size a huge bitmap. The refresh poll reads a status byte only when the reply has one (`EzSignProtocol.pollStatusByte`). The README's developer-verification note now matches Google's March 2026 announcement; the menu path and the `adb` claim, which no source backed, are gone. Not tried on a real sign; verified by CI only.
- 2026-12-23 (`claude`): Code and security review. Share and Open with accept only `content://` links from other apps (`IncomingUriPolicy`); `file` removed from the intent filters. Workflows use read-only tokens by default; the release validates the tag, fails without the keystore secret, runs lint, and passes versions through `env`. Not tried on a device; verified by CI only.
