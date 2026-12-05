import 'package:flutter/material.dart';

class NexaTheme {
  static const Color primaryLight = Color(0xFF1D4ED8);
  static const Color secondaryLight = Color(0xFF0F766E);
  static const Color tertiaryLight = Color(0xFFB45309);
  static const Color surfaceLight = Color(0xFFF8FAFC);

  static const Color primaryDark = Color(0xFF60A5FA);
  static const Color secondaryDark = Color(0xFF2DD4BF);
  static const Color tertiaryDark = Color(0xFFFBBF24);
  static const Color surfaceDark = Color(0xFF0B1120);

  static ThemeData light() {
    final scheme = ColorScheme.fromSeed(
      seedColor: primaryLight,
      brightness: Brightness.light,
      primary: primaryLight,
      secondary: secondaryLight,
      tertiary: tertiaryLight,
      surface: surfaceLight,
    );
    return ThemeData(
      useMaterial3: true,
      colorScheme: scheme,
      scaffoldBackgroundColor: surfaceLight,
      appBarTheme: AppBarTheme(
        backgroundColor: scheme.surface,
        foregroundColor: scheme.onSurface,
        elevation: 0,
        scrolledUnderElevation: 1,
      ),
      cardTheme: CardThemeData(
        elevation: 0,
        color: Colors.white,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(14),
          side: BorderSide(color: scheme.outlineVariant.withAlpha(153)),
        ),
      ),
    );
  }

  static ThemeData dark() {
    final scheme = ColorScheme.fromSeed(
      seedColor: primaryDark,
      brightness: Brightness.dark,
      primary: primaryDark,
      secondary: secondaryDark,
      tertiary: tertiaryDark,
      surface: const Color(0xFF111827),
    );
    return ThemeData(
      useMaterial3: true,
      colorScheme: scheme,
      scaffoldBackgroundColor: surfaceDark,
      appBarTheme: AppBarTheme(
        backgroundColor: const Color(0xFF0F172A),
        foregroundColor: scheme.onSurface,
        elevation: 0,
        scrolledUnderElevation: 1,
      ),
      cardTheme: CardThemeData(
        elevation: 0,
        color: const Color(0xFF1E293B),
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(14),
          side: BorderSide(color: scheme.outlineVariant.withAlpha(102)),
        ),
      ),
    );
  }
}
