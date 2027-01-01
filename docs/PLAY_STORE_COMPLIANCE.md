# EchoCall — Google Play Store Compliance Kit (Phase 7)

> **Flavor:** `playStore` (`applicationId`: `com.nks.echocall`)  
> **Target SDK:** `36` | **Min SDK:** `29`  
> **Privacy Model:** 100% on-device. No backend, no cloud APIs, no ads, no analytics, no accounts.

---

## 1. Verified `playStore` Permission Audit

| Permission / Role | Status | Purpose |
| --- | --- | --- |
| `READ_CALL_LOG` | **NOT DECLARED** | Avoided completely (no default dialer requirement). |
| `READ_CONTACTS` | **NOT DECLARED** | Avoided completely (uses single-contact `ACTION_PICK` Contact Picker). |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | **NOT DECLARED** (`sideload` only) | `playStore` opens generic `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`. |
| `AccessibilityService` | **NOT DECLARED** | Avoided completely. |
| `INTERNET` | **NOT DECLARED** | Offline-only app (no network calls). |
| `ROLE_CALL_SCREENING` (`CallScreeningService`) | Declared | Captures unknown incoming caller numbers without `READ_CALL_LOG`. |
| `NotificationListenerService` | Declared | Reads incoming call alerts for saved contacts and VoIP apps (WhatsApp/Telegram) and caches live Answer/Decline actions. |
| `READ_PHONE_STATE` | Declared | Tracks `IDLE` / `RINGING` / `OFFHOOK` lifecycle and Dual-SIM slot info. |
| `POST_NOTIFICATIONS` | Declared | Shows the user-initiated Hands-Free Mode foreground notification. |
| `ACCESS_NOTIFICATION_POLICY` | Declared | Temporarily mutes/restores `STREAM_RING` during spoken announcements (crash-safe snapshot). |
| `RECORD_AUDIO` + `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MICROPHONE` | Declared | User-initiated Hands-Free Mode FGS + bounded 3–8s offline English keyword spotting (`"Pick up"`, `"Silence"`, `"Reject"`). |
| `ANSWER_PHONE_CALLS` | Declared | Executes cellular `acceptRingingCall()` / `endCall()` on explicit spoken command. |

---

## 2. Privacy Policy Draft (Host at a public HTTPS URL)

**Effective Date:** YYYY-MM-DD  
**App Name:** EchoCall  
**Contact:** `YOUR_EMAIL@EXAMPLE.COM`

1. **Overview:** EchoCall is a hands-free incoming caller announcer and offline voice-command assistant. Everything runs locally on your Android device.
2. **Data We Collect or Transmit:** **None.** EchoCall has no backend servers, no user accounts, no advertising SDKs, and no analytics SDKs. It does not even request the `INTERNET` permission.
3. **Data Stored Locally on Your Device:**
   - **Caller Aliases:** Only the contacts or phone numbers you manually add or select through Android's single-contact picker (`ACTION_PICK`), along with the spoken name you choose.
   - **Voice & App Preferences:** Selected TTS language, speaking speed, listen window, sensitivity, and call rules.
   - **Local Diagnostic Logs:** A capped ring buffer (max 500 entries) stored on your device for troubleshooting. Phone numbers are masked in logs.
   - You can clear logs or delete saved callers anytime inside the app, or remove all data by uninstalling EchoCall.
4. **Permissions Used:**
   - *Call Screening Role & Phone State:* Detects incoming calls and whether a call is ringing, answered, or ended.
   - *Notification Access:* Reads incoming call alerts (including saved contacts and optional WhatsApp/Telegram calls) so EchoCall can announce them and perform your spoken Answer/Decline command.
   - *Microphone & Foreground Service (Microphone):* Activated only when you explicitly turn on Hands-Free Mode or tap **Try Command**, and listens only in short 3–8 second windows using an on-device offline model. Audio is never recorded, saved, or uploaded.
   - *Answer Phone Calls:* Lets EchoCall answer or reject a ringing cellular call when you say `"Pick up"` or `"Reject"`.
   - *Do Not Disturb Policy Access:* Temporarily pauses the ringtone while speaking a caller's name, then restores your previous volume.
5. **Optional Purchases (Google Play Billing):** If you buy an optional one-time upgrade (*EchoCall Pro*) or leave a tip, payment is handled directly by Google Play. EchoCall never sees, collects, or stores your card details or billing address.
6. **Third-Party Sharing:** We never sell, share, or transfer any user data to third parties.
7. **Children's Privacy:** EchoCall does not knowingly collect personal information from anyone, including children.
8. **Changes & Contact:** Updates to this policy will be posted at this URL. Questions: `YOUR_EMAIL@EXAMPLE.COM`.

---

## 3. Google Play Data Safety Form Answers

- **Does your app collect or share any of the required user data types?** → **No**
- *(All processing is strictly ephemeral/on-device with no network transmission.)*
- **Is all user data encrypted in transit?** → Not applicable (no data transmitted).
- **Can users request data deletion?** → Users can delete aliases/logs directly in the app or uninstall the app.

---

## 4. Play Console Permission Declaration Drafts

### A. Foreground Service (`microphone`)
- **Core user-facing use case:** Hands-free accessibility / driving assistant.
- **Why it is required:** Users explicitly toggle **Hands-free mode** ON from visible UI so EchoCall can open a short (3–8s) offline microphone window immediately after speaking an incoming caller's name, allowing them to say `"Pick up"`, `"Silence"`, or `"Reject"` without touching the screen.
- **User control:** Persistent foreground notification with a **Turn off** action; never listens 24/7.

### B. `ANSWER_PHONE_CALLS`
- **Core functionality:** Executes the user's explicit spoken `"Pick up"` or `"Reject"` command on an incoming cellular call for hands-free driving safety and accessibility.
- **Not a default dialer:** Does not replace the Phone app or request `READ_CALL_LOG`.

### C. `NotificationListenerService` (Prominent Disclosure Recommended)
- **Why it is required:** `CallScreeningService` omits saved contacts without broad `READ_CONTACTS`, and VoIP apps (WhatsApp/Telegram) do not pass through `CallScreeningService`. Reading incoming `CATEGORY_CALL` notifications lets EchoCall announce saved contacts and optional VoIP calls without requesting `READ_CONTACTS` or `READ_CALL_LOG`. When users explicitly enable the optional *Read incoming messages* setting (off by default), EchoCall also announces selected messenger notifications locally with headset-only, selected-callers-only, group-mute, cooldown, and OTP/bank-alert skip guardrails. Message contents are never saved, logged, or transmitted.

---

## 5. Reviewer Demo Video Script (60–90 Seconds)

Record a single unedited screen recording (with voiceover/captions):
1. **0:00–0:15:** Open EchoCall → **Home** tab → show **Setup** screen explaining each permission plainly.
2. **0:15–0:30:** Open **Callers** → tap **Add Caller** → **Choose from Contacts** (`ACTION_PICK`) → show only the selected contact is imported (no broad Contacts permission popup).
3. **0:30–0:45:** Open **Voice** → tap **Hear Voice** → toggle **Hands-free mode** ON (show persistent notification with **Turn off**) → tap **Try Command** and say `"Pick up"`.
4. **0:45–1:15:** Trigger a live incoming cellular call → EchoCall announces the alias → user says `"Pick up"` → call answers cleanly; briefly show **Turn off** stops the foreground service.

---

## 6. Release Signing & `.aab` Build Checklist

1. **Generate upload keystore (keep backed up safely, NEVER commit):**
   ```powershell
   keytool -genkey -v -keystore android/app/upload-keystore.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
   ```
2. **Configure `android/key.properties`** (copy from `android/key.properties.example`).
3. **Clean stale native intermediates before release build** (important on AGP 9.0.1 / Flutter 3.44.2 when Pigeon changes):
   ```powershell
   Remove-Item -Recurse -Force -ErrorAction SilentlyContinue build\app\intermediates\merged_jni_libs, build\app\intermediates\merged_native_libs, build\app\intermediates\stripped_native_libs, build\app\intermediates\flutter\playStoreRelease, build\app\outputs\bundle
   ```
4. **Build signed Play Store App Bundle (`.aab`):**
   ```powershell
   flutter build appbundle --release --flavor playStore
   ```
   Output: `build\app\outputs\bundle\playStoreRelease\app-playStore-release.aab`
5. **Pre-submission checks:**
   - [ ] Update `version:` in `pubspec.yaml` before each upload.
   - [ ] Confirm `merged manifest` contains NO `READ_CALL_LOG`, `READ_CONTACTS`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, or `INTERNET`.
   - [ ] Host Privacy Policy HTTPS URL and paste into Play Console.
   - [ ] Complete **Data Safety**, **App Content**, **Permission Declarations**, and attach demo video.
   - [ ] Upload to **Closed Testing** track (personal developer accounts require ≥12–20 opted-in testers for 14 consecutive days per current Play Console rules).
   - [ ] Remove/disable any debug-only artifacts (note: `kws_debug_last.wav` is already gated on `FLAG_DEBUGGABLE`, so release builds never write it).
