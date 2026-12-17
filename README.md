<div align="center">

<img src="VANIE.png" alt="VANIE Logo" width="128" />

# VANIE — Virtual Agent of Neural Integrated Engine

**A privacy-minded Android assistant that pairs on-device chat and voice with practical device controls, optional online AI, and an in-app APK updater.** Built with Kotlin, Jetpack Compose, Vosk speech recognition, and embedded Python.

[![Stars](https://img.shields.io/github/stars/AyushHarinkhede/VANIE?style=flat-square)](https://github.com/AyushHarinkhede/VANIE/stargazers)
[![Forks](https://img.shields.io/github/forks/AyushHarinkhede/VANIE?style=flat-square)](https://github.com/AyushHarinkhede/VANIE/forks)
[![Latest commit](https://img.shields.io/github/last-commit/AyushHarinkhede/VANIE/main?style=flat-square)](https://github.com/AyushHarinkhede/VANIE/commits/main)
[![Android API 26+](https://img.shields.io/badge/Android-API%2026%2B-3DDC84?logo=android&logoColor=white)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)](app/build.gradle.kts)
[![Download APK](https://img.shields.io/badge/Download-v3.7.1%20(Build%2011)-6D28D9?logo=android&logoColor=white)](https://github.com/AyushHarinkhede/VANIE/raw/main/VANIE.apk)
[![License](https://img.shields.io/github/license/AyushHarinkhede/VANIE?style=flat-square)](LICENSE)

> **Install:** [Download `VANIE.apk`](https://github.com/AyushHarinkhede/VANIE/raw/main/VANIE.apk) • **Source:** [Browse the app](app/src/main/java/com/vanie/ai)

[Quick Start APK](#-quick-start-install-pre-built-apk) • [Key Features](#-key-features) • [Usage Examples](#-usage-examples) • [Architecture](#%EF%B8%8F-architecture) • [Build from Source](#-build-from-source) • [Contributing](#-contributing)

</div>

---

## Why VANIE?

Most mobile assistants lock basic system control behind cloud round-trips, give stale answers without real-time web facts, or break completely offline. **VANIE** runs its core intent classifier, NLU, speech pipeline, and Android system controls directly on-device—and seamlessly upgrades into a live internet-grounded AI when online:

- **Zero-latency offline device & deep in-app voice control** backed by embedded **Python 3.11** + **Kotlin NLP** + **Android Accessibility & System APIs**—control toggles, search bars, buttons, and forms inside any open app by voice or number.
- **Smart Offline + API Contact Disambiguation & Confirmation (`VanieContactMatcher`):** Phonetic + fuzzy offline contact lookup that asks `Yes` / `Agree` before calling or messaging, and guides you with numbered options when similar or duplicate contacts match.
- **Floating Live Voice Bubble Overlay (`VanieFloatingBubbleService`):** Minimize VANIE into background RAM and keep an animated, draggable overlay orb running live across YouTube, Settings, WhatsApp, or any app.
- **Active & Incoming Call `"Hey VANIE"` Voice Control (`VanieVoiceService`):** Responsive during ringing *and* ongoing calls—ask caller details, toggle speakerphone/mute, or switch device modes hands-free.
- **Varied Bilingual Offline Daily Chat (`VanieOfflineChatEngine`):** Natural English & Hinglish everyday conversations (`22` casual topics) with rolling anti-repeat memory so back-to-back replies stay fresh offline.
- **Continuous Hands-Free Voice Conversation & Dual-Color Visualizer:** Keep talking across multi-turn commands until stopped manually or via farewell/done cues (`"bye"`, `"thanks"`, `"ab ho gaya"`), paired with Coral-Rose (user speech) & Aqua-Cyan (VANIE TTS) reactive waveforms.
- **11 AI Providers + Live Internet Grounding & 15+ Zero-Key APIs:** Bring your own key for Gemini, OpenAI, Groq, OpenRouter, Claude, Perplexity, DeepSeek, Mistral, Cerebras, xAI Grok, or Custom OpenAI endpoints—plus 15+ zero-key live internet APIs out of the box.
- **GitHub APK Updater (`VanieAppUpdater`):** Checks the published APK against GitHub source metadata, verifies the package signature and file checksum, resumes interrupted downloads, and supports Android's package installer with a `FileProvider` fallback.

---

## ✨ Key Features

### 📱 Hands-Free Live Device Control & Screen Automation
- **Hardware & System Toggles:** Flashlight/torch, Wi-Fi, Bluetooth, Mobile Data, Location/GPS, Hotspot, Airplane Mode, Dark Mode, Battery Saver, Auto-Brightness, Auto-Rotate, DND, Ring/Vibrate/Silent profiles, screen brightness, volume & mute, alarms, timers, and stopwatches (`VanieDeviceController`, `VanieSystemControlApi`).
- **Deep In-App & Accessibility Live Screen Control:** Open any app and drive its UI completely by voice—search inside the active app (`searchInCurrentApp`), tap items by label or spoken number/ordinal (`tap option 2`, `dusra`), type into targeted fields, submit/clear inputs, scroll to top, flip on-screen switches with `[ON]`/`[OFF]` inspection (`toggleSwitchByLabel`, `scrollToAndToggle`, Quick Settings live tiles), long-press, swipe, take screenshots, lock screen, and read visible screen controls (`VanieAccessibilityService`).
- **Floating Live Voice Bubble (Background RAM Mode):** Switch VANIE to background RAM while continuous voice is active to hover a draggable, dual-color pulsing overlay orb over any app until closed manually or by voice (`VanieFloatingBubbleService`).
- **Direct Settings Launcher:** Jump directly to Android Settings screens by name (`NFC`, `Developer Options`, `Night Light`, `Overlay / Display Over Apps`, `Display`, `Sound`, `Battery Saver`, `Apps`, `Privacy`, `Storage`, `VPN`, `Cast`, `Language`, and more).
- **Multi-Step Compound Execution & Routines:** Run ordered action chains (e.g., `"Open YouTube and search lo-fi"`, Focus/Sleep/Driving/Meeting presets) step-by-step via `VanieLiveControlRunner`.
- **Continuous Foreground & Background Voice:** Stay hands-free across multi-turn foreground chats (`"bye"` / `"thanks"` / `"ab ho gaya"` exit) plus always-on `"Hey VANIE ..."` wake-word detection (`VanieVoiceService`) with boot/update auto-restore (`VanieBootReceiver`).

### 📞 Smart Contact Calling, Messaging & In-Call Voice Control
- **Offline + API Contact Disambiguation & Confirmation ([`VanieContactMatcher.kt`](app/src/main/java/com/vanie/ai/telephony/VanieContactMatcher.kt)):** Phonetic (`consonantSkeleton`) + fuzzy Levenshtein matching resolves spoken names cleanly offline (and via `POST /api/contacts/search`), announces exact matches and waits for explicit `Yes` / `Agree` (or `No` / `Disagree` / `Cancel`) confirmation before placing a call or sending WhatsApp/SMS—or lists numbered candidates when multiple/duplicate contacts match.
- **Active & Incoming Call Voice Commands:** Ringing calls stay silent by default (`VanieCallReceiver`); during both incoming ringing and live active calls, say *"Hey VANIE ..."* to open an interactive hands-free window for speakerphone (`"put on speaker"`), mute/unmute, audio/DND modes, caller checks, or picking up/disconnecting calls (`VanieTelephonyController`, `VanieVoiceService`).
- **WhatsApp, SMS & Notifications:** Guided draft capture (`AWAITING_MESSAGE_BODY`), `Yes`/`Agree` send confirmation, WhatsApp calls, and on-demand notification reading/replies (`VanieNotificationService`).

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
- **GitHub In-App Updater ([`VanieAppUpdater.kt`](app/src/main/java/com/vanie/ai/update/VanieAppUpdater.kt)):** Checks the latest main-branch APK, verifies package ID, signing certificate, and Git Blob SHA-1 checksum, resumes interrupted downloads, and supports Android's `PackageInstaller` with a `FileProvider` fallback.
- **Local Control Server ([`VanieLocalControlServer.kt`](app/src/main/java/com/vanie/ai/control/VanieLocalControlServer.kt)):** Opt-in authenticated HTTP control server (`127.0.0.1:8765`) secured by a generated Bearer token (`VanieAutomationConfig`), exposing `/api/action`, `/api/device`, `/api/contacts/search`, and `/api/pending`.

---

## 📦 Quick Start (Install Pre-Built APK)

1. Download the latest verified APK directly from the repository root or build outputs:
   - Root APK: [`VANIE.apk`](VANIE.apk)
   - Build Output Path: [`app/build/outputs/apk/debug/app-debug.apk`](app/build/outputs/apk/debug/app-debug.apk)
   - Direct Raw URL: `https://raw.githubusercontent.com/AyushHarinkhede/VANIE/main/VANIE.apk`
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
| **Deep In-App Control** | `"Open YouTube and search lo-fi"` -> `"Tap 2"` / `"Submit"` | Launches app, searches inside UI, taps numbered items, or submits/clears |
| **Floating Live Bubble** | Activate voice -> minimize app (or `"Start floating bubble"`) | Keeps live voice orb floating across background apps (`Display over apps`) |
| **Smart Call & Msg** | `"Call Rahul"` -> `"Second"` -> `"Yes"` / `"Agree"` | Matches contacts offline, disambiguates duplicates, confirms before dialing/sending |
| **Active & Ringing Call** | `"Hey VANIE put on speaker"` / `"Hey VANIE kiska call hai"` | Controls speakerphone/mute/modes or answers/rejects hands-free mid-call |
| **Self-Update** | `"Check update"` / `"Update VANIE app"` | Opens the Liquid Glass Update modal and checks/downloads GitHub APK |
| **Diagnostics** | `"System report"` | Reports OS/OEM skin, permissions, background service, and local API status |

---

## 🏗️ Architecture

```text
VANIE/
├── VANIE.apk                                  # Ready-to-install pre-built APK (v3.7.1 Build 11)
├── app/
│   ├── build.gradle.kts                       # Android SDK 34, minSdk 26, Chaquopy 3.11, Compose M3
│   ├── build/outputs/apk/debug/app-debug.apk  # Synced debug APK for Gradle & VanieAppUpdater
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── assets/                        # vanie_dataset.json, SVG logo assets
│       │   ├── python/VANIE_ENHANCED.py       # Embedded Chaquopy NLP & response brain
│       │   └── java/com/vanie/ai/
│       │       ├── MainActivity.kt            # Compose host, TTS/STT lifecycle & bubble handoff
│       │       ├── VanieApplication.kt        # Application bootstrap
│       │       ├── accessibility/             # UI automation gestures, in-app search & screen reader
│       │       ├── api/                       # Multi-provider AI, Web Search, Tooler & Extended Internet APIs
│       │       ├── brain/                     # Orchestrator (web grounding), offline daily chat & learning store
│       │       ├── cloud/                     # Google OAuth & Drive chat backup sync
│       │       ├── control/                   # Device controller, live runner, local HTTP API, config
│       │       ├── nlp/                       # Kotlin NLP engine & query understanding guardrails
│       │       ├── notification/              # Notification listener, sender lookup & reply actions
│       │       ├── python/                    # Chaquopy JNI bridge
│       │       ├── receiver/                  # Call state & boot/update restore receivers
│       │       ├── service/                   # Always-on voice service & Floating Live Bubble overlay
│       │       ├── telephony/                 # Offline contact matcher, pending confirmation, dial/SMS/WhatsApp
│       │       ├── ui/                        # Liquid Glass ChatScreen, VanieSheets, theme & branding
│       │       ├── update/                    # GitHub APK updater and installer flow
│       │       └── util/                      # Transcript processor, TTS, haptics, suggestion engine, formatter
│       └── test/java/com/vanie/ai/
│           └── VanieCoreUnitTest.kt           # Unit test suite (23 tests)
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

> **APK update note:** In-app updates use the APK committed at `app/build/outputs/apk/debug/app-debug.apk`. When publishing an app update, increment `versionCode` and `versionName`, rebuild the APK, and update both tracked APK files with the same signing key.

---

## 🤝 Contributing

Contributions, bug reports, and feature ideas are welcome!

1. **Fork** this repository and create a feature/fix branch from `main` (e.g., `feat/voice-shortcut` or `fix/updater-retry`).
2. Follow clean, cohesive Kotlin & Compose patterns and keep existing privacy/offline safeguards intact.
3. Add or update unit tests in [`VanieCoreUnitTest.kt`](app/src/test/java/com/vanie/ai/VanieCoreUnitTest.kt) for logic changes.
4. Run unit tests and verify a clean debug build (`./gradlew :app:testDebugUnitTest :app:assembleDebug`).
5. For app changes, publish an APK built from the same source and signed with the project's existing update key; see the APK checklist in the [PR template](.github/PULL_REQUEST_TEMPLATE.md).

---

## 📜 License & Author

Released under the [Apache License 2.0](LICENSE).

- **Author:** Ayush Harinkhede ([GitHub](https://github.com/AyushHarinkhede) • [ayushharinkhere2005@gmail.com](mailto:ayushharinkhere2005@gmail.com))
