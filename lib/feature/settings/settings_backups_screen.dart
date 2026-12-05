import 'package:flutter/material.dart';
import '../../core/data/studio_state_controller.dart';

class SettingsBackupsScreen extends StatelessWidget {
  final StudioStateController controller;

  const SettingsBackupsScreen({
    super.key,
    required this.controller,
  });

  @override
  Widget build(BuildContext context) {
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
                  'Snapshots de Integridade SHA-256',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 6),
                const Text(
                  'Cria pontos de restauração locais com hash SHA-256 do estado do estúdio e regras ativas antes de modificações.',
                ),
                const SizedBox(height: 12),
                SizedBox(
                  width: double.infinity,
                  child: FilledButton.icon(
                    onPressed: controller.createStudioSnapshotBackup,
                    icon: const Icon(Icons.save_alt),
                    label: const Text('Criar Snapshot Agora'),
                  ),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 12),
        Text(
          'Backups da Área Interna (${controller.studioBackups.length})',
          style: Theme.of(context)
              .textTheme
              .titleSmall
              ?.copyWith(fontWeight: FontWeight.bold),
        ),
        const SizedBox(height: 6),
        if (controller.studioBackups.isEmpty)
          const Card(
            child: Padding(
              padding: EdgeInsets.all(16),
              child: Text('Nenhum snapshot interno criado ainda.'),
            ),
          )
        else
          for (final b in controller.studioBackups)
            Card(
              margin: const EdgeInsets.only(bottom: 8),
              child: ListTile(
                title: Text(b.backupId),
                subtitle: Text('SHA-256: ${b.sha256}\nItens: ${b.itemCount}'),
                isThreeLine: true,
              ),
            ),
        const SizedBox(height: 12),
        Text(
          'Backups da Vitrine Comercial (${controller.storeBackups.length})',
          style: Theme.of(context)
              .textTheme
              .titleSmall
              ?.copyWith(fontWeight: FontWeight.bold),
        ),
        const SizedBox(height: 6),
        for (final b in controller.storeBackups)
          Card(
            margin: const EdgeInsets.only(bottom: 8),
            child: ListTile(
              title: Text(b.backupId),
              subtitle: Text('SHA-256: ${b.sha256}\nRegistros: ${b.itemCount}'),
              isThreeLine: true,
            ),
          ),
      ],
    );
  }
}
