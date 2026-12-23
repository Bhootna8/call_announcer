import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

final diagnosticsHostApiProvider = Provider<DiagnosticsHostApi>((ref) {
  return DiagnosticsHostApi();
});

class LogLevelFilterNotifier extends Notifier<String> {
  @override
  String build() => 'ALL';

  void setFilter(String level) => state = level;
}

final logLevelFilterProvider =
    NotifierProvider<LogLevelFilterNotifier, String>(
      LogLevelFilterNotifier.new,
    );

class DiagnosticsLogsNotifier extends AsyncNotifier<List<DiagnosticLogEntry>> {
  @override
  Future<List<DiagnosticLogEntry>> build() {
    return ref.watch(diagnosticsHostApiProvider).getRecentLogs(200);
  }

  Future<void> refresh() async {
    state = await AsyncValue.guard(() {
      return ref.read(diagnosticsHostApiProvider).getRecentLogs(200);
    });
  }

  Future<void> clearLogs() async {
    await ref.read(diagnosticsHostApiProvider).clearLogs();
    await refresh();
  }

  Future<void> simulateCall({
    required String rawNumber,
    String? displayTitle,
    required bool isVoip,
  }) async {
    await ref
        .read(diagnosticsHostApiProvider)
        .simulateIncomingCall(rawNumber, displayTitle, isVoip);
    // Give async Room insert a short beat before refreshing the view.
    await Future<void>.delayed(const Duration(milliseconds: 120));
    await refresh();
  }
}

final diagnosticsLogsProvider =
    AsyncNotifierProvider<DiagnosticsLogsNotifier, List<DiagnosticLogEntry>>(
      DiagnosticsLogsNotifier.new,
    );

final filteredLogsProvider =
    Provider<AsyncValue<List<DiagnosticLogEntry>>>((ref) {
      final logsAsync = ref.watch(diagnosticsLogsProvider);
      final filter = ref.watch(logLevelFilterProvider);
      return logsAsync.whenData((logs) {
        if (filter == 'ALL') return logs;
        return logs.where((entry) => entry.level == filter).toList();
      });
    });
