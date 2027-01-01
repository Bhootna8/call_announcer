import 'package:call_announcer/features/settings/presentation/providers/voice_settings_provider.dart';
import 'package:call_announcer/features/settings/presentation/widgets/message_settings_card.dart';
import 'package:call_announcer/features/settings/presentation/widgets/voice_commands_card.dart';
import 'package:call_announcer/features/settings/presentation/widgets/voice_preview_card.dart';
import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:call_announcer/shared/widgets/app_status_card.dart';
import 'package:call_announcer/shared/widgets/app_troubleshoot_banner.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

class VoiceSettingsScreen extends ConsumerWidget {
  const VoiceSettingsScreen({super.key});

  static const _languages = [
    ('en-IN', 'English (India)'),
    ('en-US', 'English (US)'),
    ('hi-IN', 'Hindi'),
  ];

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final settingsAsync = ref.watch(voiceSettingsProvider);
    final statusAsync = ref.watch(voiceEngineStatusProvider);

    return Scaffold(
      appBar: AppBar(
        title: const Text('Voice'),
        actions: [
          IconButton(
            tooltip: 'Refresh',
            onPressed: () {
              ref.invalidate(voiceSettingsProvider);
              ref.invalidate(voiceEngineStatusProvider);
            },
            icon: const Icon(Icons.refresh),
          ),
        ],
      ),
      body: settingsAsync.when(
        loading: () => const Center(child: CircularProgressIndicator()),
        error: (e, _) => AppEmptyState(
          icon: Icons.error_outline,
          title: 'Could not load voice settings',
          subtitle: e.toString(),
        ),
        data: (settings) => _SettingsBody(
          settings: settings,
          statusAsync: statusAsync,
        ),
      ),
    );
  }
}

class _SettingsBody extends ConsumerWidget {
  const _SettingsBody({required this.settings, required this.statusAsync});

  final VoiceSettings settings;
  final AsyncValue<VoiceEngineStatus> statusAsync;

  void _save(WidgetRef ref, VoiceSettings next) {
    ref.read(voiceSettingsProvider.notifier).updateSettings(next);
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final textTheme = Theme.of(context).textTheme;

    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        VoicePreviewCard(statusAsync: statusAsync),
        const SizedBox(height: 16),
        VoiceCommandsCard(
          settings: settings,
          statusAsync: statusAsync,
          onSave: (next) => _save(ref, next),
        ),
        const SizedBox(height: 16),
        Card(
          child: SwitchListTile(
            title: const Text('Announce incoming calls'),
            subtitle: const Text('Master switch for all caller announcements.'),
            value: settings.isMasterEnabled,
            onChanged: (v) => _save(ref, _copy(settings, isMasterEnabled: v)),
          ),
        ),
        const SizedBox(height: 16),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Voice Language', style: textTheme.titleSmall),
                const SizedBox(height: 10),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: VoiceSettingsScreen._languages.map((item) {
                    return ChoiceChip(
                      label: Text(item.$2),
                      selected: settings.ttsLanguageTag == item.$1,
                      onSelected: (_) => _save(
                        ref,
                        _copy(settings, ttsLanguageTag: item.$1),
                      ),
                    );
                  }).toList(),
                ),
                if (settings.ttsLanguageTag == 'hi-IN') ...[
                  const SizedBox(height: 12),
                  AppTroubleshootBanner(
                    isError:
                        statusAsync.value?.missingSelectedLanguage ?? false,
                    icon: (statusAsync.value?.missingSelectedLanguage ?? false)
                        ? Icons.download_outlined
                        : Icons.translate_rounded,
                    title: (statusAsync.value?.missingSelectedLanguage ?? false)
                        ? 'Hindi voice pack needed'
                        : 'How to enable Hindi voice',
                    tips: const [
                      'Tap "Open Speech Settings" below → Install voice data.',
                      'Download Hindi (India) for offline announcements.',
                      'If Hindi sounds robotic, set "Speech Services by Google" as your default engine.',
                      'Hindi announces "<name> का कॉल आ रहा है". Voice commands stay in English.',
                    ],
                    actionLabel: 'Open Speech Settings',
                    onAction: () => ref
                        .read(voiceSettingsProvider.notifier)
                        .openTtsInstallSettings(),
                  ),
                ] else if (settings.ttsLanguageTag == 'en-US') ...[
                  const SizedBox(height: 8),
                  Text(
                    'Tip: English (India) or Hindi pronounces Indian names more naturally.',
                    style: textTheme.bodySmall?.copyWith(
                      color: Theme.of(context).colorScheme.onSurfaceVariant,
                    ),
                  ),
                ],
                const SizedBox(height: 18),
                Text(
                  'Speaking speed (${settings.ttsSpeechRate.toStringAsFixed(1)}×)',
                  style: textTheme.titleSmall,
                ),
                Slider(
                  value: settings.ttsSpeechRate.clamp(0.7, 1.5),
                  min: 0.7,
                  max: 1.5,
                  divisions: 8,
                  label: '${settings.ttsSpeechRate.toStringAsFixed(1)}×',
                  onChanged: (v) => _save(
                    ref,
                    _copy(settings, ttsSpeechRate: v),
                  ),
                ),
                const SizedBox(height: 10),
                Text('Repeat announcements', style: textTheme.titleSmall),
                const SizedBox(height: 8),
                Wrap(
                  spacing: 8,
                  children: [1, 2, 3].map((count) {
                    return ChoiceChip(
                      label: Text(count == 1 ? 'Once' : '${count}x'),
                      selected: settings.maxAnnounceLoops == count,
                      onSelected: (_) => _save(
                        ref,
                        _copy(settings, maxAnnounceLoops: count),
                      ),
                    );
                  }).toList(),
                ),
                const SizedBox(height: 16),
                Text('Unsaved numbers', style: textTheme.titleSmall),
                const SizedBox(height: 8),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: const [
                    ('last_4', 'Last 4 digits'),
                    ('unknown', 'Say "Unknown"'),
                    ('full', 'Full number'),
                  ].map((item) {
                    return ChoiceChip(
                      label: Text(item.$2),
                      selected: settings.unsavedNumberMode == item.$1,
                      onSelected: (_) => _save(
                        ref,
                        _copy(settings, unsavedNumberMode: item.$1),
                      ),
                    );
                  }).toList(),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 16),
        Card(
          child: Column(
            children: [
              SwitchListTile(
                title: const Text('Mute ringtone while speaking'),
                subtitle: const Text(
                  'Temporarily lowers the ringtone so the name is clear, then restores it.',
                ),
                value: settings.duckRingtoneEnabled,
                onChanged: (v) =>
                    _save(ref, _copy(settings, duckRingtoneEnabled: v)),
              ),
              const Divider(height: 1),
              SwitchListTile(
                title: const Text('Respect Silent & Vibrate mode'),
                subtitle: const Text('Stay quiet when your phone is muted.'),
                value: settings.respectSilentMode,
                onChanged: (v) =>
                    _save(ref, _copy(settings, respectSilentMode: v)),
              ),
              if (settings.respectSilentMode) ...[
                const Divider(height: 1),
                SwitchListTile(
                  title: const Text('Still announce priority callers'),
                  subtitle: const Text(
                    'Only applies to callers marked with a star.',
                  ),
                  value: settings.allowVipInSilent,
                  onChanged: (v) =>
                      _save(ref, _copy(settings, allowVipInSilent: v)),
                ),
              ],
              const Divider(height: 1),
              SwitchListTile(
                title: const Text('Headset & earbuds only'),
                subtitle: const Text('Skip speaking out loud on phone speaker.'),
                value: settings.bluetoothOnly,
                onChanged: (v) => _save(ref, _copy(settings, bluetoothOnly: v)),
              ),
              const Divider(height: 1),
              SwitchListTile(
                title: const Text('Include WhatsApp & Telegram calls'),
                subtitle: const Text(
                  'Uses the saved app caller name when no number is shown.',
                ),
                value: settings.voipEnabled,
                onChanged: (v) => _save(ref, _copy(settings, voipEnabled: v)),
              ),
            ],
          ),
        ),
        const SizedBox(height: 16),
        MessageSettingsCard(
          settings: settings,
          onSave: (next) => _save(ref, next),
        ),
      ],
    );
  }

  VoiceSettings _copy(
    VoiceSettings base, {
    bool? isMasterEnabled,
    String? ttsLanguageTag,
    double? ttsSpeechRate,
    bool? respectSilentMode,
    bool? allowVipInSilent,
    bool? duckRingtoneEnabled,
    bool? bluetoothOnly,
    int? maxAnnounceLoops,
    bool? voipEnabled,
    String? unsavedNumberMode,
  }) {
    return VoiceSettings(
      isMasterEnabled: isMasterEnabled ?? base.isMasterEnabled,
      ttsLanguageTag: ttsLanguageTag ?? base.ttsLanguageTag,
      ttsSpeechRate: ttsSpeechRate ?? base.ttsSpeechRate,
      respectSilentMode: respectSilentMode ?? base.respectSilentMode,
      allowVipInSilent: allowVipInSilent ?? base.allowVipInSilent,
      duckRingtoneEnabled: duckRingtoneEnabled ?? base.duckRingtoneEnabled,
      bluetoothOnly: bluetoothOnly ?? base.bluetoothOnly,
      maxAnnounceLoops: maxAnnounceLoops ?? base.maxAnnounceLoops,
      voipEnabled: voipEnabled ?? base.voipEnabled,
      kwsListenWindowMs: base.kwsListenWindowMs,
      kwsSensitivity: base.kwsSensitivity,
      listenChimeEnabled: base.listenChimeEnabled,
      unsavedNumberMode: unsavedNumberMode ?? base.unsavedNumberMode,
      messageAnnounceEnabled: base.messageAnnounceEnabled,
      messageReadBody: base.messageReadBody,
      messageHeadsetOnly: base.messageHeadsetOnly,
      messageVipOnly: base.messageVipOnly,
      messageSkipOtp: base.messageSkipOtp,
      messageMuteGroups: base.messageMuteGroups,
      messageCooldownSeconds: base.messageCooldownSeconds,
      messageAllowedApps: base.messageAllowedApps,
    );
  }
}
