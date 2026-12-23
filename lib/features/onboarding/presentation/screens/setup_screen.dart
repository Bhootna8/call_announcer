import 'package:call_announcer/features/onboarding/presentation/providers/setup_provider.dart';
import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:call_announcer/shared/widgets/app_status_card.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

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
    final notifier = ref.read(setupHealthProvider.notifier);

    return Scaffold(
      appBar: AppBar(
        title: const Text('Setup'),
        actions: [
          IconButton(
            tooltip: 'Refresh status',
            onPressed: notifier.refresh,
            icon: const Icon(Icons.refresh),
          ),
        ],
      ),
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
          subtitle: 'Lets the app see incoming numbers without call history access.',
          isOk: health.callScreeningRoleHeld,
          actionLabel: health.callScreeningRoleHeld ? 'Enabled' : 'Turn on',
          onAction: health.callScreeningRoleHeld
              ? null
              : notifier.requestCallScreeningRole,
        ),
        const SizedBox(height: 10),
        AppStatusCard(
          icon: Icons.notifications_active_outlined,
          title: 'Read incoming call alerts',
          subtitle: health.notificationListenerEnabled
              ? 'Connected — captures saved contacts, WhatsApp calls, and quick actions.'
              : 'Needed for saved contacts, WhatsApp calls, and quick actions.',
          isOk: health.notificationListenerEnabled,
          actionLabel:
              health.notificationListenerEnabled ? 'Connected' : 'Turn on',
          onAction: health.notificationListenerEnabled
              ? () async {
                  await notifier.rebindNotificationListener();
                  if (!context.mounted) return;
                  ScaffoldMessenger.of(context).showSnackBar(
                    const SnackBar(
                      content: Text(
                        'Call alert reader is active — refresh requested.',
                      ),
                    ),
                  );
                }
              : notifier.openNotificationListenerSettings,
        ),
        if (!health.notificationListenerEnabled && health.sdkInt >= 33) ...[
          const SizedBox(height: 10),
          Card(
            color: colorScheme.tertiaryContainer.withAlpha(180),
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
                    'If Android shows "Restricted setting", open App Info, tap the 3 dots in the top corner, and pick "Allow restricted settings".',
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
          subtitle: health.telephonyMonitorActive
              ? 'Active — detects when a call rings, connects, or ends.'
              : 'Detects call state changes and which SIM is ringing.',
          isOk: phoneReady,
          actionLabel: phoneReady ? 'Allowed' : 'Allow',
          onAction: phoneReady ? null : notifier.requestPhase2Permissions,
        ),
        const SizedBox(height: 10),
        AppStatusCard(
          icon: Icons.mic_none_rounded,
          title: 'Microphone for voice commands',
          subtitle:
              'Only listens for 3–5 seconds after announcing a caller. Works offline.',
          isOk: health.recordAudioGranted,
          actionLabel: health.recordAudioGranted ? 'Allowed' : 'Allow',
          onAction: health.recordAudioGranted
              ? null
              : notifier.requestMicrophonePermission,
        ),
        const SizedBox(height: 10),
        AppStatusCard(
          icon: Icons.call_rounded,
          title: 'Answer & reject calls by voice',
          subtitle:
              'Lets "Pick up" and "Reject" control cellular calls reliably.',
          isOk: health.answerPhoneCallsGranted,
          actionLabel: health.answerPhoneCallsGranted ? 'Allowed' : 'Allow',
          onAction: health.answerPhoneCallsGranted
              ? null
              : notifier.requestAnswerPhoneCallsPermission,
        ),
        const SizedBox(height: 10),
        AppStatusCard(
          icon: Icons.do_not_disturb_on_outlined,
          title: 'Mute ringtone while speaking',
          subtitle:
              'Required so the ringtone can briefly pause while announcing who is calling.',
          isOk: health.dndPolicyGranted,
          actionLabel: health.dndPolicyGranted ? 'Allowed' : 'Allow',
          onAction: health.dndPolicyGranted
              ? null
              : notifier.openDndPolicySettings,
        ),
        const SizedBox(height: 10),
        AppStatusCard(
          icon: Icons.battery_saver_outlined,
          title: 'Keep running in background',
          subtitle: 'Stops the phone from pausing call alerts when the screen is off.',
          isOk: health.ignoringBatteryOptimizations,
          actionLabel: health.ignoringBatteryOptimizations ? 'Allowed' : 'Allow',
          onAction: health.ignoringBatteryOptimizations
              ? null
              : notifier.openBatteryOptimizationSettings,
        ),
        const SizedBox(height: 16),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(14),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Icon(Icons.lock_outline_rounded, color: colorScheme.primary),
                const SizedBox(width: 12),
                Expanded(
                  child: Text(
                    'Your contacts and call history stay private on your phone. We only see the contacts you choose.',
                    style: textTheme.bodySmall?.copyWith(
                      color: colorScheme.onSurfaceVariant,
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}
