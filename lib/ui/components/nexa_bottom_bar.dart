import 'package:flutter/material.dart';
import '../../navigation/routes.dart';

class NexaBottomBar extends StatelessWidget {
  final String currentRoute;
  final bool isStoreArea;
  final ValueChanged<String> onNavigate;

  const NexaBottomBar({
    super.key,
    required this.currentRoute,
    required this.isStoreArea,
    required this.onNavigate,
  });

  @override
  Widget build(BuildContext context) {
    if (isStoreArea) {
      final items = [
        (Routes.vehicleHome, Icons.directions_car_outlined, Icons.directions_car, 'Início'),
        (Routes.vehicleCatalog, Icons.grid_view_outlined, Icons.grid_view, 'Catálogo'),
        (Routes.vehicleContact, Icons.support_agent_outlined, Icons.support_agent, 'Atendimento'),
        (Routes.vehicleSettings, Icons.tune_outlined, Icons.tune, 'Loja'),
      ];
      final idx = items.indexWhere((e) => e.$1 == currentRoute);
      return NavigationBar(
        selectedIndex: idx < 0 ? 1 : idx,
        onDestinationSelected: (i) => onNavigate(items[i].$1),
        destinations: [
          for (final item in items)
            NavigationDestination(
              icon: Icon(item.$2),
              selectedIcon: Icon(item.$3),
              label: item.$4,
            ),
        ],
      );
    }

    final items = [
      (Routes.home, Icons.hub_outlined, Icons.hub, 'Estúdio'),
      (Routes.imageEditor, Icons.photo_library_outlined, Icons.photo_library, 'Editor'),
      (Routes.generation, Icons.auto_fix_high_outlined, Icons.auto_fix_high, 'Gerar'),
      (Routes.settings, Icons.settings_outlined, Icons.settings, 'Config'),
    ];
    final idx = items.indexWhere((e) => e.$1 == currentRoute);
    return NavigationBar(
      selectedIndex: idx < 0 ? 0 : idx,
      onDestinationSelected: (i) => onNavigate(items[i].$1),
      destinations: [
        for (final item in items)
          NavigationDestination(
            icon: Icon(item.$2),
            selectedIcon: Icon(item.$3),
            label: item.$4,
          ),
      ],
    );
  }
}
