import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

final aliasHostApiProvider = Provider<AliasHostApi>((ref) {
  return AliasHostApi();
});

class AliasSearchQueryNotifier extends Notifier<String> {
  @override
  String build() => '';

  void setQuery(String query) => state = query;
}

final aliasSearchQueryProvider =
    NotifierProvider<AliasSearchQueryNotifier, String>(
      AliasSearchQueryNotifier.new,
    );

class AliasesNotifier extends AsyncNotifier<List<AliasRecord>> {
  @override
  Future<List<AliasRecord>> build() {
    final api = ref.watch(aliasHostApiProvider);
    return api.listAliases();
  }

  Future<void> refresh() async {
    state = const AsyncLoading();
    state = await AsyncValue.guard(() {
      return ref.read(aliasHostApiProvider).listAliases();
    });
  }

  Future<AliasRecord> upsert(AliasInput input) async {
    final api = ref.read(aliasHostApiProvider);
    final saved = await api.upsertAlias(input);
    final current = await api.listAliases();
    state = AsyncData(current);
    return saved;
  }

  Future<void> delete(int id) async {
    final api = ref.read(aliasHostApiProvider);
    await api.deleteAlias(id);
    final current = await api.listAliases();
    state = AsyncData(current);
  }

  Future<void> setEnabled(int id, bool isEnabled) async {
    final api = ref.read(aliasHostApiProvider);
    await api.setAliasEnabled(id, isEnabled);
    final current = await api.listAliases();
    state = AsyncData(current);
  }

  Future<PickedContact?> pickContact() {
    return ref.read(aliasHostApiProvider).pickContact();
  }

  Future<AliasLookupResult> testLookup(String rawNumber) {
    return ref.read(aliasHostApiProvider).testLookup(rawNumber);
  }
}

final aliasesProvider =
    AsyncNotifierProvider<AliasesNotifier, List<AliasRecord>>(
      AliasesNotifier.new,
    );

final filteredAliasesProvider = Provider<AsyncValue<List<AliasRecord>>>((ref) {
  final aliasesAsync = ref.watch(aliasesProvider);
  final query = ref.watch(aliasSearchQueryProvider).trim().toLowerCase();

  return aliasesAsync.whenData((items) {
    if (query.isEmpty) return items;
    return items.where((alias) {
      return alias.displayName.toLowerCase().contains(query) ||
          alias.spokenAlias.toLowerCase().contains(query) ||
          alias.rawPhoneNumber.toLowerCase().contains(query) ||
          (alias.normalizedE164?.toLowerCase().contains(query) ?? false);
    }).toList();
  });
});
