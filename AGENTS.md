# EZ-Sign Print Driver — Agent & Contributor Rules

Rules for anyone changing this repository, people and AI agents alike. Product requirements are in [PRD.md](PRD.md), the NFC protocol in [docs/SANTEK_EZSIGN_AND_PRINT_DRIVER_SPEC.md](docs/SANTEK_EZSIGN_AND_PRINT_DRIVER_SPEC.md), build steps in [CONTRIBUTING.md](CONTRIBUTING.md), and open work in [TODO.md](TODO.md).

## Working together
- `TODO.md` is the only work list. Claim an item before starting, work on a topic branch, and update `TODO.md` (and PRD statuses) in the same change.
- Say plainly what was not tried on a real EZ-Sign display.

## Product invariants
- Package `com.creuzerm.ezsignprintdriver`. Fully offline: never add `INTERNET`, analytics or network libraries.
- Keep protocol framing, response parsing and colour quantization pure Kotlin in `protocol/`, covered by `EzSignProtocolTest` and `TagReplySafetyTest`. Parsers must bounds-check every length byte from the tag and treat out-of-range sizes as unknown.

## Files from other apps are untrusted
- `MainActivity` is exported. Check every URI from Share or Open with with `IncomingUriPolicy.isAllowedExternalUri` (only `content://` from other apps' providers). Do not add `file` back to the manifest's intent filters. Covered by `IncomingUriPolicyTest`.

## Workflows & releases
- Workflows default to `permissions: contents: read`, grant write scopes per job, and check out with `persist-credentials: false`.
- Pass `${{ }}` values into `run:` scripts through `env:`, never inline; give signing secrets only to the step that builds. Releases must fail without the signing secrets.
- Never reuse or lower a version; keep minor and patch at 99 or below. Tag only a commit whose **Build & Test** run (including emulator UI tests) passed; `release.yml` checks this and stops otherwise.
- Never commit keystores, passwords or `local.properties`.

## Verification
- Run `./gradlew testDebugUnitTest lintDebug assembleDebug` (and `connectedDebugAndroidTest` when UI changes) before pushing. If the Android SDK is unavailable, say so and rely on CI rather than claiming a local pass.
