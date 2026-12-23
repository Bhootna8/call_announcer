import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

final setupHostApiProvider = Provider<SetupHostApi>((ref) {
  return SetupHostApi();
});

class SetupHealthNotifier extends AsyncNotifier<PermissionHealth> {
  @override
  Future<PermissionHealth> build() {
    return ref.watch(setupHostApiProvider).getPermissionHealth();
  }

  Future<void> refresh() async {
    state = await AsyncValue.guard(() {
      return ref.read(setupHostApiProvider).getPermissionHealth();
    });
  }

  Future<void> requestCallScreeningRole() async {
    await ref.read(setupHostApiProvider).requestCallScreeningRole();
    await refresh();
  }

  Future<void> requestPhase2Permissions() async {
    final updated = await ref
        .read(setupHostApiProvider)
        .requestPhase2Permissions();
    state = AsyncData(updated);
  }

  Future<void> requestMicrophonePermission() async {
    final updated = await ref
        .read(setupHostApiProvider)
        .requestMicrophonePermission();
    state = AsyncData(updated);
  }

  Future<void> requestAnswerPhoneCallsPermission() async {
    final updated = await ref
        .read(setupHostApiProvider)
        .requestAnswerPhoneCallsPermission();
    state = AsyncData(updated);
  }

  Future<void> openNotificationListenerSettings() async {
    await ref.read(setupHostApiProvider).openNotificationListenerSettings();
  }

  Future<void> openDndPolicySettings() async {
    await ref.read(setupHostApiProvider).openDndPolicySettings();
  }

  Future<void> openBatteryOptimizationSettings() async {
    await ref.read(setupHostApiProvider).openBatteryOptimizationSettings();
  }

  Future<void> openAppInfoSettings() async {
    await ref.read(setupHostApiProvider).openAppInfoSettings();
  }

  Future<void> rebindNotificationListener() async {
    await ref.read(setupHostApiProvider).requestNotificationListenerRebind();
    await refresh();
  }
}

final setupHealthProvider =
    AsyncNotifierProvider<SetupHealthNotifier, PermissionHealth>(
      SetupHealthNotifier.new,
    );
