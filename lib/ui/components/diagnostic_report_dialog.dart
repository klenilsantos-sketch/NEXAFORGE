import 'package:flutter/material.dart';
import '../../core/diagnostics/app_diagnostics_center.dart';

class DiagnosticReportDialog extends StatelessWidget {
  final AppDiagnosticsCenter diagnostics;

  const DiagnosticReportDialog({
    super.key,
    required this.diagnostics,
  });

  @override
  Widget build(BuildContext context) {
    final active = diagnostics.activePopupEntry;
    final entries = diagnostics.entries;

    return AlertDialog(
      title: Row(
        children: [
          Icon(
            active?.severity == DiagnosticSeverity.ruleBlock
                ? Icons.shield_outlined
                : Icons.bug_report_outlined,
            color: active?.severity == DiagnosticSeverity.error
                ? Theme.of(context).colorScheme.error
                : Theme.of(context).colorScheme.primary,
          ),
          const SizedBox(width: 8),
          const Expanded(
            child: Text('Central de Diagnóstico'),
          ),
        ],
      ),
      content: SizedBox(
        width: double.maxFinite,
        child: entries.isEmpty
            ? const Text('Nenhum alerta ou erro registrado nesta sessão.')
            : ListView.separated(
                shrinkWrap: true,
                itemCount: entries.length,
                separatorBuilder: (_, __) => const Divider(height: 16),
                itemBuilder: (context, index) {
                  final e = entries[index];
                  return Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        e.title,
                        style: Theme.of(context).textTheme.titleSmall?.copyWith(
                              fontWeight: FontWeight.bold,
                            ),
                      ),
                      const SizedBox(height: 4),
                      Text('Onde: ${e.whereHappened}',
                          style: Theme.of(context).textTheme.bodySmall),
                      Text('Momento: ${e.moment}',
                          style: Theme.of(context).textTheme.bodySmall),
                      const SizedBox(height: 4),
                      Text('Causa: ${e.whatCaused}'),
                      if (e.ruleId != null)
                        Text('Regra: ${e.ruleId}',
                            style: Theme.of(context).textTheme.labelSmall),
                      if (e.whyOverride != null)
                        Text('Nota: ${e.whyOverride}',
                            style: Theme.of(context).textTheme.bodySmall),
                    ],
                  );
                },
              ),
      ),
      actions: [
        if (entries.isNotEmpty)
          TextButton(
            onPressed: () {
              diagnostics.clear();
              Navigator.of(context).pop();
            },
            child: const Text('Limpar tudo'),
          ),
        FilledButton(
          onPressed: () {
            diagnostics.dismissPopup();
            Navigator.of(context).pop();
          },
          child: const Text('Fechar'),
        ),
      ],
    );
  }
}
