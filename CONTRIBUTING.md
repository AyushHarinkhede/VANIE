# Contributing to VANIE

Thanks for helping improve VANIE. Issues and focused pull requests are welcome. Read this guide before changing device-control, accessibility, microphone, updater, or account-sync behavior.

## Development setup

- Android Studio or Android SDK Platform 34
- JDK 17
- Python 3.11 (used by the Chaquopy build)

Clone the repository and open it in Android Studio, or run these commands from the repository root:

```shell
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

On Windows, use `gradlew.bat` from a normal ASCII-only path if the JDK has trouble resolving the repository's Unicode path. The debug APK is a local build artifact; do not add `app/build/` outputs to commits.

## Architecture notes

- **Android entry point and lifecycle:** `app/src/main/java/com/vanie/ai/MainActivity.kt`
- **Chat and Compose UI:** `ui/screens/ChatScreen.kt` and `ui/components/` (`VanieBrandAssets.kt` provides the shared `LiquidGlassContainer`, `DarkBlurredGlassLayer`, and `liquidGlassRimBrush` surface; `VanieSheets.kt` hosts `LiquidGlassExpansionSheet` with button-to-page `liquid-arrive` / `liquid-collapse` animations for Menu and Profile).
- **Command routing and offline responses:** `brain/` and `nlp/`
- **Device actions and accessibility:** `control/`, `service/`, and `notification/`
- **Online providers:** `api/`; network features remain optional and must handle unavailable providers explicitly.
- **Local conversation/profile storage:** `util/VanieChatStorage.kt`
- **App updates:** `update/VanieAppUpdater.kt` checks the canonical APK on `main` and compatible GitHub Release assets. It verifies package metadata and signing certificate; main-branch APK downloads are additionally verified against the repository blob.

Keep permissions user-controlled and explain them in the UI. Do not add code that bypasses Android permission, authentication, or application security boundaries. Treat screen contents, profile information, and credentials as sensitive.

## Review checklist

Before opening a pull request:

1. Keep the change scoped and explain its user impact.
2. Add focused tests for new behavior or bug fixes.
3. Run `:app:testDebugUnitTest` and `:app:assembleDebug`.
4. For UI changes, include a screenshot or a short description of the device/emulator used.
5. Confirm no secrets, local config, generated APKs, or unrelated files are included.
6. Target the `master` branch and fill in the repository pull-request template.

Use the issue templates for bug reports and feature requests. Include VANIE version, Android version, device/OEM, and relevant opt-in permissions when reporting device-specific behavior. Redact personal data from logs and screenshots.

## Publishing a compatible Android release

The root `VANIE.apk` is retained as a compatibility fallback for existing updater clients. `app/build/outputs/` is generated locally and ignored. Versioned downloads should be attached to a GitHub Release, not committed as additional build outputs.

1. On `master`, increment `versionCode` and set `versionName` in `app/build.gradle.kts`.
2. Build the APK and verify that it is signed with the same certificate used by the currently distributed app. Android will reject an update signed by a different key.
3. Update the root `VANIE.apk` fallback and `VANIE.apk.sha256` checksum for clients that have not yet moved to Release downloads.
4. Push `master` (and mirror to `main` for legacy updater clients), then push a tag matching the app version (for example `v3.7.8`) from a commit on `master`. The Android Release workflow checks the tag/version, APK metadata, and signer, then uploads the already-signed `VANIE.apk` and `SHA256SUMS.txt`. No signing key is uploaded to GitHub Actions.

The currently distributed APK uses the Android debug signing certificate. Its SHA-256 fingerprint is pinned in the release workflow to prevent accidentally publishing an APK that installed users cannot update to. Build locally with the existing key before pushing the version tag; never commit or share the keystore. Do not replace that key as part of routine releases.

The in-app updater checks `main` directly (not the repository's default branch), uses cache-busted metadata requests and immutable commit URLs, and validates the APK's package/version and signer before installation. Main-branch downloads are also checked against their GitHub blob hash. If an update is not offered, first check that the APK `versionCode` is higher, the APK exists at the canonical path or in the latest Release, and the signing certificate matches.

## FAQ

### Why is a newly committed change not showing up in the VANIE app updater?

Two things must happen for installed clients to see new changes: (1) rebuild and commit the updated root `VANIE.apk` with a **higher `versionCode` and `versionName`** than the latest GitHub Release tag (otherwise the updater prefers the matching Release asset), and (2) keep `main` in sync with `master` because existing `v3.7.x` clients query `main/VANIE.apk` directly.

### Why is the APK not shown as a source file?

APK is a binary package. Download `VANIE.apk` from the README link or a versioned GitHub Release; GitHub does not display its contents like source code.

### Why does Android say the update cannot be installed?

The update may have a lower version code or a different signing certificate. Verify both before distributing it; do not rotate the signing key without a deliberate migration plan.

### Does screen control work without Accessibility?

No. Android requires the user to enable VANIE's Accessibility service explicitly. Core chat and supported device commands remain separate from that opt-in permission.

### Are online AI providers required?

No. VANIE includes local command/response functionality. Online providers and live web/API features are optional and depend on the user's configuration and network.

## Authorship and commit messages

Use Conventional Commit subjects such as `fix(updater): read APK metadata from main` or `docs: explain release signing`. Keep the primary author in Git's configured author fields. When a change is pair-authored, include a trailer:

```text
Co-authored-by: aakanksha-hr <284811274+aakanksha-hr@users.noreply.github.com>
```

The GitHub profile's public email is private (`id: 284811274`), so GitHub's verified ID-based noreply address above is used instead of guessing a personal address. Current project attribution: **Aayush Harinkhede** (primary maintainer) and **aakanksha-hr** (pair contributor).
