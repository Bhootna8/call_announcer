import 'package:call_announcer/features/diagnostics/presentation/providers/diagnostics_provider.dart';
import 'package:call_announcer/shared/widgets/app_dialog_shell.dart';
import 'package:call_announcer/shared/widgets/app_text_field.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

class SimulateCallDialog extends ConsumerStatefulWidget {
  const SimulateCallDialog({super.key});

  static Future<void> show(BuildContext context) {
    return showDialog<void>(
      context: context,
      builder: (_) => const SimulateCallDialog(),
    );
  }

  @override
  ConsumerState<SimulateCallDialog> createState() => _SimulateCallDialogState();
}

class _SimulateCallDialogState extends ConsumerState<SimulateCallDialog> {
  final _numberCtrl = TextEditingController();
  final _titleCtrl = TextEditingController();
  bool _isVoip = false;

  @override
  void dispose() {
    _numberCtrl.dispose();
    _titleCtrl.dispose();
    super.dispose();
  }

  Future<void> _trigger() async {
    final rawNumber = _numberCtrl.text;
    final trimmedTitle = _titleCtrl.text.trim();
    final isVoip = _isVoip;
    final notifier = ref.read(diagnosticsLogsProvider.notifier);

    Navigator.of(context).pop();
    await notifier.simulateCall(
      rawNumber: rawNumber,
      displayTitle: trimmedTitle.isEmpty ? null : trimmedTitle,
      isVoip: isVoip,
    );
  }

  @override
  Widget build(BuildContext context) {
    return AppDialogShell(
      icon: Icons.ring_volume_rounded,
      title: 'Try a Test Call',
      subtitle: 'Preview how a caller will be matched without a second phone.',
      primaryLabel: 'Run Test',
      onPrimary: _trigger,
      content: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          AppTextField(
            controller: _numberCtrl,
            label: 'Phone number',
            hint: '98765 43210 (optional)',
            prefixIcon: Icons.phone_outlined,
            keyboardType: TextInputType.phone,
            textInputAction: TextInputAction.next,
          ),
          const SizedBox(height: 14),
          AppTextField(
            controller: _titleCtrl,
            label: 'Caller name',
            hint: 'Mom (optional)',
            prefixIcon: Icons.person_outline,
            textCapitalization: TextCapitalization.words,
            textInputAction: TextInputAction.done,
          ),
          const SizedBox(height: 10),
          SwitchListTile(
            contentPadding: const EdgeInsets.symmetric(horizontal: 4),
            title: const Text('Test as WhatsApp call'),
            subtitle: const Text('Matches using the app caller name.'),
            value: _isVoip,
            onChanged: (val) => setState(() => _isVoip = val),
          ),
        ],
      ),
    );
  }
}
