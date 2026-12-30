# ZENO — Android Architecture & Development Roadmap

> **Configured preferences:** Activation: **Both** (wake word + manual/assistant button) · AI processing: **Hybrid** (local rules + on-device LLM + Gemini cloud) · Phone control: **Advanced** (Intents, Notification Listener, AccessibilityService, optional Shizuku bridge)  
> **Target platform:** Samsung Android (One UI, Android 14–16 / API 34–36), sideloaded personal native APK  
> **Detected local environment:** Android Studio (`AI-262.10968.63.2623.17128235`) with bundled JBR · SDK at `D:\Android\Sdk` (`platforms/android-35`, `android-36`, `build-tools/36.0.0`, `ndk/28.2.13676358`, `cmake/3.22.1`, `platform-tools/adb.exe`).

---

## 1. End-to-End System Architecture

ZENO is structured as an **event-driven action runtime**, not a chat wrapper. Every input (wake word, side button, Quick Settings tile, notification event, schedule trigger, or typed chat) enters the same `ZenoOrchestrator` pipeline.

```mermaid
flowchart TD
    subgraph ACT["1. Activation & Input Layer"]
        WW["Wake Word Engine\n(openWakeWord / Porcupine)\nFGS: microphone"]
        VIS["VoiceInteractionService\n(ROLE_ASSISTANT / Side Button)"]
        MAN["Manual Triggers\n(Orb Tap / QS Tile / Widget)"]
        TRG["Automation Triggers\n(WorkManager / Alarm / Event)"]
    end

    subgraph VOICE["2. Voice & Language Layer"]
        STT["STT Router\n(Android SpeechRecognizer\n/ Offline Whisper or Sherpa-ONNX)"]
        LANG["Language & Manglish Normalizer\n(en-IN / ml-IN / code-switch)"]
        TTS["TTS Engine\n(Android TTS + Offline ml-IN check)"]
    end

    subgraph CORE["3. Conversation & Hybrid AI Router"]
        CM["Conversation Manager\n(Rolling context + Memory recall)"]
        ROUTER["Hybrid AI Router\n(Connectivity · Latency · Privacy · Complexity)"]
        T0["Tier 0: Local Rules\nRegex / Fuzzy / Keyword\n(<50 ms, offline)"]
        T1["Tier 1: Local Small LLM\nllama.cpp / LiteRT\n(Offline, private)"]
        T2["Tier 2: Cloud AI\nGemini API Function Calling\n(Streaming + Search)"]
    end

    subgraph EXEC["4. Orchestrator & Safety Gate"]
        ORCH["Action Orchestrator\n(Multi-step DAG executor)"]
        PERM["Permission & Risk Gate\n(LOW / MEDIUM / HIGH / CRITICAL\nVoice Confirm / BiometricPrompt)"]
    end

    subgraph CTRL["5. Advanced Android Control Stack"]
        L1["Layer 1: Intents & System APIs\n(Apps, Calls, Alarms, Torch, Nav, Media)"]
        L2["Layer 2: NotificationListenerService\n(Read, Summarize, RemoteInput Reply)"]
        L3["Layer 3: AccessibilityService\n(Screen Context, Click, Type, Scroll)"]
        L4["Layer 4: Shizuku Bridge (Optional)\n(Privileged System Toggles)"]
    end

    subgraph DATA["6. Persistent State & UI"]
        MEM["Memory & History\n(Room + SQLCipher + FTS5)"]
        PREF["Preferences & Keys\n(DataStore + Android Keystore)"]
        UI["Jetpack Compose UI\n(Home · Chat · Memory · Automations · Settings)"]
    end

    WW --> STT
    VIS --> STT
    MAN --> STT
    TRG --> ORCH
    STT --> LANG --> CM --> ROUTER
    ROUTER --> T0
    ROUTER --> T1
    ROUTER --> T2
    T0 --> ORCH
    T1 --> ORCH
    T2 --> ORCH
    ORCH <--> MEM
    ORCH --> PERM
    PERM --> L1
    PERM --> L2
    PERM --> L3
    PERM --> L4
    ORCH --> TTS
    ORCH --> UI
    PREF --> ROUTER
```

### Core Data Flow (Single Turn)
1. **Trigger fires** → `ZenoState` transitions `IDLE → LISTENING` (earcon + cyan orb pulse).
2. **Audio capture & STT** → streams partial transcripts to UI; detects language (`en-IN`, `ml-IN`, or Manglish).
3. **Hybrid AI Router** selects Tier 0, Tier 1, or Tier 2.
4. **Structured Tool Plan** → router produces either a direct reply or one or more typed `ToolCall` objects (`toolName`, `argsJson`, `riskLevel`, `spokenPreview`).
5. **Safety Gate** checks Android runtime permissions, accessibility state, and `ToolRiskLevel`. High-risk actions pause and ask for spoken/tapped confirmation (or `BiometricPrompt` for critical actions).
6. **Execution & Feedback** → executes on Android control layer, logs to Room activity history, updates memory if durable facts were learned, speaks concise confirmation via TTS, and updates the UI orb/card.
7. **Follow-up Window** → keeps listening for ~5–8 seconds after speaking (configurable) so multi-turn follow-ups work without repeating `"Hey ZENO"`.

---

## 2. Activation Architecture (`Activation: Both`)

Supporting both hands-free voice and manual activation cleanly on Samsung Android requires combining **three Android mechanisms**:

| Mechanism | Component | How It Works | Caveats on Samsung Android |
| :--- | :--- | :--- | :--- |
| **Voice ("Hey ZENO")** | `WakeWordForegroundService` (`foregroundServiceType="microphone"`) + `openWakeWord` (ONNX/TFLite) or Porcupine | Streams 16 kHz PCM from `AudioRecord` in a ring buffer; triggers only on wake-word confidence spike, then hands mic to STT. | Android 14+ forbids starting a `microphone` FGS purely from background/boot without user interaction; user must start it once after reboot or grant **Display over other apps / Assistant role** + disable Samsung battery sleep. |
| **System Assistant Button / Gesture** | `ZenoVoiceInteractionService` + `VoiceInteractionSessionService` (`RoleManager.ROLE_ASSISTANT`) | Replaces Bixby/Google as the default digital assistant. Supports **corner swipe gesture**, **home/power long-press**, and **lock-screen overlay** (`FLAG_SHOW_WHEN_LOCKED`). | Samsung One UI lets you map Side Button double-press / long-press in *Settings → Advanced features → Side button* (and even deeper via Good Lock → RegiStar). |
| **Quick Manual Triggers** | In-app Voice Orb, Quick Settings `TileService`, Home Screen Glance Widget | One-tap launch into a translucent listening overlay from any screen or lock screen. | Zero idle battery cost; ideal fallback if wake-word service is paused. |

> [!WARNING]
> **Screen-off reality check:** Third-party Android apps **cannot** access Samsung's low-power DSP hotword engine (`AlwaysOnHotwordDetector` / `SoundTrigger` requires privileged OEM signatures). When the screen is off, `"Hey ZENO"` runs on the CPU via a Foreground Service + optional `PARTIAL_WAKE_LOCK`. Plan a **Smart Power Profile** in Settings:
> - **Balanced (default):** Wake word active while screen is on, charging, or connected to Bluetooth audio/car.
> - **Always-On (higher drain):** Wake word active even when screen is off (requires Samsung *Unrestricted* battery + removing ZENO from *Sleeping / Deep sleeping apps*).
> - **Manual Only:** Zero idle mic drain.

---

## 3. Hybrid AI Architecture (`AI Processing: Hybrid`)

Using a **3-tier router** gives instant offline speed for common phone commands, full privacy when offline, and frontier reasoning when online.

### Tier Comparison

| Tier | Engine | Latency | Offline? | Primary Use Cases |
| :--- | :--- | :--- | :--- | :--- |
| **Tier 0 — Fast Rules** | Deterministic Kotlin matcher (regex + alias table + fuzzy contact/app match + Manglish dictionary) | `< 50 ms` | Yes | Open apps, volume/brightness, torch, alarms, timers, play/pause media, battery check, `"call Amma"`, `"torch on aakku"`. |
| **Tier 1 — Local LLM** | **llama.cpp** (via NDK `28.2` + CMake `3.22.1`) or **LiteRT-LM** running a Q4_K_M 1B–3B instruct model (e.g., Gemma 3 1B / Qwen2.5 1.5B–3B) | `1–5 s` | Yes | Offline natural-language tool selection, short Q&A, summarizing private notifications/SMS locally, offline reminders/notes. |
| **Tier 2 — Cloud AI** | **Gemini API** (Flash for fast voice turns + function calling; Pro for heavy reasoning/docs; Google Search grounding for web/weather/news) | `0.6–2.5 s` | No | Complex multi-step planning, web research, document summarization, nuanced Malayalam/English dialogue, ambiguous commands. |

### Routing Policy (`AiRouter`)

```mermaid
flowchart LR
    IN["Normalized Input + Context"] --> R1{"Tier 0 Rule Match?\n(confidence ≥ 0.90)"}
    R1 -- Yes --> T0["Execute Tier 0\n(Instant Offline)"]
    R1 -- No --> R2{"Marked Private?\n(OTP, Bank, Local-Only App,\nor User Privacy Toggle)"}
    R2 -- Yes --> T1["Route to Tier 1\nLocal LLM"]
    R2 -- No --> R3{"Online & API Key Valid\n& Within Quota?"}
    R3 -- No --> T1
    R3 -- Yes --> T2["Route to Tier 2\nGemini API (Function Calling)"]
    T2 -- "Timeout / Network Error" --> T1
```

### Offline Speech & Malayalam / English Support
> [!IMPORTANT]
> Android's built-in `SpeechRecognizer` often routes through Google cloud services unless the device has offline language packs installed. For true offline Malayalam + English voice commands, keep `SpeechRecognizer` behind a `SttProvider` interface and add an offline backend in Phase 5.

- **Languages:** `en-IN`, `ml-IN`, and **Manglish** (Malayalam written/transliterated in Latin script, which happens frequently when English STT hears Malayalam commands like *"alarm vekku"* or *"brightness kurakku"*).
- **Recommended `SttProvider` stack:**
  - *Online / Hybrid default:* Android `SpeechRecognizer` with quick locale toggle (`en-IN` / `ml-IN`).
  - *True offline (English):* `sherpa-onnx` or `Vosk` small model (~40–70 MB).
  - *True offline (Malayalam + EN code-switch):* `whisper.cpp` (base/small quantized) or `sherpa-onnx` multilingual model (heavier; run on demand after wake word, not continuously).
- **Recommended `TtsProvider` stack:** Android `TextToSpeech` with startup check for an installed `ml-IN` voice pack (`VOICE_FEATURE_NETWORK_CONNECTION_REQUIRED == false` for offline use); prompt user once to download Samsung/Google Malayalam voice data if missing.

---

## 4. Advanced Phone Control & Safety Architecture

All device actions implement a single typed contract (`ZenoTool`) inside the Action Engine so Tier 0, Tier 1, and Tier 2 invoke the exact same executor and security gates.

```kotlin
enum class ToolRiskLevel { LOW, MEDIUM, HIGH, CRITICAL }

interface ZenoTool {
    val name: String                 // e.g., "device.set_volume"
    val description: String          // Fed to Gemini / Local LLM function schema
    val parametersSchema: String     // JSON Schema
    val riskLevel: ToolRiskLevel
    val requiredCapabilities: Set<DeviceCapability>

    suspend fun validate(args: Map<String, Any?>): ValidationResult
    suspend fun preview(args: Map<String, Any?>): ActionPreview
    suspend fun execute(args: Map<String, Any?>): ActionResult
}
```

### 4-Layer Control Stack

| Layer | Android API / Service | Capabilities | Permission / Setup Required |
| :--- | :--- | :--- | :--- |
| **Layer 1: Standard APIs** | `PackageManager`, `AlarmClock`, `AudioManager`, `CameraManager`, `Settings.System`, `TelecomManager`, `CalendarContract`, `MediaSession`, `geo:` Intents | App search/launch, alarms/timers, volume, brightness, torch, calls, SMS drafts, calendar events, navigation, media playback | Runtime permissions (`CALL_PHONE`, `READ_CONTACTS`, `READ_CALENDAR`, `WRITE_SETTINGS` special access) |
| **Layer 2: Notification Intelligence** | `NotificationListenerService` | Read incoming notifications, summarize by app/priority, mute chatter, send quick replies via `Notification.Action` + `RemoteInput` (e.g., WhatsApp/Messages) | User enables ZENO in *Notification access* |
| **Layer 3: UI Automation** | `AccessibilityService` (`ZenoAccessibilityService`) | Read active screen hierarchy (`AccessibilityNodeInfo`), tap buttons, scroll lists, fill inputs, open/toggle Quick Settings panels (Wi-Fi/Bluetooth/Mobile Data on Android 10+), automate apps lacking Intents | Sideload requires *App info → ⋮ → Allow restricted settings* (Android 13+), then enable Accessibility |
| **Layer 4: Power-User Bridge** *(Optional Phase 6)* | `Shizuku` API (ADB-level shell, no root) | Toggle secure system settings, private Wi-Fi/BT/Location switches without opening UI panels, app freeze/force-stop | Shizuku app paired via Wireless Debugging |

### Mandatory Risk & Confirmation Gate

| Risk Level | Examples | Execution Policy |
| :--- | :--- | :--- |
| **LOW** | Open app, torch toggle, check battery, read time/weather, adjust media volume | Execute immediately + concise voice/orb feedback |
| **MEDIUM** | Set alarm, create reminder/calendar event, pause/skip media, DND toggle | Execute immediately + **Undo** button/chip on screen |
| **HIGH** | Place phone call, send SMS or WhatsApp reply, Accessibility tap on `"Send"`/`"Confirm"`, delete calendar event | **Mandatory confirmation**: spoken readout + visual glassmorphic card (*Confirm / Cancel*) before running |
| **CRITICAL** | Banking/UPI/payment apps, OTP forwarding, mass deletions, clearing all ZENO memory, device settings lockouts | **Hard block** from pure voice; require `BiometricPrompt` + explicit manual tap (or blocked by app allow/denylist) |

> [!CAUTION]
> **Privacy & Redaction Rule:** Maintain a user-editable **Sensitive App Denylist** (banking, UPI, password managers, authenticator apps). `NotificationListenerService` and `AccessibilityService` must immediately drop events from denylisted packages and run a regex OTP/card-number redactor before any text can reach **Tier 2 (Cloud AI)**.

---

## 5. Module & Package Architecture

To keep Gradle build times fast while staying strictly modular (Clean Architecture + MVVM + Hilt), use a **pragmatic multi-module layout** (start with 10 modules in Phase 1; enable native `:core:ai-local` once core flows work):

```text
d:\ZENO\
├── app/                          # Application, MainActivity, NavHost, Hilt graph, Assistant/QS entry points
├── build-logic/                  # Convention plugins (Kotlin, Compose, Hilt, Room versions)
├── core/
│   ├── common/                   # Result types, Dispatchers, Logger, EventBus, Language/Manglish utils
│   ├── designsystem/             # Theme tokens, GlassCard, AnimatedZenoOrb, Typography, BottomNav shell
│   ├── database/                 # Room + SQLCipher + FTS5 (Memory, Chat, ActivityLog, Automations)
│   ├── datastore/                # Preferences + Encrypted API key / Keystore wrapper
│   ├── voice/                    # WakeWordService, SttProvider, TtsProvider, AudioFocus, Earcons
│   ├── ai/                       # AiRouter, Tier0RuleEngine, GeminiCloudClient, ToolSchemaRegistry
│   ├── ai-local/                 # (Phase 5) NDK CMake llama.cpp / LiteRT + Sherpa-ONNX offline STT
│   └── control/                  # ActionOrchestrator, PermissionGate, Layer 1 Tools,
│                                 # ZenoNotificationListener, ZenoAccessibilityService
└── feature/
    ├── home/                     # Large animated ZENO orb + Personal Dashboard widgets
    ├── chat/                     # Voice/text conversation thread, tool execution cards, confirm sheets
    ├── memory/                   # Inspect, search, pin, edit, export, and delete stored memories
    ├── automations/              # Multi-step workflows, schedules, event triggers, run history
    └── settings/                 # Activation power profile, AI routing/API key, local models,
                                  # permissions health center, denylist, language (EN/ML)
```

### Key Room Entities (`:core:database`)
- **`MemoryEntity`**: `id`, `category` (`PREFERENCE`, `PERSON`, `PROJECT`, `FACT`, `DATE`, `ROUTINE`), `key`, `content`, `language`, `importance`, `sourceConversationId`, `updatedAt`, `expiresAt?` + FTS5 virtual table for instant offline recall (optional local vector embedding column in Phase 5/6).
- **`MessageEntity`**: `id`, `conversationId`, `role` (`USER`, `ASSISTANT`, `TOOL`), `text`, `language`, `aiTier` (`TIER0`, `TIER1`, `TIER2`), `toolCallsJson?`, `timestamp`.
- **`ActivityLogEntity`**: `id`, `actionName`, `layer` (`L1`/`L2`/`L3`/`L4`), `riskLevel`, `status` (`SUCCESS`, `CANCELLED`, `FAILED`, `BLOCKED`), `summary`, `aiTier`, `latencyMs`, `timestamp`.
- **`AutomationEntity`**: `id`, `name`, `enabled`, `triggerType` (`SCHEDULE`, `VOICE_PHRASE`, `NOTIFICATION`, `DEVICE_EVENT`, `BATTERY`, `BLUETOOTH`), `triggerConfigJson`, `stepsJson` (ordered DAG of `ZenoTool` calls), `lastRunAt?`, `lastStatus?`.

---

## 6. Visual Design System (`:core:designsystem`)

Matched directly to your specified visual direction:

| Token | Hex / Value | Usage |
| :--- | :--- | :--- |
| `BackgroundPrimary` | `#050B18` | Deep midnight navy canvas |
| `BackgroundElevated` | `#0B152A` | Bottom bar, modal sheets |
| `SurfaceGlass` | `rgba(17, 34, 64, 0.55)` | Translucent cards + `1.dp` border (`#2A4A7A` at 45%) + subtle blur (API 31+) |
| `AccentCyan` | `#00E5FF` | Primary accent, active orb glow, active nav indicator, voice waveform |
| `AccentBlueMuted` | `#4D7EA8` | Secondary accent, icons, metadata labels, inactive borders |
| `TextPrimary` | `#EAF2FF` | Soft white headings and body text |
| `TextSecondary` | `#9BB2CE` | Timestamps, subtitles, AI tier badges |
| `StatusOffline` / `TierLocal` | `#3CE8B5` | Local/offline processing badge |
| `StatusCloud` | `#60A5FA` | Gemini cloud processing badge |
| `StatusConfirm` / `Warning` | `#FBBF24` | Confirmation gate cards |
| `StatusDanger` | `#FF5C7A` | Critical block / destructive memory actions |

### Animated ZENO Voice Orb State Machine
- `IDLE`: Slow breathing cyan-to-navy halo (low GPU cost).
- `LISTENING`: Live audio-amplitude reactive ring + radial glow.
- `THINKING`: Rotating dual-arc orbital pulse (emerald for Local AI, cyan-blue for Gemini Cloud).
- `EXECUTING`: Tight high-speed sweep ring + micro action badge beneath orb (e.g., *"Opening YouTube…"*).
- `SPEAKING`: Smooth symmetric wave modulation synced to TTS utterance progress.
- `OFFLINE`: Dimmed muted-blue ring with emerald dot indicating local-only mode.

### Bottom Navigation (5 Tabs)
1. **Home** — Hero ZENO voice orb, live connectivity/AI-tier pill, compact glassmorphic dashboard (battery/device status, next alarm/calendar, weather, latest activity).
2. **Chat** — Full conversational timeline, streaming replies, inline tool-execution & confirmation cards, quick voice/text bar, EN/ML toggle pill.
3. **Memory** — Searchable memory cards grouped by category with edit/delete/pin & privacy lock.
4. **Automations** — Toggleable routines, step builder, run logs, quick-run buttons.
5. **Settings** — Activation mode & Samsung battery wizard, AI routing & Gemini key, offline model manager, Permissions Health Center (showing green/amber/red status for Mic, Assistant Role, Overlay, Notification Access, Accessibility, Write Settings), Sensitive App Denylist.

---

## 7. Phased Development Roadmap

Each phase produces an installable APK you can test on your Samsung phone via `D:\Android\Sdk\platform-tools\adb.exe`.

```mermaid
flowchart LR
    P0["Phase 0\nSkeleton & Design\n(Days 1–2)"] --> P1["Phase 1\nMVP Voice & Tools\n(Week 1–2)"]
    P1 --> P2["Phase 2\nMemory & Dashboard\n(Week 3)"]
    P2 --> P3["Phase 3\nAdvanced Control\n& Safety Gates\n(Week 4–5)"]
    P3 --> P4["Phase 4\nWake Word & One UI\nHardening\n(Week 6–7)"]
    P4 --> P5["Phase 5\nTrue Offline AI\n(Week 8–10)"]
    P5 --> P6["Phase 6\nAutomations &\nJARVIS Polish\n(Week 11+)"]
```

### Phase 0 — Environment & Project Skeleton *(~2 days)*
- **Deliverables:** Gradle Version Catalog (`libs.versions.toml`), Kotlin + Compose + Hilt + Room skeleton in `d:\ZENO`, `local.properties` pointing to `D:\Android\Sdk`, `:core:designsystem` with midnight navy/cyan tokens, animated `ZenoOrb` prototype, and 5-tab navigation shell.
- **Exit Criteria:** Debug APK builds cleanly from CLI using Android Studio JBR and installs on Samsung phone.

### Phase 1 — MVP Assistant Core *(~1.5–2 weeks)*
- **Deliverables:**
  - `SttProvider` (Android `SpeechRecognizer` with `en-IN` / `ml-IN`) & `TtsProvider` (Android `TextToSpeech` with `ml-IN` check).
  - `Tier0RuleEngine` (instant offline commands + initial Manglish aliases).
  - `GeminiCloudClient` with **native function calling** + streaming replies via Retrofit/OkHttp.
  - `ActionOrchestrator` + Layer 1 tools: launch/search apps, volume, brightness, torch, alarms/timers, calls (with confirmation), SMS draft, Google Maps nav, battery/device status.
  - Manual activation: Orb tap + Quick Settings Tile + Home screen widget.
  - Permissions Health Center in Settings + Gemini API key stored via Keystore/DataStore.
- **Exit Criteria:** Tap orb or QS tile → speak in English or Malayalam → ZENO executes real phone actions via Tier 0 or Gemini tool calling and speaks back.

### Phase 2 — Long-Term Memory & Personal Dashboard *(~1 week)*
- **Deliverables:**
  - Room + FTS5 database with SQLCipher encryption option.
  - `ConversationManager` (rolling context + automatic retrieval of relevant memories before prompting).
  - Memory extraction hook (saves preferences, people aliases like `"Amma" → contact`, project notes) with explicit user **view / edit / delete** UI in the Memory tab.
  - Personal Dashboard cards on Home: battery/charging/network, upcoming alarms & calendar events, weather (via Gemini/weather API), recent activity log, AI tier usage stats.
- **Exit Criteria:** Tell ZENO `"Remember my project is ZENO and call my mom Amma"` → restart app → `"Call Amma"` and `"What am I building?"` both resolve accurately.

### Phase 3 — Advanced Phone Control & Assistant Role *(~2 weeks)*
- **Deliverables:**
  - `ZenoVoiceInteractionService` so ZENO can be selected as Android's default Digital Assistant (Side Button / corner swipe / lock screen overlay).
  - `ZenoNotificationListener` — read/summarize unread notifications by app, ignore denylisted banking apps, voice-triggered `RemoteInput` quick replies (e.g., WhatsApp).
  - `ZenoAccessibilityService` — scoped screen-text reader, click/scroll/type executor, and controlled UI helper for toggles Android blocks directly (Wi-Fi/Bluetooth panel helpers).
  - Full `ToolRiskLevel` confirmation cards (spoken + visual) and `BiometricPrompt` gate for `CRITICAL` actions + OTP/card redactor.
- **Exit Criteria:** Side button opens ZENO over other apps; ZENO can read/summarize WhatsApp notifications, ask confirmation, and send a reply; high-risk Accessibility actions require confirmation.

### Phase 4 — Hands-Free `"Hey ZENO"` & Samsung Tuning *(~1.5–2 weeks)*
- **Deliverables:**
  - `WakeWordForegroundService` (`microphone` FGS type) integrating **openWakeWord** (free, custom-trainable `"Hey ZENO"` ONNX model) or **Porcupine** (faster setup, free tier key).
  - Earcons, echo/self-trigger suppression (mute wake word while ZENO TTS is speaking), Bluetooth SCO headset support, follow-up conversation window.
  - **Samsung One UI Hardening Wizard** in Settings: guides user through *Unrestricted battery*, *Never sleeping apps*, *Allow restricted settings*, *Side button mapping*, and lock-screen behavior.
  - Smart Power Profiles (*Balanced* / *Always-On* / *Manual Only*).
- **Exit Criteria:** Say `"Hey ZENO"` with screen on (and optionally screen off while plugged in) and complete a 2-turn conversation without touching the phone; survives 12+ hours without One UI killing it.

### Phase 5 — True Hybrid Offline AI *(~2–3 weeks)*
- **Deliverables:**
  - `:core:ai-local` native module compiled with your installed NDK `28.2.13676358` + CMake `3.22.1`.
  - In-app **Model Manager** (Settings) to download/verify/delete quantized GGUF / LiteRT models onto app-private external storage (keeps APK small).
  - **llama.cpp** (or LiteRT-LM) inference wrapper with structured JSON tool-call grammar so offline LLM outputs valid `ToolCall` payloads reliably.
  - Offline STT backend (`sherpa-onnx` or `whisper.cpp`) with language pack management.
  - Full `AiRouter` with privacy-forced local mode (e.g., summarizing notifications/SMS without sending text to cloud), latency timeout fallback, and live online/offline badge.
- **Exit Criteria:** Turn on Airplane Mode → ZENO still understands natural-language variations (not just exact regex), executes local phone commands, and answers general questions offline.

### Phase 6 — Multi-Step Automations & JARVIS Polish *(Ongoing)*
- **Deliverables:**
  - Multi-step DAG workflow engine (e.g., *"Night mode"*: DND on + alarm 6:30 + brightness 10% + read tomorrow's calendar; *"Driving mode"*: BT car detect → open Maps + volume 80% + read WhatsApp aloud).
  - Triggers: `WorkManager` / exact `AlarmManager` schedules, voice phrases, Bluetooth/charging/Wi-Fi events, notification rules.
  - Proactive morning/evening briefing card & voice summary.
  - Optional **Shizuku bridge** (Layer 4) for privileged toggles without Accessibility UI clicking.
  - Semantic memory search (local embeddings) and battery/RAM profiling via Android Studio Profiler.

---

## 8. Key Risks & Mitigations (Samsung Android)

| Risk | Why It Happens | Mitigation |
| :--- | :--- | :--- |
| **Background wake-word killed** | Samsung One UI Device Care / Sleeping Apps aggressively kills FGS apps | Built-in One UI setup wizard (*Unrestricted battery* + *Never auto-sleeping*) + `Smart Power Profile` + quick-resume QS tile. |
| **Accessibility blocked on sideload** | Android 13+ locks Accessibility & Notification Access for sideloaded APKs | Guided 3-step screenshot walkthrough in Settings pointing to *App info → ⋮ → Allow restricted settings*. |
| **Screen-off hotword battery drain** | 3rd-party apps cannot use OEM DSP `SoundTrigger` | Default to *Balanced* mode (screen-on / charging / BT); measure real mAh/hour in Phase 4. |
| **Malayalam offline STT accuracy** | Small offline models struggle with Malayalam & Manglish code-switching | Use Android/cloud STT when online, Tier 0 Manglish alias dictionary offline, and test `whisper.cpp` small/base vs `sherpa-onnx` in Phase 5. |
| **Prompt injection / accidental actions** | Screen text or incoming notifications could contain deceptive commands | Strict separation of untrusted data vs instructions; mandatory `HIGH`/`CRITICAL` confirmation gate; sensitive app denylist. |
| **Large APK size from AI models** | GGUF/Whisper weights are 100 MB–2 GB | Never bundle weights in the APK; download on demand via Settings → Model Manager. |

---

## 9. Next Step — Decisions Before Scaffolding `d:\ZENO`

Once you confirm these three items, I can immediately scaffold Phase 0 + Phase 1 right inside `d:\ZENO`:
1. **Wake-word engine preference:** `openWakeWord` (free, open-source, custom `"Hey ZENO"` model) vs `Porcupine` (quicker setup, requires Picovoice key) — *recommended: start with `openWakeWord` in Phase 4, build manual triggers first in Phase 1*.
2. **Offline local LLM target device RAM:** What Samsung model / RAM do you use (e.g., 6 GB vs 8 GB vs 12 GB+)? That determines the right Tier 1 model size (1B vs 1.5B vs 3B) and quantization.
3. **API key handling:** For personal use, storing your Gemini API key encrypted in `Android Keystore` / `DataStore` (entered inside Settings) is simplest and avoids running a backend server. Confirm if that works for you.
