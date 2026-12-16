<div align="center">

<img src="VANIE.png" alt="VANIE Logo" width="128" />

# VANIE — Virtual Agent of Neural Integrated Engine

**Privacy-first, offline-capable Android AI Voice Assistant & Live Device Controller built with Kotlin, Jetpack Compose, Vosk STT, and embedded Python 3.11 (Chaquopy).**

[![Platform](https://img.shields.io/badge/Android-API%2026%2B%20(Oreo%E2%80%9314)-3DDC84?logo=android&logoColor=white)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin-Android%20Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)](app/build.gradle.kts)
[![Embedded Python](https://img.shields.io/badge/Chaquopy-Python%203.11-3776AB?logo=python&logoColor=white)](app/src/main/python/VANIE_ENHANCED.py)
[![Latest APK](https://img.shields.io/badge/APK-v3.4.0%20(Build%206)-6D28D9?logo=github&logoColor=white)](app/build/outputs/apk/debug/app-debug.apk)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

[Quick Start APK](#-quick-start-install) • [Key Features](#-key-features) • [Usage Examples](#-usage-examples) • [Architecture](#%EF%B8%8F-architecture) • [Build from Source](#-build-from-source) • [Contributing](#-contributing)

</div>

---

## Why VANIE?

Most mobile assistants lock basic system control behind cloud round-trips, clutter the screen with ads, or break offline. **VANIE** runs its core intent classifier, natural-language understanding, speech pipeline, and Android system actions directly on-device—combining:

- **Zero-latency offline device control** backed by embedded **Python 3.11** + **Kotlin NLP** + **Vosk** speech recognition.
- **Always-on background (`"VANIE ..."`) voice control** for hands-free incoming call handling, notifications, multi-step UI automation, and hardware toggles—silent by default unless you ask.
- **Liquid Glass Jetpack Compose UI** with smooth inline word-entry animations, frosted message bubbles, customizable user profile, Google Drive cloud sync, and optional Online AI routing.
- **Built-in self-updating APK engine** (`VanieAppUpdater`) that tracks [`app/build/outputs/apk/debug/app-debug.apk`](app/build/outputs/apk/debug/app-debug.apk) directly from this GitHub repository with Git Blob SHA-1 verification and resumable HTTP downloads.

---

## ✨ Key Features

### 📱 Hands-Free Live Device Control (Foreground & Background)
- **Hardware & System Toggles:** Flashlight/torch, Wi-Fi, Bluetooth, auto-rotate, DND, Ring/Vibrate/Silent profiles, screen brightness slider, volume & mute, alarms, timers, and stopwatches (`VanieDeviceController`, `VanieSystemControlApi`).
- **Accessibility UI Automation:** Open apps, tap/long-press on-screen labels, type text, scroll, swipe, go Back/Home/Recents, take screenshots, lock screen, and read screen contents (`VanieAccessibilityService`).
- **Multi-Step Compound Execution & Routines:** Run ordered action chains (e.g., Focus, Sleep, Driving, and Meeting presets, or arbitrary compound voice/chat instructions) step-by-step via `VanieLiveControlRunner`.
- **Background Survival:** Foreground voice service (`VanieVoiceService`) with boot/update auto-restore (`VanieBootReceiver`).

### 📞 Silent-First Call & Message Voice Control
- **No Unwanted Interruptions:** Incoming calls and notifications stay quiet by default (no repetitive caller nagging while muted).
- **On-Demand Voice Commands:** Ask *"VANIE kiska call hai"* or *"VANIE kiska message hai"* when you want caller/sender details; say *"VANIE pick call"*, *"VANIE disconnect call"*, *"VANIE mute call"*, or *"VANIE unmute call"* during ringing or active calls (`VanieCallReceiver`, `VanieTelephonyController`, `VanieNotificationService`).
- **WhatsApp & SMS Flows:** Draft messages with verbal confirmation (`"send it"` / `"bhej do"`), place WhatsApp calls, or reply directly to notifications.

### 🧠 Hybrid Offline + Optional Online AI Brain
- **On-Device Brain:** Embedded Chaquopy engine ([`VANIE_ENHANCED.py`](app/src/main/python/VANIE_ENHANCED.py)) paired with [`VanieQueryUnderstanding.kt`](app/src/main/java/com/vanie/ai/nlp/VanieQueryUnderstanding.kt) and [`VanieSelfLearningEngine.kt`](app/src/main/java/com/vanie/ai/brain/VanieSelfLearningEngine.kt).
- **Multi-Provider Online AI (Optional):** Bring your own API key (Gemini, OpenAI-compatible, etc.) via [`VanieOnlineApiClient.kt`](app/src/main/java/com/vanie/ai/api/VanieOnlineApiClient.kt) plus utility integrations in [`ToolerApiSuite.kt`](app/src/main/java/com/vanie/ai/api/ToolerApiSuite.kt).
- **Google Account & Cloud Backup:** Optional OAuth + Drive sync ([`VanieGoogleAuthManager.kt`](app/src/main/java/com/vanie/ai/cloud/VanieGoogleAuthManager.kt), [`VanieGoogleCloudSyncClient.kt`](app/src/main/java/com/vanie/ai/cloud/VanieGoogleCloudSyncClient.kt)) for profile and chat history.

### 🔄 Verified Self-Updating APK Pipeline & Local API
- **GitHub In-App Updater ([`VanieAppUpdater.kt`](app/src/main/java/com/vanie/ai/update/VanieAppUpdater.kt)):** Resolves commits via GitHub REST + Atom feed fallback, verifies package ID, signing certificate, and Git Blob SHA-1 checksums, supports paused/resumable `Range` downloads with speed (`MB/s`) & ETA, and triggers `PackageInstaller` replacement.
- **Local Control Server ([`VanieLocalControlServer.kt`](app/src/main/java/com/vanie/ai/control/VanieLocalControlServer.kt)):** Opt-in authenticated HTTP control server (`127.0.0.1:8765`) secured by a generated Bearer token (`VanieAutomationConfig`).

---

## 📦 Quick Start (Install Pre-Built APK)

1. Download the latest verified APK directly from this repository:
   - Path: [`app/build/outputs/apk/debug/app-debug.apk`](app/build/outputs/apk/debug/app-debug.apk)
   - Direct Raw URL: `https://raw.githubusercontent.com/AyushHarinkhede/VANIE/main/app/build/outputs/apk/debug/app-debug.apk`
2. Transfer or open the file on an **Android 8.0+ (API 26+)** device (`arm64-v8a` or `armeabi-v7a`) and allow *"Install unknown apps"* when prompted.
3. Grant microphone, contacts/phone, accessibility, and notification access as needed from the Menu sheet to unlock voice, call, and UI automation features.
4. For future updates, open **Menu → App Update** (or ask `"VANIE check update"` / `"update VANIE"`) to fetch and replace with the newest build automatically.

---

## 💬 Usage Examples

| Category | Example Prompt / Voice Command | What VANIE Does |
| :--- | :--- | :--- |
| **Hardware** | `"Turn on torch"` / `"Set brightness to 45%"` | Toggles camera flash or adjusts system screen brightness |
| **Multi-Step Live** | `"Turn on DND and mute volume"` | Executes each step sequentially with live feedback |
| **Routines** | `"Activate Focus mode"` / `"Sleep mode"` | Applies pre-configured DND, brightness, and audio profile steps |
| **Incoming Call** | `"VANIE kiska call hai"` / `"VANIE pick call"` | Speaks caller name only when asked, or answers/mutes/disconnects |
| **Messaging** | `"WhatsApp Rahul saying On my way"` | Composes or dispatches WhatsApp/SMS with optional confirmation |
| **App Automation** | `"Open Settings and tap Battery"` | Launches Settings and performs Accessibility tap actions |
| **Self-Update** | `"Check update"` / `"Update VANIE app"` | Opens the Liquid Glass Update modal and checks/downloads GitHub APK |
| **Diagnostics** | `"System report"` | Reports OS/OEM skin, permissions, background service, and local API status |

---

## 🏗️ Architecture

```text
VANIE/
├── app/
│   ├── build.gradle.kts                       # Android SDK 34, minSdk 26, Chaquopy 3.11, Compose M3
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── assets/                        # vanie_dataset.json, SVG logo assets
│       │   ├── python/VANIE_ENHANCED.py       # Embedded Chaquopy NLP & response brain
│       │   └── java/com/vanie/ai/
│       │       ├── MainActivity.kt            # Compose host, TTS/STT lifecycle & action dispatch
│       │       ├── VanieApplication.kt        # Application bootstrap
│       │       ├── accessibility/             # UI automation gestures, node search & screen reader
│       │       ├── api/                       # Multi-provider AI client & Tooler APIs
│       │       ├── brain/                     # Agent orchestrator & self-learning store
│       │       ├── cloud/                     # Google OAuth & Drive chat backup sync
│       │       ├── control/                   # Device controller, live runner, local HTTP API, config
│       │       ├── nlp/                       # Kotlin NLP engine & query understanding guardrails
│       │       ├── notification/              # Notification listener, sender lookup & reply actions
│       │       ├── python/                    # Chaquopy JNI bridge
│       │       ├── receiver/                  # Call state & boot/update restore receivers
│       │       ├── service/                   # Always-on background voice service
│       │       ├── telephony/                 # Direct dial, call control, SMS & drafts
│       │       ├── ui/                        # Liquid Glass ChatScreen, VanieSheets, theme & branding
│       │       ├── update/                    # VanieAppUpdater (GitHub commit/blob verified OTA)
│       │       └── util/                      # Transcript processor, TTS, haptics, chat storage
│       └── test/java/com/vanie/ai/
│           └── VanieCoreUnitTest.kt           # Unit test suite
├── .github/                                   # PR & issue templates
├── .gitignore
├── LICENSE
└── README.md
```

---

## 🛠️ Build from Source

### Prerequisites
- **Android Studio** (Hedgehog / Iguana / Ladybug or newer) with **Android SDK 34** and **JDK 17** (Android Studio's bundled JBR works cleanly).
- Internet connection on first Gradle sync for Jetpack Compose, Vosk, and Chaquopy dependencies.

### CLI Build & Unit Tests

```bash
git clone https://github.com/AyushHarinkhede/VANIE.git
cd VANIE
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

- Built APK output: [`app/build/outputs/apk/debug/app-debug.apk`](app/build/outputs/apk/debug/app-debug.apk)
- Test results XML: `app/build/test-results/testDebugUnitTest/`

> **Windows tip:** If you clone into a folder containing non-ASCII or emoji characters (e.g., `VANIE👾`), Java/Gradle classpath URL decoding can fail on Windows. Clone into an ASCII path such as `C:\dev\VANIE` or map the workspace temporarily with `subst V: <repo-path>` before running Gradle.

---

## 🤝 Contributing

Contributions, bug reports, and feature ideas are welcome!

1. **Fork** this repository and create a feature/fix branch from `main` (e.g., `feat/voice-shortcut` or `fix/updater-retry`).
2. Follow clean, cohesive Kotlin & Compose patterns and keep existing privacy/offline safeguards intact.
3. Add or update unit tests in [`VanieCoreUnitTest.kt`](app/src/test/java/com/vanie/ai/VanieCoreUnitTest.kt) for logic changes.
4. Run unit tests and verify a clean debug build (`./gradlew :app:testDebugUnitTest :app:assembleDebug`).
5. Open a Pull Request using the [PR template](.github/PULL_REQUEST_TEMPLATE.md).

---

## 📜 License & Author

Released under the [MIT License](LICENSE).

- **Author:** Ayush Harinkhede ([GitHub](https://github.com/AyushHarinkhede) • [ayushharinkhere2005@gmail.com](mailto:ayushharinkhere2005@gmail.com))
