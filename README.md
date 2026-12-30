# ZENO — Personal Android AI Assistant

Native Kotlin + Jetpack Compose AI assistant built for Samsung Android phones.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the complete architecture and [docs/GITHUB_UPDATES.md](docs/GITHUB_UPDATES.md) for automated GitHub Releases OTA updates.

## Status: v0.4.0 — Phases 0–6 Implemented

- **Design & 3D AI Globe:** Official ZENO cosmic blue-violet theme, adaptive launcher icons, glassmorphic cards, offline WebGL 3D neural AI globe on Home & bottom-of-screen power/side-button overlay.
- **Voice & JARVIS Profile:** British English male `en-GB` voice ranking, pitch/pace Voice Studio, Malayalam script auto-switch, and live `WakeWordForegroundService` (`"Hey ZENO"` VAD + Smart Power Profiles).
- **Hybrid AI Router:** Tier 0 fast rules (EN/Malayalam/Manglish) → Tier 1 built-in `LocalIntentClassifier` (offline math, units, memory Q&A, greetings) + `LocalModelManager` (Qwen 2.5 / Gemma 3 / Whisper Tiny downloads) → Tier 2 Gemini API function calling.
- **Advanced Control (2 flavors):**
  - `standard`: Play-Protect-safe APK (no Accessibility/Notification Listener/`CALL_PHONE`/`REQUEST_INSTALL_PACKAGES`).
  - `advanced`: Full Phase 3 `NotificationListenerService` + `AccessibilityService` + direct `CALL_PHONE` + in-app APK installer (install via USB/ADB).
- **Dashboard, Memory & Scheduled Automations:** Live Open-Meteo weather (no key needed), Calendar next-event card, AI tier usage counters, proactive `briefing.now` command, Memory edit-in-place & JSON backup export, AlarmManager daily scheduled routines with boot re-arming, and automated GitHub Releases OTA updater.

## Automated Releases (GitHub Actions)
- **Standard Update Feed:** `https://github.com/MUHAMMED-SHIYAS-M/ZENO/releases/download/latest/version-standard.json`
- **Advanced Update Feed:** `https://github.com/MUHAMMED-SHIYAS-M/ZENO/releases/download/latest/version-advanced.json`
