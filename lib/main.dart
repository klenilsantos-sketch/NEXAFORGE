import 'package:flutter/material.dart';
import 'core/data/studio_state_controller.dart';
import 'core/diagnostics/app_diagnostics_center.dart';
import 'navigation/app_router.dart';
import 'ui/theme/nexa_theme.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(const NexaForgeFlutterApp());
}

class NexaForgeFlutterApp extends StatefulWidget {
  const NexaForgeFlutterApp({super.key});

  @override
  State<NexaForgeFlutterApp> createState() => _NexaForgeFlutterAppState();
}

class _NexaForgeFlutterAppState extends State<NexaForgeFlutterApp> {
  late final StudioStateController _controller;

  @override
  void initState() {
    super.initState();
    _controller = StudioStateController();
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: Listenable.merge([
        _controller,
        AppDiagnosticsCenter.instance,
      ]),
      builder: (context, _) {
        return MaterialApp(
          title: 'AutoVitrine Nexa · NexaForge Studio',
          debugShowCheckedModeBanner: false,
          theme: NexaTheme.light(),
          darkTheme: NexaTheme.dark(),
          themeMode: _controller.themeMode,
          home: AppRouterShell(controller: _controller),
        );
      },
    );
  }
}
