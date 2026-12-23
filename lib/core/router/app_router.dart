import 'package:call_announcer/features/aliases/presentation/screens/aliases_screen.dart';
import 'package:call_announcer/features/dashboard/presentation/screens/baseline_screen.dart';
import 'package:call_announcer/features/diagnostics/presentation/screens/diagnostics_screen.dart';
import 'package:call_announcer/features/onboarding/presentation/screens/setup_screen.dart';
import 'package:call_announcer/features/settings/presentation/screens/voice_settings_screen.dart';
import 'package:call_announcer/shared/widgets/app_shell.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

abstract final class AppRoutes {
  static const String home = '/';
  static const String callers = '/callers';
  static const String voice = '/voice';
  static const String setup = '/setup';
  static const String activity = '/activity';
}

final appRouterProvider = Provider<GoRouter>((ref) {
  return GoRouter(
    initialLocation: AppRoutes.home,
    routes: [
      StatefulShellRoute.indexedStack(
        builder: (context, state, navigationShell) {
          return AppShell(navigationShell: navigationShell);
        },
        branches: [
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: AppRoutes.home,
                name: 'home',
                builder: (context, state) => const BaselineScreen(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: AppRoutes.callers,
                name: 'callers',
                builder: (context, state) => const AliasesScreen(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: AppRoutes.voice,
                name: 'voice',
                builder: (context, state) => const VoiceSettingsScreen(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: AppRoutes.setup,
                name: 'setup',
                builder: (context, state) => const SetupScreen(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: AppRoutes.activity,
                name: 'activity',
                builder: (context, state) => const DiagnosticsScreen(),
              ),
            ],
          ),
        ],
      ),
    ],
  );
});
