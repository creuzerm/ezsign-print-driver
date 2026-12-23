# TODO — Shared Work List

The one work list for this repository. Rules are in [AGENTS.md](AGENTS.md). This repository is public: no passwords, device IDs, or personal details here.

To claim an item, put your name and branch next to it and push that change before starting. When done, move it to **Done** with the date.

## Needs the owner
- **Turn on Dependabot alerts and security updates** (Settings → Code security). They are off, so nothing warns about known problems in the AndroidX libraries or `zxing`.

## Security & reliability
- **Make releases wait for the emulator UI tests.** `release.yml` runs unit tests and lint but not `connectedDebugAndroidTest`; v1.0.2 was tagged on a commit whose UI tests failed. Either require the **Build & Test** run to have passed on the tagged commit, or run the emulator job in the release workflow.
- **Cap display sizes from the tag.** `parseGetInfoResponse` takes width and height straight from the tag (up to 65535 each). A faulty or hostile tag could make the app allocate a huge bitmap and crash. Clamp to the largest known display before allocating.
- **Poll status check:** `EzSignNfcWriter` reads `pollRes[0]` even when the reply is only the two status bytes, so it reads `0x90` as the status. Check the reply length first.

## Maintenance
- **Toolchain refresh:** AGP 8.5.2, Gradle 8.7, Kotlin 2.0.21, `compileSdk`/`targetSdk` 34, Compose BOM 2024.09 and the AndroidX libraries are a year or more old. Update with ThermalBannerPrinter, PrintImposer and ThermalBannerIcons, which share the same setup.
- **Pin GitHub Actions to commit SHAs** (version in a comment) and add `.github/dependabot.yml` for `github-actions` and `gradle`.
- **Gradle wrapper checksum:** add `distributionSha256Sum` to `gradle/wrapper/gradle-wrapper.properties` from the official Gradle checksum page, ideally with the toolchain refresh.
- **Tests:** unit tests cover only the protocol. Add tests for `CanvasComposer`, `ColorQuantizer` edge cases and the print-service bridge.

## Done
- 2026-12-23 (`claude`): Code and security review. Share and Open with accept only `content://` links from other apps (`IncomingUriPolicy`); `file` removed from the intent filters. Workflows use read-only tokens by default; the release validates the tag, fails without the keystore secret, runs lint, and passes versions through `env`. Not tried on a device; verified by CI only.
