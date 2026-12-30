# ZENO — Personal Android AI Assistant

Native Kotlin + Jetpack Compose AI assistant built for Samsung Android phones.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the complete architecture and phased roadmap.

## Status: Phase 0–3 Implemented (MVP + JARVIS Voice + Advanced Control)

Implemented in this initial build:
- **Design System:** Deep midnight navy (`#050B18`), electric cyan (`#00E5FF`), glassmorphic cards, animated voice-reactive ZENO Orb, and 5-tab navigation (Home, Chat, Memory, Automations, Settings).
- **Voice Interface:** Android `SpeechRecognizer` (`en-IN` / `ml-IN` with live RMS orb reactivity) + Android `TextToSpeech` (with offline Malayalam voice pack check).
- **Hybrid AI Router:**
  - **Tier 0 (Offline Rules):** Sub-50ms deterministic parser supporting English & Manglish commands (open apps, torch, volume, brightness, alarms, timers, calls, SMS drafts, maps navigation, battery/device status, memory).
  - **Tier 1 (Local LLM Slot):** Clean `LocalAiProvider` interface ready for Phase 5 `llama.cpp` / LiteRT integration (NDK `28.2` + CMake `3.22.1`).
  - **Tier 2 (Cloud AI):** Gemini API REST client with native function calling generated from `ToolRegistry` and multi-turn tool result loops.
- **Safety Gate & Advanced Control Foundation:** Typed `ZenoTool` contract with `LOW` / `MEDIUM` / `HIGH` / `CRITICAL` risk levels, spoken + visual confirmation cards for calls/SMS, OTP/card redactor, and Quick Settings Tile entry point.
- **Persistence:** SQLite database with FTS-ready tables for Memory, Chat History, Activity Logs, and Automations; Android Keystore AES-GCM encrypted storage for the Gemini API key.

## Build & Install

Open `d:\ZENO` in Android Studio and click **Run**, or build via CLI:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "D:\Android\Sdk"
& "$env:USERPROFILE\.gradle\wrapper\dists\gradle-9.5.0-all\aca6g93cdtcf0oapcfka748qh\gradle-9.5.0\bin\gradle.bat" assembleDebug
D:\Android\Sdk\platform-tools\adb.exe install -r app\build\outputs\apk\debug\app-debug.apk
```

You can also run `gradle wrapper` once if you want a local `gradlew.bat` checked into the repo.
