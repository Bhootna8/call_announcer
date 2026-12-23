import 'package:call_announcer/features/dashboard/presentation/providers/device_environment_provider.dart';
import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:call_announcer/shared/widgets/app_status_card.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

class BaselineScreen extends ConsumerWidget {
  const BaselineScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final envAsync = ref.watch(deviceEnvironmentProvider);

    return Scaffold(
      appBar: AppBar(
        title: const Text('Call Announcer'),
        actions: [
          IconButton(
            tooltip: 'Refresh',
            onPressed: () => ref.invalidate(deviceEnvironmentProvider),
            icon: const Icon(Icons.refresh),
          ),
        ],
      ),
      body: envAsync.when(
        loading: () => const Center(child: CircularProgressIndicator()),
        error: (error, _) => AppEmptyState(
          icon: Icons.error_outline,
          title: 'Could not read device info',
          subtitle: error.toString(),
        ),
        data: (env) => _HomeContent(env: env),
      ),
    );
  }
}

class _HomeContent extends StatelessWidget {
  const _HomeContent({required this.env});

  final DeviceEnvironment env;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final colorScheme = Theme.of(context).colorScheme;

    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        const AppStatusCard(
          icon: Icons.record_voice_over_rounded,
          title: 'Call detection ready',
          subtitle: 'Add callers you care about and complete Setup to start catching calls.',
          isOk: true,
        ),
        const SizedBox(height: 16),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Phone Details',
                  style: textTheme.titleSmall?.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
                const SizedBox(height: 12),
                _DetailRow(
                  label: 'Phone',
                  value: '${env.manufacturer} ${env.model}',
                ),
                _DetailRow(
                  label: 'Android',
                  value: '${env.androidRelease} (API ${env.sdkInt})',
                ),
                _DetailRow(
                  label: 'Phone app',
                  value: env.defaultDialerPackage ?? 'Default',
                ),
                _DetailRow(
                  label: 'Voice engine',
                  value: env.ttsEngines.isEmpty
                      ? 'None found'
                      : env.ttsEngines.join('\n'),
                ),
                const SizedBox(height: 4),
                Text(
                  env.supportedAbis.join(', '),
                  style: textTheme.labelSmall?.copyWith(
                    color: colorScheme.onSurfaceVariant,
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

class _DetailRow extends StatelessWidget {
  const _DetailRow({required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final colorScheme = Theme.of(context).colorScheme;

    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 6),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: 100,
            child: Text(
              label,
              style: textTheme.bodySmall?.copyWith(
                color: colorScheme.onSurfaceVariant,
              ),
            ),
          ),
          Expanded(
            child: SelectableText(value, style: textTheme.bodyMedium),
          ),
        ],
      ),
    );
  }
}
