import 'package:flutter/material.dart';

/// Warm, light linen & terracotta Material 3 theme for EchoCall.
abstract final class AppTheme {
  static const Color _terracotta = Color(0xFFC25934);
  static const Color _warmCream = Color(0xFFFAF6F0);
  static const Color _warmCard = Color(0xFFFFFFFF);
  static const Color _warmSurfaceHigh = Color(0xFFF3ECE2);
  static const Color _warmSurfaceVariant = Color(0xFFEDE4D8);
  static const Color _warmOutline = Color(0xFFE0D4C5);
  static const Color _walnutText = Color(0xFF2B211A);
  static const Color _mutedBrown = Color(0xFF6E5D4F);

  static ThemeData light() {
    final base = ColorScheme.fromSeed(
      seedColor: _terracotta,
      brightness: Brightness.light,
    );
    final colorScheme = base.copyWith(
      primary: _terracotta,
      onPrimary: Colors.white,
      primaryContainer: const Color(0xFFFBE5DA),
      onPrimaryContainer: const Color(0xFF5B1F0A),
      secondary: const Color(0xFF8C6245),
      secondaryContainer: const Color(0xFFF2E2D4),
      onSecondaryContainer: const Color(0xFF3E2616),
      tertiary: const Color(0xFFB57C2A),
      tertiaryContainer: const Color(0xFFF9ECD5),
      onTertiaryContainer: const Color(0xFF4D3105),
      surface: _warmCream,
      onSurface: _walnutText,
      onSurfaceVariant: _mutedBrown,
      surfaceContainerLow: _warmCard,
      surfaceContainerHigh: _warmSurfaceHigh,
      surfaceContainerHighest: _warmSurfaceVariant,
      outlineVariant: _warmOutline,
    );
    return _build(colorScheme, scaffoldBg: _warmCream);
  }

  static ThemeData dark() {
    final colorScheme = ColorScheme.fromSeed(
      seedColor: const Color(0xFFE08B67),
      brightness: Brightness.dark,
    );
    return _build(colorScheme, scaffoldBg: colorScheme.surface);
  }

  static ThemeData _build(ColorScheme colorScheme, {required Color scaffoldBg}) {
    final inputBorder = OutlineInputBorder(
      borderRadius: BorderRadius.circular(14),
      borderSide: BorderSide(color: colorScheme.outlineVariant),
    );
    final focusedBorder = OutlineInputBorder(
      borderRadius: BorderRadius.circular(14),
      borderSide: BorderSide(color: colorScheme.primary, width: 1.6),
    );
    final errorBorder = OutlineInputBorder(
      borderRadius: BorderRadius.circular(14),
      borderSide: BorderSide(color: colorScheme.error),
    );

    return ThemeData(
      useMaterial3: true,
      colorScheme: colorScheme,
      scaffoldBackgroundColor: scaffoldBg,
      appBarTheme: AppBarTheme(
        centerTitle: false,
        backgroundColor: scaffoldBg,
        foregroundColor: colorScheme.onSurface,
        elevation: 0,
        scrolledUnderElevation: 0.5,
      ),
      navigationBarTheme: NavigationBarThemeData(
        backgroundColor: colorScheme.surfaceContainerLow,
        indicatorColor: colorScheme.primaryContainer,
        surfaceTintColor: Colors.transparent,
      ),
      cardTheme: CardThemeData(
        elevation: 0,
        margin: EdgeInsets.zero,
        color: colorScheme.surfaceContainerLow,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(18),
          side: BorderSide(color: colorScheme.outlineVariant.withAlpha(140)),
        ),
      ),
      dialogTheme: DialogThemeData(
        elevation: 2,
        backgroundColor: colorScheme.surfaceContainerLow,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(24),
        ),
      ),
      bottomSheetTheme: BottomSheetThemeData(
        backgroundColor: scaffoldBg,
        showDragHandle: true,
        shape: const RoundedRectangleBorder(
          borderRadius: BorderRadius.vertical(top: Radius.circular(24)),
        ),
      ),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: colorScheme.surfaceContainerHigh.withAlpha(150),
        contentPadding: const EdgeInsets.symmetric(
          horizontal: 16,
          vertical: 14,
        ),
        border: inputBorder,
        enabledBorder: inputBorder,
        focusedBorder: focusedBorder,
        errorBorder: errorBorder,
        focusedErrorBorder: errorBorder,
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(
          minimumSize: const Size(0, 46),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(14),
          ),
        ),
      ),
      outlinedButtonTheme: OutlinedButtonThemeData(
        style: OutlinedButton.styleFrom(
          minimumSize: const Size(0, 46),
          side: BorderSide(color: colorScheme.outlineVariant),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(14),
          ),
        ),
      ),
      snackBarTheme: SnackBarThemeData(
        behavior: SnackBarBehavior.floating,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
      ),
    );
  }
}
