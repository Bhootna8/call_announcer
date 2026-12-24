import 'package:call_announcer/features/dashboard/presentation/providers/device_environment_provider.dart';
import 'package:call_announcer/features/onboarding/presentation/providers/setup_provider.dart';
import 'package:call_announcer/shared/widgets/app_sheet_header.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// Developer & troubleshooting device details tucked inside Diagnostics.
class DeviceInfoSheet extends ConsumerWidget {
  const DeviceInfoSheet({super.key});

  static Future<void> show(BuildContext context) {
    return showModalBottomSheet<void>(
      context: context,
      useSafeArea: true,
      builder: (_) => const DeviceInfoSheet(),
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final envAsync = ref.watch(deviceEnvironmentProvider);
    final textTheme = Theme.of(context).textTheme;
    final colorScheme = Theme.of(context).colorScheme;

    return Padding(
      padding: const EdgeInsets.fromLTRB(20, 4, 20, 24),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const AppSheetHeader(
            icon: Icons.perm_device_info_rounded,
            title: 'Device Details',
            subtitle: 'Helpful when troubleshooting call or voice issues.',
          ),
          const SizedBox(height: 16),
          envAsync.when(
            loading: () => const Center(child: CircularProgressIndicator()),
            error: (e, _) => Text('Unavailable: $e'),
            data: (env) => Card(
              child: Padding(
                padding: const EdgeInsets.all(14),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    _Row('Device', '${env.manufacturer} ${env.model}'),
                    _Row('Android', '${env.androidRelease} (API ${env.sdkInt})'),
                    _Row('Dialer', env.defaultDialerPackage ?? 'Default'),
                    _Row('ABIs', env.supportedAbis.join(', ')),
                    _Row(
                      'Voice Engine',
                      env.ttsEngines.isEmpty
                          ? 'None found'
                          : env.ttsEngines.join(', '),
                    ),
                    Text(
                      env.packageName,
                      style: textTheme.labelSmall?.copyWith(
                        color: colorScheme.onSurfaceVariant,
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
          const SizedBox(height: 14),
          OutlinedButton.icon(
            onPressed: () async {
              await ref
                  .read(setupHealthProvider.notifier)
                  .rebindNotificationListener();
              if (!context.mounted) return;
              Navigator.of(context).pop();
              ScaffoldMessenger.of(context).showSnackBar(
                const SnackBar(
                  content: Text('Call alert listener reconnect requested.'),
                ),
              );
            },
            icon: const Icon(Icons.sync_rounded, size: 18),
            label: const Text('Reconnect call alert listener'),
          ),
        ],
      ),
    );
  }
}

class _Row extends StatelessWidget {
  const _Row(this.label, this.value);

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final colorScheme = Theme.of(context).colorScheme;
    return Padding(
      padding: const EdgeInsets.only(bottom: 6),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: 96,
            child: Text(
              label,
              style: textTheme.bodySmall?.copyWith(
                color: colorScheme.onSurfaceVariant,
              ),
            ),
          ),
          Expanded(child: SelectableText(value, style: textTheme.bodySmall)),
        ],
      ),
    );
  }
}
