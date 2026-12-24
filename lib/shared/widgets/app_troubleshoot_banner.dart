import 'package:flutter/material.dart';

/// Compact inline callout that explains why something failed (or isn't ready)
/// and gives concrete next steps plus an optional one-tap action.
class AppTroubleshootBanner extends StatelessWidget {
  const AppTroubleshootBanner({
    super.key,
    required this.title,
    required this.tips,
    this.actionLabel,
    this.onAction,
    this.icon = Icons.lightbulb_outline_rounded,
    this.isError = false,
  });

  final String title;
  final List<String> tips;
  final String? actionLabel;
  final VoidCallback? onAction;
  final IconData icon;
  final bool isError;

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final textTheme = Theme.of(context).textTheme;
    final bg = isError
        ? colorScheme.errorContainer.withAlpha(180)
        : colorScheme.tertiaryContainer.withAlpha(180);
    final fg = isError
        ? colorScheme.onErrorContainer
        : colorScheme.onTertiaryContainer;

    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: bg,
        borderRadius: BorderRadius.circular(14),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(icon, size: 18, color: fg),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  title,
                  style: textTheme.bodySmall?.copyWith(
                    color: fg,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
            ],
          ),
          if (tips.isNotEmpty) ...[
            const SizedBox(height: 6),
            for (final tip in tips)
              Padding(
                padding: const EdgeInsets.only(bottom: 3),
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('• ', style: textTheme.bodySmall?.copyWith(color: fg)),
                    Expanded(
                      child: Text(
                        tip,
                        style: textTheme.bodySmall?.copyWith(color: fg),
                      ),
                    ),
                  ],
                ),
              ),
          ],
          if (actionLabel != null && onAction != null) ...[
            const SizedBox(height: 6),
            TextButton(
              onPressed: onAction,
              style: TextButton.styleFrom(
                foregroundColor: fg,
                padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                minimumSize: Size.zero,
                tapTargetSize: MaterialTapTargetSize.shrinkWrap,
              ),
              child: Text(
                actionLabel!,
                style: const TextStyle(fontWeight: FontWeight.w700),
              ),
            ),
          ],
        ],
      ),
    );
  }
}
