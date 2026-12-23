import 'package:call_announcer/features/settings/presentation/providers/voice_settings_provider.dart';
import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

class VoicePreviewCard extends ConsumerStatefulWidget {
  const VoicePreviewCard({super.key, required this.statusAsync});

  final AsyncValue<VoiceEngineStatus> statusAsync;

  @override
  ConsumerState<VoicePreviewCard> createState() => _VoicePreviewCardState();
}

class _VoicePreviewCardState extends ConsumerState<VoicePreviewCard> {
  String? _activeAction;

  bool get _isBusy => _activeAction != null;

  Future<void> _speak({required bool duckRingtone}) async {
    if (_isBusy) return;
    final action = duckRingtone ? 'mute' : 'voice';
    final phrase = duckRingtone
        ? 'Testing announcement while ringtone is muted'
        : 'Incoming call from Mom';

    setState(() => _activeAction = action);
    try {
      await ref
          .read(voiceSettingsProvider.notifier)
          .previewVoice(phrase, testRingtoneDuck: duckRingtone);
      if (mounted && duckRingtone) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text(
              'Mute test finished — check Activity to confirm ringtone restored.',
            ),
          ),
        );
      }
    } finally {
      if (mounted) setState(() => _activeAction = null);
    }
  }

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final textTheme = Theme.of(context).textTheme;

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            widget.statusAsync.when(
              loading: () => const Text('Checking voice & audio route...'),
              error: (e, _) => Text('Voice check failed: $e'),
              data: (status) {
                final routeLabel = status.connectedHeadsetName ?? 'Phone speaker';
                return Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Icon(
                          status.connectedHeadsetName != null
                              ? Icons.headphones_rounded
                              : Icons.volume_up_rounded,
                          color: colorScheme.primary,
                          size: 20,
                        ),
                        const SizedBox(width: 8),
                        Expanded(
                          child: Text(
                            'Output: $routeLabel · Ringer: ${status.ringerMode}',
                            style: textTheme.bodyMedium?.copyWith(
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ),
                      ],
                    ),
                    if (status.missingSelectedLanguage) ...[
                      const SizedBox(height: 8),
                      Text(
                        'Selected voice pack is missing on this phone. It will fall back to English until downloaded.',
                        style: textTheme.bodySmall?.copyWith(
                          color: colorScheme.error,
                        ),
                      ),
                      const SizedBox(height: 4),
                      TextButton.icon(
                        onPressed: () => ref
                            .read(voiceSettingsProvider.notifier)
                            .openTtsInstallSettings(),
                        icon: const Icon(Icons.download_outlined, size: 18),
                        label: const Text('Download voice pack'),
                      ),
                    ],
                    if (status.pendingAudioRestore) ...[
                      const SizedBox(height: 8),
                      OutlinedButton.icon(
                        onPressed: () => ref
                            .read(voiceSettingsProvider.notifier)
                            .restoreAudioNow(),
                        icon: const Icon(Icons.restore_rounded, size: 18),
                        label: const Text('Restore ringtone volume'),
                      ),
                    ],
                  ],
                );
              },
            ),
            const SizedBox(height: 14),
            Row(
              children: [
                Expanded(
                  child: FilledButton.icon(
                    onPressed: _isBusy
                        ? null
                        : () => _speak(duckRingtone: false),
                    icon: _activeAction == 'voice'
                        ? const SizedBox(
                            width: 16,
                            height: 16,
                            child: CircularProgressIndicator(strokeWidth: 2),
                          )
                        : const Icon(Icons.play_arrow_rounded, size: 20),
                    label: Text(
                      _activeAction == 'voice' ? 'Speaking...' : 'Hear Voice',
                    ),
                  ),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: OutlinedButton.icon(
                    onPressed: _isBusy
                        ? null
                        : () => _speak(duckRingtone: true),
                    icon: _activeAction == 'mute'
                        ? const SizedBox(
                            width: 16,
                            height: 16,
                            child: CircularProgressIndicator(strokeWidth: 2),
                          )
                        : const Icon(Icons.volume_off_outlined, size: 18),
                    label: Text(
                      _activeAction == 'mute' ? 'Testing...' : 'Test Mute',
                    ),
                  ),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}
