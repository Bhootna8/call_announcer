import 'dart:async';

import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

final aliasHostApiProvider = Provider<AliasHostApi>((ref) {
  return AliasHostApi();
});

/// Immutable pagination state backed directly by Room SQLite LIMIT/OFFSET queries.
class AliasListState {
  const AliasListState({
    required this.items,
    required this.totalCount,
    required this.hasMore,
    required this.query,
    this.isLoadingMore = false,
  });

  final List<AliasRecord> items;
  final int totalCount;
  final bool hasMore;
  final String query;
  final bool isLoadingMore;

  AliasListState copyWith({
    List<AliasRecord>? items,
    int? totalCount,
    bool? hasMore,
    String? query,
    bool? isLoadingMore,
  }) {
    return AliasListState(
      items: items ?? this.items,
      totalCount: totalCount ?? this.totalCount,
      hasMore: hasMore ?? this.hasMore,
      query: query ?? this.query,
      isLoadingMore: isLoadingMore ?? this.isLoadingMore,
    );
  }
}

class AliasesNotifier extends AsyncNotifier<AliasListState> {
  static const int pageSize = 25;

  Timer? _searchDebounce;
  String _activeQuery = '';

  @override
  Future<AliasListState> build() async {
    ref.onDispose(() => _searchDebounce?.cancel());
    return _fetchFirstPage(query: _activeQuery);
  }

  Future<AliasListState> _fetchFirstPage({required String query}) async {
    final page = await ref
        .read(aliasHostApiProvider)
        .listAliasesPage(query, pageSize, 0);
    return AliasListState(
      items: page.items,
      totalCount: page.totalCount,
      hasMore: page.hasMore,
      query: query,
    );
  }

  void setSearchQuery(String query) {
    final trimmed = query.trim();
    if (trimmed == _activeQuery) return;
    _activeQuery = trimmed;
    _searchDebounce?.cancel();
    _searchDebounce = Timer(const Duration(milliseconds: 250), () async {
      state = await AsyncValue.guard(() => _fetchFirstPage(query: _activeQuery));
    });
  }

  Future<void> loadMore() async {
    final current = state.value;
    if (current == null || !current.hasMore || current.isLoadingMore) return;

    state = AsyncData(current.copyWith(isLoadingMore: true));
    try {
      final page = await ref
          .read(aliasHostApiProvider)
          .listAliasesPage(current.query, pageSize, current.items.length);
      final updated = state.value;
      if (updated == null || updated.query != current.query) return;
      state = AsyncData(
        updated.copyWith(
          items: [...updated.items, ...page.items],
          totalCount: page.totalCount,
          hasMore: page.hasMore,
          isLoadingMore: false,
        ),
      );
    } catch (_) {
      final updated = state.value;
      if (updated != null) {
        state = AsyncData(updated.copyWith(isLoadingMore: false));
      }
    }
  }

  Future<void> refresh() async {
    state = await AsyncValue.guard(() => _fetchFirstPage(query: _activeQuery));
  }

  Future<AliasRecord> upsert(AliasInput input) async {
    final saved = await ref.read(aliasHostApiProvider).upsertAlias(input);
    await refresh();
    return saved;
  }

  Future<void> delete(int id) async {
    await ref.read(aliasHostApiProvider).deleteAlias(id);
    await refresh();
  }

  Future<void> setEnabled(int id, bool isEnabled) async {
    await ref.read(aliasHostApiProvider).setAliasEnabled(id, isEnabled);
    final current = state.value;
    if (current == null) {
      await refresh();
      return;
    }
    final nextItems = current.items.map((item) {
      if (item.id != id) return item;
      return AliasRecord(
        id: item.id,
        displayName: item.displayName,
        spokenAlias: item.spokenAlias,
        rawPhoneNumber: item.rawPhoneNumber,
        normalizedE164: item.normalizedE164,
        lastTenDigits: item.lastTenDigits,
        voipDisplayName: item.voipDisplayName,
        isEnabled: isEnabled,
        isVip: item.isVip,
        readMessages: item.readMessages,
        updatedAtMs: item.updatedAtMs,
      );
    }).toList();
    state = AsyncData(current.copyWith(items: nextItems));
  }

  Future<PickedContact?> pickContact() {
    return ref.read(aliasHostApiProvider).pickContact();
  }

  Future<AliasLookupResult> testLookup(String rawNumber) {
    return ref.read(aliasHostApiProvider).testLookup(rawNumber);
  }
}

final aliasesProvider = AsyncNotifierProvider<AliasesNotifier, AliasListState>(
  AliasesNotifier.new,
);
