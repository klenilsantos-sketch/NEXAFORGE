import 'package:flutter/material.dart';
import '../../core/data/studio_state_controller.dart';
import 'vehicle_models.dart';

class VehicleContactScreen extends StatefulWidget {
  final StudioStateController controller;

  const VehicleContactScreen({
    super.key,
    required this.controller,
  });

  @override
  State<VehicleContactScreen> createState() => _VehicleContactScreenState();
}

class _VehicleContactScreenState extends State<VehicleContactScreen> {
  VehicleLeadRequestType _type = VehicleLeadRequestType.visit;
  late String _selectedVehicleHeadline;
  final _nameCtrl = TextEditingController();
  final _contactCtrl = TextEditingController();
  final _detailsCtrl = TextEditingController();

  @override
  void initState() {
    super.initState();
    _selectedVehicleHeadline = widget.controller.vehicles.first.headline;
  }

  @override
  void dispose() {
    _nameCtrl.dispose();
    _contactCtrl.dispose();
    _detailsCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final controller = widget.controller;

    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Canal Oficial da Loja',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 6),
                Text('Canal: ${controller.contactChannel.label}'),
                Text(
                  controller.contactDestination.isEmpty
                      ? 'Destino ainda não definido nas Configurações da Loja.'
                      : 'Contato: ${controller.contactDestination}',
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
                  'Registrar Atendimento / Proposta',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 12),
                DropdownButtonFormField<VehicleLeadRequestType>(
                  value: _type,
                  decoration: const InputDecoration(
                    labelText: 'Tipo de solicitação',
                    border: OutlineInputBorder(),
                  ),
                  items: [
                    for (final t in VehicleLeadRequestType.values)
                      DropdownMenuItem(value: t, child: Text(t.label)),
                  ],
                  onChanged: (v) {
                    if (v != null) setState(() => _type = v);
                  },
                ),
                const SizedBox(height: 10),
                DropdownButtonFormField<String>(
                  value: _selectedVehicleHeadline,
                  decoration: const InputDecoration(
                    labelText: 'Veículo de interesse',
                    border: OutlineInputBorder(),
                  ),
                  items: [
                    for (final v in controller.vehicles)
                      DropdownMenuItem(
                          value: v.headline, child: Text(v.headline)),
                  ],
                  onChanged: (v) {
                    if (v != null) setState(() => _selectedVehicleHeadline = v);
                  },
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: _nameCtrl,
                  decoration: const InputDecoration(
                    labelText: 'Nome do interessado',
                    border: OutlineInputBorder(),
                  ),
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: _contactCtrl,
                  decoration: const InputDecoration(
                    labelText: 'Telefone ou e-mail de retorno',
                    border: OutlineInputBorder(),
                  ),
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: _detailsCtrl,
                  maxLines: 3,
                  decoration: const InputDecoration(
                    labelText: 'Detalhes adicionais',
                    border: OutlineInputBorder(),
                  ),
                ),
                const SizedBox(height: 14),
                SizedBox(
                  width: double.infinity,
                  child: FilledButton.icon(
                    onPressed: () {
                      if (_nameCtrl.text.trim().isEmpty ||
                          _contactCtrl.text.trim().isEmpty) {
                        ScaffoldMessenger.of(context).showSnackBar(
                          const SnackBar(
                              content: Text('Informe nome e contato.')),
                        );
                        return;
                      }
                      controller.submitCommercialRequest(
                        type: _type,
                        vehicleHeadline: _selectedVehicleHeadline,
                        requesterName: _nameCtrl.text.trim(),
                        requesterContact: _contactCtrl.text.trim(),
                        details: _detailsCtrl.text.trim(),
                      );
                      _nameCtrl.clear();
                      _contactCtrl.clear();
                      _detailsCtrl.clear();
                      ScaffoldMessenger.of(context).showSnackBar(
                        const SnackBar(
                            content: Text('Solicitação salva localmente.')),
                      );
                    },
                    icon: const Icon(Icons.send),
                    label: const Text('Registrar Solicitação'),
                  ),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 16),
        Text(
          'Solicitações Registradas (${controller.commercialRequests.length})',
          style: Theme.of(context)
              .textTheme
              .titleSmall
              ?.copyWith(fontWeight: FontWeight.bold),
        ),
        const SizedBox(height: 8),
        if (controller.commercialRequests.isEmpty)
          const Card(
            child: Padding(
              padding: EdgeInsets.all(16),
              child: Text('Nenhum atendimento registrado ainda.'),
            ),
          )
        else
          for (final req in controller.commercialRequests)
            Card(
              margin: const EdgeInsets.only(bottom: 10),
              child: ListTile(
                title: Text('${req.type.label} · ${req.vehicleHeadline}'),
                subtitle: Text(
                  '${req.requesterName} (${req.requesterContact})\n${req.details}',
                ),
                isThreeLine: true,
              ),
            ),
      ],
    );
  }
}
