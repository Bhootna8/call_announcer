import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:flutter/material.dart';

class LogEntryCard extends StatelessWidget {
  const LogEntryCard({super.key, required this.entry});

  final DiagnosticLogEntry entry;

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final textTheme = Theme.of(context).textTheme;
    final dt = DateTime.fromMillisecondsSinceEpoch(entry.timestampMs);
    final hh = dt.hour.toString().padLeft(2, '0');
    final mm = dt.minute.toString().padLeft(2, '0');
    final ss = dt.second.toString().padLeft(2, '0');

    final badgeColor = switch (entry.level) {
      'ERROR' => colorScheme.errorContainer,
      'WARN' => colorScheme.tertiaryContainer,
      _ => colorScheme.secondaryContainer,
    };

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 8,
                    vertical: 3,
                  ),
                  decoration: BoxDecoration(
                    color: badgeColor,
                    borderRadius: BorderRadius.circular(8),
                  ),
                  child: Text(entry.tag, style: textTheme.labelSmall),
                ),
                if (entry.sessionId != null) ...[
                  const SizedBox(width: 8),
                  Text(
                    '#${entry.sessionId}',
                    style: textTheme.labelSmall?.copyWith(
                      color: colorScheme.primary,
                    ),
                  ),
                ],
                const Spacer(),
                Text(
                  '$hh:$mm:$ss',
                  style: textTheme.labelSmall?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
              ],
            ),
            const SizedBox(height: 8),
            SelectableText(entry.message, style: textTheme.bodySmall),
          ],
        ),
      ),
    );
  }
}
