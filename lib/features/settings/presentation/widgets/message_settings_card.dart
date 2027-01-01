import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:flutter/material.dart';

/// Optional v1.1 Message Announcer card with privacy & anti-spam guardrails.
class MessageSettingsCard extends StatelessWidget {
  const MessageSettingsCard({
    super.key,
    required this.settings,
    required this.onSave,
  });

  final VoiceSettings settings;
  final ValueChanged<VoiceSettings> onSave;

  static const _apps = [
    ('com.whatsapp', 'WhatsApp'),
    ('com.whatsapp.w4b', 'WhatsApp Business'),
    ('org.telegram.messenger', 'Telegram'),
    ('com.google.android.apps.messaging', 'Messages (SMS)'),
  ];

  static const _cooldowns = [10, 20, 45, 60];

  Set<String> _selectedApps() {
    return settings.messageAllowedApps
        .split(',')
        .map((e) => e.trim())
        .where((e) => e.isNotEmpty)
        .toSet();
  }

  void _toggleApp(String pkg, bool selected) {
    final next = _selectedApps();
    if (selected) {
      next.add(pkg);
    } else {
      next.remove(pkg);
    }
    onSave(_copyWith(messageAllowedApps: next.join(',')));
  }

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final selectedApps = _selectedApps();

    return Card(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SwitchListTile(
            title: const Text('Read incoming messages'),
            subtitle: const Text(
              'Optional. Reads alerts only from selected apps with strict privacy filters.',
            ),
            value: settings.messageAnnounceEnabled,
            onChanged: (v) => onSave(_copyWith(messageAnnounceEnabled: v)),
          ),
          if (settings.messageAnnounceEnabled) ...[
            const Divider(height: 1),
            SwitchListTile(
              title: const Text('Read message body'),
              subtitle: const Text(
                'Off = sender name only. On = speaks sender + short message text.',
              ),
              value: settings.messageReadBody,
              onChanged: (v) => onSave(_copyWith(messageReadBody: v)),
            ),
            const Divider(height: 1),
            SwitchListTile(
              title: const Text('Headset & earbuds only'),
              subtitle: const Text(
                'Keep private messages quiet on phone speaker.',
              ),
              value: settings.messageHeadsetOnly,
              onChanged: (v) => onSave(_copyWith(messageHeadsetOnly: v)),
            ),
            const Divider(height: 1),
            SwitchListTile(
              title: const Text('Selected callers only'),
              subtitle: const Text(
                'Only announce callers with "Read their messages" enabled in Callers.',
              ),
              value: settings.messageVipOnly,
              onChanged: (v) => onSave(_copyWith(messageVipOnly: v)),
            ),
            const Divider(height: 1),
            SwitchListTile(
              title: const Text('Skip OTP & bank alerts'),
              subtitle: const Text(
                'Automatically skips verification codes, PINs, and balance alerts.',
              ),
              value: settings.messageSkipOtp,
              onChanged: (v) => onSave(_copyWith(messageSkipOtp: v)),
            ),
            const Divider(height: 1),
            SwitchListTile(
              title: const Text('Mute group chats'),
              subtitle: const Text('Avoid noisy announcements from group threads.'),
              value: settings.messageMuteGroups,
              onChanged: (v) => onSave(_copyWith(messageMuteGroups: v)),
            ),
            const Divider(height: 1),
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 12, 16, 8),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text('Apps to read', style: textTheme.titleSmall),
                  const SizedBox(height: 8),
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: _apps.map((app) {
                      final active = selectedApps.contains(app.$1);
                      return FilterChip(
                        label: Text(app.$2),
                        selected: active,
                        onSelected: (v) => _toggleApp(app.$1, v),
                      );
                    }).toList(),
                  ),
                ],
              ),
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text('Cooldown per chat', style: textTheme.titleSmall),
                  const SizedBox(height: 4),
                  Text(
                    'Avoids back-to-back announcements during rapid texting.',
                    style: textTheme.bodySmall,
                  ),
                  const SizedBox(height: 8),
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: _cooldowns.map((sec) {
                      return ChoiceChip(
                        label: Text('${sec}s'),
                        selected: settings.messageCooldownSeconds == sec,
                        onSelected: (_) =>
                            onSave(_copyWith(messageCooldownSeconds: sec)),
                      );
                    }).toList(),
                  ),
                ],
              ),
            ),
          ],
        ],
      ),
    );
  }

  VoiceSettings _copyWith({
    bool? messageAnnounceEnabled,
    bool? messageReadBody,
    bool? messageHeadsetOnly,
    bool? messageVipOnly,
    bool? messageSkipOtp,
    bool? messageMuteGroups,
    int? messageCooldownSeconds,
    String? messageAllowedApps,
  }) {
    return VoiceSettings(
      isMasterEnabled: settings.isMasterEnabled,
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
      messageAnnounceEnabled:
          messageAnnounceEnabled ?? settings.messageAnnounceEnabled,
      messageReadBody: messageReadBody ?? settings.messageReadBody,
      messageHeadsetOnly: messageHeadsetOnly ?? settings.messageHeadsetOnly,
      messageVipOnly: messageVipOnly ?? settings.messageVipOnly,
      messageSkipOtp: messageSkipOtp ?? settings.messageSkipOtp,
      messageMuteGroups: messageMuteGroups ?? settings.messageMuteGroups,
      messageCooldownSeconds:
          messageCooldownSeconds ?? settings.messageCooldownSeconds,
      messageAllowedApps: messageAllowedApps ?? settings.messageAllowedApps,
    );
  }
}
