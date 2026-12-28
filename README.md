# VANIE 

**A voice-first Android assistant for everyday device controls, chat, and hands-free workflows.**

VANIE combines on-device command handling and speech tools with optional online AI providers. You can ask it to open apps or change supported device settings; with Android Accessibility enabled by you, it can also interact with visible controls in other apps.

[![Android](https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-1.9.24-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Android CI](https://github.com/AyushHarinkhede/VANIE/actions/workflows/android-ci.yml/badge.svg?branch=master)](https://github.com/AyushHarinkhede/VANIE/actions/workflows/android-ci.yml)
[![Latest Release](https://img.shields.io/github/v/release/AyushHarinkhede/VANIE?display_name=tag)](https://github.com/AyushHarinkhede/VANIE/releases)
[![License](https://img.shields.io/github/license/AyushHarinkhede/VANIE?style=for-the-badge)](LICENSE)
[![Stars](https://img.shields.io/github/stars/AyushHarinkhede/VANIE?style=for-the-badge&logo=github)](https://github.com/AyushHarinkhede/VANIE/stargazers)

## Download and install

**[Download the current VANIE APK](https://github.com/AyushHarinkhede/VANIE/raw/refs/heads/master/VANIE.apk)**
Current build: **3.7.8 (version code 18)**. Pushing a matching version tag from `master` publishes the already-signed APK and its checksum to [GitHub Releases](https://github.com/AyushHarinkhede/VANIE/releases).
The current APK checksum is in [`VANIE.apk.sha256`](VANIE.apk.sha256).

1. Download `VANIE.apk` on your Android device.
2. Open it and follow Android's install prompt. If asked, allow your browser or file manager to install apps.
3. Grant microphone and notification permissions when you choose to use voice features.
4. To control other apps, open VANIE's **Controls** menu and follow the two Accessibility setup steps. Android requires you to approve this sensitive access manually; VANIE cannot enable it for you.

VANIE's screen-control service can read visible screen content and perform requested taps, typing, or scrolling while enabled. Review Android's permission prompts and only enable features you want to use.

For the main-branch download, compare the SHA-256 with [`VANIE.apk.sha256`](VANIE.apk.sha256). For a versioned release, download `VANIE.apk` and `SHA256SUMS.txt` from the same [GitHub Release](https://github.com/AyushHarinkhede/VANIE/releases). On Windows, verify the download with:

```powershell
Get-FileHash .\VANIE.apk -Algorithm SHA256
```

Compare the displayed hash with the checksum file for the download source (`VANIE.apk.sha256` or the `VANIE.apk` entry in `SHA256SUMS.txt`). The in-app updater verifies the APK package, version, and signing certificate; main-branch downloads are also checked against their GitHub blob hash.

## What VANIE can do

- **Liquid Glass UI (v3.7.8):** translucent frosted glass surfaces with `135°` specular bevel rims, top-left lens glow, distinct User vs. VANIE chat bubble tints, and button-to-page liquid expansion animations for Menu and Profile sheets.
- **Voice and chat:** speak or type commands in the chat interface.
- **Device controls:** open apps and supported system settings, manage common controls, and work with alarms and timers.
- **Screen interaction:** use Android Accessibility to inspect visible controls and perform user-requested actions in apps.
- **Background voice:** optionally keep voice control active with an ongoing Android notification; turn it off any time.
- **Optional online AI:** configure a supported provider for online responses. Core device commands do not require an online AI provider.
- **Calls and notifications:** optional caller, message, and notification features use separate Android permissions that you can decline.

Some functions depend on your Android version, device manufacturer, installed apps, network connection, and granted permissions.

## Try it

Examples to enter or say in VANIE:

```text
Turn on the flashlight
Open YouTube
Set brightness to 40%
Open Wi-Fi settings
Start a 5 minute timer
Read the current screen
```

Screen-reading and interaction examples require you to enable VANIE under Android **Accessibility** settings first. VANIE operates on the visible app screen; it cannot bypass app security prompts or Android permission controls.

## Build from source

### Requirements

- Android Studio or Android SDK with **API 34**
- **JDK 17**
- Python **3.11** for the embedded Chaquopy environment

### Steps

```bash
git clone https://github.com/AyushHarinkhede/VANIE.git
cd VANIE
```

Open the project in Android Studio and allow Gradle sync to finish. To build from a terminal:

```bash
# macOS / Linux
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

```bat
:: Windows
gradlew.bat :app:assembleDebug
gradlew.bat :app:testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Publishing an app update

The in-app updater checks the current APK on `main` and the latest GitHub Release. It verifies the APK's application ID, version, signing certificate, and GitHub blob hash. To publish an update:

1. Increase `versionCode` and update `versionName` in `app/build.gradle.kts`.
2. Build and verify the APK with the **same signing key** used for currently distributed builds; Android rejects updates signed by a different key.
3. Update the tracked root `VANIE.apk` fallback and its `VANIE.apk.sha256` checksum. Do not commit generated files under `app/build/`.
4. Push source and the fallback APK to `master` (and keep `main` synced for existing OTA updater clients) so users can discover the update.
5. Push a tag matching the version name (for example, `v3.7.8`) from a commit on `master`. The release workflow attaches a signed `VANIE.apk` and `SHA256SUMS.txt`.

See [CONTRIBUTING.md](CONTRIBUTING.md#publishing-a-compatible-android-release) before creating a release tag. APK files are binary downloads and do not render as source previews on GitHub.

## Contributing credit

VANIE welcomes community contributions. Pair work should be credited with GitHub's `Co-authored-by:` commit trailer; see [CONTRIBUTING.md](CONTRIBUTING.md#authorship-and-commit-messages) for the repository convention.

## Contributing

Issues and pull requests are welcome:

1. Open an issue describing the bug or proposed change.
2. Fork the repository and create a focused branch.
3. Make the smallest relevant change and add tests for new behavior.
4. Run `:app:testDebugUnitTest` and `:app:assembleDebug`.
5. Open a pull request targeting `master` using the repository template and describe the user impact.

Please do not commit API keys, signing keys, local configuration, or personal data. Accessibility and background microphone behavior must remain opt-in and clearly disclosed.
For architecture notes, the updater/release FAQ, and review expectations, see [CONTRIBUTING.md](CONTRIBUTING.md).

## Project layout

| Path | Purpose |
| --- | --- |
| `app/src/main/java/com/vanie/ai/` | Android app source (Kotlin and Jetpack Compose) |
| `app/src/main/python/` | Embedded Python components |
| `app/src/main/res/xml/accessibility_service_config.xml` | Accessibility service declaration |
| `app/build.gradle.kts` | Android SDK, app version, and dependencies |
| `.github/workflows/android-ci.yml` | Main-branch and pull-request validation |
| `.github/workflows/android-release.yml` | Signed, version-tagged APK releases |
| `VANIE.apk` | Current APK fallback used by the in-app updater |

## License

VANIE is distributed under the [Apache License 2.0](LICENSE).
