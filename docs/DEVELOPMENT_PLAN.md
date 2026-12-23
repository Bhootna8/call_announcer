# Call Announcer — Complete Development Plan

> **Status:** Planning / Pre-Implementation (No app code written yet)  
> **Last Verified:** 2026-12-22  
> **Stack:** Flutter (UI + Config + Diagnostics) + Native Kotlin (100% of Call Pipeline, Audio, TTS, KWS, SQLite/Room)  
> **Primary Target Device:** Motorola Moto G16 (Android 14/15; arch `arm64-v8a`, Dual-SIM)  
> **Distribution Strategy:** Phase 1 **Personal / Sideloaded APK** first, architected behind clean interfaces so a **Play Store-compliant** build flavor can be enabled later without rewriting core logic.

---

## 1. Product Scope (Strictly Focused on 3 Core Pillars)

This app deliberately stays minimal (~5 screens max). Every engineering hour goes into reliability and edge-case hardening of the **3 core features**:

1. **Pillar 1 — Caller Identification & Custom Alias Mapping**
   - Capture incoming cellular calls (saved contacts AND unknown numbers) and optionally VoIP calls (WhatsApp/Telegram).
   - Map phone numbers (normalized E.164 + last-10-digit fallback) or VoIP sender names to user-defined spoken aliases (e.g., `"Mom"`, `"Office Boss"`, `"Delivery"`).
   - Select numbers via Android Contact Picker (`ACTION_PICK` — no broad `READ_CONTACTS` needed for picking) or manual entry.
   - Optional Dual-SIM label awareness (SIM 1 / SIM 2) and repeat-caller handling.

2. **Pillar 2 — Spoken Caller Announcement (TTS + Safe Audio Control)**
   - Speak the mapped alias (or contact name / fallback `"Unknown caller"` / `"Private number"`) using Android `TextToSpeech` with regional language fallback (English, Hindi, Hinglish-friendly phonetic text).
   - Safely **save → duck/mute ringtone → wait → speak TTS → restore** using a crash-safe persisted audio snapshot (never leave the phone permanently muted).
   - Route TTS cleanly to **Bluetooth earbuds / LE Audio / wired headset / speaker** using modern `AudioManager.setCommunicationDevice()` (no deprecated SCO calls).

3. **Pillar 3 — Hands-Free Voice Command Call Control**
   - Immediately after TTS completes (plus reverb tail pause), run an **offline, on-device** keyword spotter (**Sherpa-ONNX Zipformer INT8 KWS**, Apache 2.0) for a short window (3–5 seconds).
   - Recognize English-only commands in v1 (`"Pick up"` / `"Answer"`, `"Silence"` / `"Mute"`, `"Reject"` / `"Decline"`); regional language voice commands deferred to later versions.
   - Execute actions through a prioritized **Action Adapter Chain** (`TelecomManager` where permitted, `AudioManager` for silence with DND access, `Notification.Action` `PendingIntent` fallback for OEM/VoIP calls).
   - Loop safely (max 2–3 cycles) with a brief ring interval if no command is detected, until call is answered, rejected, or ends.

### Non-Goals (Out of Scope for v1)
- No cloud backend, user accounts, analytics, or ads.
- No replacement default dialer (`InCallService` / `ROLE_DIALER`) UI.
- No call recording.
- No always-on 24/7 hotword microphone listening (battery + privacy + Android 14–17 FGS restrictions).
- No spam database lookup over network.

---

## 2. High-Level Architecture

> **Core Principle:** The Flutter UI isolate may be killed or absent when a call arrives at 3 AM. **100% of the real-time incoming call pipeline MUST run natively in Kotlin.**

```mermaid
flowchart TD
    subgraph Sources["Incoming Call Capture (Kotlin)"]
        CSS["CallScreeningService\n(Unknown / ROLE_CALL_SCREENING)"]
        NLS["NotificationListenerService\n(Saved Contacts + VoIP + Action Intents)"]
        TEL["TelephonyCallback.CallStateListener\n(RINGING / OFFHOOK / IDLE lifecycle)"]
    end

    subgraph Engine["CallPipelineOrchestrator (Kotlin Singleton)"]
        NORM["PhoneNormalizer\n(libphonenumber E.164 + last-10)"]
        DB["Room SQLite DB\n(aliases, settings, call_logs)"]
        SM["Half-Duplex State Machine\n(Strict Serial Mutex)"]
        AUDIO["AudioController\n(Snapshot + Duck + BT Routing + Crash Restore)"]
        TTS["TtsEngine\n(AudioAttributes + UtteranceProgressListener)"]
        KWS["SherpaOnnxKwsEngine\n(16kHz PCM, 3-5s window only)"]
        ACT["CallActionExecutor\n(Telecom / AudioManager / Notification.Action)"]
    end

    subgraph Flutter["Flutter UI Layer (Riverpod + GoRouter)"]
        PIGEON["Pigeon Type-Safe Bridge\n(@HostApi suspend + EventChannel)"]
        UI1["Home / Status Dashboard"]
        UI2["Aliases Screen + Contact Picker"]
        UI3["Voice & Audio Settings"]
        UI4["Permissions & OEM Checklist"]
        UI5["Simulator / Live Event Log"]
    end

    CSS --> NORM
    NLS --> NORM
    TEL --> SM
    NORM --> DB
    DB --> SM
    SM --> AUDIO
    SM --> TTS
    SM --> KWS
    SM --> ACT
    DB <--> PIGEON
    SM -.->|"Live debug events"| PIGEON
    PIGEON <--> UI1
    PIGEON <--> UI2
    PIGEON <--> UI3
    PIGEON <--> UI4
    PIGEON <--> UI5
```

### Key Architectural Decisions (Verified)
1. **Single Native Database (Room SQLite in Kotlin)**: Avoids dual-engine SQLite/Hive locking bugs and keeps Kotlin self-sufficient when Flutter is dead. Flutter reads/writes through Pigeon `@HostApi` (`suspend` functions backed by Kotlin coroutines).
2. **Type-Safe Bridge (`pigeon`)**: Zero raw `MethodChannel` string keys or `Map<String, dynamic>`. Only a single `EventChannel` (with strongly typed Pigeon codec or JSON-decoded sealed class) for high-frequency live logs/state streams while Flutter is open.
3. **Distribution Build Flavors (`sideload` vs `playStore`)**:
   - `sideload`: Can enable optional `READ_CONTACTS` (so `CallScreeningService` fires even for saved contacts if needed) and `ANSWER_PHONE_CALLS` directly.
   - `playStore`: Zero `READ_CALL_LOG`, zero broad `READ_CONTACTS` (uses `ACTION_PICK` Contact Picker only — compliant with Jan 27, 2027 Contacts Policy).
4. **Built-in Simulator / Dry-Run Mode**: Exercises the real native `CallPipelineOrchestrator` (DB lookup → Audio Snapshot → Duck → TTS → Echo Pause → KWS Listen → Dry-Run Action Log → Audio Restore) without needing a second physical phone for every test iteration.
5. **Persistent Native Diagnostic Ring Buffer**: Stores timestamped state transitions (last ~500 events) in SQLite so background/lockscreen/OEM bugs can be inspected after the fact without keeping `adb logcat` attached.

---

## 3. Repository & Module Layout

```text
call_announcer/
├── docs/
│   ├── DEVELOPMENT_PLAN.md          # This file
│   ├── EDGE_CASES_AND_RISKS.md      # Exhaustive edge-case matrix & tests
│   ├── ANDROID_NATIVE_REFERENCE.md  # Verified Android 14-17 API & policy specs
│   └── ENGINEERING_GUARDRAILS.md    # Coding standards, invariants, ADRs, DoD
├── pigeons/
│   └── call_announcer_api.dart      # Single source of truth for Dart <-> Kotlin contracts
├── android/
│   └── app/src/main/
│       ├── assets/kws/              # Sherpa-ONNX INT8 model + tokens + bpe + keywords.txt
│       └── kotlin/<pkg>/
│           ├── MainActivity.kt      # Minimal: wires Pigeon & Activity result (Contact Picker)
│           ├── bridge/              # Pigeon @HostApi implementations + EventStreamHandler
│           ├── data/                # Room DB, DAOs, entities, AudioSnapshotStore (DataStore/SP)
│           ├── telephony/           # CallScreeningService, NotificationListener, TelephonyCallback
│           ├── audio/               # AudioController, BluetoothRouter, RingDucker, CrashRestorer
│           ├── speech/              # TtsEngine, SherpaOnnxKwsEngine, KeywordMatcher
│           ├── actions/             # CallActionExecutor (Telecom, AudioManager, NotificationAction)
│           ├── pipeline/            # CallPipelineOrchestrator, CallSessionStateMachine
│           └── service/             # CallGuardForegroundService (if active mode enabled)
└── lib/
    ├── main.dart                    # ProviderScope + startup crash-audio check
    ├── core/                        # Theme, router (GoRouter), constants, errors, extensions
    ├── generated/                   # Pigeon .g.dart outputs (never hand-edit)
    ├── features/
    │   ├── dashboard/               # Master toggle, active mode, health status card
    │   ├── aliases/                 # List, search, add/edit sheet, Contact Picker trigger
    │   ├── settings/                # TTS voice/rate/lang, KWS phrases/threshold, loop/window
    │   ├── onboarding/              # Permission checklist + Moto/OEM battery & autostart guide
    │   └── diagnostics/             # Dry-run simulator + native timeline logs + export
    └── shared/                      # Reusable const widgets & formatting helpers
```

---

## 4. Planned Screens (5 Focused Screens)

| Screen | Purpose | Key Actions |
| --- | --- | --- |
| **1. Dashboard (Home)** | Glanceable health & quick toggle | Master Enable/Disable, Driving/Hands-Free Active Mode toggle, Permission Health pill, Quick "Test Pipeline" button |
| **2. Aliases** | Core CRUD for caller-to-alias rules | Search/filter, Add via Contact Picker (`ACTION_PICK`) or Manual Number, Spoken Preview button (plays exact TTS), Enable/Mute per contact, Priority VIP/Always-Announce flag |
| **3. Voice & Audio Settings** | Tune Pillars 2 & 3 | TTS Language/Voice selector + missing pack check, Speech rate & volume boost, Repeat count & pause, Ringtone duck strategy, Command keywords & sensitivity slider, BT-only vs Always mode, VoIP (WhatsApp) toggle |
| **4. Setup & OEM Checklist** | Prevent "works day 1, dead day 2" | Interactive step-by-step status for: Call Screening Role, Notification Listener, Microphone, Phone/Answer Permission, DND Policy Access, Ignore Battery Optimizations, OEM Autostart guide |
| **5. Simulator & Diagnostics** | Debug native pipeline without a 2nd phone | Trigger simulated call (known alias, unknown, private, VoIP), watch live state machine timeline, inspect KWS confidence/latency, check `AudioSnapshot` restoration state, export/copy log |

---

## 5. Half-Duplex Call Pipeline State Machine

Every incoming call creates a unique `callSessionId` and runs strictly serialized via a Kotlin `Mutex` + `SupervisorJob` coroutine scope:

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> CALL_DETECTED : CSS / NLS / Telephony RINGING
    CALL_DETECTED --> RESOLVING : Check dedupe + DND + active rules
    RESOLVING --> IGNORED : Disabled / Silent mode policy / Dup
    RESOLVING --> SNAPSHOT_AUDIO : Snapshot ring vol, mode, BT device
    SNAPSHOT_AUDIO --> DUCKING_RING : Mute/duck STREAM_RING safely
    DUCKING_RING --> SPEAKING_TTS : Wait 150ms settle
    SPEAKING_TTS --> ECHO_COOLDOWN : UtteranceProgressListener.onDone / timeout
    ECHO_COOLDOWN --> LISTENING_KWS : Wait 250ms reverb tail
    LISTENING_KWS --> EXECUTING_ACTION : Keyword hit above threshold
    LISTENING_KWS --> BRIEF_RING : Timeout (no hit) & loop < maxLoops
    BRIEF_RING --> DUCKING_RING : Restore ring 2s then re-duck
    LISTENING_KWS --> RESTORING : Timeout & loop == maxLoops
    EXECUTING_ACTION --> RESTORING : Action dispatched (ok/fallback/fail)
    IGNORED --> [*]
    SPEAKING_TTS --> RESTORING : Call OFFHOOK / IDLE (user picked manually)
    LISTENING_KWS --> RESTORING : Call OFFHOOK / IDLE
    DUCKING_RING --> RESTORING : Call OFFHOOK / IDLE
    BRIEF_RING --> RESTORING : Call OFFHOOK / IDLE
    RESTORING --> IDLE : ALWAYS restore vol + mode + BT + focus + clear snapshot
```

**Hard Timeout Guards:**
- `SPEAKING_TTS`: max 6 seconds (prevents hung TTS engine from deadlocking mic).
- `LISTENING_KWS`: configurable 3–5 seconds (default 4s).
- Total ringing session failsafe: max 45 seconds → auto-transition to `RESTORING`.
- `RESTORING` executes inside `withContext(NonCancellable)` + `finally`.

---

## 6. Phased Development & Validation Plan

Do **not** skip ahead to the next phase until the current phase's **Validation Gate** passes on the real **Moto G16**.

### Phase 0 — Environment, SDK & Project Baseline (0.5 day)
- Verify Flutter SDK, Java/JDK, Gradle, Android SDK Build-Tools, and `adb devices` connectivity to Moto G16.
- Confirm exact Moto G16 Android OS version, API level, CPU ABI (`arm64-v8a`), default dialer app (likely Google Phone), and installed TTS engines/voices.
- Scaffold Flutter project with `sideload` and `playStore` product flavors, configure `minSdk 29` (Android 10 — minimum for `CallScreeningService` role), `compileSdk`/`targetSdk` aligned with verified tooling.
- **Validation Gate 0:** Blank Flutter app builds, installs, and launches on Moto G16; Pigeon codegen command runs cleanly.

### Phase 1 — Native Contracts, Room DB & Phone Normalization (1 day)
- Define `pigeons/call_announcer_api.dart` for Aliases, Settings, Health, Simulator, and Event Log.
- Implement Room database (`aliases`, `app_settings`, `diagnostic_logs`), `PhoneNormalizer` (Google `libphonenumber` + last-10-digit fallback), and `AudioSnapshotStore`.
- Write JUnit unit tests for number normalization (India `+91`, `0`, spaces, hyphens, international, SIP/null/private handles).
- Build minimal **Aliases Screen** + **Android Contact Picker (`ACTION_PICK`)** in Flutter.
- **Validation Gate 1:** Unit tests pass 100%; aliases persist across app force-kill; Contact Picker returns number without granting `READ_CONTACTS`.

### Phase 2 — Incoming Call Capture & Diagnostics Log (1–2 days)
- Implement `CallScreeningService`, `NotificationListenerService` (inspect exact Google Phone & WhatsApp notification extras + `Notification.Action` titles on Moto G16!), and `TelephonyCallback.CallStateListener`.
- Add deduplication (within 3s window, same call session ID from multiple sources).
- Build **Setup & OEM Checklist** screen and **Diagnostics Log** viewer.
- **Validation Gate 2 (Real Phone Calls on Moto G16):**
  - Unknown incoming call captured within <200ms (screen on & screen locked).
  - Saved contact incoming call captured (document which source fired: NLS vs CSS!).
  - Dual-SIM incoming call logs SIM slot/account info accurately.
  - Private/hidden number does not crash.
  - WhatsApp call notification captured (if enabled) and logged with its Action titles.
  - App killed from Recents → call still captured cleanly!

### Phase 3 — Audio Controller, Bluetooth Routing & TTS Engine (1.5–2 days)
- Implement `AudioController` (snapshot → persist → duck/mute `STREAM_RING` → focus → restore + crash recovery on boot/app start).
- Implement modern BT/LE Audio routing (`setCommunicationDevice` / `clearCommunicationDevice` + `AudioDeviceCallback` — zero deprecated SCO APIs).
- Implement `TtsEngine` with `AudioAttributes` testing on Moto G16 (**critical test: confirm muting `STREAM_RING` does NOT mute TTS!**), `UtteranceProgressListener`, regional voice check, and fallback chain.
- Wire Simulator button for **Dry-Run Announce** (no real call needed).
- **Validation Gate 3 (Real Hardware Tests on Moto G16):**
  - Speaker mode: ring ducks/mutes, alias speaks clearly at audible volume, ringtone restores after.
  - Force-kill mid-announcement → reopen app → ring volume automatically restored!
  - Bluetooth earbuds connected: TTS plays cleanly in earbuds, restores media routing after.
  - Screen locked for 30+ minutes → incoming call still announces alias!
  - Hindi / Hinglish alias pronounces intelligibly or falls back cleanly.

### Phase 4 — Offline Keyword Spotting (Sherpa-ONNX) & Echo Loop Tuning (2–3 days)
- Integrate `sherpa-onnx` AAR (`arm64-v8a` first) + `sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01` INT8 (~5.3 MB model).
- Implement `SherpaOnnxKwsEngine` using `AudioRecord` (16 kHz, 16-bit mono PCM, optional `AcousticEchoCanceler` when available) strictly bounded to 3–5s listen window.
- **Test critical FGS background-mic path on Moto G16**: Verify whether starting `microphone` FGS from `CallScreeningService` / `NotificationListenerService` succeeds on Moto G16's Android version, OR requires `CallGuardForegroundService` (user-activated active mode) / visible overlay. Document exact result in `ANDROID_NATIVE_REFERENCE.md`!
- Tune `keywords.txt` boosting scores & thresholds with real voice tests (quiet room, fan noise, traffic/outdoor, earbuds mic).
- **Validation Gate 4:**
  - False-accept rate test: TTS speaks alias 20× at max volume with NO human speaking → **0 false triggers** (no self-answering!).
  - True-accept rate test: User says `"Pick up"`, `"Answer"`, `"Silence"`, `"Reject"` 20× each → target ≥85–90% recognition, <500ms latency, 0 network calls (verify in Airplane mode!).
  - Verify `AudioRecord` is ALWAYS released immediately after window closes (no stuck green mic indicator!).

### Phase 5 — Call Action Execution & Full End-to-End Integration (1.5–2 days)
- Implement `CallActionExecutor` with prioritized fallback chain:
  - **Answer:** `TelecomManager.acceptRingingCall()` (cellular, `ANSWER_PHONE_CALLS`) → `Notification.Action` `PendingIntent.send()` (OEM/VoIP).
  - **Silence:** `AudioManager.adjustStreamVolume(STREAM_RING, ADJUST_MUTE, 0)` (with DND access) / `TelecomManager.silenceRinger()` (only if `ROLE_DIALER`).
  - **Reject:** `TelecomManager.endCall()` (cellular) → `Notification.Action` `PendingIntent.send()`.
- Connect full `CallPipelineOrchestrator` state machine with loop logic (max 2–3 cycles) and immediate cancellation if user touches physical screen/volume/power button (`OFFHOOK` / `IDLE`).
- **Validation Gate 5 (Full Live Call Matrix):**
  - End-to-end tests across all scenarios in `EDGE_CASES_AND_RISKS.md` (speaker, BT, screen locked, dual-SIM, second call waiting, missed call, manual hangup mid-TTS, WhatsApp call, reboot persistence).

### Phase 6 — Polish, UI Hardening & Release APK (1–2 days)
- Complete all 5 Flutter screens cleanly following `ENGINEERING_GUARDRAILS.md`.
- Configure `abiFilters` / `--split-per-abi` to keep `arm64-v8a` APK compact.
- Add R8/ProGuard keep rules for `sherpa-onnx` JNI classes, Room entities, and `libphonenumber`.
- Verify release build (not just debug!) — JNI/ProGuard crashes happen in release builds.
- Complete 48-hour real-world dogfooding on Moto G16 (battery drain check + Doze/screen-off reliability).
- **Validation Gate 6:** Release APK passes full smoke test + zero permanent-mute bugs + negligible idle battery drain.

### Phase 7 (Optional Later) — Play Store Compliance Prep
- Flip to `playStore` flavor (strip `READ_CONTACTS`, `READ_CALL_LOG`, any non-compliant permissions).
- Add prominent in-app disclosures, privacy policy, Play Console declaration forms, demo video, and closed testing track.

---

## 7. Timeline Estimate (Solo Dev, Focused)

| Milestone | Estimated Time |
| --- | --- |
| Phase 0–1 (Baseline + DB + Contact Picker) | 1.5 days |
| Phase 2 (Call Capture + Logs) | 1.5–2 days |
| Phase 3 (Audio + BT + TTS + Crash Restore) | 1.5–2 days |
| Phase 4 (Sherpa-ONNX KWS + Echo Tuning + FGS Verification) | 2–3 days |
| Phase 5 (Actions + Full State Machine) | 1.5–2 days |
| Phase 6 (UI Polish + Release ProGuard + 48h Dogfood) | 1.5–2 days |
| **Total Sideloaded Production-Quality Build** | **~10–13 focused days** |
| Phase 7 (Play Store Review & Waiting, optional) | +2–4 weeks |

---

## 8. Immediate Next Step (Before Writing Any Code)

1. Review & approve these 4 docs (`DEVELOPMENT_PLAN.md`, `EDGE_CASES_AND_RISKS.md`, `ANDROID_NATIVE_REFERENCE.md`, `ENGINEERING_GUARDRAILS.md`).
2. Confirm 3 quick product choices (see final response):
   - Primary target first: **Sideloaded Moto G16 APK** (recommended) vs strict Play Store flavor from Day 1?
   - Initial **VoIP support** (WhatsApp/Telegram) in v1 or defer to v1.1 after cellular is rock-solid?
   - Exact **voice command phrases** & announcement **language** (English / Hindi / Hinglish).
