# ZENO — Personal Android AI Assistant

Native Kotlin + Jetpack Compose AI assistant built for Samsung Android phones.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the complete architecture and [docs/GITHUB_UPDATES.md](docs/GITHUB_UPDATES.md) for automated GitHub Releases OTA updates.

## Status: v0.7.0 — All Phases (0–6) Feature-Complete

- **Design & Holographic Orb:** Official ZENO cosmic blue-violet theme, adaptive launcher icons, Home Screen App Widget (`ZenoOrbWidgetProvider`), and the exact Stitch Holographic Glass-Plasma AI Orb running natively via GLES 2.0 `TextureView` on Home & bottom-of-screen power/side-button overlay.
- **Voice & Persona:** Deep, mature, calm cinematic male voice (`Shadow · Deep Male`, locked single voice, dramatic pauses), Malayalam script auto-switch, follow-up conversation listening, `System Mic` fallback, and live `WakeWordForegroundService` (`"Hey ZENO"` VAD + Smart Power Profiles).
- **Hybrid AI Router:** Tier 0 fast rules (EN/Malayalam/Manglish, media, calendar, settings panels, web search, news, briefing) → Tier 1 `LocalIntentClassifier` (offline math, %, unit conversions, memory Q&A, greetings) + `LocalModelManager` (Qwen 2.5 / Gemma 3 / Whisper Tiny downloads) → Tier 2 Gemini API function calling + document summarizer (`.txt`/`.md`/`.json` picker in Chat).
- **Advanced Control (2 flavors):**
  - `standard`: Play-Protect-safe APK (no Accessibility/Notification Listener/`CALL_PHONE`/`QUERY_ALL_PACKAGES`/`REQUEST_INSTALL_PACKAGES`).
  - `advanced`: Full Phase 3 `NotificationListenerService` + `AccessibilityService` + direct `CALL_PHONE` + in-app APK installer (install via USB/ADB).
- **Dashboard, Memory, Security & Automations:** Live Open-Meteo weather, Google News RSS headlines, Calendar next-event card, AI tier usage counters, `BiometricPrompt` gate for clearing all memory, Memory add/edit/pin/delete/export/import JSON, interactive Sensitive App Denylist editor, Samsung One UI setup wizard, AlarmManager daily scheduled routines with boot re-arming, and automated GitHub Releases OTA updater.

## Automated Releases (GitHub Actions)
- **Standard Update Feed:** `https://github.com/MUHAMMED-SHIYAS-M/ZENO/releases/download/latest/version-standard.json`
- **Advanced Update Feed:** `https://github.com/MUHAMMED-SHIYAS-M/ZENO/releases/download/latest/version-advanced.json`
