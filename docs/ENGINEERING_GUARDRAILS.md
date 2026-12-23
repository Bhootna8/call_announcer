# Engineering Guardrails & Coding Standards

> Read this document before implementing or modifying **any** feature. These rules exist specifically to prevent hallucinations, silent Android regressions, permanently muted phones, and spaghetti platform-channel bugs.

---

## 1. Anti-Hallucination & Safety Guardrails (Hard Rules)

1. **Verify Android APIs before coding:** Never invent methods, intent extras, or permission flags. When unsure of an API signature, SDK version gate, or Play Store rule, verify against `docs/ANDROID_NATIVE_REFERENCE.md` or live official documentation first.
2. **Never use deprecated/forbidden APIs:**
   - ❌ `PhoneStateListener` → ✅ `TelephonyCallback.CallStateListener` (API 31+)
   - ❌ `startBluetoothSco()` / `stopBluetoothSco()` / `setBluetoothScoOn()` → ✅ `setCommunicationDevice()` / `clearCommunicationDevice()` (API 31+)
   - ❌ `foregroundServiceType="phoneCall"` (without `ROLE_DIALER` / `MANAGE_OWN_CALLS`) → crashes API 34+!
   - ❌ `TelecomManager.silenceRinger()` (for non-dialer) → requires `MODIFY_PHONE_STATE`; use `AudioManager` + DND access check!
   - ❌ `READ_CALL_LOG` → never declare.
   - ❌ `READ_CONTACTS` in `playStore` flavor → use Contact Picker (`ACTION_PICK`).
   - ❌ `AccessibilityService` hacks for call control.
   - ❌ Calling `startForegroundService()` of restricted type from `BOOT_COMPLETED`.
   - ❌ Kotlin `!!` non-null assertions on `Call.Details`, `Uri`, `Notification.extras`, `Cursor`, or Pigeon payloads.
3. **Never touch `*.g.dart` or `*.g.kt` generated files by hand.** Edit `pigeons/call_announcer_api.dart` and re-run Pigeon codegen.
4. **Never pass raw `Map<String, dynamic>` or untyped `MethodChannel` calls.** Define explicit typed Pigeon data classes.
5. **Never block `CallScreeningService.onScreenCall()`.** Respond via `respondToCall()` in **<50ms**; dispatch pipeline asynchronously.
6. **Never leave audio/mic hardware leaked.** Every `AudioSnapshot` duck/mute, audio focus request, communication device override, and `AudioRecord` instance MUST be restored/released in `finally` with `NonCancellable` cleanup.
7. **Always respect real hardware verification.** Passing `flutter analyze` or unit tests does **NOT** mean background telephony/audio works on Android. Each phase must pass its Moto G16 **Validation Gate** in `docs/DEVELOPMENT_PLAN.md` before moving to the next phase.
8. **Single change scope & rollback safety.** Build one pillar at a time. Never refactor working audio/KWS code while adding unrelated UI polish.

---

## 2. Flutter / Dart Coding Standards

Follow `flutter-patterns` conventions:
- **State management:** Riverpod (`flutter_riverpod` + `riverpod_annotation` where helpful; `ref.watch(...select(...))` for granular rebuilds; `AsyncValue` for async states).
- **Navigation:** GoRouter with typed routes (5 screens max).
- **Structure:** Feature-first under `lib/features/<feature>/{data,domain,presentation}` + `lib/core/` + `lib/shared/`.
- **Imports:** `package:<app_name>/...` exclusively (no relative `../../` imports).
- **Styling:** Never use `Color.withOpacity()` — use `Color.withAlpha()`.
- **Performance:** All static widgets must be `const`. Extract shared UI pieces to `lib/shared/widgets/`.
- **Screen size limit:** **No screen file may exceed 300 lines.** Extract dialogs, sheets, and cards into reusable widgets under `lib/shared/widgets/` or `features/<feature>/presentation/widgets/`.
- **User-friendly copy:** Never expose raw developer jargon (`E.164`, `TTS`, `VoIP`, `Pigeon`, `RAW`, `READ_CALL_LOG`, `strategy=...`) in primary user-facing labels, placeholders, or dialogs. Keep technical metadata tucked subtly in logs/secondary info where needed.
- **Platform Access:** Flutter code never accesses telephony, SQLite alias table, TTS, or mic directly — everything goes through Pigeon repositories injected via Riverpod providers.
- **No dead UI / fake toggles:** Every switch or slider in Settings must persist to native `AppSettings` and be actively read by Kotlin.

---

## 3. Kotlin / Android Coding Standards

- **Concurrency:** Kotlin Coroutines with `Dispatchers.IO` (DB/file), `Dispatchers.Default` (PCM/matching), `Dispatchers.Main` (`TextToSpeech` creation/calls if required by engine). Use `Mutex` inside `CallPipelineOrchestrator` to guarantee strictly one active audio session at a time.
- **Null Safety:** Defensive parsing for every system object (`callDetails.handle`, `extras.getCharSequence(...)`, `action.actionIntent`). Use explicit fallback values and log anomalies to diagnostic ring buffer.
- **Error Handling:**
  - Never silently swallow `SecurityException`, `IllegalStateException`, or `ForegroundServiceStartNotAllowedException`. Log structured event codes (`ERR_DND_DENIED`, `ERR_BG_FGS_BLOCKED`, `ERR_MIC_SILENCE`, `ERR_ACCEPT_FALLBACK`) into the Room diagnostic table!
  - Throw typed `FlutterError(code, message, details)` from Pigeon `@HostApi` implementations.
- **No Heavy Dependency Injection bloat:** Simple manual app container (`AppContainer` initialized in `Application` class) so `CallScreeningService`, `NotificationListenerService`, and `MainActivity` share the **exact same singletons** (Room DB, `CallPipelineOrchestrator`, `AudioSnapshotStore`) even when `MainActivity` was never launched!
- **R8 / ProGuard & Asset Rules:** Keep rules verified early (Phase 4 & 6) for:
  - `com.k2fsa.sherpa.onnx.**`
  - Room generated classes
  - `com.google.i18n.phonenumbers.**`
  - `androidResources { noCompress += listOf("onnx", "model", "txt") }` (Gradle AGP 8+)
- **Structured Logging:** Prefix logcat tags with `CallAnnouncer/` (e.g., `CallAnnouncer/Pipeline`, `CallAnnouncer/Audio`, `CallAnnouncer/KWS`) AND write key transitions to the persistent Room `diagnostic_logs` table.
- **Privacy:** Mask/redact raw phone numbers in exported diagnostic logs by default (e.g., `+91******3210`) unless user explicitly toggles "Include full numbers in export."

---

## 4. Architecture Decision Records (ADRs)

| ADR | Decision | Reason | Alternatives Rejected |
| --- | --- | --- | --- |
| **ADR-001** | 100% native Kotlin call pipeline; Flutter only for UI/config | Flutter engine is dead when screen is locked / app swiped away; background isolate boot is slow & fragile for 5s ring windows. | Running TTS/KWS/DB inside Dart background isolate (`flutter_background_service`). |
| **ADR-002** | Room SQLite in Kotlin as single source of truth | Zero lock contention, instant reads inside `CallScreeningService`, type-safe DAOs, works when Flutter is dead. | Hive/Isar (Dart-only), two separate DBs (drift/sync bugs), SharedPreferences (not queryable). |
| **ADR-003** | Pigeon for Dart ↔ Kotlin bridge | Compile-time type safety, `suspend` coroutine support, zero stringly-typed channel bugs. | Raw `MethodChannel` with `Map<String, dynamic>`. |
| **ADR-004** | Sherpa-ONNX KWS INT8 (`zipformer-gigaspeech-3.3M`) | Apache 2.0, ~5.3 MB model, open-vocabulary `keywords.txt`, true streaming offline low latency, no AccessKey/MAU trap. | Porcupine (proprietary/AccessKey), Vosk (~50 MB + high RAM), Android `SpeechRecognizer` (cloud lag/unreliable). |
| **ADR-005** | `sideload` + `playStore` Gradle product flavors | Fast clean personal build on Moto G16 without violating future Play Store compliance architecture. | Single monolithic manifest with `READ_CALL_LOG` / `READ_CONTACTS`. |
| **ADR-006** | Built-in Simulator / Dry-Run mode | Enables deterministic testing of audio ducking, TTS, echo loop, and KWS in seconds without needing a second phone. | Testing only via real cellular calls. |
| **ADR-007** | Mandatory persisted `AudioSnapshot` + crash recovery | Prevents the #1 catastrophic utility bug: leaving the user's phone muted after a crash or killed process. | In-memory `val oldVol` variable only. |

---

## 5. Definition of Done (Checklist Per Phase)

Before marking any phase complete and moving forward:
- [ ] All code adheres to Dart & Kotlin rules above (zero `!!`, zero deprecated APIs, zero hand-edited generated files).
- [ ] `flutter analyze` passes with 0 errors/warnings.
- [ ] Relevant unit tests (JUnit / `flutter test`) added and passing.
- [ ] Build succeeds (`flutter build apk --debug --flavor sideload`).
- [ ] **Real device test executed on Moto G16** matching the phase's Validation Gate in `docs/DEVELOPMENT_PLAN.md`.
- [ ] Any surprising device/OEM behavior (e.g., exact Google Phone notification extras, exact FGS behavior, exact TTS stream) recorded in `docs/ANDROID_NATIVE_REFERENCE.md`.
- [ ] `docs/EDGE_CASES_AND_RISKS.md` updated if any new edge case is discovered.
