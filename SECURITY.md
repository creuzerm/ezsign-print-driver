# Security & Privacy Policy

## Offline-First Privacy Model

- **Zero Network Access:** This application does **not** request `android.permission.INTERNET` or `ACCESS_NETWORK_STATE`.
- **Files from other apps:** Share and Open with accept only `content://` links served by another app. `file://` links and links to this app's own storage are refused (`IncomingUriPolicy`), so another app cannot use this one to read its private files.
- **No Telemetry or Cloud Sync:** All image processing, PDF rendering, QR synthesis, calibration storage, and NFC communication happen 100% locally on your device.

## Verifying Official CI-Built Release APKs

Starting with `v1.0.1`, release APKs published under [GitHub Releases](https://github.com/creuzerm/ezsign-print-driver/releases) are built directly from public source inside GitHub Actions (`.github/workflows/release.yml`) and signed with a dedicated, non-personal CI release key (`CN=EZ-Sign Print Driver, O=Open Source, C=US`).

You can cryptographically verify that a downloaded release APK was produced unmodified from this repository using the GitHub CLI:

```bash
gh attestation verify ezsign-print-driver-<tag>-release.apk --owner creuzerm
```

You can also verify its SHA-256 checksum against the attached `SHA256SUMS.txt` file, or build directly from source with `./gradlew assembleDebug`.

## Reporting a Vulnerability

If you discover a security issue (for example in intent parsing, file handling, or the release workflow), please report it privately via [GitHub Security Advisories](https://github.com/creuzerm/ezsign-print-driver/security/advisories/new) or open an issue if it is non-sensitive.
