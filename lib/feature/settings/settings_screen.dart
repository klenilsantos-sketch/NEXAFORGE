import 'package:flutter/material.dart';
import '../../core/data/studio_state_controller.dart';
import '../../domain/model/generation_models.dart';
import '../../navigation/routes.dart';

class SettingsScreen extends StatefulWidget {
  final StudioStateController controller;

  const SettingsScreen({
    super.key,
    required this.controller,
  });

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> {
  String _backendStatus = 'Não verificado nesta aba';

  Future<void> _probeBackend() async {
    final healthy = await widget.controller.generationAdapter.checkLoopbackHealth();
    if (!mounted) return;
    setState(() {
      _backendStatus = healthy
          ? 'Loopback 127.0.0.1:18081 ativo e respondendo'
          : 'Loopback offline (usará bridge MethodChannel ou Fallback CPU)';
    });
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
                  'Preferências do Estúdio',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                SwitchListTile(
                  contentPadding: EdgeInsets.zero,
                  title: const Text('Salvar histórico de gerações'),
                  value: controller.saveHistoryEnabled,
                  onChanged: controller.setSaveHistoryEnabled,
                ),
                SwitchListTile(
                  contentPadding: EdgeInsets.zero,
                  title: const Text('Modo Baixa Memória (4 GB RAM / CPU)'),
                  value: controller.lowMemoryMode,
                  onChanged: controller.setLowMemoryMode,
                ),
                ListTile(
                  contentPadding: EdgeInsets.zero,
                  title: const Text('Status do Motor Nativo MNN / Loopback'),
                  subtitle: Text(_backendStatus),
                  trailing: TextButton(
                    onPressed: _probeBackend,
                    child: const Text('Testar'),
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
                  'Catálogo das 6 IAs Registradas',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 8),
                for (final ai in SelectableAiProfile.registeredSixAis)
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    title: Text('${ai.name} · ${ai.definition}'),
                    subtitle: Text(
                      '${ai.sourceRepo} · ${ai.approxDownloadLabel}\n${ai.license}',
                    ),
                    isThreeLine: true,
                    trailing: controller.selectedAiId == ai.id
                        ? const Icon(Icons.check_circle)
                        : TextButton(
                            onPressed: () => controller.setSelectedAiId(ai.id),
                            child: const Text('Selecionar'),
                          ),
                  ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 12),
        Card(
          child: Column(
            children: [
              ListTile(
                leading: const Icon(Icons.shield_outlined),
                title: const Text('Central de Restrições & Personalização'),
                subtitle: const Text(
                    'Módulo 1, Módulo 2, Motor Central e Relatórios Admin'),
                trailing: const Icon(Icons.chevron_right),
                onTap: () => controller.navigateTo(Routes.customization),
              ),
              const Divider(height: 1),
              ListTile(
                leading: const Icon(Icons.backup_outlined),
                title: const Text('Backups SHA-256'),
                subtitle: const Text('Snapshots da Vitrine e do Estúdio'),
                trailing: const Icon(Icons.chevron_right),
                onTap: () => controller.navigateTo(Routes.settingsBackups),
              ),
              const Divider(height: 1),
              ListTile(
                leading: const Icon(Icons.storefront_outlined),
                title: const Text('Retornar à Vitrine Comercial de Veículos'),
                onTap: controller.returnToCommercialStore,
              ),
            ],
          ),
        ),
      ],
    );
  }
}
