import 'package:pigeon/pigeon.dart';

@ConfigurePigeon(
  PigeonOptions(
    dartOut: 'lib/generated/call_announcer_api.g.dart',
    dartPackageName: 'call_announcer',
    kotlinOut:
        'android/app/src/main/kotlin/com/callannouncer/call_announcer/pigeons/CallAnnouncerApi.g.kt',
    kotlinOptions: KotlinOptions(
      package: 'com.callannouncer.call_announcer.pigeons',
    ),
  ),
)
/// Diagnostic snapshot returned by native Kotlin to verify the target device.
class DeviceEnvironment {
  DeviceEnvironment({
    required this.manufacturer,
    required this.model,
    required this.androidRelease,
    required this.sdkInt,
    required this.supportedAbis,
    required this.packageName,
    required this.defaultDialerPackage,
    required this.ttsEngines,
  });

  final String manufacturer;
  final String model;
  final String androidRelease;
  final int sdkInt;
  final List<String> supportedAbis;
  final String packageName;
  final String? defaultDialerPackage;
  final List<String> ttsEngines;
}

/// Persisted alias rule stored in native Room SQLite.
class AliasRecord {
  AliasRecord({
    required this.id,
    required this.displayName,
    required this.spokenAlias,
    required this.rawPhoneNumber,
    required this.normalizedE164,
    required this.lastTenDigits,
    required this.voipDisplayName,
    required this.isEnabled,
    required this.isVip,
    required this.readMessages,
    required this.updatedAtMs,
  });

  final int id;
  final String displayName;
  final String spokenAlias;
  final String rawPhoneNumber;
  final String? normalizedE164;
  final String? lastTenDigits;
  final String? voipDisplayName;
  final bool isEnabled;
  final bool isVip;
  final bool readMessages;
  final int updatedAtMs;
}

/// Paginated slice of saved callers returned directly by Room SQLite.
class AliasPage {
  AliasPage({
    required this.items,
    required this.totalCount,
    required this.offset,
    required this.hasMore,
  });

  final List<AliasRecord> items;
  final int totalCount;
  final int offset;
  final bool hasMore;
}

/// Input payload for creating or updating an alias rule.
class AliasInput {
  AliasInput({
    required this.id,
    required this.displayName,
    required this.spokenAlias,
    required this.rawPhoneNumber,
    required this.voipDisplayName,
    required this.isEnabled,
    required this.isVip,
    required this.readMessages,
  });

  /// Null to create a new alias; non-null to update an existing alias.
  final int? id;
  final String displayName;
  final String spokenAlias;
  final String rawPhoneNumber;
  final String? voipDisplayName;
  final bool isEnabled;
  final bool isVip;
  final bool readMessages;
}

/// Single contact returned by Android Contact Picker (no READ_CONTACTS needed).
class PickedContact {
  PickedContact({
    required this.displayName,
    required this.phoneNumber,
  });

  final String displayName;
  final String phoneNumber;
}

/// Result of running the native PhoneNormalizer + Room alias lookup.
class AliasLookupResult {
  AliasLookupResult({
    required this.rawInput,
    required this.normalizedE164,
    required this.lastTenDigits,
    required this.matchStrategy,
    required this.matchedAlias,
  });

  final String rawInput;
  final String? normalizedE164;
  final String? lastTenDigits;

  /// One of: "exact_e164", "last_ten_digits", "voip_name", "none".
  final String matchStrategy;
  final AliasRecord? matchedAlias;
}

/// Live snapshot of required roles, permissions, and OEM survival settings.
class PermissionHealth {
  PermissionHealth({
    required this.callScreeningRoleHeld,
    required this.notificationListenerEnabled,
    required this.readPhoneStateGranted,
    required this.postNotificationsGranted,
    required this.recordAudioGranted,
    required this.answerPhoneCallsGranted,
    required this.ignoringBatteryOptimizations,
    required this.dndPolicyGranted,
    required this.telephonyMonitorActive,
    required this.sdkInt,
  });

  final bool callScreeningRoleHeld;
  final bool notificationListenerEnabled;
  final bool readPhoneStateGranted;
  final bool postNotificationsGranted;
  final bool recordAudioGranted;
  final bool answerPhoneCallsGranted;
  final bool ignoringBatteryOptimizations;
  final bool dndPolicyGranted;
  final bool telephonyMonitorActive;
  final int sdkInt;
}

/// Persistent diagnostic ring-buffer entry stored in Room SQLite.
class DiagnosticLogEntry {
  DiagnosticLogEntry({
    required this.id,
    required this.timestampMs,
    required this.sessionId,
    required this.tag,
    required this.level,
    required this.message,
  });

  final int id;
  final int timestampMs;
  final String? sessionId;
  final String tag;

  /// One of: "INFO", "WARN", "ERROR".
  final String level;
  final String message;
}

/// Persisted user preferences read directly by the native call pipeline.
class VoiceSettings {
  VoiceSettings({
    required this.isMasterEnabled,
    required this.ttsLanguageTag,
    required this.ttsSpeechRate,
    required this.respectSilentMode,
    required this.allowVipInSilent,
    required this.duckRingtoneEnabled,
    required this.bluetoothOnly,
    required this.maxAnnounceLoops,
    required this.voipEnabled,
    required this.kwsListenWindowMs,
    required this.kwsSensitivity,
    required this.listenChimeEnabled,
    required this.unsavedNumberMode,
    required this.messageAnnounceEnabled,
    required this.messageReadBody,
    required this.messageHeadsetOnly,
    required this.messageVipOnly,
    required this.messageSkipOtp,
    required this.messageMuteGroups,
    required this.messageCooldownSeconds,
    required this.messageAllowedApps,
  });

  final bool isMasterEnabled;
  final String ttsLanguageTag;
  final double ttsSpeechRate;
  final bool respectSilentMode;
  final bool allowVipInSilent;
  final bool duckRingtoneEnabled;
  final bool bluetoothOnly;
  final int maxAnnounceLoops;
  final bool voipEnabled;
  final int kwsListenWindowMs;

  /// One of: "strict", "balanced", "sensitive".
  final String kwsSensitivity;

  /// Plays a brief chime right before opening the voice command mic window.
  final bool listenChimeEnabled;

  /// One of: "full", "last_4", "unknown".
  final String unsavedNumberMode;

  /// Master switch for optional message notifications announcer (v1.1).
  final bool messageAnnounceEnabled;

  /// True to speak sender + message body; false for sender name only.
  final bool messageReadBody;

  /// True to read messages only when a headset/Bluetooth audio device is connected.
  final bool messageHeadsetOnly;

  /// True to announce messages only from callers with readMessages enabled in Callers.
  final bool messageVipOnly;

  /// True to skip OTPs, verification codes, and banking alert messages.
  final bool messageSkipOtp;

  /// True to ignore group chat notifications.
  final bool messageMuteGroups;

  /// Minimum seconds between spoken announcements from the same sender/conversation.
  final int messageCooldownSeconds;

  /// Comma-separated allowed messenger package names (e.g. com.whatsapp,org.telegram.messenger).
  final String messageAllowedApps;
}

/// Live status of the device's voice engine and connected audio route.
class VoiceEngineStatus {
  VoiceEngineStatus({
    required this.ready,
    required this.enginePackage,
    required this.availableLanguages,
    required this.missingSelectedLanguage,
    required this.connectedHeadsetName,
    required this.ringerMode,
    required this.pendingAudioRestore,
    required this.handsFreeModeRunning,
  });

  final bool ready;
  final String? enginePackage;
  final List<String> availableLanguages;
  final bool missingSelectedLanguage;
  final String? connectedHeadsetName;

  /// One of: "normal", "vibrate", "silent".
  final String ringerMode;
  final bool pendingAudioRestore;
  final bool handsFreeModeRunning;
}

/// Outcome of an offline keyword-spotting listen window or echo self-test.
class VoiceCommandTestResult {
  VoiceCommandTestResult({
    required this.status,
    required this.command,
    required this.rawKeyword,
    required this.latencyMs,
    required this.peakRms,
    required this.detail,
  });

  /// One of: "detected", "timeout", "mic_unavailable", "error", "cancelled".
  final String status;
  final String? command;
  final String? rawKeyword;
  final int latencyMs;
  final double peakRms;
  final String detail;
}

@HostApi()
abstract class SystemHostApi {
  @async
  DeviceEnvironment getDeviceEnvironment();
}

@HostApi()
abstract class AliasHostApi {
  @async
  List<AliasRecord> listAliases();

  @async
  AliasPage listAliasesPage(String query, int limit, int offset);

  @async
  AliasRecord upsertAlias(AliasInput input);

  @async
  void deleteAlias(int id);

  @async
  void setAliasEnabled(int id, bool isEnabled);

  @async
  AliasLookupResult testLookup(String rawNumber);

  /// Opens the system Contact Picker (`ACTION_PICK`). Returns null if canceled.
  @async
  PickedContact? pickContact();
}

@HostApi()
abstract class SetupHostApi {
  @async
  PermissionHealth getPermissionHealth();

  /// Requests `RoleManager.ROLE_CALL_SCREENING`. Returns true if now held.
  @async
  bool requestCallScreeningRole();

  /// Requests `READ_PHONE_STATE` and `POST_NOTIFICATIONS` (API 33+).
  @async
  PermissionHealth requestPhase2Permissions();

  /// Requests `RECORD_AUDIO` for offline voice commands.
  @async
  PermissionHealth requestMicrophonePermission();

  /// Requests `ANSWER_PHONE_CALLS` for cellular Answer/Reject fallback.
  @async
  PermissionHealth requestAnswerPhoneCallsPermission();

  @async
  void openNotificationListenerSettings();

  @async
  void openDndPolicySettings();

  @async
  void openBatteryOptimizationSettings();

  @async
  void openAppInfoSettings();

  @async
  void requestNotificationListenerRebind();
}

@HostApi()
abstract class VoiceSettingsHostApi {
  @async
  VoiceSettings getSettings();

  @async
  VoiceSettings saveSettings(VoiceSettings settings);

  @async
  VoiceEngineStatus getVoiceEngineStatus();

  /// Speaks a short phrase through the real audio router & TTS engine.
  @async
  void previewVoice(String text, bool testRingtoneDuck);

  /// Runs a single offline KWS listen window using the real microphone & model.
  @async
  VoiceCommandTestResult testVoiceCommand(int windowMs, String sensitivity);

  /// Plays command words through speaker, pauses 250ms, then listens 4s to check echo false-triggers.
  @async
  VoiceCommandTestResult runEchoLoopTest();

  /// Starts/stops the optional user-initiated Hands-Free Mode foreground service (WIU mic safe on API 34-37).
  @async
  bool setHandsFreeModeEnabled(bool enabled);

  @async
  void restoreAudioNow();

  @async
  void openTtsInstallSettings();
}

@HostApi()
abstract class DiagnosticsHostApi {
  @async
  List<DiagnosticLogEntry> getRecentLogs(int limit);

  @async
  void clearLogs();

  @async
  void simulateIncomingCall(
    String rawNumber,
    String? displayTitle,
    bool isVoip,
  );
}
