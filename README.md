# EchoCall

Offline hands-free caller announcer & voice-command assistant for Android (Flutter UI + native Kotlin call pipeline).

## Features
- **Custom Caller Aliases:** Local Room SQLite DB with E.164 normalization (`libphonenumber`) and system Contact Picker (`ACTION_PICK`).
- **Spoken Announcements:** Android `TextToSpeech` with crash-safe ringtone ducking/restore (`AudioSnapshotStore`) and modern Bluetooth routing (`setCommunicationDevice`).
- **Offline English Voice Commands:** On-device streaming keyword spotting (`sherpa-onnx` v2.0.4 + INT8 Zipformer2 Gigaspeech 3.3M model) for `"Pick up"`, `"Silence"`, and `"Reject"`.

## Setup
1. Fetch the prebuilt Sherpa-ONNX AAR (ignored in git due to GitHub's 50 MB file warning):
   ```powershell
   .\scripts\fetch_sherpa_aar.ps1
   ```
2. Install Dart dependencies:
   ```powershell
   flutter pub get
   ```
3. Build sideload APK (`arm64`):
   ```powershell
   flutter build apk --release --flavor sideload --target-platform android-arm64
   ```

## Docs
- [DEVELOPMENT_PLAN.md](docs/DEVELOPMENT_PLAN.md)
- [EDGE_CASES_AND_RISKS.md](docs/EDGE_CASES_AND_RISKS.md)
- [ANDROID_NATIVE_REFERENCE.md](docs/ANDROID_NATIVE_REFERENCE.md)
- [ENGINEERING_GUARDRAILS.md](docs/ENGINEERING_GUARDRAILS.md)
