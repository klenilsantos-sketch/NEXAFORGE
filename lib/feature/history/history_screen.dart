import 'dart:io';
import 'package:flutter/material.dart';
import '../../core/data/studio_state_controller.dart';

class HistoryScreen extends StatelessWidget {
  final StudioStateController controller;

  const HistoryScreen({
    super.key,
    required this.controller,
  });

  @override
  Widget build(BuildContext context) {
    final items = controller.history;

    if (items.isEmpty) {
      return const Center(
        child: Padding(
          padding: EdgeInsets.all(24),
          child: Text(
            'Nenhuma geração registrada nesta sessão ainda. Execute uma geração na aba Gerar.',
            textAlign: TextAlign.center,
          ),
        ),
      );
    }

    return ListView.builder(
      padding: const EdgeInsets.all(16),
      itemCount: items.length,
      itemBuilder: (context, index) {
        final item = items[index];
        final uri = item.outputImageUri;
        return Card(
          margin: const EdgeInsets.only(bottom: 12),
          child: Padding(
            padding: const EdgeInsets.all(14),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Container(
                      padding: const EdgeInsets.symmetric(
                          horizontal: 8, vertical: 4),
                      decoration: BoxDecoration(
                        color: Theme.of(context).colorScheme.primaryContainer,
                        borderRadius: BorderRadius.circular(6),
                      ),
                      child: Text(
                        '${item.passNumber}ª Passagem · ${item.mode}',
                        style: Theme.of(context).textTheme.labelSmall,
                      ),
                    ),
                    const SizedBox(width: 8),
                    Expanded(
                      child: Text(
                        item.modelId,
                        style: const TextStyle(fontWeight: FontWeight.bold),
                      ),
                    ),
                    Text('Seed ${item.seed}',
                        style: Theme.of(context).textTheme.bodySmall),
                  ],
                ),
                const SizedBox(height: 8),
                if (uri != null && File(uri).existsSync())
                  ClipRRect(
                    borderRadius: BorderRadius.circular(10),
                    child: Image.file(
                      File(uri),
                      height: 180,
                      width: double.infinity,
                      fit: BoxFit.cover,
                    ),
                  ),
                const SizedBox(height: 8),
                Text('Prompt: ${item.promptPositive}'),
                Text(
                  'Perfil: ${item.restrictionProfile} · Pesos: ${item.weightsSummary}',
                  style: Theme.of(context).textTheme.bodySmall,
                ),
              ],
            ),
          ),
        );
      },
    );
  }
}
