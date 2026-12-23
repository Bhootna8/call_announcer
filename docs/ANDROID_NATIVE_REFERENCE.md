# Android Native & Platform API Reference (Verified)

> **Purpose:** Ground-truth technical reference verified against official Android docs, AOSP source, and Google Play policy pages on **2026-12-22**. Check this file before writing Kotlin native code — do **not** rely on memory or outdated tutorials.

---

## 1. Incoming Call Capture APIs

### A. `CallScreeningService` (Android 10+ / API 29+)
- **Manifest:** `android:permission="android.permission.BIND_SCREENING_SERVICE"`, `android:exported="true"`, intent action `android.telecom.CallScreeningService`.
- **Runtime Role:** Request `RoleManager.ROLE_CALL_SCREENING` via `roleManager.createRequestRoleIntent(...)`.
- **Critical Behavior — Contacts Filtering:**
  - By default (when `READ_CONTACTS` is **NOT** granted), **only calls NOT in the user's contacts** (`PhoneAccount.SCHEME_TEL`) are passed to `onScreenCall(Call.Details)`.
  - If `READ_CONTACTS` **is** granted, calls from saved contacts are also passed.
- **5-Second Rule:** Must call `respondToCall(callDetails, response)` within 5 seconds or Telecom unbinds the service. **Our rule:** respond in **<50ms** with `disallowCall=false`, `rejectCall=false`, and hand off asynchronously.
- **Data Available:** `callDetails.callDirection`, `callDetails.handle?.schemeSpecificPart`, `callDetails.handlePresentation`, `callDetails.accountHandle` (Dual-SIM).

### B. `NotificationListenerService` (API 18+)
- **Manifest:** `android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"`, `android:exported="true"`, intent action `android.service.notification.NotificationListenerService`.
- **Why We Need It:**
  1. Captures **saved contacts** even when `READ_CONTACTS` is NOT granted (Google Phone / OEM dialer posts incoming call notification).
  2. Captures **VoIP calls** (WhatsApp, Telegram) which never hit `CallScreeningService`.
  3. Provides `sbn.notification.actions` (`Notification.Action.actionIntent` `PendingIntent`) for fallback **Answer / Decline** execution (essential for VoIP and OEMs where `TelecomManager` is restricted).
- **Sideload Quirk (Android 13+):** Users installing an APK outside Play Store must first enable *App Info → ⋮ → Allow restricted settings* before Android lets them toggle Notification Access ON.
- **Caveat:** Does **NOT** grant a blanket exemption to launch arbitrary background foreground services.

### C. `TelephonyCallback.CallStateListener` (Android 12+ / API 31+)
- Replaces deprecated `PhoneStateListener`.
- **Critical Fact:** `onCallStateChanged(state: Int)` **does NOT provide the phone number** (only `CALL_STATE_IDLE`, `CALL_STATE_RINGING`, `CALL_STATE_OFFHOOK`).
- **Why We Still Use It:** Reliable call-lifecycle signal to immediately stop TTS/KWS and restore audio when the user manually picks up (`OFFHOOK`) or the call drops (`IDLE`).
- Requires `READ_PHONE_STATE` (check if needed on target device/fallback to NLS removal + timer).

---

## 2. Call Control APIs (`TelecomManager` & Alternatives)

| Method | Status | Exact Permission / Role Required | Safe For Non-Dialer App? |
| --- | --- | --- | --- |
| `TelecomManager.acceptRingingCall()` | Deprecated in API 29 (still present) | `ANSWER_PHONE_CALLS` (dangerous runtime perm) OR `MODIFY_PHONE_STATE` | Usually works on cellular; **wrap in `try/catch SecurityException`** & keep `Notification.Action` fallback. |
| `TelecomManager.endCall()` | Deprecated in API 29 (still present) | `ANSWER_PHONE_CALLS` OR `MODIFY_PHONE_STATE` | Usually works on cellular; **wrap in `try/catch SecurityException`** & keep `Notification.Action` fallback. |
| `TelecomManager.silenceRinger()` | Active | **`MODIFY_PHONE_STATE` (privileged/signature) OR Default Dialer (`ROLE_DIALER`)** | **NO** — fails for non-dialer apps! Use `AudioManager.adjustStreamVolume(STREAM_RING, ADJUST_MUTE, 0)` with DND access instead. |
| `AudioManager.adjustStreamVolume(STREAM_RING, ADJUST_MUTE, 0)` | Active | `ACCESS_NOTIFICATION_POLICY` (user grants in `ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS`) on API 24+ | **YES** — if `isNotificationPolicyAccessGranted == true`. Otherwise throws `SecurityException: Not allowed to change Do Not Disturb state`. |
| `Notification.Action.actionIntent.send()` | Active (may face OEM/background restrictions) | Active `NotificationListenerService` | Fallback for OEM cellular & primary for VoIP (WhatsApp/Telegram). Test on Moto G16! |

---

## 3. Contacts Access & Google Play Policy (2026–2027)

- **Android Contact Picker (`Intent.ACTION_PICK` + `ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE`):**
  - Grants temporary read access to the **single selected phone record URI**.
  - Requires **NO `READ_CONTACTS` permission**.
- **Google Play Contacts Permission Policy:**
  - Enforced **January 27, 2027** for apps targeting **Android 17 (API 37+)** (tightening through 2027).
  - Apps that only need selective contact picks **must** use the Android Contact Picker instead of broad `READ_CONTACTS`.
- **Google Play Call Log Policy:**
  - `READ_CALL_LOG` restricted strictly to default Phone/SMS/Assistant apps or narrow approved core exceptions (caller ID/spam, companion). Never needed in our app!
  - Account verification via flash calls is also explicitly banned.
- **Google Play Accessibility Policy:**
  - Do **NOT** use `AccessibilityService` or `isAccessibilityTool=true` for call answering.

---

## 4. Foreground Service & Background Restrictions (Android 14–17)

| Android Version | API | Key Restriction Affecting This App |
| --- | --- | --- |
| **Android 14** | 34 | Explicit `android:foregroundServiceType` + matching `FOREGROUND_SERVICE_*` permission mandatory (crashes with `MissingForegroundServiceTypeException` / `SecurityException`). **`phoneCall` FGS type requires `MANAGE_OWN_CALLS` or `ROLE_DIALER`** (`ROLE_CALL_SCREENING` does NOT qualify!). `microphone` FGS requires granted `RECORD_AUDIO`. |
| **Android 15** | 35 | **`SYSTEM_ALERT_WINDOW` alone is NOT enough** to start FGS from background — a visible `TYPE_APPLICATION_OVERLAY` window must currently be shown. Starting restricted types (`phoneCall`, `microphone`, `camera`, `mediaPlayback`, `dataSync`) from `BOOT_COMPLETED` throws `ForegroundServiceStartNotAllowedException`. |
| **Android 16** | 36 | Stricter background job/work quotas from foreground services. |
| **Android 17** | 37 | **Background Audio Hardening:** Background audio playback, focus requests, and volume changes require a visible Activity OR a WIU-capable FGS (cannot be `shortService`). Violations **fail silently** (no exception; focus returns `AUDIOFOCUS_REQUEST_FAILED`). |

### Critical Implication for `microphone` Access During Calls
- We must **verify on Moto G16** in Phase 4 whether our app can start/read `AudioRecord` from:
  1. An already-running **user-initiated** `CallGuardForegroundService` (toggled ON by user in UI while app is visible — guaranteed while-in-use capability!).
  2. Directly upon incoming call callback from `CallScreeningService` / `NotificationListenerService`.
  3. With a minimal visible incoming-call overlay pill (`TYPE_APPLICATION_OVERLAY`) showing *"Listening for Pick up / Silence..."*.
- **Document the exact verified winning path here after Phase 4 hardware testing.**

---

## 5. Audio Routing & Text-to-Speech (Modern APIs)

- **Deprecated — DO NOT USE:** `startBluetoothSco()`, `stopBluetoothSco()`, `setBluetoothScoOn()`.
- **Modern Standard (API 31+):**
  - `AudioManager.availableCommunicationDevices`
  - `AudioManager.setCommunicationDevice(device: AudioDeviceInfo)`
  - `AudioManager.clearCommunicationDevice()`
  - `AudioManager.registerAudioDeviceCallback(...)`
  - Handles Bluetooth HFP, **LE Audio**, hearing aids, and wired headsets uniformly.
- **Android 17 AMSCO:** Audio Managed SCO moves SCO management into the audio framework automatically based on active audio mode & stream path.
- **Audio Focus:** Use `AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)` (always check return value == `AUDIOFOCUS_REQUEST_GRANTED`).
- **TextToSpeech:**
  - Always set `AudioAttributes` (`USAGE_VOICE_COMMUNICATION` when BT/comm device active, or `USAGE_MUSIC` / `USAGE_ASSISTANT` when speaker active — **never rely on `STREAM_RING` if ducking `STREAM_RING`!**).
  - Always pass a non-null `utteranceId` to `tts.speak(...)` so `UtteranceProgressListener` callbacks fire.
  - Check `tts.isLanguageAvailable(locale)` and prompt `TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA` if `LANG_MISSING_DATA`.

---

## 6. Offline Keyword Spotting Engine Comparison

| Feature | **Sherpa-ONNX KWS (Chosen)** | Vosk (Small) | Picovoice Porcupine | Android On-Device `SpeechRecognizer` |
| --- | --- | --- | --- | --- |
| **License** | **Apache 2.0** (free commercial) | Apache 2.0 (check models) | Proprietary / Freemium (MAU cap + AccessKey) | OS built-in |
| **Model Size** | **~5.3 MB** (`zipformer-gigaspeech-3.3M` INT8) | ~40–50 MB | ~500 KB–3 MB / keyword | 0 MB (depends on OEM/Google pack) |
| **Runtime Size** | ~15–30 MB (ONNX Runtime per ABI) | ~10–25 MB | ~2–5 MB | 0 MB |
| **Custom Keywords** | **Open-vocabulary** via `keywords.txt` (no retraining!) | Grammar-constrained | Web console `.ppn` files | Full free-form ASR (noisy for commands) |
| **RAM Overhead** | Low | High (~250–300 MB) | Very low | Variable / bound service |
| **Offline Latency** | **~150–400 ms** streaming | ~400–800 ms | <200 ms | Often 1–2s + background quirks |
| **100% Local** | Yes | Yes | Yes (needs AccessKey) | Only if pack installed |

### Sherpa-ONNX Chosen Model Files (`sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01`)
- **Use the STANDARD archive (NOT `-mobile`!)**: Upstream issue `k2-fsa/sherpa-onnx#4443` causes the `-mobile` static graph to crash at `/downsample/Reshape_1` (`{17,1,128}` vs `{8,2,1,128}`) on `sherpa-onnx v2.0.3/v2.0.4`.
- **Set `modelType = "zipformer2"`** (NOT `"zipformer"` — encoder metadata has no `attention_dims`).
- `encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx` (~4 MB)
- `decoder-epoch-12-avg-2-chunk-16-left-64.onnx` (~1 MB)
- `joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx` (~163 KB)
- `bpe.model` (~245 KB)
- `tokens.txt` (~5 KB)
- `keywords.txt` (UTF-8 BPE tokens using `▁` prefix, generated against `tokens.txt`)
- Local AAR: `android/app/libs/sherpa-onnx-2.0.4.aar`.
- **Audio input format:** `16000 Hz`, `1 channel (mono)`, `16-bit PCM` normalized to `FloatArray` in `[-1.0, 1.0]`.

---

## 7. Permission Matrix: `sideload` vs `playStore`

| Permission / Role | `sideload` (Moto G16) | `playStore` (Future) | Purpose |
| --- | --- | --- | --- |
| `ROLE_CALL_SCREENING` | Required | Required | Unknown caller ID (`onScreenCall`) |
| `BIND_NOTIFICATION_LISTENER_SERVICE` | Required | Optional/Justified | Saved contacts + VoIP + Action fallback |
| `RECORD_AUDIO` | Required | Required | 3–5s offline KWS window |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MICROPHONE` | Required | Required | Background/screen-off mic window compliance |
| `POST_NOTIFICATIONS` | Required (API 33+) | Required (API 33+) | FGS & diagnostic notifications |
| `ACCESS_NOTIFICATION_POLICY` | Recommended | Recommended | Mute/duck `STREAM_RING` without DND crash |
| `ANSWER_PHONE_CALLS` | Required | Restricted (declare) | Cellular `acceptRingingCall()` / `endCall()` |
| `READ_PHONE_STATE` | Required | Evaluate | `TelephonyCallback` + Dual-SIM lookup |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Recommended | Restricted (use Settings intent) | OEM survival |
| `READ_CONTACTS` | Optional fallback | **OMITTED** | Contact Picker (`ACTION_PICK`) needs zero perm |
| `READ_CALL_LOG` | **OMITTED** | **OMITTED** | Never needed |
| `FOREGROUND_SERVICE_PHONE_CALL` | **OMITTED** | **OMITTED** | Illegal without `ROLE_DIALER` / `MANAGE_OWN_CALLS` |

---

## 9. Verified Target Hardware Profile (Phase 0 Discovery)
- **Device:** `motorola moto g64 5G` (`cancunf_g_syspq`, device `cancunf`, serial `ZA222MM3V9`)
- **Android Version:** **Android 15 (API 35)** — all Android 14 & 15 FGS/overlay/background-start restrictions are actively enforced on this device.
- **CPU ABIs:** `arm64-v8a, armeabi-v7a, armeabi` (primary: `arm64-v8a`)
- **Default Dialer (`ROLE_DIALER`):** `com.google.android.dialer`
- **Initial Call Screening Role (`ROLE_CALL_SCREENING`):** `com.google.android.dialer`
- **VoIP Apps Installed:** `com.whatsapp`
- **Google Phone Notification Discovery (Verified on Real Call!):** `com.google.android.dialer` provides the **real phone number for saved contacts even WITHOUT `READ_CONTACTS`** inside `EXTRA_CALL_PERSON.uri` — **URL-encoded** (e.g. `tel:%2B917979930638`), plus `actions=[Decline, Answer]`! Always decode percent-encoding (`%2B` → `+`) before passing to `PhoneNormalizer`.
- **KWS Verification:** Standard dynamic `sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01` + `modelType = "zipformer2"` + `AudioSource.MIC` (AGC + bounded `4x` gain) / `VOICE_COMMUNICATION` (headset) passed all Moto G64 5G pickup, echo, and headset tests.

---

## 10. Primary Documentation Links
- CallScreeningService: https://developer.android.com/reference/android/telecom/CallScreeningService
- Foreground Service Types: https://developer.android.com/develop/background-work/services/fgs/service-types
- FGS Background Start Restrictions: https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- Android 17 Behavior Changes (Audio): https://developer.android.com/about/versions/17/behavior-changes-17
- AudioManager Communication Devices: https://developer.android.com/reference/android/media/AudioManager#setCommunicationDevice(android.media.AudioDeviceInfo)
- TelephonyCallback: https://developer.android.com/reference/android/telephony/TelephonyCallback
- Contacts Picker (`ACTION_PICK`): https://developer.android.com/guide/components/intents-common#Contacts
- Sherpa-ONNX KWS Docs: https://k2-fsa.github.io/sherpa/onnx/kws/index.html
- Pigeon (Flutter): https://pub.dev/packages/pigeon
- Google Play Contacts Policy: https://support.google.com/googleplay/android-developer/answer/9888170
