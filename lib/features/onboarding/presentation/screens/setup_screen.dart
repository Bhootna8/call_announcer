import 'package:call_announcer/core/router/app_router.dart';
import 'package:call_announcer/features/onboarding/presentation/providers/setup_provider.dart';
import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:call_announcer/shared/widgets/app_status_card.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

class SetupScreen extends ConsumerStatefulWidget {
  const SetupScreen({super.key});

  @override
  ConsumerState<SetupScreen> createState() => _SetupScreenState();
}

class _SetupScreenState extends ConsumerState<SetupScreen>
    with WidgetsBindingObserver {
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      ref.read(setupHealthProvider.notifier).refresh();
    }
  }

  @override
  Widget build(BuildContext context) {
    final healthAsync = ref.watch(setupHealthProvider);

    return Scaffold(
      appBar: AppBar(title: const Text('Setup')),
      body: healthAsync.when(
        loading: () => const Center(child: CircularProgressIndicator()),
        error: (error, _) => AppEmptyState(
          icon: Icons.error_outline,
          title: 'Could not check permissions',
          subtitle: error.toString(),
        ),
        data: (health) => _SetupList(health: health),
      ),
    );
  }
}

class _SetupList extends ConsumerWidget {
  const _SetupList({required this.health});

  final PermissionHealth health;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final notifier = ref.read(setupHealthProvider.notifier);
    final colorScheme = Theme.of(context).colorScheme;
    final textTheme = Theme.of(context).textTheme;
    final phoneReady =
        health.readPhoneStateGranted && health.postNotificationsGranted;

    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        AppStatusCard(
          icon: Icons.filter_alt_outlined,
          title: 'Identify unknown callers',
          subtitle: 'Lets EchoCall see incoming numbers without call history.',
          isOk: health.callScreeningRoleHeld,
          actionLabel: health.callScreeningRoleHeld ? null : 'Turn on',
          onAction: health.callScreeningRoleHeld
              ? null
              : notifier.requestCallScreeningRole,
        ),
        const SizedBox(height: 10),
        AppStatusCard(
          icon: Icons.notifications_active_outlined,
          title: 'Read incoming call alerts',
          subtitle: 'Needed for saved contacts, WhatsApp, and quick actions.',
          isOk: health.notificationListenerEnabled,
          actionLabel: health.notificationListenerEnabled ? null : 'Turn on',
          onAction: health.notificationListenerEnabled
              ? null
              : notifier.openNotificationListenerSettings,
        ),
        if (!health.notificationListenerEnabled && health.sdkInt >= 33) ...[
          const SizedBox(height: 10),
          Card(
            color: colorScheme.tertiaryContainer.withAlpha(190),
            child: Padding(
              padding: const EdgeInsets.all(14),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Need help turning this on?',
                    style: textTheme.titleSmall?.copyWith(
                      color: colorScheme.onTertiaryContainer,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    'If Android shows "Restricted setting", open App Info, tap the 3 dots, and pick "Allow restricted settings".',
                    style: textTheme.bodySmall?.copyWith(
                      color: colorScheme.onTertiaryContainer,
                    ),
                  ),
                  const SizedBox(height: 8),
                  OutlinedButton.icon(
                    onPressed: notifier.openAppInfoSettings,
                    icon: const Icon(Icons.settings_outlined, size: 18),
                    label: const Text('Open App Info'),
                  ),
                ],
              ),
            ),
          ),
        ],
        const SizedBox(height: 10),
        AppStatusCard(
          icon: Icons.phone_in_talk_outlined,
          title: 'Phone status & alerts',
          subtitle: 'Detects when a call rings, connects, or ends.',
          isOk: phoneReady,
          actionLabel: phoneReady ? null : 'Allow',
          onAction: phoneReady ? null : notifier.requestPhase2Permissions,
        ),
        const SizedBox(height: 10),
        AppStatusCard(
          icon: Icons.mic_none_rounded,
          title: 'Microphone for voice commands',
          subtitle: 'Listens only briefly after announcing a caller.',
          isOk: health.recordAudioGranted,
          actionLabel: health.recordAudioGranted ? null : 'Allow',
          onAction: health.recordAudioGranted
              ? null
              : notifier.requestMicrophonePermission,
        ),
        const SizedBox(height: 10),
        AppStatusCard(
          icon: Icons.call_rounded,
          title: 'Answer & reject calls by voice',
          subtitle: 'Lets "Pick up" and "Reject" control calls reliably.',
          isOk: health.answerPhoneCallsGranted,
          actionLabel: health.answerPhoneCallsGranted ? null : 'Allow',
          onAction: health.answerPhoneCallsGranted
              ? null
              : notifier.requestAnswerPhoneCallsPermission,
        ),
        const SizedBox(height: 10),
        AppStatusCard(
          icon: Icons.do_not_disturb_on_outlined,
          title: 'Mute ringtone while speaking',
          subtitle: 'Briefly pauses the ringtone so names stay clear.',
          isOk: health.dndPolicyGranted,
          actionLabel: health.dndPolicyGranted ? null : 'Allow',
          onAction: health.dndPolicyGranted
              ? null
              : notifier.openDndPolicySettings,
        ),
        const SizedBox(height: 10),
        AppStatusCard(
          icon: Icons.battery_saver_outlined,
          title: 'Keep running in background',
          subtitle: 'Prevents Android from pausing call alerts.',
          isOk: health.ignoringBatteryOptimizations,
          actionLabel: health.ignoringBatteryOptimizations ? null : 'Allow',
          onAction: health.ignoringBatteryOptimizations
              ? null
              : notifier.openBatteryOptimizationSettings,
        ),
        const SizedBox(height: 16),
        Card(
          clipBehavior: Clip.antiAlias,
          child: ListTile(
            leading: Icon(
              Icons.bug_report_outlined,
              color: colorScheme.onSurfaceVariant,
            ),
            title: const Text('Troubleshooting & logs'),
            subtitle: const Text('Device info, test call, and call activity'),
            trailing: const Icon(Icons.chevron_right_rounded),
            onTap: () => context.push(AppRoutes.diagnostics),
          ),
        ),
        const SizedBox(height: 12),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 4),
          child: Text(
            'Your contacts and call history stay private on your phone. EchoCall only sees the contacts you choose.',
            style: textTheme.bodySmall?.copyWith(
              color: colorScheme.onSurfaceVariant,
            ),
          ),
        ),
      ],
    );
  }
}
