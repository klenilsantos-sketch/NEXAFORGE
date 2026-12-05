import 'dart:io';
import 'package:flutter/material.dart';
import '../../core/data/studio_state_controller.dart';
import '../../navigation/routes.dart';

class SelectionScreen extends StatelessWidget {
  final StudioStateController controller;

  const SelectionScreen({
    super.key,
    required this.controller,
  });

  @override
  Widget build(BuildContext context) {
    final pkg = controller.selectionPackage;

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
                  'IA 1 — Segmentação e Bloqueio de Regiões',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 6),
                const Text(
                  'Identifica pessoa, rosto, cabelo, roupa e fundo offline, permitindo travar (Lock) regiões antes da aprovação SHA-256.',
                ),
                const SizedBox(height: 12),
                if (controller.isBusy) ...[
                  LinearProgressIndicator(value: controller.busyProgress),
                  const SizedBox(height: 6),
                  Text(controller.busyMessage,
                      style: Theme.of(context).textTheme.bodySmall),
                  const SizedBox(height: 8),
                ],
                SizedBox(
                  width: double.infinity,
                  child: FilledButton.icon(
                    onPressed: controller.isBusy
                        ? null
                        : () async {
                            final err = await controller.runIa1Selection();
                            if (err != null && context.mounted) {
                              ScaffoldMessenger.of(context).showSnackBar(
                                SnackBar(content: Text(err)),
                              );
                            }
                          },
                    icon: const Icon(Icons.psychology_outlined),
                    label: Text(
                      pkg == null
                          ? 'Executar IA 1 na Imagem Atual'
                          : 'Reanalisar com IA 1',
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 12),
        if (pkg == null)
          const Card(
            child: Padding(
              padding: EdgeInsets.all(16),
              child: Text(
                'Nenhuma máscara gerada ainda. Importe uma imagem no Editor e toque em "Executar IA 1".',
              ),
            ),
          )
        else ...[
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Pacote v${pkg.version} · ${pkg.engineSummary}',
                    style: Theme.of(context)
                        .textTheme
                        .titleSmall
                        ?.copyWith(fontWeight: FontWeight.bold),
                  ),
                  const SizedBox(height: 6),
                  Text(
                    pkg.approved
                        ? 'Aprovado manualmente (SHA-256: ${pkg.approvalSealSha256.substring(0, 14)}...)'
                        : 'Status: Aguardando aprovação explícita do usuário',
                    style: TextStyle(
                      color: pkg.approved
                          ? Theme.of(context).colorScheme.secondary
                          : Theme.of(context).colorScheme.tertiary,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 10),
                  for (final mask in pkg.masks)
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      leading: File(mask.maskPath).existsSync()
                          ? ClipRRect(
                              borderRadius: BorderRadius.circular(6),
                              child: Container(
                                color: Colors.black87,
                                child: Image.file(
                                  File(mask.maskPath),
                                  width: 44,
                                  height: 44,
                                  fit: BoxFit.cover,
                                ),
                              ),
                            )
                          : const Icon(Icons.layers),
                      title: Text('${mask.label} (${mask.category.displayName})'),
                      subtitle: Text(
                        'Confiança ${(mask.confidence * 100).toStringAsFixed(0)}% · '
                        'Área ${(mask.coverageFraction * 100).toStringAsFixed(1)}%',
                      ),
                      trailing: IconButton(
                        tooltip: mask.locked
                            ? 'Destravar região'
                            : 'Travar região (Lock)',
                        onPressed: () =>
                            controller.toggleRegionLock(mask.regionId),
                        icon: Icon(
                          mask.locked ? Icons.lock : Icons.lock_open,
                          color: mask.locked
                              ? Theme.of(context).colorScheme.primary
                              : null,
                        ),
                      ),
                    ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 12),
          Row(
            children: [
              Expanded(
                child: OutlinedButton.icon(
                  onPressed: () => controller.navigateTo(Routes.refinement),
                  icon: const Icon(Icons.auto_awesome),
                  label: const Text('Refinar (IA 2)'),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: FilledButton.icon(
                  onPressed: () {
                    final err = controller.approveSelectionManually();
                    if (context.mounted) {
                      ScaffoldMessenger.of(context).showSnackBar(
                        SnackBar(
                          content: Text(
                            err ?? 'Seleção aprovada e selada com SHA-256!',
                          ),
                        ),
                      );
                    }
                  },
                  icon: const Icon(Icons.verified_user_outlined),
                  label: const Text('Aprovar Seleção'),
                ),
              ),
            ],
          ),
          const SizedBox(height: 10),
          SizedBox(
            width: double.infinity,
            child: FilledButton.tonalIcon(
              onPressed: pkg.approved
                  ? () => controller.navigateTo(Routes.generation)
                  : null,
              icon: const Icon(Icons.auto_fix_high),
              label: const Text('Avançar para Geração'),
            ),
          ),
        ],
      ],
    );
  }
}
