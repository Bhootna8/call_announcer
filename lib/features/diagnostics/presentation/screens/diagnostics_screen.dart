import 'package:call_announcer/features/diagnostics/presentation/providers/diagnostics_provider.dart';
import 'package:call_announcer/features/diagnostics/presentation/widgets/device_info_sheet.dart';
import 'package:call_announcer/features/diagnostics/presentation/widgets/log_entry_card.dart';
import 'package:call_announcer/features/diagnostics/presentation/widgets/simulate_call_dialog.dart';
import 'package:call_announcer/shared/widgets/app_status_card.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

class DiagnosticsScreen extends ConsumerWidget {
  const DiagnosticsScreen({super.key});

  Future<void> _copyExport(BuildContext context, WidgetRef ref) async {
    final logs = ref.read(diagnosticsLogsProvider).value ?? const [];
    final text = logs
        .map((e) {
          final ts = DateTime.fromMillisecondsSinceEpoch(e.timestampMs)
              .toIso8601String();
          final sid = e.sessionId != null ? '[${e.sessionId}] ' : '';
          return '$ts ${e.level} ${e.tag}: $sid${e.message}';
        })
        .join('\n');
    await Clipboard.setData(ClipboardData(text: text));
    if (!context.mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text('Copied ${logs.length} activity entries.')),
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final logsAsync = ref.watch(filteredLogsProvider);
    final activeFilter = ref.watch(logLevelFilterProvider);
    final notifier = ref.read(diagnosticsLogsProvider.notifier);

    return Scaffold(
      appBar: AppBar(
        title: const Text('Diagnostics'),
        actions: [
          IconButton(
            tooltip: 'Device details',
            onPressed: () => DeviceInfoSheet.show(context),
            icon: const Icon(Icons.info_outline_rounded),
          ),
          IconButton(
            tooltip: 'Copy log',
            onPressed: () => _copyExport(context, ref),
            icon: const Icon(Icons.copy_all_outlined),
          ),
          IconButton(
            tooltip: 'Clear activity',
            onPressed: notifier.clearLogs,
            icon: const Icon(Icons.delete_sweep_outlined),
          ),
          IconButton(
            tooltip: 'Refresh',
            onPressed: notifier.refresh,
            icon: const Icon(Icons.refresh),
          ),
        ],
      ),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => SimulateCallDialog.show(context),
        icon: const Icon(Icons.play_arrow_rounded),
        label: const Text('Test Call'),
      ),
      body: Column(
        children: [
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
            child: Row(
              children: ['ALL', 'INFO', 'WARN', 'ERROR'].map((level) {
                final label = switch (level) {
                  'ALL' => 'All',
                  'INFO' => 'Info',
                  'WARN' => 'Warnings',
                  _ => 'Errors',
                };
                return Padding(
                  padding: const EdgeInsets.only(right: 8),
                  child: FilterChip(
                    label: Text(label),
                    selected: activeFilter == level,
                    onSelected: (_) => ref
                        .read(logLevelFilterProvider.notifier)
                        .setFilter(level),
                  ),
                );
              }).toList(),
            ),
          ),
          Expanded(
            child: logsAsync.when(
              loading: () => const Center(child: CircularProgressIndicator()),
              error: (error, _) => AppEmptyState(
                icon: Icons.error_outline,
                title: 'Could not load activity',
                subtitle: error.toString(),
              ),
              data: (logs) {
                if (logs.isEmpty) {
                  return const AppEmptyState(
                    icon: Icons.receipt_long_outlined,
                    title: 'Nothing logged yet',
                    subtitle: 'Tap "Test Call" or wait for an incoming call.',
                  );
                }
                return RefreshIndicator(
                  onRefresh: notifier.refresh,
                  child: ListView.separated(
                    padding: const EdgeInsets.fromLTRB(16, 4, 16, 96),
                    itemCount: logs.length,
                    separatorBuilder: (_, _) => const SizedBox(height: 8),
                    itemBuilder: (_, i) => LogEntryCard(entry: logs[i]),
                  ),
                );
              },
            ),
          ),
        ],
      ),
    );
  }
}
