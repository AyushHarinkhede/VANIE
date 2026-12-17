<div align="center">

<img src="VANIE.png" alt="VANIE Logo" width="128" />

# VANIE — Virtual Agent of Neural Integrated Engine

**Privacy-first, offline-capable Android AI Voice Assistant & Live Device Controller with Multi-Provider AI, Web Search Grounding, and 15+ Zero-Key Live Internet APIs — built with Kotlin, Jetpack Compose, Vosk STT, and embedded Python 3.11 (Chaquopy).**

[![Platform](https://img.shields.io/badge/Android-API%2026%2B%20(Oreo%E2%80%9314)-3DDC84?logo=android&logoColor=white)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin-Android%20Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)](app/build.gradle.kts)
[![Embedded Python](https://img.shields.io/badge/Chaquopy-Python%203.11-3776AB?logo=python&logoColor=white)](app/src/main/python/VANIE_ENHANCED.py)
[![Latest APK](https://img.shields.io/badge/APK-v3.6.1%20(Build%209)-6D28D9?logo=github&logoColor=white)](VANIE.apk)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

[Quick Start APK](#-quick-start-install-pre-built-apk) • [Key Features](#-key-features) • [Usage Examples](#-usage-examples) • [Architecture](#%EF%B8%8F-architecture) • [Build from Source](#-build-from-source) • [Contributing](#-contributing)

</div>

---

## Why VANIE?

Most mobile assistants lock basic system control behind cloud round-trips, give stale answers without real-time web facts, or break completely offline. **VANIE** runs its core intent classifier, NLU, speech pipeline, and Android system controls directly on-device—and seamlessly upgrades into a live internet-grounded AI when online:

- **Zero-latency offline device control** backed by embedded **Python 3.11** + **Kotlin NLP** + **Vosk** speech recognition.
- **Always-on background (`"VANIE ..."`) voice control** for hands-free incoming call handling, notifications, multi-step UI automation, and hardware toggles—silent by default unless you ask.
- **Varied Bilingual Offline Daily Chat (`VanieOfflineChatEngine`):** Natural English & Hinglish everyday conversations (`22` casual topics) with a rolling anti-repeat memory so back-to-back replies stay fresh offline.
- **Continuous Hands-Free Voice Conversation & Live Visualizer:** Activate voice chat once to keep listening across follow-up turns & device commands until stopped manually or via farewell/done cues (`"bye"`, `"thanks"`, `"ab ho gaya"`, `"stop listening"`), paired with a distraction-free dual-color waveform and word-synced equalizer button (`Coral-Rose` for user speech, `Aqua-Cyan` for VANIE replies).
- **11 AI Providers + Live Internet Grounding:** Bring your own key for Gemini, OpenAI, Groq, OpenRouter, Claude, Perplexity, DeepSeek, Mistral, Cerebras, xAI Grok, or any Custom OpenAI endpoint—automatically enriched with live web search and real-time API facts.
- **15+ Zero-Key Live Internet APIs:** Works out of the box with no API key required for live news, crypto prices, weather & AQI, currency FX, country info, world time, translation, recipes, books, movies/anime, research papers, ISS tracking, and webpage reading.
- **Built-in self-updating APK engine** (`VanieAppUpdater`) tracking [`VANIE.apk`](VANIE.apk) and [`app/build/outputs/apk/debug/app-debug.apk`](app/build/outputs/apk/debug/app-debug.apk) across `master` and `main` with Git Blob SHA-1 verification and resumable HTTP downloads.

---

## ✨ Key Features

### 📱 Hands-Free Live Device Control & Screen Automation
- **Hardware & System Toggles:** Flashlight/torch, Wi-Fi, Bluetooth, Mobile Data, Location/GPS, Hotspot, Airplane Mode, Dark Mode, Battery Saver, Auto-Brightness, Auto-Rotate, DND, Ring/Vibrate/Silent profiles, screen brightness, volume & mute, alarms, timers, and stopwatches (`VanieDeviceController`, `VanieSystemControlApi`).
- **Accessibility Live Screen Control:** Toggle on-screen switches with state awareness (`toggleSwitchByLabel`, `scrollToAndToggle`, Quick Settings live tiles), tap numbered controls (`tap option 2`), type into targeted fields (`type hello in search`), long-press, scroll, swipe, go Back/Home/Recents, take screenshots, lock screen, and read screen controls (`VanieAccessibilityService`).
- **Direct Settings Launcher:** Jump directly to Android Settings screens by name (`NFC`, `Developer Options`, `Night Light`, `Display`, `Sound`, `Battery Saver`, `Apps`, `Privacy`, `Storage`, `VPN`, `Cast`, `Language`, and more).
- **Multi-Step Compound Execution & Routines:** Run ordered action chains (e.g., Focus, Sleep, Driving, and Meeting presets, or arbitrary compound voice/chat instructions) step-by-step via `VanieLiveControlRunner`.
- **Continuous Foreground & Background Voice:** Stay hands-free across multi-turn foreground voice chats (ending cleanly on manual stop or `"bye"` / `"thanks"` / `"ab ho gaya"`) plus always-on `"VANIE ..."` background wake-word service (`VanieVoiceService`) with boot/update auto-restore (`VanieBootReceiver`).

### 📞 Silent-First Call & Message Voice Control
- **No Unwanted Interruptions:** Incoming calls and notifications stay quiet by default (no repetitive caller nagging while muted).
- **On-Demand Voice Commands:** Ask *"VANIE kiska call hai"* or *"VANIE kiska message hai"* when you want caller/sender details; say *"VANIE pick call"*, *"VANIE disconnect call"*, *"VANIE mute call"*, or *"VANIE unmute call"* during ringing or active calls (`VanieCallReceiver`, `VanieTelephonyController`, `VanieNotificationService`).
- **WhatsApp & SMS Flows:** Draft messages with verbal confirmation (`"send it"` / `"bhej do"`), place WhatsApp calls, or reply directly to notifications.

### 🧠 Hybrid AI Brain, Web Search & Live Internet Knowledge
- **On-Device Brain:** Embedded Chaquopy engine ([`VANIE_ENHANCED.py`](app/src/main/python/VANIE_ENHANCED.py)) paired with [`VanieOfflineChatEngine.kt`](app/src/main/java/com/vanie/ai/brain/VanieOfflineChatEngine.kt), [`VanieQueryUnderstanding.kt`](app/src/main/java/com/vanie/ai/nlp/VanieQueryUnderstanding.kt), and [`VanieSelfLearningEngine.kt`](app/src/main/java/com/vanie/ai/brain/VanieSelfLearningEngine.kt).
- **Multi-Provider Online AI ([`VanieOnlineApiClient.kt`](app/src/main/java/com/vanie/ai/api/VanieOnlineApiClient.kt)):** Supports Google Gemini, OpenAI, Groq, OpenRouter, Anthropic Claude, Perplexity (with citations), DeepSeek, Mistral, Cerebras, xAI Grok, and Custom endpoints.
- **Live Internet Grounding & Search ([`VanieAgentOrchestrator.kt`](app/src/main/java/com/vanie/ai/brain/VanieAgentOrchestrator.kt)):** Automatically grounds factual and current-events AI prompts using **Tavily**, **Serper (Google Search)**, **Brave Search**, or VANIE's zero-key **Multi-Source Web Aggregator** (Google News RSS, Wikipedia EN/HI, Wikidata, DuckDuckGo Instant + Infobox, and OpenAlex).
- **Zero-Key Live Internet Suite ([`VanieExtendedApis.kt`](app/src/main/java/com/vanie/ai/api/VanieExtendedApis.kt), [`ToolerApiSuite.kt`](app/src/main/java/com/vanie/ai/api/ToolerApiSuite.kt)):**
  - **News & Current Affairs:** Google News RSS, BBC World RSS, HackerNews, and Spaceflight News API.
  - **Markets & Telemetry:** Open-Meteo Weather + AQI, Open Exchange Rates (with offline FX cache), CoinGecko + Coinbase Crypto rates (USD/INR), Cloudflare Speed Test, and IP/DNS diagnostics.
  - **Knowledge & Utilities:** REST Countries v3.1, World Timezone clock, Nager.Date Public Holidays, MyMemory Translation (20 languages), Free Dictionary + Datamuse synonyms/antonyms, TheMealDB Recipes, OpenFoodFacts nutrition & barcode/ISBN lookup, OpenLibrary Books, TVMaze / Jikan Anime / iTunes Media, OpenAlex + arXiv Research Papers, Live ISS coordinates, Wikimedia On-This-Day, GitHub/PyPI/npm lookup, and Jina Webpage Reader.
- **Google Account & Cloud Backup:** Optional OAuth + Drive sync ([`VanieGoogleAuthManager.kt`](app/src/main/java/com/vanie/ai/cloud/VanieGoogleAuthManager.kt), [`VanieGoogleCloudSyncClient.kt`](app/src/main/java/com/vanie/ai/cloud/VanieGoogleCloudSyncClient.kt)) for profile and chat history.

### 🔄 Verified Self-Updating APK Pipeline & Local API
- **GitHub In-App Updater ([`VanieAppUpdater.kt`](app/src/main/java/com/vanie/ai/update/VanieAppUpdater.kt)):** Resolves commits across `master` and `main` via GitHub REST + Atom feed fallback, verifies package ID, signing certificate, and Git Blob SHA-1 checksums, supports paused/resumable `Range` downloads with speed (`MB/s`) & ETA, and triggers `PackageInstaller` replacement.
- **Local Control Server ([`VanieLocalControlServer.kt`](app/src/main/java/com/vanie/ai/control/VanieLocalControlServer.kt)):** Opt-in authenticated HTTP control server (`127.0.0.1:8765`) secured by a generated Bearer token (`VanieAutomationConfig`).

---

## 📦 Quick Start (Install Pre-Built APK)

1. Download the latest verified APK directly from the repository root or build outputs:
   - Root APK: [`VANIE.apk`](VANIE.apk)
   - Build Output Path: [`app/build/outputs/apk/debug/app-debug.apk`](app/build/outputs/apk/debug/app-debug.apk)
   - Direct Raw URL: `https://raw.githubusercontent.com/AyushHarinkhede/VANIE/master/VANIE.apk`
2. Transfer or open the file on an **Android 8.0+ (API 26+)** device (`arm64-v8a` or `armeabi-v7a`) and allow *"Install unknown apps"* when prompted.
3. Grant microphone, contacts/phone, accessibility, and notification access as needed from the Menu sheet to unlock voice, call, and UI automation features.
4. *(Optional)* Open **Menu → Choose AI** or **Internet Info & Live APIs** to configure an AI provider or optional web search key—or use all zero-key internet tools right away.
5. For future updates, open **Menu → App Update** (or ask `"VANIE check update"` / `"update VANIE"`) to fetch and replace with the newest build automatically.

---

## 💬 Usage Examples

| Category | Example Prompt / Voice Command | What VANIE Does |
| :--- | :--- | :--- |
| **Hardware & Settings** | `"Turn on torch"` / `"Dark mode on"` / `"Open NFC settings"` | Toggles hardware/system switches live or opens the exact Settings screen |
| **Live Screen UI** | `"Read screen"` / `"Tap option 2"` / `"Toggle auto sync switch"` | Lists toggles with `[ON]`/`[OFF]` states, clicks indexed controls, or flips switches |
| **Continuous Voice** | Tap Mic -> chat/commands -> `"Thanks"` or `"Ab ho gaya"` | Keeps listening turn-after-turn until stopped or closed with a final greeting |
| **Offline Daily Chat** | `"Bore ho raha hoon"` / `"Khana khaya?"` / `"Thak gaya"` | Replies naturally in varied Hinglish/English without repeating back-to-back |
| **Multi-Step Live** | `"Turn on DND and mute volume"` | Executes each step sequentially with live feedback |
| **Routines** | `"Activate Focus mode"` / `"Sleep mode"` | Applies pre-configured DND, brightness, and audio profile steps |
| **Live News & Web** | `"Latest news today"` / `"Summarize https://kotlinlang.org"` | Fetches live Google/Spaceflight news or reads webpage summaries |
| **Crypto, FX & Weather** | `"Bitcoin price in INR"` / `"100 USD to INR"` / `"Weather in Delhi"` | Queries CoinGecko/Coinbase, live FX rates, and Open-Meteo + AQI |
| **Knowledge & Tools** | `"Population of Japan"` / `"Translate Good morning to Hindi"` / `"Pasta recipe"` | Resolves REST Countries, MyMemory translation, or TheMealDB recipes |
| **Incoming Call** | `"VANIE kiska call hai"` / `"VANIE pick call"` | Speaks caller name only when asked, or answers/mutes/disconnects |
| **Messaging** | `"WhatsApp Rahul saying On my way"` | Composes or dispatches WhatsApp/SMS with optional confirmation |
| **App Automation** | `"Open Settings and tap Battery"` | Launches Settings and performs Accessibility tap actions |
| **Self-Update** | `"Check update"` / `"Update VANIE app"` | Opens the Liquid Glass Update modal and checks/downloads GitHub APK |
| **Diagnostics** | `"System report"` | Reports OS/OEM skin, permissions, background service, and local API status |

---

## 🏗️ Architecture

```text
VANIE/
├── VANIE.apk                                  # Ready-to-install pre-built APK (v3.6.1 Build 9)
├── app/
│   ├── build.gradle.kts                       # Android SDK 34, minSdk 26, Chaquopy 3.11, Compose M3
│   ├── build/outputs/apk/debug/app-debug.apk  # Synced debug APK for Gradle & VanieAppUpdater
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── assets/                        # vanie_dataset.json, SVG logo assets
│       │   ├── python/VANIE_ENHANCED.py       # Embedded Chaquopy NLP & response brain
│       │   └── java/com/vanie/ai/
│       │       ├── MainActivity.kt            # Compose host, TTS/STT lifecycle & action dispatch
│       │       ├── VanieApplication.kt        # Application bootstrap
│       │       ├── accessibility/             # UI automation gestures, node search & screen reader
│       │       ├── api/                       # Multi-provider AI, Web Search, Tooler & Extended Internet APIs
│       │       ├── brain/                     # Orchestrator (web grounding), offline daily chat & learning store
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
│       │       └── util/                      # Transcript processor, TTS, haptics, suggestion engine, formatter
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

- Built APK outputs: [`app/build/outputs/apk/debug/app-debug.apk`](app/build/outputs/apk/debug/app-debug.apk) and [`VANIE.apk`](VANIE.apk)
- Test results XML: `app/build/test-results/testDebugUnitTest/`

> **Windows tip:** If you clone into a folder containing non-ASCII or emoji characters (e.g., `VANIE👾`), Java/Gradle classpath URL decoding can fail on Windows. Clone into an ASCII path such as `C:\dev\VANIE` or map the workspace temporarily with `subst V: <repo-path>` before running Gradle.

---

## 🤝 Contributing

Contributions, bug reports, and feature ideas are welcome!

1. **Fork** this repository and create a feature/fix branch from `master` (e.g., `feat/voice-shortcut` or `fix/updater-retry`).
2. Follow clean, cohesive Kotlin & Compose patterns and keep existing privacy/offline safeguards intact.
3. Add or update unit tests in [`VanieCoreUnitTest.kt`](app/src/test/java/com/vanie/ai/VanieCoreUnitTest.kt) for logic changes.
4. Run unit tests and verify a clean debug build (`./gradlew :app:testDebugUnitTest :app:assembleDebug`).
5. Open a Pull Request using the [PR template](.github/PULL_REQUEST_TEMPLATE.md).

---

## 📜 License & Author

Released under the [MIT License](LICENSE).

- **Author:** Ayush Harinkhede ([GitHub](https://github.com/AyushHarinkhede) • [ayushharinkhere2005@gmail.com](mailto:ayushharinkhere2005@gmail.com))
