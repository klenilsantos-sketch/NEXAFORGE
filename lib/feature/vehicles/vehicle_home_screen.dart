import 'dart:io';
import 'package:flutter/material.dart';
import '../../core/data/studio_state_controller.dart';
import '../../navigation/routes.dart';
import 'vehicle_models.dart';

class VehicleHomeScreen extends StatelessWidget {
  final StudioStateController controller;

  const VehicleHomeScreen({
    super.key,
    required this.controller,
  });

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final featured = controller.vehicles.where((v) => v.isFeatured).toList();
    final carsCount =
        controller.vehicles.where((v) => v.vehicleKind == 'Carro').length;
    final motosCount =
        controller.vehicles.where((v) => v.vehicleKind == 'Moto').length;

    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        if (controller.storePrefs.highlightFeaturedBanner)
          Container(
            clipBehavior: Clip.antiAlias,
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(16),
              gradient: LinearGradient(
                colors: [scheme.primaryContainer, scheme.secondaryContainer],
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
              ),
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Image.asset(
                  VehicleListing.heroBannerAsset,
                  height: 150,
                  width: double.infinity,
                  fit: BoxFit.cover,
                  errorBuilder: (_, __, ___) => const SizedBox.shrink(),
                ),
                Padding(
                  padding: const EdgeInsets.all(20),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'AutoVitrine Nexa',
                        style: Theme.of(context).textTheme.headlineSmall?.copyWith(
                              fontWeight: FontWeight.bold,
                            ),
                      ),
                      const SizedBox(height: 8),
                      Text(
                        controller.storePrefs.storeTagline,
                        style: Theme.of(context).textTheme.bodyMedium,
                      ),
                      const SizedBox(height: 14),
                      Wrap(
                        spacing: 10,
                        runSpacing: 8,
                        children: [
                          FilledButton.icon(
                            onPressed: () {
                              controller.setCatalogFilter(VehicleCategory.all);
                              controller.navigateTo(Routes.vehicleCatalog);
                            },
                            icon: const Icon(Icons.grid_view),
                            label: const Text('Ver Catálogo'),
                          ),
                          OutlinedButton.icon(
                            onPressed: () =>
                                controller.navigateTo(Routes.vehicleContact),
                            icon: const Icon(Icons.support_agent),
                            label: const Text('Atendimento & Troca'),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        const SizedBox(height: 16),
        Row(
          children: [
            Expanded(
              child: _CategoryQuickCard(
                icon: Icons.directions_car,
                title: 'Carros',
                subtitle: '$carsCount ofertas selecionadas',
                onTap: () {
                  controller.setCatalogFilter(VehicleCategory.cars);
                  controller.navigateTo(Routes.vehicleCatalog);
                },
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: _CategoryQuickCard(
                icon: Icons.two_wheeler,
                title: 'Motos',
                subtitle: '$motosCount ofertas selecionadas',
                onTap: () {
                  controller.setCatalogFilter(VehicleCategory.motorcycles);
                  controller.navigateTo(Routes.vehicleCatalog);
                },
              ),
            ),
          ],
        ),
        const SizedBox(height: 20),
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Text(
              'Destaques do Showroom',
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.bold,
                  ),
            ),
            TextButton(
              onPressed: () {
                controller.setCatalogFilter(VehicleCategory.all);
                controller.navigateTo(Routes.vehicleCatalog);
              },
              child: const Text('Ver todos'),
            ),
          ],
        ),
        const SizedBox(height: 8),
        for (final vehicle in featured)
          Card(
            margin: const EdgeInsets.only(bottom: 12),
            child: InkWell(
              borderRadius: BorderRadius.circular(14),
              onTap: () => controller.selectVehicle(vehicle.id),
              child: Padding(
                padding: const EdgeInsets.all(14),
                child: Row(
                  children: [
                    _VehicleThumbnail(vehicle: vehicle),
                    const SizedBox(width: 14),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            vehicle.headline,
                            style: Theme.of(context)
                                .textTheme
                                .titleSmall
                                ?.copyWith(fontWeight: FontWeight.bold),
                          ),
                          const SizedBox(height: 2),
                          Text(
                            '${vehicle.year} · ${vehicle.fuelAndTransmission}',
                            style: Theme.of(context).textTheme.bodySmall,
                          ),
                          if (controller.storePrefs.showMileageInCards)
                            Text(
                              '${vehicle.mileageKm} · ${vehicle.colorName}',
                              style: Theme.of(context).textTheme.bodySmall,
                            ),
                          const SizedBox(height: 6),
                          Text(
                            vehicle.priceDisplay,
                            style: Theme.of(context)
                                .textTheme
                                .titleMedium
                                ?.copyWith(
                                  color: scheme.primary,
                                  fontWeight: FontWeight.bold,
                                ),
                          ),
                        ],
                      ),
                    ),
                    IconButton(
                      onPressed: () =>
                          controller.toggleFavoriteVehicle(vehicle.id),
                      icon: Icon(
                        vehicle.isFavorite
                            ? Icons.favorite
                            : Icons.favorite_border,
                        color: vehicle.isFavorite ? scheme.error : null,
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
      ],
    );
  }
}

class _CategoryQuickCard extends StatelessWidget {
  final IconData icon;
  final String title;
  final String subtitle;
  final VoidCallback onTap;

  const _CategoryQuickCard({
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    return Card(
      child: InkWell(
        borderRadius: BorderRadius.circular(14),
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.all(14),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Icon(icon, color: Theme.of(context).colorScheme.primary),
              const SizedBox(height: 8),
              Text(
                title,
                style: Theme.of(context)
                    .textTheme
                    .titleSmall
                    ?.copyWith(fontWeight: FontWeight.bold),
              ),
              Text(subtitle, style: Theme.of(context).textTheme.bodySmall),
            ],
          ),
        ),
      ),
    );
  }
}

class _VehicleThumbnail extends StatelessWidget {
  final VehicleListing vehicle;

  const _VehicleThumbnail({required this.vehicle});

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    if (vehicle.localPhotoPaths.isNotEmpty) {
      final f = File(vehicle.localPhotoPaths.first);
      if (f.existsSync()) {
        return ClipRRect(
          borderRadius: BorderRadius.circular(10),
          child: Image.file(f, width: 72, height: 72, fit: BoxFit.cover),
        );
      }
    }
    return ClipRRect(
      borderRadius: BorderRadius.circular(10),
      child: Image.asset(
        vehicle.assetImagePath,
        width: 72,
        height: 72,
        fit: BoxFit.cover,
        errorBuilder: (_, __, ___) => Container(
          width: 72,
          height: 72,
          decoration: BoxDecoration(
            color: scheme.surfaceContainerHighest,
            borderRadius: BorderRadius.circular(10),
          ),
          child: Icon(
            vehicle.vehicleKind == 'Moto'
                ? Icons.two_wheeler
                : Icons.directions_car,
            size: 32,
            color: scheme.primary,
          ),
        ),
      ),
    );
  }
}
