import 'package:call_announcer/features/aliases/presentation/providers/aliases_provider.dart';
import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:call_announcer/shared/widgets/app_sheet_header.dart';
import 'package:call_announcer/shared/widgets/app_text_field.dart';
import 'package:call_announcer/shared/widgets/app_troubleshoot_banner.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

class AliasFormSheet extends ConsumerStatefulWidget {
  const AliasFormSheet({super.key, this.existing});

  final AliasRecord? existing;

  static Future<bool> show(
    BuildContext context, {
    AliasRecord? existing,
  }) async {
    final saved = await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => AliasFormSheet(existing: existing),
    );
    return saved ?? false;
  }

  @override
  ConsumerState<AliasFormSheet> createState() => _AliasFormSheetState();
}

class _AliasFormSheetState extends ConsumerState<AliasFormSheet> {
  final _formKey = GlobalKey<FormState>();
  late final TextEditingController _displayNameCtrl;
  late final TextEditingController _spokenAliasCtrl;
  late final TextEditingController _phoneCtrl;
  late final TextEditingController _voipNameCtrl;
  late bool _isEnabled;
  late bool _isVip;
  late bool _readMessages;
  bool _isSaving = false;
  bool _isPicking = false;
  String? _errorText;

  @override
  void initState() {
    super.initState();
    final existing = widget.existing;
    _displayNameCtrl = TextEditingController(text: existing?.displayName ?? '');
    _spokenAliasCtrl = TextEditingController(text: existing?.spokenAlias ?? '');
    _phoneCtrl = TextEditingController(text: existing?.rawPhoneNumber ?? '');
    _voipNameCtrl = TextEditingController(text: existing?.voipDisplayName ?? '');
    _isEnabled = existing?.isEnabled ?? true;
    _isVip = existing?.isVip ?? false;
    _readMessages = existing?.readMessages ?? false;
  }

  @override
  void dispose() {
    _displayNameCtrl.dispose();
    _spokenAliasCtrl.dispose();
    _phoneCtrl.dispose();
    _voipNameCtrl.dispose();
    super.dispose();
  }

  Future<void> _pickContact() async {
    if (_isPicking) return;
    setState(() {
      _isPicking = true;
      _errorText = null;
    });
    try {
      final picked = await ref.read(aliasesProvider.notifier).pickContact();
      if (!mounted || picked == null) return;
      setState(() {
        _displayNameCtrl.text = picked.displayName;
        if (_spokenAliasCtrl.text.trim().isEmpty) {
          _spokenAliasCtrl.text = picked.displayName;
        }
        if (_voipNameCtrl.text.trim().isEmpty) {
          _voipNameCtrl.text = picked.displayName;
        }
        _phoneCtrl.text = picked.phoneNumber;
      });
    } on PlatformException catch (e) {
      if (!mounted) return;
      setState(() => _errorText = e.message ?? 'Could not open Contacts.');
    } finally {
      if (mounted) setState(() => _isPicking = false);
    }
  }

  Future<void> _save() async {
    if (_isSaving) return;
    final form = _formKey.currentState;
    if (form == null || !form.validate()) return;

    setState(() {
      _isSaving = true;
      _errorText = null;
    });
    try {
      final voipRaw = _voipNameCtrl.text.trim();
      final input = AliasInput(
        id: widget.existing?.id,
        displayName: _displayNameCtrl.text.trim(),
        spokenAlias: _spokenAliasCtrl.text.trim(),
        rawPhoneNumber: _phoneCtrl.text.trim(),
        voipDisplayName: voipRaw.isEmpty ? null : voipRaw,
        isEnabled: _isEnabled,
        isVip: _isVip,
        readMessages: _readMessages,
      );
      await ref.read(aliasesProvider.notifier).upsert(input);
      if (!mounted) return;
      Navigator.of(context).pop(true);
    } on PlatformException catch (e) {
      if (!mounted) return;
      setState(() => _errorText = e.message ?? 'Could not save caller.');
    } finally {
      if (mounted) setState(() => _isSaving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final viewInsets = MediaQuery.viewInsetsOf(context);
    final isEditing = widget.existing != null;
    final colorScheme = Theme.of(context).colorScheme;

    return Padding(
      padding: EdgeInsets.fromLTRB(20, 4, 20, viewInsets.bottom + 20),
      child: Form(
        key: _formKey,
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              AppSheetHeader(
                icon: isEditing
                    ? Icons.edit_outlined
                    : Icons.person_add_outlined,
                title: isEditing ? 'Edit Caller' : 'New Caller Alias',
                subtitle: 'Choose what gets announced when they call.',
              ),
              const SizedBox(height: 16),
              OutlinedButton.icon(
                onPressed: _isPicking ? null : _pickContact,
                icon: _isPicking
                    ? const SizedBox(
                        width: 16,
                        height: 16,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      )
                    : const Icon(Icons.contacts_outlined, size: 20),
                label: const Text('Choose from Contacts'),
              ),
              Padding(
                padding: const EdgeInsets.only(top: 6, left: 4),
                child: Text(
                  'Only shares the single contact you pick.',
                  style: Theme.of(context).textTheme.bodySmall?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
              ),
              const SizedBox(height: 16),
              AppTextField(
                controller: _displayNameCtrl,
                label: 'Name',
                hint: 'Mom, Office Boss, Delivery',
                prefixIcon: Icons.badge_outlined,
                textCapitalization: TextCapitalization.words,
                textInputAction: TextInputAction.next,
                validator: (v) =>
                    (v == null || v.trim().isEmpty) ? 'Enter a name.' : null,
              ),
              const SizedBox(height: 14),
              AppTextField(
                controller: _spokenAliasCtrl,
                label: 'Announce as',
                hint: 'Mom is calling',
                helperText: 'Leave blank to announce the name above.',
                prefixIcon: Icons.record_voice_over_outlined,
                maxLength: 40,
                textInputAction: TextInputAction.next,
              ),
              const SizedBox(height: 10),
              AppTextField(
                controller: _phoneCtrl,
                label: 'Phone number',
                hint: '98765 43210',
                prefixIcon: Icons.phone_outlined,
                keyboardType: TextInputType.phone,
                textInputAction: TextInputAction.next,
                validator: (v) => (v == null || v.trim().isEmpty)
                    ? 'Enter a phone number.'
                    : null,
              ),
              const SizedBox(height: 8),
              SwitchListTile(
                contentPadding: const EdgeInsets.symmetric(horizontal: 4),
                title: const Text('Announce this caller'),
                value: _isEnabled,
                onChanged: (val) => setState(() => _isEnabled = val),
              ),
              SwitchListTile(
                contentPadding: const EdgeInsets.symmetric(horizontal: 4),
                title: const Text('Priority caller'),
                subtitle: const Text(
                  'Pinned at top. Can optionally still announce on Silent/Vibrate.',
                ),
                value: _isVip,
                onChanged: (val) => setState(() => _isVip = val),
              ),
              SwitchListTile(
                contentPadding: const EdgeInsets.symmetric(horizontal: 4),
                title: const Text('Read their messages'),
                subtitle: const Text(
                  'Used when message announcements are turned on in Voice.',
                ),
                value: _readMessages,
                onChanged: (val) => setState(() => _readMessages = val),
              ),
              const SizedBox(height: 4),
              ExpansionTile(
                tilePadding: const EdgeInsets.symmetric(horizontal: 4),
                childrenPadding: const EdgeInsets.only(top: 6, bottom: 8),
                shape: const Border(),
                collapsedShape: const Border(),
                title: const Text('More options'),
                subtitle: const Text('For WhatsApp or Telegram calls'),
                children: [
                  AppTextField(
                    controller: _voipNameCtrl,
                    label: 'App caller name (optional)',
                    hint: 'Exact name shown on WhatsApp or Telegram',
                    helperText:
                        'App calls often hide the phone number, so this matches by name instead.',
                    prefixIcon: Icons.chat_bubble_outline,
                    textInputAction: TextInputAction.done,
                  ),
                ],
              ),
              if (_errorText != null) ...[
                const SizedBox(height: 10),
                AppTroubleshootBanner(
                  isError: true,
                  icon: Icons.error_outline_rounded,
                  title: _errorText!,
                  tips: const [
                    'Check that the phone number contains only digits (optional leading +).',
                    'If Contacts failed to open, you can still type the number manually.',
                  ],
                ),
              ],
              const SizedBox(height: 16),
              FilledButton(
                onPressed: _isSaving ? null : _save,
                child: _isSaving
                    ? const SizedBox(
                        width: 18,
                        height: 18,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      )
                    : Text(isEditing ? 'Save Changes' : 'Save Caller'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
