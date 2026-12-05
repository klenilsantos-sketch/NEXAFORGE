import 'package:flutter/material.dart';
import '../../core/data/studio_state_controller.dart';
import '../../navigation/routes.dart';

class RefinementScreen extends StatelessWidget {
  final StudioStateController controller;

  const RefinementScreen({
    super.key,
    required this.controller,
  });

  @override
  Widget build(BuildContext context) {
    final pkg = controller.selectionPackage;
    final report = controller.refinementReport;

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
                  'IA 2 — Refinamento de Máscaras Pré-Geração',
                  style: Theme.of(context)
                      .textTheme
                      .titleSmall
                      ?.copyWith(fontWeight: FontWeight.bold),
                ),
                const SizedBox(height: 6),
                const Text(
                  'Suaviza bordas das máscaras editáveis (ONNX u2net_human_seg nativo ou fallback determinístico por luminância) e subtrai vazamentos em regiões travadas. A imagem final NÃO é gerada aqui.',
                ),
                const SizedBox(height: 12),
                if (controller.isBusy) ...[
                  LinearProgressIndicator(value: controller.busyProgress),
                  const SizedBox(height: 6),
                  Text(controller.busyMessage),
                  const SizedBox(height: 8),
                ],
                SizedBox(
                  width: double.infinity,
                  child: FilledButton.icon(
                    onPressed: (pkg == null || controller.isBusy)
                        ? null
                        : () async {
                            final err = await controller.runIa2MaskRefinement();
                            if (err != null && context.mounted) {
                              ScaffoldMessenger.of(context).showSnackBar(
                                SnackBar(content: Text(err)),
                              );
                            }
                          },
                    icon: const Icon(Icons.auto_awesome_outlined),
                    label: const Text('Executar Refinamento IA 2'),
                  ),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 12),
        if (report != null) ...[
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Relatório do Refinamento',
                    style: Theme.of(context)
                        .textTheme
                        .titleSmall
                        ?.copyWith(fontWeight: FontWeight.bold),
                  ),
                  const SizedBox(height: 4),
                  Text('Motor: ${report.engineUsed}'),
                  Text(
                    'ONNX externo: ${report.externalOnnxUsed ? "Ativo" : "Fallback Dart CPU"}',
                  ),
                  const Divider(height: 20),
                  for (final diff in report.regionDiffs)
                    Padding(
                      padding: const EdgeInsets.only(bottom: 10),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            diff.label,
                            style: const TextStyle(fontWeight: FontWeight.w600),
                          ),
                          Text(
                            diff.skippedBecauseLocked
                                ? 'Preservada (Lock ativo)'
                                : 'Área ${(diff.coverageBefore * 100).toStringAsFixed(1)}% -> '
                                    '${(diff.coverageAfter * 100).toStringAsFixed(1)}% · '
                                    'Vazamento evitado: ${diff.lockedBleedPreventedPixels} px',
                            style: Theme.of(context).textTheme.bodySmall,
                          ),
                          Text(diff.note,
                              style: Theme.of(context).textTheme.bodySmall),
                        ],
                      ),
                    ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 12),
        ],
        if (pkg != null)
          Row(
            children: [
              Expanded(
                child: FilledButton.icon(
                  onPressed: () {
                    final err = controller.approveSelectionManually();
                    if (context.mounted) {
                      ScaffoldMessenger.of(context).showSnackBar(
                        SnackBar(
                          content: Text(
                            err ?? 'Máscara refinada aprovada com SHA-256!',
                          ),
                        ),
                      );
                    }
                  },
                  icon: const Icon(Icons.verified),
                  label: const Text('Aprovar Pós-Refino'),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: OutlinedButton.icon(
                  onPressed: pkg.approved
                      ? () => controller.navigateTo(Routes.generation)
                      : null,
                  icon: const Icon(Icons.auto_fix_high),
                  label: const Text('Ir para Geração'),
                ),
              ),
            ],
          ),
      ],
    );
  }
}
