import 'package:call_announcer/features/aliases/presentation/providers/aliases_provider.dart';
import 'package:call_announcer/features/dashboard/presentation/providers/device_environment_provider.dart';
import 'package:call_announcer/features/diagnostics/presentation/providers/diagnostics_provider.dart';
import 'package:call_announcer/features/onboarding/presentation/providers/setup_provider.dart';
import 'package:call_announcer/features/settings/presentation/providers/voice_settings_provider.dart';
import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:call_announcer/main.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

class _FakeAliasesNotifier extends AliasesNotifier {
  _FakeAliasesNotifier(this._initial);

  final AliasListState _initial;

  @override
  Future<AliasListState> build() async => _initial;
}

class _FakeSetupHealthNotifier extends SetupHealthNotifier {
  _FakeSetupHealthNotifier(this._initial);

  final PermissionHealth _initial;

  @override
  Future<PermissionHealth> build() async => _initial;
}

class _FakeDiagnosticsLogsNotifier extends DiagnosticsLogsNotifier {
  _FakeDiagnosticsLogsNotifier(this._initial);

  final List<DiagnosticLogEntry> _initial;

  @override
  Future<List<DiagnosticLogEntry>> build() async => _initial;
}

class _FakeVoiceSettingsNotifier extends VoiceSettingsNotifier {
  _FakeVoiceSettingsNotifier(this._initial);

  final VoiceSettings _initial;

  @override
  Future<VoiceSettings> build() async => _initial;
}

void main() {
  testWidgets('All 4 tabs and Diagnostics route render cleanly', (tester) async {
    final fakeEnv = DeviceEnvironment(
      manufacturer: 'motorola',
      model: 'moto g64 5G',
      androidRelease: '15',
      sdkInt: 35,
      supportedAbis: const ['arm64-v8a'],
      packageName: 'com.callannouncer.call_announcer.sideload',
      defaultDialerPackage: 'com.google.android.dialer',
      ttsEngines: const ['com.google.android.tts'],
    );
    final fakeAliases = AliasListState(
      items: [
        AliasRecord(
          id: 1,
          displayName: 'Mom',
          spokenAlias: 'Mom calling',
          rawPhoneNumber: '9876543210',
          normalizedE164: '+919876543210',
          lastTenDigits: '9876543210',
          voipDisplayName: 'mom',
          isEnabled: true,
          isVip: true,
          readMessages: false,
          updatedAtMs: 0,
        ),
      ],
      totalCount: 1,
      hasMore: false,
      query: '',
    );
    final fakeHealth = PermissionHealth(
      callScreeningRoleHeld: false,
      notificationListenerEnabled: false,
      readPhoneStateGranted: true,
      postNotificationsGranted: true,
      recordAudioGranted: false,
      answerPhoneCallsGranted: false,
      ignoringBatteryOptimizations: true,
      dndPolicyGranted: false,
      telephonyMonitorActive: true,
      sdkInt: 35,
    );
    final fakeLogs = [
      DiagnosticLogEntry(
        id: 1,
        timestampMs: 1734860000000,
        sessionId: 'abc12345',
        tag: 'Alias',
        level: 'INFO',
        message: 'MATCH strategy=exact_e164 -> "Mom calling"',
      ),
    ];
    final fakeVoiceSettings = VoiceSettings(
      isMasterEnabled: true,
      ttsLanguageTag: 'en-IN',
      ttsSpeechRate: 1.0,
      respectSilentMode: true,
      allowVipInSilent: false,
      duckRingtoneEnabled: true,
      bluetoothOnly: false,
      maxAnnounceLoops: 2,
      voipEnabled: false,
      kwsListenWindowMs: 4000,
      kwsSensitivity: 'balanced',
      listenChimeEnabled: true,
      unsavedNumberMode: 'last_4',
      messageAnnounceEnabled: false,
      messageReadBody: false,
      messageHeadsetOnly: true,
      messageVipOnly: true,
      messageSkipOtp: true,
      messageMuteGroups: true,
      messageCooldownSeconds: 20,
      messageAllowedApps:
          'com.whatsapp,com.whatsapp.w4b,org.telegram.messenger,com.google.android.apps.messaging',
    );
    final fakeVoiceStatus = VoiceEngineStatus(
      ready: true,
      enginePackage: 'com.google.android.tts',
      availableLanguages: const ['en-IN', 'en-US'],
      missingSelectedLanguage: false,
      connectedHeadsetName: null,
      ringerMode: 'normal',
      pendingAudioRestore: false,
      handsFreeModeRunning: false,
    );

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          deviceEnvironmentProvider.overrideWith((ref) async => fakeEnv),
          aliasesProvider.overrideWith(() => _FakeAliasesNotifier(fakeAliases)),
          setupHealthProvider.overrideWith(
            () => _FakeSetupHealthNotifier(fakeHealth),
          ),
          diagnosticsLogsProvider.overrideWith(
            () => _FakeDiagnosticsLogsNotifier(fakeLogs),
          ),
          voiceSettingsProvider.overrideWith(
            () => _FakeVoiceSettingsNotifier(fakeVoiceSettings),
          ),
          voiceEngineStatusProvider.overrideWith(
            (ref) async => fakeVoiceStatus,
          ),
        ],
        child: const CallAnnouncerApp(),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('3 setup steps needed'), findsOneWidget);
    expect(find.text('1 saved caller'), findsOneWidget);
    expect(find.text('Activity'), findsNothing);

    await tester.tap(find.text('Callers'));
    await tester.pumpAndSettle();
    expect(find.text('Mom'), findsOneWidget);
    expect(find.byTooltip('Check a number'), findsOneWidget);

    await tester.tap(find.text('Voice'));
    await tester.pumpAndSettle();
    expect(find.text('Hear Voice'), findsOneWidget);
    expect(find.text('Voice Commands'), findsOneWidget);
    expect(find.text('Try Command'), findsOneWidget);
    expect(find.text('Test Mute'), findsNothing);
    expect(find.text('Echo Test'), findsNothing);

    await tester.tap(find.text('Setup'));
    await tester.pumpAndSettle();
    expect(find.text('Identify unknown callers'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.text('Mute ringtone while speaking'),
      200,
    );
    expect(find.text('Mute ringtone while speaking'), findsOneWidget);

    await tester.scrollUntilVisible(
      find.text('Troubleshooting & logs'),
      200,
    );
    await tester.tap(find.text('Troubleshooting & logs'));
    await tester.pumpAndSettle();
    expect(find.text('Diagnostics'), findsOneWidget);
    expect(find.text('MATCH strategy=exact_e164 -> "Mom calling"'), findsOneWidget);
  });
}
