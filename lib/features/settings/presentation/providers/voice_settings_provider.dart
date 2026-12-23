import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

final voiceSettingsHostApiProvider = Provider<VoiceSettingsHostApi>((ref) {
  return VoiceSettingsHostApi();
});

class VoiceSettingsNotifier extends AsyncNotifier<VoiceSettings> {
  @override
  Future<VoiceSettings> build() {
    return ref.watch(voiceSettingsHostApiProvider).getSettings();
  }

  Future<void> updateSettings(VoiceSettings next) async {
    state = AsyncData(next);
    final saved = await ref
        .read(voiceSettingsHostApiProvider)
        .saveSettings(next);
    state = AsyncData(saved);
    ref.invalidate(voiceEngineStatusProvider);
  }

  Future<void> previewVoice(String text, {bool testRingtoneDuck = false}) {
    return ref
        .read(voiceSettingsHostApiProvider)
        .previewVoice(text, testRingtoneDuck);
  }

  Future<VoiceCommandTestResult> testVoiceCommand({
    required int windowMs,
    required String sensitivity,
  }) {
    return ref
        .read(voiceSettingsHostApiProvider)
        .testVoiceCommand(windowMs, sensitivity);
  }

  Future<VoiceCommandTestResult> runEchoLoopTest() {
    return ref.read(voiceSettingsHostApiProvider).runEchoLoopTest();
  }

  Future<void> setHandsFreeModeEnabled(bool enabled) async {
    await ref
        .read(voiceSettingsHostApiProvider)
        .setHandsFreeModeEnabled(enabled);
    await Future<void>.delayed(const Duration(milliseconds: 250));
    ref.invalidate(voiceEngineStatusProvider);
  }

  Future<void> restoreAudioNow() async {
    await ref.read(voiceSettingsHostApiProvider).restoreAudioNow();
    ref.invalidate(voiceEngineStatusProvider);
  }

  Future<void> openTtsInstallSettings() {
    return ref.read(voiceSettingsHostApiProvider).openTtsInstallSettings();
  }
}

final voiceSettingsProvider =
    AsyncNotifierProvider<VoiceSettingsNotifier, VoiceSettings>(
      VoiceSettingsNotifier.new,
    );

final voiceEngineStatusProvider = FutureProvider<VoiceEngineStatus>((ref) {
  return ref.watch(voiceSettingsHostApiProvider).getVoiceEngineStatus();
});
