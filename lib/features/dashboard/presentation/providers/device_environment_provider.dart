import 'package:call_announcer/generated/call_announcer_api.g.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

final systemHostApiProvider = Provider<SystemHostApi>((ref) {
  return SystemHostApi();
});

final deviceEnvironmentProvider = FutureProvider<DeviceEnvironment>((ref) {
  final api = ref.watch(systemHostApiProvider);
  return api.getDeviceEnvironment();
});
