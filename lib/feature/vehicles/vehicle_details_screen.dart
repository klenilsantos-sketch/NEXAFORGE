import 'dart:io';
import 'package:flutter/material.dart';
import 'package:image_picker/image_picker.dart';
import '../../core/data/studio_state_controller.dart';
import '../../navigation/routes.dart';
import 'vehicle_models.dart';

class VehicleDetailsScreen extends StatelessWidget {
  final StudioStateController controller;

  const VehicleDetailsScreen({
    super.key,
    required this.controller,
  });

  Future<void> _attachLocalPhoto(
    BuildContext context,
    VehicleListing vehicle,
  ) async {
    final picker = ImagePicker();
    final picked = await picker.pickImage(source: ImageSource.gallery);
    if (picked == null) return;
    controller.addVehiclePhoto(vehicle.id, picked.path);
    if (context.mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Foto adicionada à vitrine deste veículo.')),
      );
    }
  }

  void _openLeadDialog(
    BuildContext context,
    VehicleListing vehicle,
    VehicleLeadRequestType type,
  ) {
    final nameCtrl = TextEditingController();
    final contactCtrl = TextEditingController();
    final notesCtrl = TextEditingController();

    showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(type.label),
        content: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(vehicle.headline,
                  style: const TextStyle(fontWeight: FontWeight.bold)),
              const SizedBox(height: 12),
              TextField(
                controller: nameCtrl,
                decoration: const InputDecoration(
                  labelText: 'Seu nome',
                  border: OutlineInputBorder(),
                ),
              ),
              const SizedBox(height: 10),
              TextField(
                controller: contactCtrl,
                decoration: const InputDecoration(
                  labelText: 'Telefone / WhatsApp / E-mail',
                  border: OutlineInputBorder(),
                ),
              ),
              const SizedBox(height: 10),
              TextField(
                controller: notesCtrl,
                maxLines: 3,
                decoration: const InputDecoration(
                  labelText: 'Observações ou veículo na troca',
                  border: OutlineInputBorder(),
                ),
              ),
            ],
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(),
            child: const Text('Cancelar'),
          ),
          FilledButton(
            onPressed: () {
              if (nameCtrl.text.trim().isEmpty ||
                  contactCtrl.text.trim().isEmpty) {
                return;
              }
              controller.submitCommercialRequest(
                type: type,
                vehicleHeadline: vehicle.headline,
                requesterName: nameCtrl.text.trim(),
                requesterContact: contactCtrl.text.trim(),
                details: notesCtrl.text.trim(),
              );
              Navigator.of(ctx).pop();
              ScaffoldMessenger.of(context).showSnackBar(
                SnackBar(
                  content: Text('${type.label} registrada com sucesso.'),
                ),
              );
            },
            child: const Text('Enviar'),
          ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final vehicle = controller.selectedVehicle;
    final scheme = Theme.of(context).colorScheme;

    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        Card(
          clipBehavior: Clip.antiAlias,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Image.asset(
                vehicle.assetImagePath,
                height: 185,
                width: double.infinity,
                fit: BoxFit.cover,
                errorBuilder: (_, __, ___) => const SizedBox.shrink(),
              ),
              Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                Row(
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            '${vehicle.vehicleKind} · ${vehicle.category.label}',
                            style: Theme.of(context).textTheme.labelMedium,
                          ),
                          const SizedBox(height: 4),
                          Text(
                            vehicle.headline,
                            style: Theme.of(context)
                                .textTheme
                                .headlineSmall
                                ?.copyWith(fontWeight: FontWeight.bold),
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
                const SizedBox(height: 8),
                Text(
                  vehicle.priceDisplay,
                  style: Theme.of(context).textTheme.titleLarge?.copyWith(
                        color: scheme.primary,
                        fontWeight: FontWeight.bold,
                      ),
                ),
                const SizedBox(height: 12),
                Wrap(
                  spacing: 12,
                  runSpacing: 6,
                  children: [
                    _SpecPill(label: 'Ano', value: vehicle.year),
                    _SpecPill(label: 'Quilometragem', value: vehicle.mileageKm),
                    _SpecPill(label: 'Cor', value: vehicle.colorName),
                    _SpecPill(
                        label: 'Conjunto', value: vehicle.fuelAndTransmission),
                  ],
                ),
                const SizedBox(height: 14),
                Text(vehicle.description),
                  ],
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 12),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Text(
                      'Galeria da Loja (${vehicle.localPhotoPaths.length})',
                      style: Theme.of(context)
                          .textTheme
                          .titleSmall
                          ?.copyWith(fontWeight: FontWeight.bold),
                    ),
                    TextButton.icon(
                      onPressed: () => _attachLocalPhoto(context, vehicle),
                      icon: const Icon(Icons.add_photo_alternate_outlined),
                      label: const Text('Anexar foto'),
                    ),
                  ],
                ),
                if (vehicle.localPhotoPaths.isEmpty)
                  const Text(
                    'Nenhuma foto adicional anexada ainda. As fotos da vitrine ficam isoladas da Área Interna.',
                  )
                else
                  SizedBox(
                    height: 110,
                    child: ListView.separated(
                      scrollDirection: Axis.horizontal,
                      itemCount: vehicle.localPhotoPaths.length,
                      separatorBuilder: (_, __) => const SizedBox(width: 8),
                      itemBuilder: (context, idx) {
                        final path = vehicle.localPhotoPaths[idx];
                        return ClipRRect(
                          borderRadius: BorderRadius.circular(10),
                          child: Image.file(
                            File(path),
                            width: 140,
                            height: 110,
                            fit: BoxFit.cover,
                          ),
                        );
                      },
                    ),
                  ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 12),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Destaques e Opcionais',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 8),
                for (final f in vehicle.features)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 4),
                    child: Row(
                      children: [
                        Icon(Icons.check_circle_outline,
                            size: 18, color: scheme.secondary),
                        const SizedBox(width: 8),
                        Expanded(child: Text(f)),
                      ],
                    ),
                  ),
                const Divider(height: 24),
                Text(
                  'Condições Comerciais',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 8),
                for (final opt in vehicle.purchaseOptions)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 4),
                    child: Row(
                      children: [
                        Icon(Icons.verified_outlined,
                            size: 18, color: scheme.primary),
                        const SizedBox(width: 8),
                        Expanded(child: Text(opt)),
                      ],
                    ),
                  ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 14),
        Row(
          children: [
            Expanded(
              child: FilledButton.icon(
                onPressed: () => _openLeadDialog(
                  context,
                  vehicle,
                  VehicleLeadRequestType.visit,
                ),
                icon: const Icon(Icons.event_available),
                label: const Text('Agendar Visita'),
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: OutlinedButton.icon(
                onPressed: () => _openLeadDialog(
                  context,
                  vehicle,
                  VehicleLeadRequestType.evaluation,
                ),
                icon: const Icon(Icons.swap_horiz),
                label: const Text('Avaliar Troca'),
              ),
            ),
          ],
        ),
        const SizedBox(height: 8),
        TextButton(
          onPressed: () => controller.navigateTo(Routes.vehicleContact),
          child: const Text('Ir para Central de Atendimento'),
        ),
      ],
    );
  }
}

class _SpecPill extends StatelessWidget {
  final String label;
  final String value;

  const _SpecPill({required this.label, required this.value});

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
      decoration: BoxDecoration(
        color: Theme.of(context).colorScheme.surfaceContainerHighest,
        borderRadius: BorderRadius.circular(8),
      ),
      child: Text('$label: $value',
          style: Theme.of(context).textTheme.bodySmall),
    );
  }
}
