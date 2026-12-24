# TODO — Shared Work List

The one work list for this repository. Rules are in [AGENTS.md](AGENTS.md). This repository is public: no passwords, device IDs, or personal details here.

To claim an item, put your name and branch next to it and push that change before starting. When done, move it to **Done** with the date.

## Needs the owner
- **Turn on Dependabot alerts and security updates** (Settings → Code security). They are off, so nothing warns about known problems in the AndroidX libraries or `zxing`.

## Security & reliability

## Maintenance
- **Raise `targetSdk` above 34.** `targetSdk` stays at 34, which sideloading allows, because raising it changes behaviour. 35 makes every screen draw edge to edge; 36 turns on predictive back and ignores fixed orientation and size limits on large screens. Check NFC writing and rotation on a phone afterwards.
- **Pin GitHub Actions to commit SHAs** (version in a comment). `.github/dependabot.yml` is in place and will keep the pins current.
- **Tests:** unit tests cover the protocol and tag-reply parsing. Add tests for `CanvasComposer`, `ColorQuantizer` edge cases and the print-service bridge (these need Robolectric for `Bitmap` and `Canvas`).

## Done
- 2026-12-24 (`claude`): Debug builds have their own app ID (`.debug`) and names, so a test build installs beside the released app and leaves its history and calibrations alone. The release is unchanged. Not tried on a phone.
- 2026-12-24 (`claude`): Build tools and libraries updated and Gradle download checksum added: AGP 9.4.1, Gradle 9.8.1 (with checksum), Kotlin 2.5.0, `compileSdk` 37.2, Compose BOM 2026.12.00 and current AndroidX libraries. Same versions as the other three Android repos. Not tried on a phone; verified by CI only.
- 2026-12-24 (`claude`): Added `.github/dependabot.yml`: one grouped pull request a month for GitHub Actions, and up to two for Gradle (build tools, libraries). The Gradle ones started with the build tools update.
- 2026-12-24 (`claude`): Releases check that **Build & Test** (including the emulator UI tests) passed on the commit being released, and refuse a major version that would overflow `versionCode`. A manual run refuses a tag that already points at another commit, and new tags go on the commit that was built. Display sizes over 1600 px from a tag are treated as unknown, so a faulty tag can't size a huge bitmap. The refresh poll reads a status byte only when the reply has one (`EzSignProtocol.pollStatusByte`). The README's developer-verification note now matches Google's March 2026 announcement; the menu path and the `adb` claim, which no source backed, are gone. Not tried on a real sign; verified by CI only.
- 2026-12-23 (`claude`): Code and security review. Share and Open with accept only `content://` links from other apps (`IncomingUriPolicy`); `file` removed from the intent filters. Workflows use read-only tokens by default; the release validates the tag, fails without the keystore secret, runs lint, and passes versions through `env`. Not tried on a device; verified by CI only.
