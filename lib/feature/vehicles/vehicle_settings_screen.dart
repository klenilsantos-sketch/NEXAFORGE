import 'package:flutter/material.dart';
import '../../core/data/studio_state_controller.dart';
import 'vehicle_models.dart';

class VehicleSettingsScreen extends StatefulWidget {
  final StudioStateController controller;

  const VehicleSettingsScreen({
    super.key,
    required this.controller,
  });

  @override
  State<VehicleSettingsScreen> createState() => _VehicleSettingsScreenState();
}

class _VehicleSettingsScreenState extends State<VehicleSettingsScreen> {
  late final TextEditingController _taglineCtrl;
  late final TextEditingController _destCtrl;
  late StoreContactChannelType _channel;

  @override
  void initState() {
    super.initState();
    _taglineCtrl =
        TextEditingController(text: widget.controller.storePrefs.storeTagline);
    _destCtrl =
        TextEditingController(text: widget.controller.contactDestination);
    _channel = widget.controller.contactChannel;
  }

  @override
  void dispose() {
    _taglineCtrl.dispose();
    _destCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final controller = widget.controller;
    final prefs = controller.storePrefs;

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
                  'Exibição da Vitrine Comercial',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: _taglineCtrl,
                  maxLines: 2,
                  decoration: const InputDecoration(
                    labelText: 'Slogan / descrição do showroom',
                    border: OutlineInputBorder(),
                  ),
                ),
                const SizedBox(height: 8),
                SwitchListTile(
                  contentPadding: EdgeInsets.zero,
                  title: const Text('Exibir quilometragem nos cards'),
                  value: prefs.showMileageInCards,
                  onChanged: (v) => controller.updateStorePreferences(
                    prefs.copyWith(showMileageInCards: v),
                  ),
                ),
                SwitchListTile(
                  contentPadding: EdgeInsets.zero,
                  title: const Text('Destacar banner principal no Início'),
                  value: prefs.highlightFeaturedBanner,
                  onChanged: (v) => controller.updateStorePreferences(
                    prefs.copyWith(highlightFeaturedBanner: v),
                  ),
                ),
                Align(
                  alignment: Alignment.centerRight,
                  child: FilledButton(
                    onPressed: () {
                      controller.updateStorePreferences(
                        prefs.copyWith(storeTagline: _taglineCtrl.text.trim()),
                      );
                      ScaffoldMessenger.of(context).showSnackBar(
                        const SnackBar(
                            content: Text('Preferências da loja salvas.')),
                      );
                    },
                    child: const Text('Salvar Aparência'),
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
                  'Canal de Atendimento',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 10),
                DropdownButtonFormField<StoreContactChannelType>(
                  value: _channel,
                  decoration: const InputDecoration(
                    labelText: 'Tipo de canal',
                    border: OutlineInputBorder(),
                  ),
                  items: [
                    for (final c in StoreContactChannelType.values)
                      DropdownMenuItem(value: c, child: Text(c.label)),
                  ],
                  onChanged: (v) {
                    if (v != null) setState(() => _channel = v);
                  },
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: _destCtrl,
                  decoration: const InputDecoration(
                    labelText: 'Número, e-mail ou link oficial',
                    border: OutlineInputBorder(),
                  ),
                ),
                const SizedBox(height: 10),
                Align(
                  alignment: Alignment.centerRight,
                  child: OutlinedButton(
                    onPressed: () {
                      controller.updateContactChannel(_channel, _destCtrl.text);
                      ScaffoldMessenger.of(context).showSnackBar(
                        const SnackBar(content: Text('Canal atualizado.')),
                      );
                    },
                    child: const Text('Atualizar Canal'),
                  ),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 16),
        // Porta exclusiva de acesso à Área Interna Técnica (preservada da arquitetura original)
        Card(
          color: Theme.of(context).colorScheme.surfaceContainerHighest,
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Backup & Segurança dos Dados da Loja',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 6),
                const Text(
                  'Gera um ponto de restauração com integridade SHA-256 dos registros comerciais antes de acessar ferramentas avançadas.',
                ),
                const SizedBox(height: 12),
                SizedBox(
                  width: double.infinity,
                  child: FilledButton.icon(
                    onPressed: controller.createStoreBackupAndEnterInternalStudio,
                    icon: const Icon(Icons.backup_outlined),
                    label: const Text('Fazer Backup'),
                  ),
                ),
                if (controller.storeBackups.isNotEmpty) ...[
                  const SizedBox(height: 12),
                  Text(
                    'Último backup: ${controller.storeBackups.first.backupId} '
                    '(SHA-256: ${controller.storeBackups.first.sha256.substring(0, 12)}...)',
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
                ],
              ],
            ),
          ),
        ),
      ],
    );
  }
}
