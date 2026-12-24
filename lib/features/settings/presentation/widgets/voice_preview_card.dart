import 'package:call_announcer/features/settings/presentation/providers/voice_settings_provider.dart';
import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:call_announcer/shared/widgets/app_troubleshoot_banner.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

class VoicePreviewCard extends ConsumerStatefulWidget {
  const VoicePreviewCard({super.key, required this.statusAsync});

  final AsyncValue<VoiceEngineStatus> statusAsync;

  @override
  ConsumerState<VoicePreviewCard> createState() => _VoicePreviewCardState();
}

class _VoicePreviewCardState extends ConsumerState<VoicePreviewCard> {
  bool _isSpeaking = false;

  Future<void> _speak() async {
    if (_isSpeaking) return;
    setState(() => _isSpeaking = true);
    try {
      await ref
          .read(voiceSettingsProvider.notifier)
          .previewVoice('Incoming call from Mom');
    } finally {
      if (mounted) setState(() => _isSpeaking = false);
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
              loading: () => const Text('Checking audio output...'),
              error: (_, _) => const Text('Voice ready'),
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
                            'Playing through $routeLabel',
                            style: textTheme.bodyMedium?.copyWith(
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ),
                      ],
                    ),
                    if (!status.ready) ...[
                      const SizedBox(height: 10),
                      AppTroubleshootBanner(
                        isError: true,
                        icon: Icons.volume_off_outlined,
                        title: 'Phone speech engine is not ready',
                        tips: const [
                          'Check Settings → Accessibility → Text-to-speech output.',
                          'Make sure Speech Services by Google is enabled.',
                        ],
                        actionLabel: 'Open Speech Settings',
                        onAction: () => ref
                            .read(voiceSettingsProvider.notifier)
                            .openTtsInstallSettings(),
                      ),
                    ],
                    if (status.missingSelectedLanguage) ...[
                      const SizedBox(height: 10),
                      AppTroubleshootBanner(
                        isError: true,
                        icon: Icons.download_outlined,
                        title: 'Voice pack not downloaded',
                        tips: const [
                          'Using English fallback until this language is installed.',
                        ],
                        actionLabel: 'Download voice pack',
                        onAction: () => ref
                            .read(voiceSettingsProvider.notifier)
                            .openTtsInstallSettings(),
                      ),
                    ],
                    if (status.pendingAudioRestore) ...[
                      const SizedBox(height: 10),
                      AppTroubleshootBanner(
                        icon: Icons.restore_rounded,
                        title: 'Ringtone volume was paused',
                        tips: const [
                          'Tap below to restore your normal ringtone volume.',
                        ],
                        actionLabel: 'Restore ringtone volume',
                        onAction: () => ref
                            .read(voiceSettingsProvider.notifier)
                            .restoreAudioNow(),
                      ),
                    ],
                  ],
                );
              },
            ),
            const SizedBox(height: 14),
            FilledButton.icon(
              onPressed: _isSpeaking ? null : _speak,
              icon: _isSpeaking
                  ? const SizedBox(
                      width: 16,
                      height: 16,
                      child: CircularProgressIndicator(strokeWidth: 2),
                    )
                  : const Icon(Icons.play_arrow_rounded, size: 20),
              label: Text(_isSpeaking ? 'Speaking...' : 'Hear Voice'),
            ),
          ],
        ),
      ),
    );
  }
}
