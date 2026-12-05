import 'dart:io';
import 'package:flutter/material.dart';
import '../../core/data/studio_state_controller.dart';
import 'vehicle_models.dart';

class VehicleCatalogScreen extends StatefulWidget {
  final StudioStateController controller;

  const VehicleCatalogScreen({
    super.key,
    required this.controller,
  });

  @override
  State<VehicleCatalogScreen> createState() => _VehicleCatalogScreenState();
}

class _VehicleCatalogScreenState extends State<VehicleCatalogScreen> {
  late final TextEditingController _searchController;

  @override
  void initState() {
    super.initState();
    _searchController =
        TextEditingController(text: widget.controller.catalogSearch);
  }

  @override
  void dispose() {
    _searchController.dispose();
    super.dispose();
  }

  bool _matchesCategory(VehicleListing v, VehicleCategory filter) {
    switch (filter) {
      case VehicleCategory.all:
        return true;
      case VehicleCategory.cars:
        return v.vehicleKind == 'Carro';
      case VehicleCategory.motorcycles:
        return v.vehicleKind == 'Moto';
      default:
        return v.category == filter;
    }
  }

  @override
  Widget build(BuildContext context) {
    final controller = widget.controller;
    final query = controller.catalogSearch.trim().toLowerCase();
    final filtered = controller.vehicles.where((v) {
      if (!_matchesCategory(v, controller.catalogFilter)) return false;
      if (query.isEmpty) return true;
      return v.headline.toLowerCase().contains(query) ||
          v.year.toLowerCase().contains(query) ||
          v.colorName.toLowerCase().contains(query) ||
          v.category.label.toLowerCase().contains(query);
    }).toList();

    return Column(
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 12, 16, 8),
          child: TextField(
            controller: _searchController,
            onChanged: controller.setCatalogSearch,
            decoration: InputDecoration(
              hintText: 'Buscar marca, modelo, ano ou cor...',
              prefixIcon: const Icon(Icons.search),
              suffixIcon: _searchController.text.isNotEmpty
                  ? IconButton(
                      onPressed: () {
                        _searchController.clear();
                        controller.setCatalogSearch('');
                      },
                      icon: const Icon(Icons.clear),
                    )
                  : null,
              border: OutlineInputBorder(
                borderRadius: BorderRadius.circular(12),
              ),
              isDense: true,
            ),
          ),
        ),
        SizedBox(
          height: 44,
          child: ListView(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.symmetric(horizontal: 16),
            children: [
              for (final cat in VehicleCategory.values)
                Padding(
                  padding: const EdgeInsets.only(right: 8),
                  child: FilterChip(
                    label: Text(cat.label),
                    selected: controller.catalogFilter == cat,
                    onSelected: (_) => controller.setCatalogFilter(cat),
                  ),
                ),
            ],
          ),
        ),
        const SizedBox(height: 8),
        Expanded(
          child: filtered.isEmpty
              ? const Center(
                  child: Text('Nenhum veículo encontrado com os filtros atuais.'),
                )
              : ListView.builder(
                  padding: const EdgeInsets.fromLTRB(16, 4, 16, 16),
                  itemCount: filtered.length,
                  itemBuilder: (context, index) {
                    final v = filtered[index];
                    return Card(
                      margin: const EdgeInsets.only(bottom: 12),
                      child: ListTile(
                        contentPadding: const EdgeInsets.all(14),
                        onTap: () => controller.selectVehicle(v.id),
                        leading: ClipRRect(
                          borderRadius: BorderRadius.circular(8),
                          child: v.localPhotoPaths.isNotEmpty &&
                                  File(v.localPhotoPaths.first).existsSync()
                              ? Image.file(
                                  File(v.localPhotoPaths.first),
                                  width: 60,
                                  height: 60,
                                  fit: BoxFit.cover,
                                )
                              : Image.asset(
                                  v.assetImagePath,
                                  width: 60,
                                  height: 60,
                                  fit: BoxFit.cover,
                                  errorBuilder: (_, __, ___) => CircleAvatar(
                                    radius: 26,
                                    child: Icon(
                                      v.vehicleKind == 'Moto'
                                          ? Icons.two_wheeler
                                          : Icons.directions_car,
                                    ),
                                  ),
                                ),
                        ),
                        title: Text(
                          v.headline,
                          style: const TextStyle(fontWeight: FontWeight.bold),
                        ),
                        subtitle: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            const SizedBox(height: 4),
                            Text('${v.year} · ${v.category.label} · ${v.colorName}'),
                            if (controller.storePrefs.showMileageInCards)
                              Text('${v.mileageKm} · ${v.fuelAndTransmission}'),
                            const SizedBox(height: 4),
                            Text(
                              v.priceDisplay,
                              style: TextStyle(
                                fontWeight: FontWeight.bold,
                                color: Theme.of(context).colorScheme.primary,
                              ),
                            ),
                          ],
                        ),
                        trailing: IconButton(
                          onPressed: () =>
                              controller.toggleFavoriteVehicle(v.id),
                          icon: Icon(
                            v.isFavorite
                                ? Icons.favorite
                                : Icons.favorite_border,
                            color: v.isFavorite
                                ? Theme.of(context).colorScheme.error
                                : null,
                          ),
                        ),
                      ),
                    );
                  },
                ),
        ),
      ],
    );
  }
}
