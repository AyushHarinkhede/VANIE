# VANIE

**A voice-first Android assistant for everyday device controls, chat, and hands-free workflows.**

VANIE combines on-device command handling and speech tools with optional online AI providers. You can ask it to open apps or change supported device settings; with Android Accessibility enabled by you, it can also interact with visible controls in other apps.

[![Android](https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-1.9.24-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![License](https://img.shields.io/github/license/AyushHarinkhede/VANIE?style=for-the-badge)](LICENSE)
[![Stars](https://img.shields.io/github/stars/AyushHarinkhede/VANIE?style=for-the-badge&logo=github)](https://github.com/AyushHarinkhede/VANIE/stargazers)

## Download and install

**[Download the latest VANIE APK](https://github.com/AyushHarinkhede/VANIE/raw/refs/heads/main/VANIE.apk)**
Current build: **3.7.5 (version code 15)**.

1. Download `VANIE.apk` on your Android device.
2. Open it and follow Android's install prompt. If asked, allow your browser or file manager to install apps.
3. Grant microphone and notification permissions when you choose to use voice features.
4. To control other apps, open VANIE's **Controls** menu and follow the two Accessibility setup steps. Android requires you to approve this sensitive access manually; VANIE cannot enable it for you.

VANIE's screen-control service can read visible screen content and perform requested taps, typing, or scrolling while enabled. Review Android's permission prompts and only enable features you want to use.

## What VANIE can do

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

The in-app updater checks the latest APK committed to the default branch. For an update to become available:

1. Increase `versionCode` and update `versionName` in `app/build.gradle.kts`.
2. Build the APK with the **same signing key** used for the currently distributed build; Android will reject updates signed with a different key.
3. Copy the new APK to both tracked paths: `app/build/outputs/apk/debug/app-debug.apk` and `VANIE.apk`.
4. Commit and push the source and APK files to `main`.

The README download link points to the root `VANIE.apk`. GitHub stores APKs as binary downloads, so it will not render their contents as a source file preview.

## Contributing

Issues and pull requests are welcome:

1. Open an issue describing the bug or proposed change.
2. Fork the repository and create a focused branch.
3. Make the smallest relevant change and add tests for new behavior.
4. Run `:app:testDebugUnitTest` and `:app:assembleDebug`.
5. Open a pull request using the repository template and describe the user impact.

Please do not commit API keys, signing keys, local configuration, or personal data. Accessibility and background microphone behavior must remain opt-in and clearly disclosed.

## Project layout

| Path | Purpose |
| --- | --- |
| `app/src/main/java/com/vanie/ai/` | Android app source (Kotlin and Jetpack Compose) |
| `app/src/main/python/` | Embedded Python components |
| `app/src/main/res/xml/accessibility_service_config.xml` | Accessibility service declaration |
| `app/build.gradle.kts` | Android SDK, app version, and dependencies |
| `VANIE.apk` | Downloadable APK |

## License

VANIE is distributed under the [Apache License 2.0](LICENSE).
