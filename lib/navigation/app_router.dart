import 'package:flutter/material.dart';
import '../core/data/studio_state_controller.dart';
import '../core/diagnostics/app_diagnostics_center.dart';
import '../feature/customization/customization_screen.dart';
import '../feature/editor/image_editor_screen.dart';
import '../feature/generation/generation_screen.dart';
import '../feature/history/history_screen.dart';
import '../feature/home/home_screen.dart';
import '../feature/prompt/prompt_studio_screen.dart';
import '../feature/refinement/refinement_screen.dart';
import '../feature/selection/selection_screen.dart';
import '../feature/settings/settings_backups_screen.dart';
import '../feature/settings/settings_screen.dart';
import '../feature/vehicles/vehicle_catalog_screen.dart';
import '../feature/vehicles/vehicle_contact_screen.dart';
import '../feature/vehicles/vehicle_details_screen.dart';
import '../feature/vehicles/vehicle_home_screen.dart';
import '../feature/vehicles/vehicle_settings_screen.dart';
import '../ui/components/diagnostic_report_dialog.dart';
import '../ui/components/nexa_bottom_bar.dart';
import 'routes.dart';

class AppRouterShell extends StatelessWidget {
  final StudioStateController controller;

  const AppRouterShell({
    super.key,
    required this.controller,
  });

  void _showHelpDialog(BuildContext context, bool isStore) {
    showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(isStore ? 'Sobre a AutoVitrine Nexa' : 'Fluxo NexaForge'),
        content: Text(
          isStore
              ? 'Vitrine comercial de carros e motos totalmente isolada da área técnica interna. Use o catálogo para filtrar ofertas ou acesse Atendimento para agendar visita.'
              : 'Pipeline offline: Editor -> IA 1 (Seleção & Lock) -> IA 2 (Refino de Máscaras) -> Aprovação SHA-256 -> Motor Central (Módulos 1 e 2) -> Geração Local (1ª e 2ª passagem).',
        ),
        actions: [
          FilledButton(
            onPressed: () => Navigator.of(ctx).pop(),
            child: const Text('Entendi'),
          ),
        ],
      ),
    );
  }

  void _openDiagnostics(BuildContext context) {
    showDialog<void>(
      context: context,
      builder: (_) => DiagnosticReportDialog(
        diagnostics: AppDiagnosticsCenter.instance,
      ),
    );
  }

  Widget _buildBody() {
    switch (controller.currentRoute) {
      case Routes.vehicleHome:
        return VehicleHomeScreen(controller: controller);
      case Routes.vehicleCatalog:
        return VehicleCatalogScreen(controller: controller);
      case Routes.vehicleDetails:
        return VehicleDetailsScreen(controller: controller);
      case Routes.vehicleContact:
        return VehicleContactScreen(controller: controller);
      case Routes.vehicleSettings:
        return VehicleSettingsScreen(controller: controller);
      case Routes.home:
        return HomeScreen(controller: controller);
      case Routes.imageEditor:
        return ImageEditorScreen(controller: controller);
      case Routes.selection:
        return SelectionScreen(controller: controller);
      case Routes.refinement:
        return RefinementScreen(controller: controller);
      case Routes.generation:
        return GenerationScreen(controller: controller);
      case Routes.promptStudio:
        return PromptStudioScreen(controller: controller);
      case Routes.history:
        return HistoryScreen(controller: controller);
      case Routes.settings:
        return SettingsScreen(controller: controller);
      case Routes.settingsBackups:
        return SettingsBackupsScreen(controller: controller);
      case Routes.customization:
        return CustomizationScreen(controller: controller);
      default:
        return VehicleHomeScreen(controller: controller);
    }
  }

  @override
  Widget build(BuildContext context) {
    final route = controller.currentRoute;
    final isStore = controller.isInStoreArea;
    final diagCount = AppDiagnosticsCenter.instance.entries.length;

    return Scaffold(
      appBar: AppBar(
        leading: controller.canGoBack
            ? IconButton(
                onPressed: controller.goBack,
                icon: const Icon(Icons.arrow_back),
              )
            : null,
        title: Text(Routes.titleFor(route)),
        actions: [
          IconButton(
            tooltip: 'Alternar tema claro/escuro',
            onPressed: controller.toggleThemeMode,
            icon: Icon(
              controller.themeMode == ThemeMode.dark
                  ? Icons.light_mode_outlined
                  : Icons.dark_mode_outlined,
            ),
          ),
          IconButton(
            tooltip: 'Ajuda',
            onPressed: () => _showHelpDialog(context, isStore),
            icon: const Icon(Icons.help_outline),
          ),
          if (!isStore) ...[
            IconButton(
              tooltip: 'Diagnósticos ($diagCount)',
              onPressed: () => _openDiagnostics(context),
              icon: Badge(
                isLabelVisible: diagCount > 0,
                label: Text('$diagCount'),
                child: const Icon(Icons.bug_report_outlined),
              ),
            ),
            PopupMenuButton<String>(
              onSelected: (selected) {
                if (selected == '_store') {
                  controller.returnToCommercialStore();
                } else {
                  controller.navigateTo(selected);
                }
              },
              itemBuilder: (_) => const [
                PopupMenuItem(
                  value: Routes.promptStudio,
                  child: Text('Prompt Studio'),
                ),
                PopupMenuItem(
                  value: Routes.selection,
                  child: Text('IA 1 · Seleção'),
                ),
                PopupMenuItem(
                  value: Routes.refinement,
                  child: Text('IA 2 · Refinamento'),
                ),
                PopupMenuItem(
                  value: Routes.history,
                  child: Text('Histórico'),
                ),
                PopupMenuItem(
                  value: Routes.customization,
                  child: Text('Restrições & Admin'),
                ),
                PopupMenuItem(
                  value: Routes.settingsBackups,
                  child: Text('Backups SHA-256'),
                ),
                PopupMenuDivider(),
                PopupMenuItem(
                  value: '_store',
                  child: Text('Voltar à Vitrine'),
                ),
              ],
            ),
          ],
        ],
      ),
      body: Column(
        children: [
          if (AppDiagnosticsCenter.instance.activePopupEntry != null)
            MaterialBanner(
              content: Text(
                '${AppDiagnosticsCenter.instance.activePopupEntry!.title}: '
                '${AppDiagnosticsCenter.instance.activePopupEntry!.whatCaused}',
              ),
              leading: Icon(
                Icons.warning_amber_rounded,
                color: Theme.of(context).colorScheme.error,
              ),
              actions: [
                TextButton(
                  onPressed: () => _openDiagnostics(context),
                  child: const Text('Detalhes'),
                ),
                TextButton(
                  onPressed: AppDiagnosticsCenter.instance.dismissPopup,
                  child: const Text('Dispensar'),
                ),
              ],
            ),
          Expanded(child: _buildBody()),
        ],
      ),
      bottomNavigationBar: NexaBottomBar(
        currentRoute: route,
        isStoreArea: isStore,
        onNavigate: (r) => controller.navigateTo(r, replaceTop: false),
      ),
    );
  }
}
