import 'package:call_announcer/features/aliases/presentation/providers/aliases_provider.dart';
import 'package:call_announcer/features/aliases/presentation/widgets/alias_form_sheet.dart';
import 'package:call_announcer/features/aliases/presentation/widgets/test_lookup_dialog.dart';
import 'package:call_announcer/features/settings/presentation/providers/voice_settings_provider.dart';
import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:call_announcer/shared/widgets/app_dialog_shell.dart';
import 'package:call_announcer/shared/widgets/app_status_card.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

class AliasesScreen extends ConsumerStatefulWidget {
  const AliasesScreen({super.key});

  @override
  ConsumerState<AliasesScreen> createState() => _AliasesScreenState();
}

class _AliasesScreenState extends ConsumerState<AliasesScreen> {
  final _scrollController = ScrollController();

  @override
  void initState() {
    super.initState();
    _scrollController.addListener(_onScroll);
  }

  @override
  void dispose() {
    _scrollController.removeListener(_onScroll);
    _scrollController.dispose();
    super.dispose();
  }

  void _onScroll() {
    if (!_scrollController.hasClients) return;
    final pos = _scrollController.position;
    if (pos.pixels >= pos.maxScrollExtent - 240) {
      ref.read(aliasesProvider.notifier).loadMore();
    }
  }

  Future<void> _confirmDelete(AliasRecord alias) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AppDialogShell(
        icon: Icons.delete_outline_rounded,
        title: 'Remove Caller?',
        subtitle: 'This will stop custom announcements for this number.',
        content: Text(
          'Remove "${alias.displayName}" from your saved callers?',
          style: Theme.of(dialogContext).textTheme.bodyMedium,
        ),
        primaryLabel: 'Remove',
        isDestructive: true,
        onPrimary: () => Navigator.of(dialogContext).pop(true),
        onSecondary: () => Navigator.of(dialogContext).pop(false),
      ),
    );
    if (confirmed == true) {
      await ref.read(aliasesProvider.notifier).delete(alias.id);
    }
  }

  @override
  Widget build(BuildContext context) {
    final listAsync = ref.watch(aliasesProvider);
    final total = listAsync.value?.totalCount;

    return Scaffold(
      appBar: AppBar(
        title: const Text('Callers'),
        actions: [
          IconButton(
            tooltip: 'Check a number',
            onPressed: () => TestLookupDialog.show(context),
            icon: const Icon(Icons.manage_search_rounded),
          ),
        ],
      ),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => AliasFormSheet.show(context),
        icon: const Icon(Icons.add),
        label: const Text('Add Caller'),
      ),
      body: Column(
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 8),
            child: TextField(
              onChanged: (value) =>
                  ref.read(aliasesProvider.notifier).setSearchQuery(value),
              decoration: InputDecoration(
                prefixIcon: const Icon(Icons.search),
                hintText: total != null && total > 0
                    ? 'Search $total callers'
                    : 'Search by name or phone number',
                isDense: true,
              ),
            ),
          ),
          Expanded(
            child: listAsync.when(
              loading: () => const Center(child: CircularProgressIndicator()),
              error: (error, _) => AppEmptyState(
                icon: Icons.error_outline,
                title: 'Could not load callers',
                subtitle: error.toString(),
              ),
              data: (pageState) {
                if (pageState.items.isEmpty) {
                  return AppEmptyState(
                    icon: Icons.contacts_outlined,
                    title: pageState.query.isEmpty
                        ? 'No saved callers yet'
                        : 'No matching callers',
                    subtitle: pageState.query.isEmpty
                        ? 'Tap "Add Caller" to choose a contact or add a number.'
                        : 'Try a different name or phone number.',
                  );
                }
                final extraRow = pageState.isLoadingMore ? 1 : 0;
                return ListView.separated(
                  controller: _scrollController,
                  padding: const EdgeInsets.fromLTRB(16, 8, 16, 96),
                  itemCount: pageState.items.length + extraRow,
                  separatorBuilder: (_, _) => const SizedBox(height: 10),
                  itemBuilder: (context, index) {
                    if (index >= pageState.items.length) {
                      return const Padding(
                        padding: EdgeInsets.symmetric(vertical: 16),
                        child: Center(child: CircularProgressIndicator()),
                      );
                    }
                    final alias = pageState.items[index];
                    return _AliasCard(
                      alias: alias,
                      onTap: () => AliasFormSheet.show(context, existing: alias),
                      onPreview: () => ref
                          .read(voiceSettingsProvider.notifier)
                          .previewVoice(alias.spokenAlias),
                      onToggle: (v) => ref
                          .read(aliasesProvider.notifier)
                          .setEnabled(alias.id, v),
                      onDelete: () => _confirmDelete(alias),
                    );
                  },
                );
              },
            ),
          ),
        ],
      ),
    );
  }
}

class _AliasCard extends StatelessWidget {
  const _AliasCard({
    required this.alias,
    required this.onTap,
    required this.onPreview,
    required this.onToggle,
    required this.onDelete,
  });

  final AliasRecord alias;
  final VoidCallback onTap;
  final VoidCallback onPreview;
  final ValueChanged<bool> onToggle;
  final VoidCallback onDelete;

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final textTheme = Theme.of(context).textTheme;

    return Card(
      clipBehavior: Clip.antiAlias,
      child: InkWell(
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
          child: Row(
            children: [
              Container(
                width: 42,
                height: 42,
                decoration: BoxDecoration(
                  color: alias.isVip
                      ? colorScheme.primaryContainer
                      : colorScheme.surfaceContainerHighest,
                  borderRadius: BorderRadius.circular(12),
                ),
                child: Icon(
                  alias.isVip ? Icons.star_rounded : Icons.person_outline,
                  color: alias.isVip
                      ? colorScheme.onPrimaryContainer
                      : colorScheme.onSurfaceVariant,
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      alias.displayName,
                      style: textTheme.titleSmall?.copyWith(
                        fontWeight: FontWeight.w600,
                      ),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                    ),
                    const SizedBox(height: 2),
                    Text(
                      'Says "${alias.spokenAlias}"',
                      style: textTheme.bodySmall?.copyWith(
                        color: colorScheme.primary,
                      ),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                    ),
                    const SizedBox(height: 2),
                    Text(
                      alias.normalizedE164 ?? alias.rawPhoneNumber,
                      style: textTheme.bodySmall?.copyWith(
                        color: colorScheme.onSurfaceVariant,
                      ),
                    ),
                  ],
                ),
              ),
              IconButton(
                tooltip: 'Hear preview',
                onPressed: onPreview,
                icon: const Icon(Icons.volume_up_outlined),
              ),
              IconButton(
                tooltip: 'Remove caller',
                onPressed: onDelete,
                icon: const Icon(Icons.delete_outline_rounded),
              ),
              Switch(value: alias.isEnabled, onChanged: onToggle),
            ],
          ),
        ),
      ),
    );
  }
}
