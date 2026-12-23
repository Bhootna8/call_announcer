import 'package:call_announcer/features/settings/presentation/providers/voice_settings_provider.dart';
import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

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
  String? _activeTest;
  VoiceCommandTestResult? _lastResult;

  bool get _isBusy => _activeTest != null;

  Future<void> _runMicTest() async {
    if (_isBusy) return;
    setState(() {
      _activeTest = 'mic';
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
      if (mounted) setState(() => _activeTest = null);
    }
  }

  Future<void> _runEchoTest() async {
    if (_isBusy) return;
    setState(() {
      _activeTest = 'echo';
      _lastResult = null;
    });
    try {
      final result = await ref
          .read(voiceSettingsProvider.notifier)
          .runEchoLoopTest();
      if (mounted) setState(() => _lastResult = result);
    } finally {
      if (mounted) setState(() => _activeTest = null);
    }
  }

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final colorScheme = Theme.of(context).colorScheme;
    final handsFreeRunning =
        widget.statusAsync.value?.handsFreeModeRunning ?? false;
    final headsetName = widget.statusAsync.value?.connectedHeadsetName;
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
                    'Voice Commands (Offline English)',
                    style: textTheme.titleSmall?.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 4),
            Text(
              'Say "Pick up", "Answer", "Silence", "Mute", or "Reject" right after the name is announced.',
              style: textTheme.bodySmall?.copyWith(
                color: colorScheme.onSurfaceVariant,
              ),
            ),
            const SizedBox(height: 8),
            Text(
              headsetName != null
                  ? 'Mic source: $headsetName (recommended)'
                  : 'Mic source: Phone mic (earbuds work best beyond 1m)',
              style: textTheme.labelSmall?.copyWith(
                color: headsetName != null
                    ? colorScheme.primary
                    : colorScheme.onSurfaceVariant,
              ),
            ),
            const SizedBox(height: 10),
            SwitchListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('Hands-free mode'),
              subtitle: const Text(
                'Keeps voice commands allowed during background calls on Android 14–15.',
              ),
              value: handsFreeRunning,
              onChanged: (v) async {
                try {
                  await ref
                      .read(voiceSettingsProvider.notifier)
                      .setHandsFreeModeEnabled(v);
                } on PlatformException catch (e) {
                  if (!context.mounted) return;
                  ScaffoldMessenger.of(context).showSnackBar(
                    SnackBar(
                      content: Text(
                        e.message ?? 'Allow Microphone in Setup first.',
                      ),
                    ),
                  );
                }
              },
            ),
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
              'Listen window (${(widget.settings.kwsListenWindowMs / 1000).round()}s)',
              style: textTheme.labelLarge,
            ),
            Slider(
              value: widget.settings.kwsListenWindowMs.clamp(3000, 6000).toDouble(),
              min: 3000,
              max: 6000,
              divisions: 3,
              label: '${(widget.settings.kwsListenWindowMs / 1000).round()}s',
              onChanged: (v) => widget.onSave(_withKws(windowMs: v.round())),
            ),
            const SizedBox(height: 6),
            Row(
              children: [
                Expanded(
                  child: FilledButton.icon(
                    onPressed: _isBusy ? null : _runMicTest,
                    icon: _activeTest == 'mic'
                        ? const SizedBox(
                            width: 16,
                            height: 16,
                            child: CircularProgressIndicator(strokeWidth: 2),
                          )
                        : const Icon(Icons.mic_rounded, size: 18),
                    label: Text(
                      _activeTest == 'mic' ? 'Listening...' : 'Try Command',
                    ),
                  ),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: OutlinedButton.icon(
                    onPressed: _isBusy ? null : _runEchoTest,
                    icon: _activeTest == 'echo'
                        ? const SizedBox(
                            width: 16,
                            height: 16,
                            child: CircularProgressIndicator(strokeWidth: 2),
                          )
                        : const Icon(Icons.graphic_eq_rounded, size: 18),
                    label: Text(
                      _activeTest == 'echo' ? 'Wait...' : 'Echo Test',
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 8),
            Text(
              'Echo Test plays commands out loud, then listens 4s. Stay quiet to confirm it does not trigger itself.',
              style: textTheme.bodySmall?.copyWith(
                color: colorScheme.onSurfaceVariant,
              ),
            ),
            if (result != null) ...[
              const SizedBox(height: 12),
              Container(
                padding: const EdgeInsets.all(12),
                decoration: BoxDecoration(
                  color: result.status == 'detected'
                      ? colorScheme.primaryContainer.withAlpha(170)
                      : colorScheme.surfaceContainerHighest,
                  borderRadius: BorderRadius.circular(12),
                ),
                child: Text(
                  '${result.detail} (level: ${result.peakRms.toStringAsFixed(3)})',
                  style: textTheme.bodySmall?.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }

  VoiceSettings _withKws({int? windowMs, String? sensitivity}) {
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
    );
  }
}
