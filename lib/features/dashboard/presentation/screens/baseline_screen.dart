import 'package:call_announcer/core/router/app_router.dart';
import 'package:call_announcer/features/aliases/presentation/providers/aliases_provider.dart';
import 'package:call_announcer/features/onboarding/presentation/providers/setup_provider.dart';
import 'package:call_announcer/features/settings/presentation/providers/voice_settings_provider.dart';
import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:call_announcer/shared/widgets/app_status_card.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

class BaselineScreen extends ConsumerWidget {
  const BaselineScreen({super.key});

  int _missingCoreCount(PermissionHealth? health) {
    if (health == null) return 0;
    var missing = 0;
    if (!health.callScreeningRoleHeld) missing++;
    if (!health.notificationListenerEnabled) missing++;
    if (!health.readPhoneStateGranted) missing++;
    if (!health.recordAudioGranted) missing++;
    return missing;
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final health = ref.watch(setupHealthProvider).value;
    final settingsAsync = ref.watch(voiceSettingsProvider);
    final statusAsync = ref.watch(voiceEngineStatusProvider);
    final totalCallers = ref.watch(
      aliasesProvider.select((s) => s.value?.totalCount ?? 0),
    );
    final missing = _missingCoreCount(health);
    final headset = statusAsync.value?.connectedHeadsetName;

    return Scaffold(
      appBar: AppBar(title: const Text('EchoCall')),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          AppStatusCard(
            icon: missing == 0
                ? Icons.record_voice_over_rounded
                : Icons.error_outline_rounded,
            title: missing == 0
                ? 'Ready to announce calls'
                : '$missing setup ${missing == 1 ? 'step' : 'steps'} needed',
            subtitle: missing == 0
                ? (headset != null
                      ? 'Audio routed to $headset.'
                      : 'Listening offline whenever a call arrives.')
                : 'Finish setup so EchoCall can announce callers and hear commands.',
            isOk: missing == 0,
            actionLabel: missing == 0 ? null : 'Open Setup',
            onAction: missing == 0 ? null : () => context.go(AppRoutes.setup),
          ),
          const SizedBox(height: 16),
          settingsAsync.when(
            loading: () => const Card(
              child: Padding(
                padding: EdgeInsets.all(20),
                child: Center(child: CircularProgressIndicator()),
              ),
            ),
            error: (_, _) => const SizedBox.shrink(),
            data: (settings) => _QuickControlsCard(
              settings: settings,
              handsFreeRunning:
                  statusAsync.value?.handsFreeModeRunning ?? false,
            ),
          ),
          const SizedBox(height: 16),
          Card(
            clipBehavior: Clip.antiAlias,
            child: ListTile(
              contentPadding: const EdgeInsets.symmetric(
                horizontal: 16,
                vertical: 6,
              ),
              leading: CircleAvatar(
                backgroundColor: Theme.of(context).colorScheme.primaryContainer,
                child: Icon(
                  Icons.people_outline,
                  color: Theme.of(context).colorScheme.onPrimaryContainer,
                ),
              ),
              title: Text(
                '$totalCallers saved ${totalCallers == 1 ? 'caller' : 'callers'}',
                style: Theme.of(context).textTheme.titleSmall?.copyWith(
                  fontWeight: FontWeight.w600,
                ),
              ),
              subtitle: const Text('Tap to manage spoken names'),
              trailing: const Icon(Icons.chevron_right_rounded),
              onTap: () => context.go(AppRoutes.callers),
            ),
          ),
        ],
      ),
    );
  }
}

class _QuickControlsCard extends ConsumerWidget {
  const _QuickControlsCard({
    required this.settings,
    required this.handsFreeRunning,
  });

  final VoiceSettings settings;
  final bool handsFreeRunning;

  Future<void> _toggleMaster(WidgetRef ref, bool enabled) {
    final next = VoiceSettings(
      isMasterEnabled: enabled,
      ttsLanguageTag: settings.ttsLanguageTag,
      ttsSpeechRate: settings.ttsSpeechRate,
      respectSilentMode: settings.respectSilentMode,
      allowVipInSilent: settings.allowVipInSilent,
      duckRingtoneEnabled: settings.duckRingtoneEnabled,
      bluetoothOnly: settings.bluetoothOnly,
      maxAnnounceLoops: settings.maxAnnounceLoops,
      voipEnabled: settings.voipEnabled,
      kwsListenWindowMs: settings.kwsListenWindowMs,
      kwsSensitivity: settings.kwsSensitivity,
      listenChimeEnabled: settings.listenChimeEnabled,
      unsavedNumberMode: settings.unsavedNumberMode,
      messageAnnounceEnabled: settings.messageAnnounceEnabled,
      messageReadBody: settings.messageReadBody,
      messageHeadsetOnly: settings.messageHeadsetOnly,
      messageVipOnly: settings.messageVipOnly,
      messageSkipOtp: settings.messageSkipOtp,
      messageMuteGroups: settings.messageMuteGroups,
      messageCooldownSeconds: settings.messageCooldownSeconds,
      messageAllowedApps: settings.messageAllowedApps,
    );
    return ref.read(voiceSettingsProvider.notifier).updateSettings(next);
  }

  Future<void> _toggleHandsFree(
    BuildContext context,
    WidgetRef ref,
    bool enabled,
  ) async {
    try {
      await ref
          .read(voiceSettingsProvider.notifier)
          .setHandsFreeModeEnabled(enabled);
    } on PlatformException catch (e) {
      if (!context.mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(e.message ?? 'Allow Microphone in Setup first.'),
        ),
      );
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Card(
      child: Column(
        children: [
          SwitchListTile(
            title: const Text('Announce incoming calls'),
            subtitle: const Text('Speak caller names when your phone rings.'),
            value: settings.isMasterEnabled,
            onChanged: (v) => _toggleMaster(ref, v),
          ),
          const Divider(height: 1),
          SwitchListTile(
            title: const Text('Hands-free mode'),
            subtitle: const Text('Keep voice commands ready when screen is off.'),
            value: handsFreeRunning,
            onChanged: (v) => _toggleHandsFree(context, ref, v),
          ),
        ],
      ),
    );
  }
}
