import 'package:call_announcer/features/aliases/presentation/providers/aliases_provider.dart';
import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:call_announcer/shared/widgets/app_dialog_shell.dart';
import 'package:call_announcer/shared/widgets/app_text_field.dart';
import 'package:call_announcer/shared/widgets/app_troubleshoot_banner.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

class TestLookupDialog extends ConsumerStatefulWidget {
  const TestLookupDialog({super.key});

  static Future<void> show(BuildContext context) {
    return showDialog<void>(
      context: context,
      builder: (_) => const TestLookupDialog(),
    );
  }

  @override
  ConsumerState<TestLookupDialog> createState() => _TestLookupDialogState();
}

class _TestLookupDialogState extends ConsumerState<TestLookupDialog> {
  final _controller = TextEditingController();
  AliasLookupResult? _result;
  bool _isRunning = false;

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  Future<void> _runLookup() async {
    final raw = _controller.text.trim();
    if (raw.isEmpty || _isRunning) return;
    setState(() => _isRunning = true);
    try {
      final result = await ref.read(aliasesProvider.notifier).testLookup(raw);
      if (!mounted) return;
      setState(() => _result = result);
    } finally {
      if (mounted) setState(() => _isRunning = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final textTheme = Theme.of(context).textTheme;
    final result = _result;
    final matched = result?.matchedAlias;

    return AppDialogShell(
      icon: Icons.manage_search_rounded,
      title: 'Check a Number',
      subtitle: 'See which saved name will be announced.',
      secondaryLabel: 'Close',
      primaryLabel: 'Check',
      isPrimaryBusy: _isRunning,
      onPrimary: _runLookup,
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          AppTextField(
            controller: _controller,
            label: 'Phone number',
            hint: 'Try 098765 43210 or +91 98765 43210',
            prefixIcon: Icons.phone_outlined,
            keyboardType: TextInputType.phone,
            textInputAction: TextInputAction.search,
            onSubmitted: (_) => _runLookup(),
          ),
          if (result != null) ...[
            const SizedBox(height: 16),
            Container(
              padding: const EdgeInsets.all(14),
              decoration: BoxDecoration(
                color: matched != null
                    ? colorScheme.primaryContainer.withAlpha(170)
                    : colorScheme.surfaceContainerHighest,
                borderRadius: BorderRadius.circular(14),
              ),
              child: Row(
                children: [
                  Icon(
                    matched != null
                        ? Icons.check_circle_rounded
                        : Icons.info_outline_rounded,
                    color: matched != null
                        ? colorScheme.primary
                        : colorScheme.onSurfaceVariant,
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          matched != null
                              ? 'Will announce "${matched.spokenAlias}"'
                              : 'No matching caller saved yet',
                          style: textTheme.bodyMedium?.copyWith(
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          result.normalizedE164 ?? 'Not a standard phone format',
                          style: textTheme.bodySmall?.copyWith(
                            color: colorScheme.onSurfaceVariant,
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
            if (matched == null) ...[
              const SizedBox(height: 10),
              AppTroubleshootBanner(
                title: 'Not matching?',
                tips: [
                  if (result.normalizedE164 == null)
                    'Try including your country code (for example +91).',
                  'Make sure the caller is saved and toggled on under Callers.',
                ],
              ),
            ],
          ],
        ],
      ),
    );
  }
}
