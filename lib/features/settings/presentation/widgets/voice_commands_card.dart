import 'package:call_announcer/core/router/app_router.dart';
import 'package:call_announcer/features/onboarding/presentation/providers/setup_provider.dart';
import 'package:call_announcer/features/settings/presentation/providers/voice_settings_provider.dart';
import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:call_announcer/shared/widgets/app_troubleshoot_banner.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

class VoiceCommandsCard extends ConsumerStatefulWidget {
  const VoiceCommandsCard({
    super.key,
    required this.settings,
    required this.statusAsync,
    required this.onSave,
  });

  final VoiceSettings settings;
  final AsyncValue<VoiceEngineStatus> statusAsync;
  final ValueChanged<VoiceSettings> onSave;

  @override
  ConsumerState<VoiceCommandsCard> createState() => _VoiceCommandsCardState();
}

class _VoiceCommandsCardState extends ConsumerState<VoiceCommandsCard> {
  bool _isListening = false;
  VoiceCommandTestResult? _lastResult;
  String? _handsFreeError;

  Future<void> _runMicTest() async {
    if (_isListening) return;
    setState(() {
      _isListening = true;
      _lastResult = null;
    });
    try {
      final result = await ref
          .read(voiceSettingsProvider.notifier)
          .testVoiceCommand(
            windowMs: widget.settings.kwsListenWindowMs,
            sensitivity: widget.settings.kwsSensitivity,
          );
      if (mounted) setState(() => _lastResult = result);
    } finally {
      if (mounted) setState(() => _isListening = false);
    }
  }

  Future<void> _toggleHandsFree(bool enabled) async {
    setState(() => _handsFreeError = null);
    try {
      await ref
          .read(voiceSettingsProvider.notifier)
          .setHandsFreeModeEnabled(enabled);
    } on PlatformException catch (e) {
      if (!mounted) return;
      setState(
        () => _handsFreeError = e.message ?? 'Allow Microphone in Setup first.',
      );
    }
  }

  Widget _buildResultBanner(
    BuildContext context,
    VoiceCommandTestResult result,
    String? headsetName,
  ) {
    final colorScheme = Theme.of(context).colorScheme;
    final textTheme = Theme.of(context).textTheme;
    if (result.status == 'detected') {
      return Container(
        padding: const EdgeInsets.all(12),
        decoration: BoxDecoration(
          color: colorScheme.primaryContainer.withAlpha(180),
          borderRadius: BorderRadius.circular(12),
        ),
        child: Text(
          'Heard "${result.command}"',
          style: textTheme.bodySmall?.copyWith(fontWeight: FontWeight.w600),
        ),
      );
    }
    if (result.status == 'timeout') {
      return AppTroubleshootBanner(
        title: 'No command heard',
        tips: [
          'Say "Pick up", "Silence", or "Reject" clearly right after tapping.',
          if (widget.settings.kwsSensitivity == 'strict')
            'Strict mode is hard to trigger — try Balanced or Sensitive.',
          if (headsetName != null)
            'Some Bluetooth earbuds cut quiet words. Try testing with Bluetooth off.',
        ],
      );
    }
    final isPermission = result.detail.toLowerCase().contains('permission');
    return AppTroubleshootBanner(
      isError: true,
      icon: Icons.mic_off_outlined,
      title: isPermission ? 'Microphone access needed' : 'Microphone unavailable',
      tips: isPermission
          ? const ['Allow Microphone in Setup so EchoCall can hear commands.']
          : [
              result.detail,
              'Check Android\'s quick-settings Microphone access toggle.',
              'Close other apps using the mic (recorder, call, or assistant).',
            ],
      actionLabel: isPermission ? 'Open Setup' : null,
      onAction: isPermission ? () => context.go(AppRoutes.setup) : null,
    );
  }

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final colorScheme = Theme.of(context).colorScheme;
    final handsFreeRunning =
        widget.statusAsync.value?.handsFreeModeRunning ?? false;
    final headsetName = widget.statusAsync.value?.connectedHeadsetName;
    final micGranted = ref.watch(setupHealthProvider).value?.recordAudioGranted ?? true;
    final result = _lastResult;

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                Icon(Icons.mic_none_rounded, color: colorScheme.primary),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    'Voice Commands',
                    style: textTheme.titleSmall?.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 4),
            Text(
              'Say "Pick up", "Silence", or "Reject" after a name is announced.',
              style: textTheme.bodySmall?.copyWith(
                color: colorScheme.onSurfaceVariant,
              ),
            ),
            if (headsetName != null) ...[
              const SizedBox(height: 6),
              Text(
                'Using $headsetName mic',
                style: textTheme.labelSmall?.copyWith(
                  color: colorScheme.primary,
                ),
              ),
            ],
            const SizedBox(height: 8),
            SwitchListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('Hands-free mode'),
              subtitle: const Text(
                'Keeps voice commands ready while the screen is off.',
              ),
              value: handsFreeRunning,
              onChanged: _toggleHandsFree,
            ),
            if (!micGranted || _handsFreeError != null) ...[
              const SizedBox(height: 8),
              AppTroubleshootBanner(
                isError: true,
                icon: Icons.mic_off_outlined,
                title: 'Microphone access needed',
                tips: [
                  _handsFreeError ??
                      'Allow Microphone in Setup to use voice commands and hands-free mode.',
                ],
                actionLabel: 'Open Setup',
                onAction: () => context.go(AppRoutes.setup),
              ),
            ],
            const SizedBox(height: 8),
            Text('Sensitivity', style: textTheme.labelLarge),
            const SizedBox(height: 8),
            Wrap(
              spacing: 8,
              children: const [
                ('strict', 'Strict'),
                ('balanced', 'Balanced'),
                ('sensitive', 'Sensitive'),
              ].map((item) {
                return ChoiceChip(
                  label: Text(item.$2),
                  selected: widget.settings.kwsSensitivity == item.$1,
                  onSelected: (_) => widget.onSave(
                    _withKws(sensitivity: item.$1),
                  ),
                );
              }).toList(),
            ),
            const SizedBox(height: 12),
            Text(
              'Listen time (${(widget.settings.kwsListenWindowMs / 1000).round()}s)',
              style: textTheme.labelLarge,
            ),
            Slider(
              value: widget.settings.kwsListenWindowMs
                  .clamp(3000, 8000)
                  .toDouble(),
              min: 3000,
              max: 8000,
              divisions: 5,
              label: '${(widget.settings.kwsListenWindowMs / 1000).round()}s',
              onChanged: (v) => widget.onSave(_withKws(windowMs: v.round())),
            ),
            SwitchListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('Beep before listening'),
              subtitle: const Text(
                'Plays a short cue right as the mic opens.',
              ),
              value: widget.settings.listenChimeEnabled,
              onChanged: (v) => widget.onSave(_withKws(listenChimeEnabled: v)),
            ),
            const SizedBox(height: 6),
            OutlinedButton.icon(
              onPressed: _isListening ? null : _runMicTest,
              icon: _isListening
                  ? const SizedBox(
                      width: 16,
                      height: 16,
                      child: CircularProgressIndicator(strokeWidth: 2),
                    )
                  : const Icon(Icons.mic_rounded, size: 18),
              label: Text(_isListening ? 'Listening...' : 'Try Command'),
            ),
            if (result != null) ...[
              const SizedBox(height: 12),
              _buildResultBanner(context, result, headsetName),
            ],
          ],
        ),
      ),
    );
  }

  VoiceSettings _withKws({
    int? windowMs,
    String? sensitivity,
    bool? listenChimeEnabled,
  }) {
    final base = widget.settings;
    return VoiceSettings(
      isMasterEnabled: base.isMasterEnabled,
      ttsLanguageTag: base.ttsLanguageTag,
      ttsSpeechRate: base.ttsSpeechRate,
      respectSilentMode: base.respectSilentMode,
      allowVipInSilent: base.allowVipInSilent,
      duckRingtoneEnabled: base.duckRingtoneEnabled,
      bluetoothOnly: base.bluetoothOnly,
      maxAnnounceLoops: base.maxAnnounceLoops,
      voipEnabled: base.voipEnabled,
      kwsListenWindowMs: windowMs ?? base.kwsListenWindowMs,
      kwsSensitivity: sensitivity ?? base.kwsSensitivity,
      listenChimeEnabled: listenChimeEnabled ?? base.listenChimeEnabled,
      unsavedNumberMode: base.unsavedNumberMode,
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
